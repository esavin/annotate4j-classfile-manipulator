package annotate4j.classfile.manipulator.match;

/**
 * The immutable parameters of the matcher (stage 3, task 3.2): the thresholds of the
 * decision rules of the plan section 4.5 with the safe defaults of the plan decision
 * D14 and appendix B — {@code minEvidence} 5, {@code minR} 0.60, {@code minP} 0.00 (the
 * precision threshold is off: the plan turns it off by the conclusion of the prototype
 * iteration 2; 0.05 is the stricter parameter), {@code minRare} 2, {@code gap} 0.15,
 * {@code beta} 0.50, {@code altR} 0.03, {@code maxAlt} 8, {@code usePreservedNames}
 * true, {@code passes} 1 (the passes 2..K with the relational proofs are stage 4; the
 * experimental {@code minR} 0.50 and the weakened wave D20 are not part of the safe
 * default and stay off).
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

    /** The safe defaults of the plan (D14): one pass over the local tokens, anchors on. */
    public MatchOptions() {
        this(DEFAULT_MIN_EVIDENCE, DEFAULT_MIN_R, DEFAULT_MIN_P, DEFAULT_MIN_RARE,
                DEFAULT_GAP, DEFAULT_BETA, DEFAULT_ALT_R, DEFAULT_MAX_ALT, true, 1);
    }

    private MatchOptions(int minEvidence, double minR, double minP, int minRare, double gap,
                         double beta, double altR, int maxAlt, boolean usePreservedNames,
                         int passes) {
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

    /** How many passes the matcher runs; the passes 2..K are stage 4. */
    public int passes() {
        return passes;
    }

    /** A copy with another evidence minimum. */
    public MatchOptions withMinEvidence(int minEvidence) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes);
    }

    /** A copy with another recall threshold. */
    public MatchOptions withMinR(double minR) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes);
    }

    /** A copy with another precision threshold. */
    public MatchOptions withMinP(double minP) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes);
    }

    /** A copy with another rare-match minimum. */
    public MatchOptions withMinRare(int minRare) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes);
    }

    /** A copy with another gap. */
    public MatchOptions withGap(double gap) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes);
    }

    /** A copy with another score exponent. */
    public MatchOptions withBeta(double beta) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes);
    }

    /** A copy with another width of the alternatives band. */
    public MatchOptions withAltR(double altR) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes);
    }

    /** A copy with another widest name list. */
    public MatchOptions withMaxAlt(int maxAlt) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes);
    }

    /** A copy with the pass 0 anchors turned off or on. */
    public MatchOptions withUsePreservedNames(boolean usePreservedNames) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes);
    }

    /** A copy with another number of the passes. */
    public MatchOptions withPasses(int passes) {
        return new MatchOptions(minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,
                usePreservedNames, passes);
    }

    /**
     * The line the summary of the report prints: every parameter in the order of the
     * appendix B table, {@code key=value} pairs joined by {@code ;}, a decimal point
     * with two fixed decimals, so the same options always serialize to the same text.
     *
     * @return for the defaults {@code minEvidence=5;minR=0.60;minP=0.00;minRare=2;gap=0.15;
     * beta=0.50;altR=0.03;maxAlt=8;usePreservedNames=true;passes=1}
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
                + ";passes=" + passes;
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
