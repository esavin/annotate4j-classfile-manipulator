package annotate4j.classfile.manipulator.match;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * The contributor rules of the merged classes (stage 4, task 4.2; the plan section 4.5,
 * the paragraph «Слитые классы: {@code ContributorRules}»). The classes the passes left
 * without a verdict are taken apart into their sources: the best candidate explains a
 * part of the evidence, its tokens are removed, the remainder explains the next one, up
 * to {@link MatchOptions#maxSources()} sources. The analysis runs strictly after the
 * main passes and before the experimental wave, and only for a class without an
 * executable verdict.
 *
 * <p><strong>The evidence.</strong> The evidence of the class is recomputed the way the
 * last pass would: the local tokens of the fingerprint plus the relational tokens the
 * {@link AnchorResolver} spells for the anchors bound at the stop of the passes, one
 * multiset with the multiplicities capped at {@link KnownIndex#CAP} and the
 * {@code ln(N/df)} weights of the base. The candidates are the union of the postings of
 * its tokens — the same mechanism the passes use, the {@code baseIndexes} parameter of
 * the matcher standing behind the relational half.
 *
 * <p><strong>The rules of a step.</strong> A step takes the best candidate over the
 * remainder, ranked by {@code score = R × P^beta} (the tie-break score → R → P → the
 * variant order, the ranking of the passes). The recall R is the matched weight over the
 * weight of the <em>remainder</em>; the precision P is the matched weight over the whole
 * weight of the candidate (its {@link KnownIndex.KnownVariant#fullWeight() full weight},
 * the symmetric reading of the stage 4). A step stands when: {@code R ≥ mixMinR} 0.35,
 * {@code P ≥ mixMinP} 0.20, the distinct rare tokens of the explanation
 * {@code ≥ mixRare} 2 — and the lead of the best over a <em>rival</em>
 * {@code ≥ mixGap} 0.15. The first rule that fails ends the search: the remainder stays
 * unexplained, the sources found so far stay.
 *
 * <p><strong>The rival.</strong> A rival is a candidate that explains <em>the same</em>
 * tokens as the best of this step — the weight of the multiset intersection of the two
 * explanations at least half the weight of the best one's — and not any second candidate
 * (the reading 5 of the stage file, the scale of the best). The comparison is weighed,
 * not counted by distinct tokens: two candidates of the same shape share the common
 * {@code D}/{@code C} tokens whose weight is zero, and a count over distinct tokens
 * would make every two same-shaped candidates rivals — no merged class would ever come
 * through. Variants of the best's own name are no rivals: another version of the same
 * class is the same explanation, not another one. The gap is measured on the recall over
 * the remainder; a candidate over <em>other</em> tokens — however close its score — is
 * no rival, but a source of the next step.
 *
 * <p><strong>No structure filter.</strong> The compatibility filter of the passes does
 * not apply to a donor: a merged input legitimately holds more methods and interfaces
 * than any one of its donors — the filter would reject every honest explanation.
 *
 * <p><strong>The verdict.</strong> APP when any source is a class of the application
 * (the kind by {@link KnownIndex.SourceKind} of the variants of its name — the safe
 * direction: such a class goes to the «rest», never into the LIBRARY count);
 * LIBRARY when the non-overlapping explanation reaches {@code libShare} 0.85 of the
 * original evidence; MIXED otherwise. The non-overlapping explanation is the share of
 * the <em>original</em> evidence the union of the explanations covers — every token
 * counts once, the overlaps of the sources never double: the steps remove the tokens
 * they explain, so the explanations of the sources are disjoint by construction and
 * their shares sum to the coverage.
 *
 * <p><strong>The borders.</strong> A contributor is not a name (the plan section 4.5,
 * «род, имя и primary — разные результаты», and the reading of the line 24 of the stage
 * file): the outcome carries no name, no alternatives and becomes no anchor — the
 * verdict APP/LIBRARY is the executable <em>kind</em> that separates the class, the name
 * would be a guess over a merged body. A residue above zero carries the code
 * {@code M-PARTIAL} (the table 4.6), warning on a MIXED verdict — a contested outcome —
 * and informing where a verdict was obtained; the severity decision lives in
 * {@link MatchProblem#of}. The row of a class the analysis cannot explain stays as the
 * passes wrote it.
 *
 * @author Eugene Savin
 */
public final class ContributorRules {

    /** Everything matched in one step, before the rules of the step speak. */
    private static final class Step {
        final KnownIndex.KnownVariant variant;
        /** The counted explanation over the remainder, capped multiplicities. */
        final TreeMap<String, Integer> matched;
        final double weight;
        final double recall;
        final double precision;
        final double score;
        final int rare;

        Step(KnownIndex.KnownVariant variant, TreeMap<String, Integer> matched, double weight,
             double recall, double precision, double score, int rare) {
            this.variant = variant;
            this.matched = matched;
            this.weight = weight;
            this.recall = recall;
            this.precision = precision;
            this.score = score;
            this.rare = rare;
        }
    }

    /** The base the candidates and their kinds come from. */
    private final KnownIndex index;
    /** The thresholds of the steps and of the verdict. */
    private final MatchOptions options;
    /** The resolver of the anchors, the platform names of the base included. */
    private final AnchorResolver resolver;
    /** The weights of the tokens, counted once: the index would log every call anew. */
    private final Map<String, Double> weights = new HashMap<>();
    /** The counted tokens of one variant with its relational ones, counted once. */
    private final Map<KnownIndex.KnownVariant, TreeMap<String, Integer>> counts =
            new HashMap<>();

    /**
     * A contributor analysis over one built base.
     *
     * @param index     the base the candidates come from
     * @param options   the thresholds of the steps ({@code mixMinR}, {@code mixMinP},
     *                  {@code mixRare}, {@code mixGap}, {@code maxSources},
     *                  {@code libShare}) and of the ranking ({@code beta})
     * @param resolver  the resolver of the anchors the relational tokens spell
     */
    public ContributorRules(KnownIndex index, MatchOptions options, AnchorResolver resolver) {
        this.index = Objects.requireNonNull(index, "index");
        this.options = Objects.requireNonNull(options, "options");
        this.resolver = Objects.requireNonNull(resolver, "resolver");
    }

    /**
     * Takes one class of the input apart into its sources.
     *
     * @param obf          the binary name of the class of the input
     * @param print        its fingerprint, as the passes read it
     * @param anchors      the anchor map at the stop of the passes, obfuscated → original
     * @param inputIndexes the relational indexes of the input, or {@code null} without them
     * @return the contributor outcome with the sources and their shares, or {@code null}
     *         when no source passed the rules of the steps — the class keeps its row
     */
    public MatchResult.ClassMatch analyze(String obf, Fingerprint print,
                                          Map<String, String> anchors,
                                          MatchIndexes inputIndexes) {
        // the evidence: the local tokens plus the relational ones the final anchors spell
        TreeMap<String, Integer> evidence = new TreeMap<>();
        for (String token : print.tokens()) {
            evidence.merge(token, 1, Integer::sum);
        }
        if (inputIndexes != null && !anchors.isEmpty()) {
            for (String token : resolver.tokens(obf, anchors, inputIndexes)) {
                evidence.merge(token, 1, Integer::sum);
            }
        }
        double total = weightOf(evidence);
        if (total <= 0.0) {
            return null;
        }
        // the candidates: the union of the postings over the tokens of the evidence
        LinkedHashMap<KnownIndex.KnownVariant, Boolean> candidates = new LinkedHashMap<>();
        for (String token : evidence.keySet()) {
            for (KnownIndex.KnownVariant variant : index.postings(token)) {
                candidates.putIfAbsent(variant, Boolean.TRUE);
            }
        }
        // the greedy search: the best candidate over the remainder, its tokens removed
        TreeMap<String, Integer> remaining = new TreeMap<>(evidence);
        double remainingWeight = total;
        Map<String, Double> sources = new LinkedHashMap<>();
        double covered = 0.0;
        int steps = Math.max(1, options.maxSources());
        for (int step = 0; step < steps && remainingWeight > 1e-12; step++) {
            List<Step> ranked = new ArrayList<>(candidates.size());
            for (KnownIndex.KnownVariant variant : candidates.keySet()) {
                TreeMap<String, Integer> matched = intersect(remaining, counts(variant));
                double weight = weightOf(matched);
                if (weight <= 1e-12) {
                    continue;                // the candidate explains nothing of the remainder
                }
                double recall = weight / remainingWeight;
                double precision = weight / Math.max(variant.fullWeight(), 1e-12);
                double score = recall * Math.pow(precision, options.beta());
                ranked.add(new Step(variant, matched, weight, recall, precision, score,
                        distinctRare(matched)));
            }
            if (ranked.isEmpty()) {
                break;                       // nobody explains anything of the remainder
            }
            ranked.sort((one, two) -> {
                int by = Double.compare(two.score, one.score);
                if (by != 0) {
                    return by;
                }
                by = Double.compare(two.recall, one.recall);
                if (by != 0) {
                    return by;
                }
                by = Double.compare(two.precision, one.precision);
                if (by != 0) {
                    return by;
                }
                return one.variant.compareTo(two.variant);
            });
            Step best = ranked.get(0);
            if (best.recall < options.mixMinR() || best.precision < options.mixMinP()
                    || best.rare < options.mixRare()) {
                break;                       // the rules of the step hold the search back
            }
            // the rival: a candidate over the same tokens, the overlap weighed, the scale
            // of the best; another version of the best's own name is the same explanation
            double half = best.weight / 2.0;
            double rivalRecall = Double.NEGATIVE_INFINITY;
            for (int i = 1; i < ranked.size(); i++) {
                Step other = ranked.get(i);
                if (other.variant.name().equals(best.variant.name())) {
                    continue;
                }
                if (weightOf(intersect(other.matched, best.matched)) >= half) {
                    rivalRecall = Math.max(rivalRecall, other.recall);
                }
            }
            if (rivalRecall > Double.NEGATIVE_INFINITY
                    && best.recall - rivalRecall < options.mixGap()) {
                break;                       // another explanation of the same tokens stands
            }
            // the step is proven: the source takes its share of the original evidence
            sources.merge(best.variant.name(), best.weight / total, Double::sum);
            covered += best.weight;
            subtract(remaining, best.matched);
            remainingWeight -= best.weight;
        }
        if (sources.isEmpty()) {
            return null;                     // the row of the passes stays untouched
        }
        // the verdict: the kind the sources agree on, the LIBRARY share, else MIXED
        MatchResult.Verdict verdict = MatchResult.Verdict.LIBRARY;
        for (String name : sources.keySet()) {
            if (kindOf(name) == MatchResult.Verdict.APP) {
                verdict = MatchResult.Verdict.APP;
                break;
            }
        }
        double coverage = covered / total;
        if (verdict != MatchResult.Verdict.APP && coverage < options.libShare()) {
            verdict = MatchResult.Verdict.MIXED;
        }
        String problem = coverage < 1.0 - 1e-9 ? MatchResult.M_PARTIAL : "";
        List<MatchResult.Source> shares = new ArrayList<>(sources.size());
        for (Map.Entry<String, Double> source : sources.entrySet()) {
            shares.add(new MatchResult.Source(source.getKey(), source.getValue()));
        }
        return new MatchResult.ClassMatch(obf, verdict, List.of(), List.of(), problem, 0,
                false, coverage, 0.0, 0, total, shares, coverage);
    }

    /** The kind of one name of the base: APP when any of its variants is an APP one. */
    private MatchResult.Verdict kindOf(String name) {
        for (KnownIndex.KnownVariant variant : index.variants(name)) {
            if (variant.kind() == KnownIndex.SourceKind.APP) {
                return MatchResult.Verdict.APP;
            }
        }
        return MatchResult.Verdict.LIBRARY;
    }

    /** The counted tokens of one variant with its relational ones, counted once. */
    private TreeMap<String, Integer> counts(KnownIndex.KnownVariant variant) {
        TreeMap<String, Integer> cached = counts.get(variant);
        if (cached == null) {
            cached = new TreeMap<>();
            for (String token : variant.fingerprint().tokens()) {
                cached.merge(token, 1, Integer::sum);
            }
            for (String token : variant.relationalTokens()) {
                cached.merge(token, 1, Integer::sum);
            }
            counts.put(variant, cached);
        }
        return cached;
    }

    /** The multiset intersection of two counted token sets, per-token minima. */
    private static TreeMap<String, Integer> intersect(Map<String, Integer> one,
                                                      Map<String, Integer> other) {
        TreeMap<String, Integer> out = new TreeMap<>();
        for (Map.Entry<String, Integer> token : one.entrySet()) {
            Integer count = other.get(token.getKey());
            if (count != null) {
                out.put(token.getKey(), Math.min(token.getValue(), count));
            }
        }
        return out;
    }

    /** Removes the counted explanation from the remainder, per-token subtraction. */
    private static void subtract(TreeMap<String, Integer> remaining,
                                 Map<String, Integer> matched) {
        for (Map.Entry<String, Integer> token : matched.entrySet()) {
            int left = remaining.get(token.getKey()) - token.getValue();
            if (left <= 0) {
                remaining.remove(token.getKey());
            } else {
                remaining.put(token.getKey(), left);
            }
        }
    }

    /** The weight of a counted token set: the capped multiplicities times the weights. */
    private double weightOf(Map<String, Integer> countsMap) {
        double out = 0.0;
        for (Map.Entry<String, Integer> token : countsMap.entrySet()) {
            out += Math.min(token.getValue(), KnownIndex.CAP) * weight(token.getKey());
        }
        return out;
    }

    /** How many distinct rare tokens a counted token set holds. */
    private int distinctRare(Map<String, Integer> matched) {
        int out = 0;
        for (String token : matched.keySet()) {
            if (index.rare(token)) {
                out++;
            }
        }
        return out;
    }

    /** The weight of a token over the base, counted once per analysis. */
    private double weight(String token) {
        Double cached = weights.get(token);
        if (cached == null) {
            cached = index.weight(token);
            weights.put(token, cached);
        }
        return cached;
    }
}
