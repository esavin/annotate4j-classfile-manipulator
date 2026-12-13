package annotate4j.classfile.manipulator.match;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The matcher of the known-class match (stage 3, task 3.2): the pass 0 and the pass 1 of
 * the plan section 4.5 over the local tokens of the fingerprints — the relational passes
 * 2..K with the anchored {@code F}/{@code B}/{@code BC}/{@code SUB} tokens, the
 * {@code ContributorRules} and the weakened wave are the stage 4.
 *
 * <p><strong>The pass 0.</strong> A class of the input whose binary name the base holds
 * has kept its name: it becomes an anchor, takes the verdict with its own name — the
 * kind by the variants of the name in the base, APP when any variant of the name stands
 * in an APP source — and lends its name to the map the {@code AnchorResolver} of the
 * stage 4 takes (here obfuscated name = original name). With
 * {@link MatchOptions#usePreservedNames()} false the pass 0 binds nothing.
 *
 * <p><strong>The pass 1.</strong> For every class still without a verdict the evidence is
 * the multiset of its local tokens, each distinct token counted with the multiplicity
 * capped at {@link KnownIndex#CAP} and weighed by {@code ln(N/df)} of the base. The
 * candidates are the union of the postings of its tokens; for each candidate the recall
 * R is the share of the evidence the candidate holds — the matched weight over the whole
 * evidence weight, input side — and the precision P is the share of the candidate the
 * evidence explains — matched weight over the weight of the variant, candidate side. The
 * ranking is {@code score = R × P^beta}, equalities broken score → R → P → binary name
 * (then origin, version and read order, the order of the variants of one name).
 *
 * <p><strong>The compatibility filter</strong> is a veto, never a proof: the kind must
 * match (interface, annotation, enum, class), the input may hold at most one method and
 * two fields more than the candidate and not more interfaces, the superclass must be of
 * the same category — and, when external, the same class — and the external interfaces
 * of the input must stand in the candidate. The {@code abstract} and {@code final} flags
 * and the constructor count stay out of the filter (the plan section 3.4/4.5: the
 * optimizer both drops and gains them). If the <em>best</em> candidate fails the filter,
 * the class takes {@code M-STRUCTURE} and no victory — a lower compatible candidate is
 * not trusted over a better explanation that argues about the shape.
 *
 * <p><strong>The decision</strong> runs the rules of the plan in one fixed order, and
 * the first rule that fires names the outcome: {@code M-WEAK-EVIDENCE}, then
 * {@code M-NO-CANDIDATE}, {@code M-STRUCTURE}, {@code M-RECALL}, {@code M-PRECISION}
 * (the precision rule; the safe default turns it off with {@code minP} 0.00),
 * {@code M-RARE}, {@code M-AMBIGUOUS}, {@code M-TWO-KINDS}, {@code M-NAME-AMBIGUOUS}.
 * The alternatives are the compatible candidates whose recall falls within
 * {@code altR} of the recall of the winner — a band over R, never over score. The gap
 * rule weighs the score of the first candidate outside the band against the score of
 * the winner. The name comes out of the band only when its names share one package and
 * fit in {@code maxAlt}; otherwise the verdict stands and the name does not.
 *
 * <p><strong>First the twins, then the uniqueness.</strong> Classes of the input with
 * equal fingerprints — therefore equal candidates, equal scores and one band — form a
 * twin group (the decision D7) before the rule «one source — one class of the input»:
 * the group keeps its verdict and its list of alternatives, but no true name is given
 * out inside it. Then the uniqueness: every awarded name is claimed by its class, the
 * twin groups claim the winners of their members and the anchors claim their own names.
 * A name claimed by an anchor or by a twin group is out of reach for a singleton; among
 * singletons the best score keeps the name (score → R → P → the name of the claimant,
 * the plan tie-break with the claimant in the last place, as all of them claim one and
 * the same binary name) and the rest take {@code M-TAKEN} — the verdict and the numbers
 * stay, the name does not.
 *
 * @author Eugene Savin
 */
public final class Matcher {

    private final KnownIndex index;
    private final MatchOptions options;
    /** The weights of the tokens, counted once: the index would log every call anew. */
    private final Map<String, Double> weights = new HashMap<>();
    /** The facts of a variant the compatibility filter reads, counted once per variant. */
    private final Map<KnownIndex.KnownVariant, VariantFacts> facts = new HashMap<>();

    /**
     * A matcher over one built base.
     *
     * @param index   the base the candidates come from
     * @param options the thresholds of the decision rules
     */
    public Matcher(KnownIndex index, MatchOptions options) {
        this.index = Objects.requireNonNull(index, "index");
        this.options = Objects.requireNonNull(options, "options");
    }

    /**
     * Matches the classes of the input against the base. The fingerprints are the ones
     * the {@code Fingerprinter} read over the whole set of the names of the input — the
     * same read the base was built with, so a class of the input is external to a token
     * exactly when it is no class of the input.
     *
     * @param input the binary name → the fingerprint of every class of the input
     * @return the outcome per class, the anchors included
     */
    public MatchResult match(Map<String, Fingerprint> input) {
        Objects.requireNonNull(input, "input");
        Map<String, Fingerprint> classes = new TreeMap<>(input);
        Map<String, MatchResult.ClassMatch> out = new TreeMap<>();
        Map<String, String> anchors = new TreeMap<>();
        // the pass 0: the classes that kept their names
        if (options.usePreservedNames()) {
            for (Map.Entry<String, Fingerprint> entry : classes.entrySet()) {
                String obf = entry.getKey();
                if (index.names().contains(obf)) {
                    anchors.put(obf, obf);
                    out.put(obf, anchorMatch(obf));
                }
            }
        }
        // the pass 1: the local tokens of every class still without a verdict
        Map<String, Decision> decided = new TreeMap<>();
        for (Map.Entry<String, Fingerprint> entry : classes.entrySet()) {
            String obf = entry.getKey();
            if (anchors.containsKey(obf)) {
                continue;
            }
            decided.put(obf, decide(obf, entry.getValue()));
        }
        // first the twins, then the uniqueness
        markTwins(decided);
        resolveUniqueness(anchors, decided);
        for (Map.Entry<String, Decision> entry : decided.entrySet()) {
            out.put(entry.getKey(), entry.getValue().render(entry.getKey()));
        }
        return new MatchResult(out, anchors, options);
    }

    /** The verdict of an anchor: its own name, the kind of the variants of the name. */
    private MatchResult.ClassMatch anchorMatch(String obf) {
        boolean application = false;
        for (KnownIndex.KnownVariant variant : index.variants(obf)) {
            application |= variant.kind() == KnownIndex.SourceKind.APP;
        }
        return new MatchResult.ClassMatch(obf,
                application ? MatchResult.Verdict.APP : MatchResult.Verdict.LIBRARY,
                List.of(obf), List.of(), "", 0, true, 0.0, 0.0, 0, 0.0);
    }

    // ------------------------------------------------------------- the pass 1

    /** The tokens of the input and of one candidate, with their capped multiplicities. */
    private static final class Acc {
        double matchedIn;
        int rare;
    }

    /** One scored candidate of one class of the input. */
    private static final class Scored {
        final KnownIndex.KnownVariant variant;
        final double recall;
        final double precision;
        final double score;
        final int rare;

        Scored(KnownIndex.KnownVariant variant, double recall, double precision,
               double score, int rare) {
            this.variant = variant;
            this.recall = recall;
            this.precision = precision;
            this.score = score;
            this.rare = rare;
        }
    }

    /** The decision over one class, before the twins and the uniqueness speak. */
    private static final class Decision {
        Fingerprint print;
        String obf;
        double score;
        MatchResult.Verdict verdict = MatchResult.Verdict.UNKNOWN;
        List<String> names = List.of();
        List<String> alternatives = List.of();
        String problem = "";
        int twinGroup;
        double recall;
        double precision;
        int rare;
        double evidence;
        String winnerName;

        MatchResult.ClassMatch render(String obf) {
            return new MatchResult.ClassMatch(obf, verdict, names, alternatives, problem,
                    twinGroup, false, recall, precision, rare, evidence);
        }
    }

    /**
     * The evidence, the candidates, the ranking and the rules of one class — everything
     * but the twins and the uniqueness, which need the decisions of the other classes.
     */
    private Decision decide(String obf, Fingerprint print) {
        Decision decision = new Decision();
        decision.obf = obf;
        decision.print = print;
        Map<String, Integer> counts = new HashMap<>();
        for (String token : print.tokens()) {
            counts.merge(token, 1, Integer::sum);
        }
        double evidence = 0.0;
        for (Map.Entry<String, Integer> token : counts.entrySet()) {
            evidence += Math.min(token.getValue(), KnownIndex.CAP) * weight(token.getKey());
        }
        decision.evidence = evidence;
        if (evidence < options.minEvidence()) {
            decision.problem = MatchResult.M_WEAK_EVIDENCE;
            return decision;
        }
        // the candidates: the union of the postings over the tokens of the input
        Map<KnownIndex.KnownVariant, Acc> accs = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> token : counts.entrySet()) {
            String name = token.getKey();
            double weight = weight(name);
            int multiplicity = Math.min(token.getValue(), KnownIndex.CAP);
            boolean rare = index.rare(name);
            for (KnownIndex.KnownVariant variant : index.postings(name)) {
                Acc acc = accs.computeIfAbsent(variant, key -> new Acc());
                acc.matchedIn += multiplicity * weight;
                if (rare) {
                    acc.rare++;
                }
            }
        }
        if (accs.isEmpty()) {
            decision.problem = MatchResult.M_NO_CANDIDATE;
            return decision;
        }
        List<Scored> ranked = new ArrayList<>(accs.size());
        for (Map.Entry<KnownIndex.KnownVariant, Acc> entry : accs.entrySet()) {
            KnownIndex.KnownVariant variant = entry.getKey();
            Acc acc = entry.getValue();
            double recall = acc.matchedIn / evidence;
            double precision = precision(variant, counts);
            double score = recall * Math.pow(precision, options.beta());
            ranked.add(new Scored(variant, recall, precision, score, acc.rare));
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
        Scored best = ranked.get(0);
        if (!compatible(print, best.variant)) {
            decision.problem = MatchResult.M_STRUCTURE;
            return decision;
        }
        // the compatible candidates behind the filter: the band and the gap live here
        List<Scored> compatible = new ArrayList<>(ranked.size());
        for (Scored scored : ranked) {
            if (compatible(print, scored.variant)) {
                compatible.add(scored);
            }
        }
        Scored winner = compatible.get(0);
        decision.recall = winner.recall;
        decision.precision = winner.precision;
        decision.score = winner.score;
        decision.rare = winner.rare;
        decision.winnerName = winner.variant.name();
        if (winner.recall < options.minR()) {
            decision.problem = MatchResult.M_RECALL;
            return decision;
        }
        if (winner.precision < options.minP()) {
            decision.problem = MatchResult.M_PRECISION;
            return decision;
        }
        if (winner.rare < options.minRare()) {
            decision.problem = MatchResult.M_RARE;
            return decision;
        }
        double floor = winner.recall - options.altR();
        Scored next = null;
        int bandEnd = 0;
        for (int i = 0; i < compatible.size(); i++) {
            if (compatible.get(i).recall >= floor) {
                bandEnd = i + 1;
            } else if (next == null) {
                next = compatible.get(i);
            }
        }
        // the alternatives: the distinct names of the band, in the order of the ranking
        List<String> band = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < bandEnd; i++) {
            if (seen.add(compatible.get(i).variant.name())) {
                band.add(compatible.get(i).variant.name());
            }
        }
        decision.alternatives = List.copyOf(band);
        if (next != null && winner.score - next.score < options.gap()) {
            decision.problem = MatchResult.M_AMBIGUOUS;
            return decision;
        }
        // the kinds of the band must agree, or no verdict comes out of the argument
        MatchResult.Verdict kind = kindOf(band.get(0));
        for (String name : band) {
            if (kindOf(name) != kind) {
                decision.problem = MatchResult.M_TWO_KINDS;
                return decision;
            }
        }
        decision.verdict = kind;
        if (!onePackage(band) || band.size() > options.maxAlt()) {
            decision.problem = MatchResult.M_NAME_AMBIGUOUS;
            return decision;
        }
        decision.names = decision.alternatives;
        return decision;
    }

    /** The precision of one candidate: the matched share of its own weight. */
    private double precision(KnownIndex.KnownVariant variant, Map<String, Integer> counts) {
        double weight = variant.weight();
        if (weight <= 0.0) {
            return 0.0;
        }
        double matched = 0.0;
        for (Map.Entry<String, Integer> token : facts(variant).counts.entrySet()) {
            if (counts.containsKey(token.getKey())) {
                matched += Math.min(token.getValue(), KnownIndex.CAP) * weight(token.getKey());
            }
        }
        return matched / weight;
    }

    /**
     * The compatibility filter of the plan section 4.5 — a veto, never a proof: the
     * kinds match, the input holds no more members and interfaces than the candidate
     * (with the allowances of one method and two fields), the superclass stays in its
     * category — and, when external, is the same class — and the external interfaces of
     * the input stand in the candidate. The {@code abstract} and {@code final} flags and
     * the constructor count stay out of it.
     */
    private boolean compatible(Fingerprint print, KnownIndex.KnownVariant variant) {
        Fingerprint other = variant.fingerprint();
        if (print.kind() != other.kind()) {
            return false;
        }
        if (print.methodCount() > other.methodCount() + 1) {
            return false;
        }
        if (print.fieldCount() > other.fieldCount() + 2) {
            return false;
        }
        if (print.interfaceCount() > other.interfaceCount()) {
            return false;
        }
        if (print.superCategory() != other.superCategory()) {
            return false;
        }
        VariantFacts facts = facts(variant);
        if (print.superCategory() == Fingerprint.SuperCategory.EXTERNAL
                && !superName(print).equals(facts.superName)) {
            return false;
        }
        for (String token : externalInterfaces(print)) {
            if (!facts.tokens.contains(token)) {
                return false;
            }
        }
        return true;
    }

    /** The C token that spells the external superclass of the class, or {@code ""}. */
    private static String superName(Fingerprint print) {
        for (Map.Entry<String, Set<String>> entry : print.classSources().entrySet()) {
            if (entry.getValue().contains("super")) {
                return entry.getKey();
            }
        }
        return "";
    }

    /** The C tokens that spell the external interfaces of the class. */
    private static Set<String> externalInterfaces(Fingerprint print) {
        Set<String> out = new HashSet<>();
        for (Map.Entry<String, Set<String>> entry : print.classSources().entrySet()) {
            if (entry.getValue().contains("interface")) {
                out.add(entry.getKey());
            }
        }
        return out;
    }

    /** Whether every name of the band sits in the package the first one sits in. */
    private static boolean onePackage(List<String> band) {
        String head = packageOf(band.get(0));
        for (String name : band) {
            if (!packageOf(name).equals(head)) {
                return false;
            }
        }
        return true;
    }

    /** The package of a binary name: everything before the last slash, or the empty root. */
    private static String packageOf(String name) {
        int slash = name.lastIndexOf('/');
        return slash <= 0 ? "" : name.substring(0, slash);
    }

    /** The verdict kind of one name of the base: APP when any of its variants is an APP one. */
    private MatchResult.Verdict kindOf(String name) {
        for (KnownIndex.KnownVariant variant : index.variants(name)) {
            if (variant.kind() == KnownIndex.SourceKind.APP) {
                return MatchResult.Verdict.APP;
            }
        }
        return MatchResult.Verdict.LIBRARY;
    }

    /** The weight of a token over the base, counted once per matcher. */
    private double weight(String token) {
        Double cached = weights.get(token);
        if (cached == null) {
            cached = index.weight(token);
            weights.put(token, cached);
        }
        return cached;
    }

    /** The counted tokens and the external superclass of one variant, counted once. */
    private VariantFacts facts(KnownIndex.KnownVariant variant) {
        VariantFacts cached = facts.get(variant);
        if (cached == null) {
            cached = new VariantFacts(variant.fingerprint());
            facts.put(variant, cached);
        }
        return cached;
    }

    /** The facts of one variant the filter and the precision read again and again. */
    private static final class VariantFacts {
        final Map<String, Integer> counts;
        final Set<String> tokens;
        final String superName;

        VariantFacts(Fingerprint print) {
            Map<String, Integer> counts = new HashMap<>();
            for (String token : print.tokens()) {
                counts.merge(token, 1, Integer::sum);
            }
            this.counts = counts;
            this.tokens = counts.keySet();
            String superName = "";
            for (Map.Entry<String, Set<String>> entry : print.classSources().entrySet()) {
                if (entry.getValue().contains("super")) {
                    superName = entry.getKey();
                    break;
                }
            }
            this.superName = superName;
        }
    }

    // -------------------------------------------------- the twins and the uniqueness

    /**
     * Groups the classes with equal fingerprints — equal evidence, equal candidates and
     * one band of alternatives — into the twin groups of the decision D7, before the
     * uniqueness speaks: the group keeps the verdict and the alternatives, the true name
     * is not given out inside it, and no member takes {@code M-TAKEN}.
     */
    private static void markTwins(Map<String, Decision> decided) {
        Map<Fingerprint, List<Decision>> byPrint = new HashMap<>();
        for (Decision decision : decided.values()) {
            if (decision.names.isEmpty()) {
                continue;                     // only a decision with a name can twin
            }
            byPrint.computeIfAbsent(decision.print, key -> new ArrayList<>()).add(decision);
        }
        // the ids follow the order of the binary names: `decided` is a sorted map
        int group = 0;
        Set<Fingerprint> numbered = new HashSet<>();
        for (Decision decision : decided.values()) {
            if (decision.names.isEmpty() || !numbered.add(decision.print)) {
                continue;
            }
            List<Decision> members = byPrint.get(decision.print);
            if (members.size() < 2) {
                continue;                     // a solitary class is no twin of anybody
            }
            group++;
            for (Decision member : members) {
                member.twinGroup = group;
                member.names = List.of();
                member.problem = MatchResult.M_NAME_AMBIGUOUS;
            }
        }
    }

    /**
     * One name of the base goes to one class of the input: the anchors and the twin
     * groups hold their names against every singleton, among the singletons the best
     * score keeps the name and the rest take {@code M-TAKEN}.
     */
    private void resolveUniqueness(Map<String, String> anchors, Map<String, Decision> decided) {
        Map<String, List<Claim>> claims = new HashMap<>();
        for (String obf : anchors.keySet()) {
            claims.computeIfAbsent(obf, key -> new ArrayList<>()).add(Claim.ANCHOR);
        }
        Map<Integer, Set<String>> groupWinners = new TreeMap<>();
        for (Decision decision : decided.values()) {
            if (decision.twinGroup > 0) {
                groupWinners.computeIfAbsent(decision.twinGroup, key -> new TreeSet<>())
                        .add(decision.winnerName);
            }
        }
        for (Set<String> winners : groupWinners.values()) {
            for (String name : winners) {
                claims.computeIfAbsent(name, key -> new ArrayList<>()).add(Claim.group());
            }
        }
        for (Decision decision : decided.values()) {
            if (decision.twinGroup == 0 && !decision.names.isEmpty()) {
                claims.computeIfAbsent(decision.winnerName, key -> new ArrayList<>())
                        .add(Claim.singleton(decision.obf, decision));
            }
        }
        for (Map.Entry<String, List<Claim>> entry : claims.entrySet()) {
            boolean anchor = false;
            boolean group = false;
            List<Claim> singletons = new ArrayList<>();
            for (Claim claim : entry.getValue()) {
                anchor |= claim.anchor;
                group |= claim.group;
                if (!claim.anchor && !claim.group) {
                    singletons.add(claim);
                }
            }
            List<Claim> losers;
            if (anchor || group) {
                losers = singletons;          // the holder is out of reach for a singleton
            } else {
                singletons.sort((one, two) -> {
                    int by = Double.compare(two.decision.score, one.decision.score);
                    if (by != 0) {
                        return by;
                    }
                    by = Double.compare(two.decision.recall, one.decision.recall);
                    if (by != 0) {
                        return by;
                    }
                    by = Double.compare(two.decision.precision, one.decision.precision);
                    if (by != 0) {
                        return by;
                    }
                    return one.obf.compareTo(two.obf);
                });
                losers = singletons.subList(1, singletons.size());
            }
            for (Claim loser : losers) {
                Decision decision = loser.decision;
                decision.names = List.of();
                decision.problem = MatchResult.M_TAKEN;
            }
        }
    }

    /** One claim on one name of the base: an anchor, a twin group or a singleton. */
    private static final class Claim {
        /** The shared placeholder of the claims that carry no class of their own. */
        static final Claim ANCHOR = new Claim("", true, false, null);

        final String obf;
        final boolean anchor;
        final boolean group;
        final Decision decision;

        private Claim(String obf, boolean anchor, boolean group, Decision decision) {
            this.obf = obf;
            this.anchor = anchor;
            this.group = group;
            this.decision = decision;
        }

        static Claim group() {
            return new Claim("", false, true, null);
        }

        static Claim singleton(String obf, Decision decision) {
            return new Claim(obf, false, false, decision);
        }
    }
}
