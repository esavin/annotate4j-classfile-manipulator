package annotate4j.classfile.manipulator.match;

import java.util.List;
import java.util.Map;

/**
 * The outcome of one run of the {@link Matcher} (stage 3, task 3.2; the relational
 * passes of the stage 4, task 4.1): one {@link ClassMatch} per class of the input, the
 * map of the anchors — the pass 0 anchors and every full verdict a next pass followed
 * on — the per-pass sizes of that map, and the options the run kept. The structure is
 * what the report of the task 3.3 turns into the TSV columns of the plan section 4.6 —
 * the verdict, the names with the primary first, the decision numbers behind
 * {@code stats}, the code of the rule that fired, the twin group — and the anchor map is
 * what the {@code AnchorResolver} takes as its parameter.
 *
 * <p>The numbers of a decision ({@link ClassMatch#recall()}, {@link ClassMatch#precision()},
 * {@link ClassMatch#rareMatched()}, {@link ClassMatch#alternatives()}) are always
 * reported, a fired threshold included; {@link ClassMatch#stats()} renders them in the
 * {@code R/P/rare/alts} shape with a decimal comma — the shape the evaluation of the
 * stage 1 reads. An anchor bound by the pass 0 carries no decision numbers: its verdict
 * came from the name, not from the evidence. A class an evidence pass decided keeps its
 * numbers even after it became the anchor of a later pass.
 *
 * @author Eugene Savin
 */
public final class MatchResult {

    /** The code of the rule «the evidence weight is below the threshold». */
    public static final String M_WEAK_EVIDENCE = "M-WEAK-EVIDENCE";
    /** The code of the rule «no candidate shares a token». */
    public static final String M_NO_CANDIDATE = "M-NO-CANDIDATE";
    /** The code of the rule «the best candidate is incompatible structurally». */
    public static final String M_STRUCTURE = "M-STRUCTURE";
    /** The code of the rule «the recall of the winner is below the threshold». */
    public static final String M_RECALL = "M-RECALL";
    /** The code of the precision rule; the safe default turns it off ({@code minP} 0.00). */
    public static final String M_PRECISION = "M-PRECISION";
    /** The code of the rule «fewer rare matches than the minimum». */
    public static final String M_RARE = "M-RARE";
    /** The code of the rule «the next candidate does not fall behind enough». */
    public static final String M_AMBIGUOUS = "M-AMBIGUOUS";
    /** The code of the rule «the alternatives argue about the kind». */
    public static final String M_TWO_KINDS = "M-TWO-KINDS";
    /** The code of the rule «the verdict stays, the name does not come out of it». */
    public static final String M_NAME_AMBIGUOUS = "M-NAME-AMBIGUOUS";
    /** The code of the rule «the name went to another class of the input». */
    public static final String M_TAKEN = "M-TAKEN";
    /** The code of the rule «a merged class with an unexplained remainder» (the stage 4). */
    public static final String M_PARTIAL = "M-PARTIAL";

    /** The verdict of one class of the input. */
    public enum Verdict {
        /** The class is explained by a library of the base. */
        LIBRARY,
        /** The class is explained by the application base. */
        APP,
        /** The sources of the class argue about the kind or leave too much unexplained. */
        MIXED,
        /**
         * The experimental verdict of the weakened wave (the stage 4, task 4.4; the plan
         * decision D20): the loosened thresholds explain the class by a library, but the
         * proof is not one an executable verdict may stand on — the name is not given
         * out, the class anchors nothing, no rename and no {@code --split} follow it,
         * and its recall is published as a separate line, never inside 6.1.
         */
        LIKELY_LIBRARY,
        /** No verdict: no compatible candidate, a fired threshold or a kind argument. */
        UNKNOWN
    }

    /**
     * The primary decision of the plan section 4.6 (the stage 4, task 4.3): what the run
     * claims about the <em>primary source</em> of the class — the original that gave the
     * class its main declaration. While the primary classifier of the plan (the research
     * 6.x) is not proven, the proven primary is the name the name rule of a pass awarded
     * (the reading 2 of the stage file), and the executable result stays the verdict
     * alone.
     */
    public enum PrimaryDecision {
        /** A full verdict with an awarded name: the pass named the primary. */
        PRIMARY,
        /** The contributors explain the class; no name is given out (the task 4.2). */
        CONTRIBUTOR_ONLY,
        /** Nothing is claimed about the primary source. */
        UNKNOWN
    }

    /** One source of a merged class: the binary name of the base and its share of the evidence. */
    public record Source(String name, double share) {
    }

    /** The outcome of one class of the input. Immutable. */
    public static final class ClassMatch {

        private final String obf;
        private final Verdict verdict;
        private final List<String> names;
        private final List<String> alternatives;
        private final String problem;
        private final int twinGroup;
        private final boolean anchor;
        private final double recall;
        private final double precision;
        private final int rareMatched;
        private final double evidenceWeight;
        private final List<Source> sources;
        private final double coverage;

        ClassMatch(String obf, Verdict verdict, List<String> names, List<String> alternatives,
                   String problem, int twinGroup, boolean anchor, double recall,
                   double precision, int rareMatched, double evidenceWeight) {
            this(obf, verdict, names, alternatives, problem, twinGroup, anchor, recall,
                    precision, rareMatched, evidenceWeight, List.of(), 0.0);
        }

        ClassMatch(String obf, Verdict verdict, List<String> names, List<String> alternatives,
                   String problem, int twinGroup, boolean anchor, double recall,
                   double precision, int rareMatched, double evidenceWeight,
                   List<Source> sources, double coverage) {
            this.obf = obf;
            this.verdict = verdict;
            this.names = List.copyOf(names);
            this.alternatives = List.copyOf(alternatives);
            this.problem = problem;
            this.twinGroup = twinGroup;
            this.anchor = anchor;
            this.recall = recall;
            this.precision = precision;
            this.rareMatched = rareMatched;
            this.evidenceWeight = evidenceWeight;
            this.sources = List.copyOf(sources);
            this.coverage = coverage;
        }

        /** The binary name of the class of the input, slash form. */
        public String obf() {
            return obf;
        }

        /** LIBRARY, APP, MIXED or UNKNOWN. */
        public Verdict verdict() {
            return verdict;
        }

        /**
         * The awarded names, the primary first; empty for a verdict without a name — a
         * fired name rule, a twin of a group, or a lost uniqueness.
         */
        public List<String> names() {
            return names;
        }

        /**
         * The alternatives of the decision: the names that explain the class as well as
         * the winner (the band of {@code altR}), the winner first. The list stays even
         * when no name is awarded — the twins of the decision D7 keep it in the report.
         */
        public List<String> alternatives() {
            return alternatives;
        }

        /** The code of the rule that decided the outcome, or {@code ""} when none fired. */
        public String problem() {
            return problem;
        }

        /** The twin group: 1, 2, … for the members of a group, 0 for a class outside. */
        public int twinGroup() {
            return twinGroup;
        }

        /** Whether the pass 0 decided the class by its preserved name. */
        public boolean anchor() {
            return anchor;
        }

        /** The recall of the winner: the share of the evidence the winner explains. */
        public double recall() {
            return recall;
        }

        /** The precision of the winner: the share of the winner the evidence explains. */
        public double precision() {
            return precision;
        }

        /** How many distinct rare tokens the evidence and the winner share. */
        public int rareMatched() {
            return rareMatched;
        }

        /** The weight of the evidence of the class, in the units of the base weights. */
        public double evidenceWeight() {
            return evidenceWeight;
        }

        /**
         * The primary decision of the plan section 4.6 (the stage 4, task 4.3): what the
         * run claims about the primary source of the class. The decision is the shape of
         * the outcome itself, so it cannot disagree with it: an awarded name — the name
         * rule of a pass proved the primary, the pass 0 anchors included (the reading 2
         * of the stage file) — decides {@code PRIMARY}; the sources of the contributor
         * analysis decide {@code CONTRIBUTOR_ONLY} — the class is explained, the name is
         * not given out (the truth category 3: a contributor of a merged class is never
         * called the name of the class, D24); every other outcome — a verdict-only
         * decision, a twin, a lost uniqueness, an unexplained class — claims nothing and
         * decides {@code UNKNOWN}. While the primary classifier of the plan (the research
         * 6.x) is not proven, this decision is report-only: the executable result stays
         * the verdict, {@code CONTRIBUTOR_ONLY} gives no rename query.
         */
        public PrimaryDecision primaryDecision() {
            if (!names.isEmpty()) {
                return PrimaryDecision.PRIMARY;
            }
            return contributor() ? PrimaryDecision.CONTRIBUTOR_ONLY : PrimaryDecision.UNKNOWN;
        }

        /**
         * The sources of a merged class (the stage 4, task 4.2): the binary names of the
         * base with their shares of the original evidence, in the order the greedy search
         * accepted them, the shares disjoint by construction. Empty for every outcome the
         * passes decided — the sources exist only for a contributor verdict.
         */
        public List<Source> sources() {
            return sources;
        }

        /**
         * The non-overlapping share of the original evidence the union of the sources
         * explains: every token counts once, the overlaps of the sources never double.
         * {@code 0.0} outside a contributor verdict.
         */
        public double coverage() {
            return coverage;
        }

        /** Whether the contributor analysis decided the class (the task 4.2). */
        public boolean contributor() {
            return !sources.isEmpty();
        }

        /**
         * The decision numbers in the shape the evaluation of the stage 1 reads:
         * {@code R/P/rare/alts} with a decimal comma and two decimals, for example
         * {@code 1,00/1,00/2/1}. An anchor carries no numbers and renders empty. A
         * contributor outcome renders its own shape —
         * {@code cov=<share> src <name>=<share>...} in the search order — the sources
         * with their shares of the original evidence, the coverage the non-overlapping
         * explanation; the code of the fired rule ({@code M-PARTIAL}) the report cell
         * spells in front of it, by the convention «code + numbers».
         *
         * @return the stats cell of the report
         */
        public String stats() {
            if (anchor) {
                return "";
            }
            if (contributor()) {
                StringBuilder out = new StringBuilder("cov=").append(fixed(coverage))
                        .append(" src");
                for (Source source : sources) {
                    out.append(' ').append(source.name()).append('=').append(fixed(source.share()));
                }
                return out.toString();
            }
            return fixed(recall) + "/" + fixed(precision) + "/" + rareMatched + "/"
                    + alternatives.size();
        }

        @Override
        public String toString() {
            return obf + " " + verdict + " names=" + names + " problem=" + problem
                    + (twinGroup == 0 ? "" : " twin=" + twinGroup) + (anchor ? " anchor" : "")
                    + " stats=" + stats();
        }

        /** A double in the report shape: two decimals with a decimal comma. */
        private static String fixed(double value) {
            return String.format(java.util.Locale.ROOT, "%.2f", value).replace('.', ',');
        }
    }

    private final Map<String, ClassMatch> classes;
    private final Map<String, String> anchors;
    private final MatchOptions options;
    private final List<Integer> anchorsByPass;

    MatchResult(Map<String, ClassMatch> classes, Map<String, String> anchors, MatchOptions options) {
        this(classes, anchors, options, List.of());
    }

    MatchResult(Map<String, ClassMatch> classes, Map<String, String> anchors, MatchOptions options,
                List<Integer> anchorsByPass) {
        this.classes = java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(classes));
        this.anchors = java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(anchors));
        this.options = options;
        this.anchorsByPass = List.copyOf(anchorsByPass);
    }

    /**
     * The number of the anchors bound after every pass: the entry at index 0 is the pass
     * 0, the entry at index i is the map after the pass i and its growth. Empty when the
     * run kept no per-pass record — the local baseline of one pass.
     */
    public List<Integer> anchorsByPass() {
        return anchorsByPass;
    }

    /** One {@link ClassMatch} per class of the input, keyed by the binary name, sorted. */
    public Map<String, ClassMatch> classes() {
        return classes;
    }

    /**
     * The anchors the run bound: the obfuscated binary name → the original binary name
     * — the pass 0 anchors, whose two names are equal, and every full verdict with an
     * awarded name a next pass followed on — in the shape the {@code AnchorResolver}
     * takes as its parameter.
     */
    public Map<String, String> anchors() {
        return anchors;
    }

    /** The options the run kept: the safe defaults with the overrides applied. */
    public MatchOptions options() {
        return options;
    }
}
