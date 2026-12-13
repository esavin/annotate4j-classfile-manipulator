package annotate4j.classfile.manipulator.match;

/**
 * The immutable parameters of the matcher (stage 3, task 3.2; the passes of the stage 4,
 * task 4.1): the thresholds of the decision rules of the plan section 4.5 with the safe
 * defaults of the plan decision D14 and appendix B — {@code minEvidence} 5,
 * {@code minR} 0.60, {@code minP} 0.00 (the precision threshold is off: the plan turns
 * it off by the conclusion of the prototype iteration 2; 0.05 is the stricter
 * parameter), {@code minRare} 2, {@code gap} 0.15, {@code beta} 0.50, {@code altR} 0.03,
 * {@code maxAlt} 8, {@code usePreservedNames} true, {@code passes} 6 — the relational
 * passes 2..K of the stage 4 with the stop condition of the plan (a pass that adds no
 * new full verdict ends the run), the ceiling of six taken from the plan section 4.5
 * («passes 1…K, K ≤ 6, stop, when there are no new anchors») whose appendix B re-runs
 * carried the K ≤ 6 of the prototype into the default (+32 LIBRARY with the false
 * verdicts going 1 → 0 over two builds). The experimental {@code minR} 0.50 and the
 * weakened wave D20 are not part of the safe default and stay off.
 *
 * <p><strong>The contributor parameters</strong> (the stage 4, task 4.2) govern the
 * greedy search of the sources of a merged class: {@code mixMinR} 0.35 — the recall of
 * a step relative to the remainder, {@code mixMinP} 0.20 — the share of the source the
 * step explains, {@code mixRare} 2 — the distinct rare tokens a step must match,
 * {@code mixGap} 0.15 — the recall lead over a rival that explains the same tokens,
 * {@code maxSources} 6 — the widest list of sources, {@code libShare} 0.85 — the
 * non-overlapping explanation a contributor verdict needs for LIBRARY over MIXED (the
 * plan, appendix B).
 *
 * <p>Every {@code with...} method returns a copy with one parameter changed — the
 * object itself never mutates, so a run keeps the options it started with and the
 * calibrations of {@code --rule} (the task 3.3) compose without side effects.
 * {@link #serialize()} spells the values in the {@code key=value;...} shape the summary
 * of the report prints, with a decimal point and a fixed two decimals so the line is
 * stable byte for byte.
 *
 * @author Eugene Savin
 */
public final class MatchOptions {

    /** The safe default of the recall threshold (the plan, appendix B). */
    public static final double DEFAULT_MIN_R = 0.60;
    /** The safe default of the precision threshold: off (the plan, appendix B). */
    public static final double DEFAULT_MIN_P = 0.00;
    /** The safe default of the rare-match minimum (the plan, appendix B). */
    public static final int DEFAULT_MIN_RARE = 2;
    /** The safe default of the gap behind the alternatives (the plan, appendix B). */
    public static final double DEFAULT_GAP = 0.15;
    /** The safe default of the score exponent (the plan, appendix B). */
    public static final double DEFAULT_BETA = 0.50;
    /** The safe default of the R band of the alternatives (the plan, appendix B). */
    public static final double DEFAULT_ALT_R = 0.03;
    /** The safe default of the widest name list (the plan, appendix B). */
    public static final int DEFAULT_MAX_ALT = 8;
    /** The safe default of the evidence weight minimum (the plan, section 4.5). */
    public static final int DEFAULT_MIN_EVIDENCE = 5;
    /**
     * The safe default of the passes (the stage 4): the ceiling of the plan section 4.5
     * — six — with the stop condition ending the run earlier; the runs of the appendix B
     * carried the K ≤ 6 of the prototype into the default.
     */
    public static final int DEFAULT_PASSES = 6;
    /** The safe default of the recall a contributor step must reach over the remainder. */
    public static final double DEFAULT_MIX_MIN_R = 0.35;
    /** The safe default of the share of the source a contributor step must explain. */
    public static final double DEFAULT_MIX_MIN_P = 0.20;
    /** The safe default of the distinct rare tokens a contributor step must match. */
    public static final int DEFAULT_MIX_RARE = 2;
    /** The safe default of the recall lead over a rival at a contributor step. */
    public static final double DEFAULT_MIX_GAP = 0.15;
    /** The safe default of the widest list of the sources of one merged class. */
    public static final int DEFAULT_MAX_SOURCES = 6;
    /** The safe default of the non-overlapping explanation a LIBRARY verdict asks. */
    public static final double DEFAULT_LIB_SHARE = 0.85;

    /** The safe profile of the implementation: the defaults above, one pass, anchors on. */
    public static final MatchOptions DEFAULTS = new MatchOptions();

    private final int minEvidence;
    private final double minR;
    private final double minP;
    private final int minRare;
    private final double gap;
    private final double beta;
    private final double altR;
    private final int maxAlt;
    private final boolean usePreservedNames;
    private final int passes;
    private final double mixMinR;
    private final double mixMinP;
    private final int mixRare;
    private final double mixGap;
    private final int maxSources;
    private final double libShare;

    /** The safe defaults of the plan (D14): one pass over the local tokens, anchors on. */
    public MatchOptions() {
        this(DEFAULT_MIN_EVIDENCE, DEFAULT_MIN_R, DEFAULT_MIN_P, DEFAULT_MIN_RARE,
                DEFAULT_GAP, DEFAULT_BETA, DEFAULT_ALT_R, DEFAULT_MAX_ALT, true, DEFAULT_PASSES,
                DEFAULT_MIX_MIN_R, DEFAULT_MIX_MIN_P, DEFAULT_MIX_RARE, DEFAULT_MIX_GAP,
                DEFAULT_MAX_SOURCES, DEFAULT_LIB_SHARE);
    }

    private MatchOptions(int minEvidence, double minR, double minP, int minRare, double gap,
                         double beta, double altR, int maxAlt, boolean usePreservedNames,
                         int passes, double mixMinR, double mixMinP, int mixRare,
                         double mixGap, int maxSources, double libShare) {
        this.minEvidence = minEvidence;
        this.minR = minR;
        this.minP = minP;
        this.minRare = minRare;
        this.gap = gap;
        this.beta = beta;
        this.altR = altR;
        this.maxAlt = maxAlt;
        this.usePreservedNames = usePreservedNames;
        this.passes = passes;
        this.mixMinR = mixMinR;
        this.mixMinP = mixMinP;
        this.mixRare = mixRare;
        this.mixGap = mixGap;
        this.maxSources = maxSources;
        this.libShare = libShare;
    }

    /** The smallest evidence weight a decision may stand on. */
    public int minEvidence() {
        return minEvidence;
    }

    /** The smallest recall of the winner. */
    public double minR() {
        return minR;
    }

    /** The smallest precision of the winner; {@code 0.00} turns the rule off. */
    public double minP() {
        return minP;
    }

    /** The smallest number of the matched rare tokens. */
    public int minRare() {
        return minRare;
    }

    /** The smallest gap of the next candidate behind the alternatives. */
    public double gap() {
        return gap;
    }

    /** The exponent of the ranking score {@code R × P^beta}. */
    public double beta() {
        return beta;
    }

    /** The width of the R band the alternatives are picked in. */
    public double altR() {
        return altR;
    }

    /** The widest list of the names one verdict may carry. */
    public int maxAlt() {
        return maxAlt;
    }

    /** Whether the classes of the input that kept their names become anchors of the pass 0. */
    public boolean usePreservedNames() {
        return usePreservedNames;
    }

    /** How many passes the matcher runs at most; the stop condition ends the run earlier. */
    public int passes() {
        return passes;
    }

    /** The smallest recall a contributor step must reach over the remainder. */
    public double mixMinR() {
        return mixMinR;
    }

    /** The smallest share of the source a contributor step must explain. */
    public double mixMinP() {
        return mixMinP;
    }

    /** The smallest number of the distinct rare tokens a contributor step must match. */
    public int mixRare() {
        return mixRare;
    }

    /** The smallest recall lead over a rival that explains the same tokens. */
    public double mixGap() {
        return mixGap;
    }

    /** How many sources one merged class may take at most. */
    public int maxSources() {
        return maxSources;
    }

    /** The non-overlapping explanation a contributor verdict needs for LIBRARY over MIXED. */
    public double libShare() {
        return libShare;
    }

    /** A copy with another evidence minimum. */
    public MatchOptions withMinEvidence(int minEvidence) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with another recall threshold. */
    public MatchOptions withMinR(double minR) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with another precision threshold. */
    public MatchOptions withMinP(double minP) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with another rare-match minimum. */
    public MatchOptions withMinRare(int minRare) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with another gap. */
    public MatchOptions withGap(double gap) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with another score exponent. */
    public MatchOptions withBeta(double beta) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with another width of the alternatives band. */
    public MatchOptions withAltR(double altR) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with another widest name list. */
    public MatchOptions withMaxAlt(int maxAlt) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with the pass 0 anchors turned off or on. */
    public MatchOptions withUsePreservedNames(boolean usePreservedNames) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with another number of the passes. */
    public MatchOptions withPasses(int passes) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with another recall threshold of a contributor step. */
    public MatchOptions withMixMinR(double mixMinR) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with another precision threshold of a contributor step. */
    public MatchOptions withMixMinP(double mixMinP) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with another rare minimum of a contributor step. */
    public MatchOptions withMixRare(int mixRare) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with another rival gap of a contributor step. */
    public MatchOptions withMixGap(double mixGap) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with another widest list of the sources. */
    public MatchOptions withMaxSources(int maxSources) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /** A copy with another LIBRARY share of the contributor verdict. */
    public MatchOptions withLibShare(double libShare) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes, mixMinR, mixMinP, mixRare, mixGap, maxSources,
                libShare);
    }

    /**
     * The safe defaults with the {@code --rule} overrides of the run applied: the string
     * spells {@code key=value} pairs joined by {@code ;}, the keys are the parameters of
     * this class. An unknown key, a missing {@code =} or a value that does not parse is a
     * wrong command line — the caller turns the exception into the preflight exit 2. A
     * blank string gives the defaults.
     *
     * @param overrides the overrides, {@code minR=0.05;minRare=1} for example
     * @return the defaults with every named parameter changed
     * @throws IllegalArgumentException when a key or a value is wrong
     */
    public static MatchOptions parse(String overrides) {
        MatchOptions out = DEFAULTS;
        if (overrides == null || overrides.isBlank()) {
            return out;
        }
        for (String piece : overrides.split(";")) {
            if (piece.isBlank()) {
                continue;
            }
            int eq = piece.indexOf('=');
            if (eq <= 0) {
                throw new IllegalArgumentException("the rule override \"" + piece
                        + "\" is not key=value");
            }
            String key = piece.substring(0, eq).trim();
            String value = piece.substring(eq + 1).trim();
            out = switch (key) {
                case "minEvidence" -> out.withMinEvidence(intValue(key, value));
                case "minR" -> out.withMinR(doubleValue(key, value));
                case "minP" -> out.withMinP(doubleValue(key, value));
                case "minRare" -> out.withMinRare(intValue(key, value));
                case "gap" -> out.withGap(doubleValue(key, value));
                case "beta" -> out.withBeta(doubleValue(key, value));
                case "altR" -> out.withAltR(doubleValue(key, value));
                case "maxAlt" -> out.withMaxAlt(intValue(key, value));
                case "usePreservedNames" -> out.withUsePreservedNames(booleanValue(key, value));
                case "passes" -> out.withPasses(intValue(key, value));
                case "mixMinR" -> out.withMixMinR(doubleValue(key, value));
                case "mixMinP" -> out.withMixMinP(doubleValue(key, value));
                case "mixRare" -> out.withMixRare(intValue(key, value));
                case "mixGap" -> out.withMixGap(doubleValue(key, value));
                case "maxSources" -> out.withMaxSources(intValue(key, value));
                case "libShare" -> out.withLibShare(doubleValue(key, value));
                default -> throw new IllegalArgumentException("the rule key \"" + key
                        + "\" names no parameter of MatchOptions");
            };
        }
        return out;
    }

    /** An int value of a rule override, the wrong shape a command-line error. */
    private static int intValue(String key, String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("the rule value \"" + value + "\" of " + key
                    + " is not an integer", e);
        }
    }

    /** A double value of a rule override, the wrong shape a command-line error. */
    private static double doubleValue(String key, String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("the rule value \"" + value + "\" of " + key
                    + " is not a number", e);
        }
    }

    /** A boolean value of a rule override, the wrong shape a command-line error. */
    private static boolean booleanValue(String key, String value) {
        if (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false")) {
            return Boolean.parseBoolean(value);
        }
        throw new IllegalArgumentException("the rule value \"" + value + "\" of " + key
                + " is not true or false");
    }

    /**
     * The line the summary of the report prints: every parameter in the order of the
     * appendix B table, {@code key=value} pairs joined by {@code ;}, a decimal point
     * with two fixed decimals, so the same options always serialize to the same text.
     *
     * @return for the defaults {@code minEvidence=5;minR=0.60;minP=0.00;minRare=2;gap=0.15;
     * beta=0.50;altR=0.03;maxAlt=8;usePreservedNames=true;passes=6;mixMinR=0.35;
     * mixMinP=0.20;mixRare=2;mixGap=0.15;maxSources=6;libShare=0.85}
     */
    public String serialize() {
        return "minEvidence=" + minEvidence
                + ";minR=" + fixed(minR)
                + ";minP=" + fixed(minP)
                + ";minRare=" + minRare
                + ";gap=" + fixed(gap)
                + ";beta=" + fixed(beta)
                + ";altR=" + fixed(altR)
                + ";maxAlt=" + maxAlt
                + ";usePreservedNames=" + usePreservedNames
                + ";passes=" + passes
                + ";mixMinR=" + fixed(mixMinR)
                + ";mixMinP=" + fixed(mixMinP)
                + ";mixRare=" + mixRare
                + ";mixGap=" + fixed(mixGap)
                + ";maxSources=" + maxSources
                + ";libShare=" + fixed(libShare);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof MatchOptions options && serialize().equals(options.serialize());
    }

    @Override
    public int hashCode() {
        return serialize().hashCode();
    }

    @Override
    public String toString() {
        return serialize();
    }

    /** A double in the {@code en}-neutral shape with two decimals and a decimal point. */
    private static String fixed(double value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }
}
