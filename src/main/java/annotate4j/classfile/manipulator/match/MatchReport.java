package annotate4j.classfile.manipulator.match;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * The report of the match (stage 3, task 3.3): the {@link MatchResult} of the
 * {@link Matcher} turned into the two forms of output the plan section 4.6 names — the
 * detailed TSV, one row per class of the input with the eight columns the evaluation of
 * the stage 1 reads, and the counters of the textual summary.
 *
 * <p><strong>The columns.</strong> {@code obf} is the binary name of the class of the
 * input; {@code verdict} is LIBRARY, APP, MIXED or UNKNOWN; {@code kind} is the kind of
 * the outcome (the stage 4, task 4.3): {@code full} when the verdict carries awarded
 * names — the evaluator of the stage 1 counts the primary names over the {@code full}
 * rows only — {@code verdict} for a verdict without a name the passes wrote,
 * {@code contributor} and {@code merged} for the outcomes of the contributor analysis by
 * their source count, {@code none} for a class nothing explained; {@code names} is
 * the awarded names, and, when no name is awarded, the alternatives of the band — the list
 * of alternatives stays in the report even for the twins and for the lost uniqueness
 * (the decision D7), pipeline-separated; {@code stats} carries the numbers in the
 * {@code R/P/rare/alts} shape with a decimal comma — an anchor carries none, its verdict
 * came from the name — and the rules that stop <em>before</em> a winner
 * ({@code M-WEAK-EVIDENCE}, {@code M-NO-CANDIDATE}, {@code M-STRUCTURE}) have no numbers
 * to carry, so their cell spells the code alone; a rule that fired after a winner keeps
 * both, the code and the numbers ({@code M-RECALL 0,50/1,00/1/0}), so the census of the
 * blockers reads the reason and the numbers of every class from one row. A contributor
 * outcome (the task 4.2) spells its own numbers in the same convention — the code
 * {@code M-PARTIAL} when a residue stays and then {@code cov=<share> src
 * <name>=<share>...}, the sources with their disjoint shares in the search order; the
 * names cell of a contributor row stays empty, for a contributor is never a name (D24).
 * The truth
 * columns ({@code category}, {@code truth_verdict}, {@code truth}) stay empty unless the
 * run was given a truth: the category is the 1–4 of the plan (kept, renamed, merged,
 * synthesized), the verdict the provenance kind of the truth, the contributors the
 * class-line originals and the owners the truth names.
 *
 * <p><strong>The problems.</strong> Every fired rule gives one
 * {@link MatchProblem} — the code, the level and the numbers of the decision in the
 * message, the class of the input as the location.
 *
 * <p><strong>The summary.</strong> The counters of the verdicts and of the reasons, the
 * anchors and the twin groups, the effective options of the run serialized, and the
 * {@code RESULT:} line — the exit information the handler prints under its own header.
 *
 * @author Eugene Savin
 */
public final class MatchReport {

    /** The header line of the report TSV: the eight columns of the plan section 4.6. */
    public static final String HEADER =
            "obf\tverdict\tkind\tnames\tcategory\ttruth_verdict\tstats\ttruth";

    /** The codes of the rules that stop before a winner: no numbers, the code alone. */
    private static final List<String> EARLY_CODES = List.of(MatchProblem.WEAK_EVIDENCE,
            MatchProblem.NO_CANDIDATE, MatchProblem.STRUCTURE);

    /** The truth categories of the plan, 1–4, in the order of {@code MappingFile.Category}. */
    private static final int CATEGORY_KEPT = 1;
    private static final int CATEGORY_RENAMED = 2;
    private static final int CATEGORY_MERGED = 3;
    private static final int CATEGORY_SYNTHESIZED = 4;

    private final MatchResult result;
    /** The truth of the run, or {@code null} without a mapping. */
    private final MatchTruth truth;

    /**
     * A report over one outcome of the matcher.
     *
     * @param result the outcome per class of the input
     * @param truth  the truth of the run, or {@code null} when no mapping was given
     */
    public MatchReport(MatchResult result, MatchTruth truth) {
        this.result = result;
        this.truth = truth;
    }

    /** The outcome the report turns into the TSV and the counters. */
    public MatchResult result() {
        return result;
    }

    /**
     * The whole report TSV: the header, one row per class of the input in the sorted
     * order of the names, one newline at the end — byte-stable over equal runs.
     *
     * @return the text of the report file
     */
    public String tsv() {
        StringBuilder out = new StringBuilder(HEADER).append('\n');
        for (MatchResult.ClassMatch match : result.classes().values()) {
            out.append(row(match)).append('\n');
        }
        return out.toString();
    }

    /** One row of the TSV for one class of the input. */
    public String row(MatchResult.ClassMatch match) {
        // the alternatives stay in the names cell of a verdict-only row (the decision D7)
        // — but the LIKELY_LIBRARY row of the wave (the task 4.4) publishes no band: the
        // names at the loosened thresholds are the guesses the plan refuses
        boolean band = match.verdict() != MatchResult.Verdict.LIKELY_LIBRARY;
        List<String> names = match.names().isEmpty() && band
                ? match.alternatives() : match.names();
        MatchTruth.ClassTruth t = truth == null ? null : truth.of(match.obf());
        return String.join("\t",
                match.obf(),
                match.verdict().name(),
                kind(match),
                String.join("|", names),
                category(t, match.obf()),
                verdictOf(t),
                statsCell(match),
                contributors(t));
    }

    /**
     * The kind of the outcome (the stage 4, task 4.3): the five kinds of the plan
     * section 4.6 in the column the evaluation of the stage 1 reads. {@code full} — the
     * primary-full decision with the awarded name; {@code verdict} — a verdict without a
     * name the passes or the experimental wave wrote (a twin, a lost uniqueness, a
     * {@code LIKELY_LIBRARY}); {@code contributor} — the class one source explains (the
     * task 4.2); {@code merged} — the class two and more sources explain; {@code none} —
     * no explanation at all. The kind carries the primary decision by construction: the
     * evaluator counts the primary names over the {@code full} rows only, and
     * {@code ClassMatch.primaryDecision()} derives the same claim from the shape — the
     * reading 6 of the stage file fixed the column as the carrier, so the TSV keeps its
     * eight columns.
     *
     * @param match the outcome of one class of the input
     * @return the kind cell of the report row
     */
    public static String kind(MatchResult.ClassMatch match) {
        if (!match.names().isEmpty()) {
            return "full";
        }
        if (match.contributor()) {
            return match.sources().size() >= 2 ? "merged" : "contributor";
        }
        return match.verdict() == MatchResult.Verdict.UNKNOWN ? "none" : "verdict";
    }

    /** The problems of one class of the input: the record of the fired rule, or none. */
    public List<MatchProblem> problems(MatchResult.ClassMatch match) {
        MatchProblem problem = MatchProblem.of(match, result.options());
        return problem == null ? List.of() : List.of(problem);
    }

    /** The problems of every class of the input, in the sorted order of the names. */
    public List<MatchProblem> problems() {
        List<MatchProblem> out = new ArrayList<>();
        for (MatchResult.ClassMatch match : result.classes().values()) {
            out.addAll(problems(match));
        }
        return out;
    }

    /**
     * The verdict counters: {@code verdicts: LIBRARY 12, APP 3, MIXED 2, UNKNOWN 41,
     * LIKELY_LIBRARY 3} — MIXED being the contributor verdict of the task 4.2, a verdict
     * all the same, only not one a split or a rename may follow; LIKELY_LIBRARY the
     * experimental verdict of the wave (the task 4.4), which under the safe default
     * stands at zero.
     */
    public String verdictsLine() {
        int library = 0;
        int app = 0;
        int mixed = 0;
        int unknown = 0;
        int likely = 0;
        for (MatchResult.ClassMatch match : result.classes().values()) {
            switch (match.verdict()) {
                case LIBRARY -> library++;
                case APP -> app++;
                case MIXED -> mixed++;
                case LIKELY_LIBRARY -> likely++;
                case UNKNOWN -> unknown++;
            }
        }
        return "verdicts: LIBRARY " + library + ", APP " + app + ", MIXED " + mixed
                + ", UNKNOWN " + unknown + ", LIKELY_LIBRARY " + likely;
    }

    /**
     * The counters of the reasons: {@code problems: M-WEAK-EVIDENCE 30, M-RARE 4} — the
     * counts descend, the codes break the ties. {@code problems: none} when no rule
     * fired.
     */
    public String problemsLine() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (MatchProblem problem : problems()) {
            counts.merge(problem.code(), 1L, Long::sum);
        }
        if (counts.isEmpty()) {
            return "problems: none";
        }
        List<String> codes = new ArrayList<>(counts.keySet());
        codes.sort((one, two) -> {
            int by = Long.compare(counts.get(two), counts.get(one));
            return by != 0 ? by : one.compareTo(two);
        });
        StringBuilder out = new StringBuilder("problems:");
        for (String code : codes) {
            out.append(' ').append(code).append(' ').append(counts.get(code)).append(',');
        }
        return out.substring(0, out.length() - 1);
    }

    /**
     * The anchors of the run: the pass 0 count first, then the size of the map after
     * every pass that a next pass followed — {@code anchors: 5 (pass 0: 1, pass 1: 2,
     * pass 2: 5)}. Without a per-pass record the line spells the total alone, as before.
     */
    public String anchorsLine() {
        List<Integer> byPass = result.anchorsByPass();
        if (byPass.size() <= 1) {
            return "anchors: " + result.anchors().size();
        }
        StringBuilder out = new StringBuilder("anchors: ").append(result.anchors().size())
                .append(" (");
        for (int i = 0; i < byPass.size(); i++) {
            if (i > 0) {
                out.append(", ");
            }
            out.append("pass ").append(i).append(": ").append(byPass.get(i));
        }
        return out.append(')').toString();
    }

    /**
     * The twin groups of the decision D7: {@code twins: 2 classes in 1 group}.
     */
    public String twinsLine() {
        int classes = 0;
        TreeSet<Integer> groups = new TreeSet<>();
        for (MatchResult.ClassMatch match : result.classes().values()) {
            if (match.twinGroup() > 0) {
                classes++;
                groups.add(match.twinGroup());
            }
        }
        return "twins: " + classes + " classes in " + groups.size()
                + (groups.size() == 1 ? " group" : " groups");
    }

    /**
     * The experimental wave of the task 4.4: the state of the flag and the count of its
     * verdicts on their own summary line — {@code wave2: off} under the safe default,
     * {@code wave2: 3 LIKELY_LIBRARY} when the run turned the wave on.
     */
    public String wave2Line() {
        if (!result.options().wave2()) {
            return "wave2: off";
        }
        long count = result.classes().values().stream()
                .filter(match -> match.verdict() == MatchResult.Verdict.LIKELY_LIBRARY).count();
        return "wave2: " + count + " LIKELY_LIBRARY";
    }

    /** The effective options of the run: {@code rules: minEvidence=5;minR=0.60;...}. */
    public String rulesLine() {
        return "rules: " + result.options().serialize();
    }

    /** The last line of the summary: the plan form of the exit information. */
    public static String resultLine(int failures) {
        return failures == 0 ? "RESULT: OK" : "RESULT: FAILURES=" + failures;
    }

    // ---------------------------------------------------------------- the cells

    /** The stats cell of one class: the numbers, the code of an early rule, or both. */
    private static String statsCell(MatchResult.ClassMatch match) {
        String numbers = match.stats();
        String code = match.problem();
        if (code.isEmpty()) {
            return numbers;
        }
        if (EARLY_CODES.contains(code)) {
            return code;
        }
        return code + " " + numbers;
    }

    /** The truth category of the class, the 1–4 of the plan, or empty without a truth. */
    private static String category(MatchTruth.ClassTruth t, String obf) {
        if (t == null || t.completeness() == MatchTruth.Completeness.UNKNOWN) {
            return "";
        }
        if (t.synthesized()) {
            return Integer.toString(CATEGORY_SYNTHESIZED);
        }
        java.util.Set<String> sources = t.classSources();
        if (sources.size() > 1) {
            return Integer.toString(CATEGORY_MERGED);
        }
        if (sources.size() == 1 && sources.contains(obf)) {
            return Integer.toString(CATEGORY_KEPT);
        }
        return Integer.toString(CATEGORY_RENAMED);
    }

    /** The provenance kind the truth names, or empty. */
    private static String verdictOf(MatchTruth.ClassTruth t) {
        return t == null ? "" : t.kind().map(Enum::name).orElse("");
    }

    /** The contributors the truth names, sorted, in brackets; empty without a credible truth. */
    private static String contributors(MatchTruth.ClassTruth t) {
        if (t == null || t.completeness() == MatchTruth.Completeness.UNKNOWN) {
            return "";
        }
        return t.contributors().isEmpty() ? "[]"
                : "[" + String.join(", ", new TreeSet<>(t.contributors())) + "]";
    }
}
