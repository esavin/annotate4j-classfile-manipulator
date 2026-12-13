package annotate4j.classfile.manipulator.match;

/**
 * One problem the matching reports (stage 3, task 3.3): which rule fired, how serious it
 * is and where — by the model of {@code rename.RenameProblem(code, severity, message,
 * location)}, without an {@code ERROR} level: the matching never refuses to work, it
 * explains why a class of the input stays unknown or keeps no name. The location of a
 * problem is the class of the input the problem is about — the binary name in the slash
 * form, the same cell the report TSV spells in {@code obf}; the deeper addresses
 * ({@code класс#метод(дескриптор)}, атрибут) come with the method-level evidence of a
 * later stage.
 *
 * <p>The levels: a plain «the base does not explain this class» informs
 * ({@link Severity#INFO} — the base does not have to be complete, and a fired threshold
 * is what the safe profile is for), a contested outcome warns ({@link Severity#WARNING} —
 * the best explanation argues about the shape, the winner shows almost nothing of its
 * own, two candidates nearly tie, the band argues about the kind).
 *
 * @param code     the code of the rule that fired, {@code "M-WEAK-EVIDENCE"}
 * @param severity the level: {@code INFO} or {@code WARNING}
 * @param message  why the rule fired, with the numbers of the decision
 * @param location the class of the input, the binary name in the slash form
 * @author Eugene Savin
 */
public record MatchProblem(String code, Severity severity, String message, String location) {

    /** The code of the rule «the evidence weight is below the threshold». */
    public static final String WEAK_EVIDENCE = MatchResult.M_WEAK_EVIDENCE;
    /** The code of the rule «no candidate shares a token». */
    public static final String NO_CANDIDATE = MatchResult.M_NO_CANDIDATE;
    /** The code of the rule «the best candidate is incompatible structurally». */
    public static final String STRUCTURE = MatchResult.M_STRUCTURE;
    /** The code of the rule «the recall of the winner is below the threshold». */
    public static final String RECALL = MatchResult.M_RECALL;
    /** The code of the precision rule; the safe default turns it off ({@code minP} 0.00). */
    public static final String PRECISION = MatchResult.M_PRECISION;
    /** The code of the rule «fewer rare matches than the minimum». */
    public static final String RARE = MatchResult.M_RARE;
    /** The code of the rule «the next candidate does not fall behind enough». */
    public static final String AMBIGUOUS = MatchResult.M_AMBIGUOUS;
    /** The code of the rule «the alternatives argue about the kind». */
    public static final String TWO_KINDS = MatchResult.M_TWO_KINDS;
    /** The code of the rule «the verdict stands, the name does not come out of it». */
    public static final String NAME_AMBIGUOUS = MatchResult.M_NAME_AMBIGUOUS;
    /** The code of the rule «the name went to another class of the input». */
    public static final String TAKEN = MatchResult.M_TAKEN;
    /** The code of the rule «a merged class with an unexplained remainder» (the stage 4). */
    public static final String PARTIAL = MatchResult.M_PARTIAL;

    /**
     * The level of a problem. There is no error: a problem of the matching never blocks
     * the run, it names the reason a class is unknown.
     */
    public enum Severity {
        /** The reason is routine: the base does not hold the class, or a threshold held it back. */
        INFO,
        /** The outcome is contested: the numbers argue about the shape, the score or the kind. */
        WARNING
    }

    /** Whether the problem warns about a contested outcome. */
    public boolean isWarning() {
        return severity == Severity.WARNING;
    }

    /** The evidence weight {@code evidence} stands under the minimum {@code minEvidence}. */
    public static MatchProblem weakEvidence(String location, double evidence, int minEvidence) {
        return new MatchProblem(WEAK_EVIDENCE, Severity.INFO,
                "the evidence weight " + fixed(evidence) + " is below the minimum " + minEvidence,
                location);
    }

    /** No variant of the base shares a token with the class. */
    public static MatchProblem noCandidate(String location, double evidence) {
        return new MatchProblem(NO_CANDIDATE, Severity.INFO,
                "no candidate of the base shares a token with the class (evidence " + fixed(evidence) + ")",
                location);
    }

    /** The best candidate fails the compatibility filter, so it wins nothing. */
    public static MatchProblem structure(String location) {
        return new MatchProblem(STRUCTURE, Severity.WARNING,
                "the best candidate fails the compatibility filter and wins nothing",
                location);
    }

    /** The recall of the winner stands under the threshold. */
    public static MatchProblem recall(String location, double recall, double minR) {
        return new MatchProblem(RECALL, Severity.INFO,
                "the recall " + fixed(recall) + " is below minR " + fixed(minR),
                location);
    }

    /** The precision of the winner stands under the threshold. */
    public static MatchProblem precision(String location, double precision, double minP) {
        return new MatchProblem(PRECISION, Severity.WARNING,
                "the precision " + fixed(precision) + " is below minP " + fixed(minP),
                location);
    }

    /** Fewer distinct rare tokens match than the minimum asks. */
    public static MatchProblem rare(String location, int rare, int minRare) {
        return new MatchProblem(RARE, Severity.INFO,
                rare + " rare token" + (rare == 1 ? " matches" : "s match") + ", the minimum is " + minRare,
                location);
    }

    /** The next candidate outside the band trails the winner by less than the gap. */
    public static MatchProblem ambiguous(String location, double gap) {
        return new MatchProblem(AMBIGUOUS, Severity.WARNING,
                "the next candidate trails the winner by less than gap " + fixed(gap),
                location);
    }

    /** The alternatives of the band argue about LIBRARY and APP, so no verdict comes out. */
    public static MatchProblem twoKinds(String location) {
        return new MatchProblem(TWO_KINDS, Severity.WARNING,
                "the alternatives argue about LIBRARY and APP",
                location);
    }

    /**
     * The verdict stands, the name does not: the band spans several packages or exceeds
     * {@code maxAlt} — or the class is a twin of the group {@code twinGroup} and the true
     * name is not given out inside the group (the decision D7).
     */
    public static MatchProblem nameAmbiguous(String location, int twinGroup, int bandSize,
                                             int maxAlt) {
        if (twinGroup > 0) {
            return new MatchProblem(NAME_AMBIGUOUS, Severity.INFO,
                    "the class is twin " + twinGroup + " of its group: the true name is not"
                            + " given out inside the group",
                    location);
        }
        return new MatchProblem(NAME_AMBIGUOUS, Severity.INFO,
                "the band of " + bandSize + " name" + (bandSize == 1 ? "" : "s")
                        + " shares no package or exceeds maxAlt " + maxAlt,
                location);
    }

    /** The name went to another class of the input outside a twin group. */
    public static MatchProblem taken(String location) {
        return new MatchProblem(TAKEN, Severity.INFO,
                "the name went to another class of the input",
                location);
    }

    /**
     * The sources of a merged class leave a remainder unexplained. A MIXED verdict is a
     * contested outcome and warns — the sources argue about the kind or fall short of
     * {@code libShare}; an APP or LIBRARY verdict was obtained, and the remainder only
     * informs.
     *
     * @param location the class of the input
     * @param coverage the non-overlapping share of the evidence the sources explain
     * @param libShare the threshold the LIBRARY verdict asks
     * @param mixed    whether the verdict is MIXED
     * @return the problem
     */
    public static MatchProblem partial(String location, double coverage, double libShare,
                                       boolean mixed) {
        return new MatchProblem(PARTIAL, mixed ? Severity.WARNING : Severity.INFO,
                "the sources explain " + fixed(coverage) + " of the evidence"
                        + (mixed ? " and argue about the kind or fall short of libShare "
                        + fixed(libShare) : "; the residue stays unexplained"),
                location);
    }

    /**
     * The problem of one class of the input: the record of the rule the matcher fired,
     * with the numbers of the decision and the thresholds of the run. {@code null} when
     * no rule fired — the class took a verdict with a name.
     *
     * @param match   the outcome of the class
     * @param options the options the run kept, the thresholds of the messages
     * @return the problem, or {@code null} when none fired
     */
    public static MatchProblem of(MatchResult.ClassMatch match, MatchOptions options) {
        String code = match.problem();
        if (code == null || code.isEmpty()) {
            return null;
        }
        if (code.equals(WEAK_EVIDENCE)) {
            return weakEvidence(match.obf(), match.evidenceWeight(), options.minEvidence());
        }
        if (code.equals(NO_CANDIDATE)) {
            return noCandidate(match.obf(), match.evidenceWeight());
        }
        if (code.equals(STRUCTURE)) {
            return structure(match.obf());
        }
        if (code.equals(RECALL)) {
            return recall(match.obf(), match.recall(), options.minR());
        }
        if (code.equals(PRECISION)) {
            return precision(match.obf(), match.precision(), options.minP());
        }
        if (code.equals(RARE)) {
            return rare(match.obf(), match.rareMatched(), options.minRare());
        }
        if (code.equals(AMBIGUOUS)) {
            return ambiguous(match.obf(), options.gap());
        }
        if (code.equals(TWO_KINDS)) {
            return twoKinds(match.obf());
        }
        if (code.equals(NAME_AMBIGUOUS)) {
            return nameAmbiguous(match.obf(), match.twinGroup(), match.alternatives().size(),
                    options.maxAlt());
        }
        if (code.equals(TAKEN)) {
            return taken(match.obf());
        }
        if (code.equals(PARTIAL)) {
            return partial(match.obf(), match.coverage(), options.libShare(),
                    match.verdict() == MatchResult.Verdict.MIXED);
        }
        return new MatchProblem(code, Severity.INFO, "the rule " + code + " fired", match.obf());
    }

    @Override
    public String toString() {
        return code + " " + location + ": " + message;
    }

    /** A number in the shape of the report: two decimals with a decimal comma. */
    private static String fixed(double value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value).replace('.', ',');
    }
}
