package annotate4j.classfile.manipulator.match;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The report of the match (stage 3, task 3.3): the eight TSV columns of the plan
 * section 4.6 filled from the {@link MatchResult} — the verdict, the kind, the names
 * with the alternatives where no name is awarded, the stats cell that carries the code
 * of the rules that stop before a winner — the truth columns that stay empty without a
 * truth and fill from it, a {@link MatchProblem} with the rule and the class for every
 * fired code, and the counters of the summary.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class MatchReportTest {

    public void theRowOfAFullDecisionCarriesTheColumns() {
        MatchResult.ClassMatch match = match("a/x", MatchResult.Verdict.LIBRARY,
                List.of("lib/X"), List.of("lib/X"), "", 0, false, 1.0, 0.5, 2, 7.0);
        MatchReport report = new MatchReport(result(Map.of("a/x", match), Map.of()), null);
        Assert.assertEquals(report.row(match),
                "a/x\tLIBRARY\tfull\tlib/X\t\t\t1,00/0,50/2/1\t",
                "the columns of the framework, the truth cells empty without a truth");
    }

    public void anAnchorCarriesItsNameAndNoNumbers() {
        MatchResult.ClassMatch anchor = match("kept/Name", MatchResult.Verdict.LIBRARY,
                List.of("kept/Name"), List.of(), "", 0, true, 0.0, 0.0, 0, 0.0);
        MatchReport report = new MatchReport(result(Map.of("kept/Name", anchor), Map.of("kept/Name", "kept/Name")), null);
        Assert.assertEquals(report.row(anchor),
                "kept/Name\tLIBRARY\tfull\tkept/Name\t\t\t\t",
                "the verdict came from the name, not from the evidence");
    }

    public void theNamesCellHoldsTheAlternativesWhenNoNameIsAwarded() {
        MatchResult.ClassMatch twin = match("a/t2", MatchResult.Verdict.LIBRARY,
                List.of(), List.of("a/p/T", "a/q/T"), MatchProblem.NAME_AMBIGUOUS, 1, false,
                1.0, 1.0, 2, 9.0);
        MatchReport report = new MatchReport(result(Map.of("a/t2", twin), Map.of()), null);
        Assert.assertEquals(report.row(twin),
                "a/t2\tLIBRARY\tverdict\ta/p/T|a/q/T\t\t\tM-NAME-AMBIGUOUS 1,00/1,00/2/2\t",
                "the list of alternatives stays in the report (the decision D7)");
    }

    public void theCodesWithoutAWinnerStandAloneInTheStatsCell() {
        for (String code : List.of(MatchProblem.WEAK_EVIDENCE, MatchProblem.NO_CANDIDATE,
                MatchProblem.STRUCTURE)) {
            MatchResult.ClassMatch match = match("a/o", MatchResult.Verdict.UNKNOWN,
                    List.of(), List.of(), code, 0, false, 0.0, 0.0, 0, 6.5);
            MatchReport report = new MatchReport(result(Map.of("a/o", match), Map.of()), null);
            Assert.assertEquals(report.row(match),
                    "a/o\tUNKNOWN\tnone\t\t\t\t" + code + "\t",
                    code + " scored no winner, so the cell holds the code alone");
        }
    }

    public void theVerdictsLineCountsMixedAmongTheKinds() {
        Map<String, MatchResult.ClassMatch> classes = new TreeMap<>();
        classes.put("a/lib", match("a/lib", MatchResult.Verdict.LIBRARY, List.of("lib/X"),
                List.of("lib/X"), "", 0, false, 1.0, 1.0, 2, 7.0));
        classes.put("a/mixed", match("a/mixed", MatchResult.Verdict.MIXED, List.of(),
                List.of(), MatchProblem.PARTIAL, 0, false, 0.8, 0.0, 4, 9.0,
                List.of(new MatchResult.Source("lib/donor/A", 0.4),
                        new MatchResult.Source("lib/donor/B", 0.4)), 0.8));
        classes.put("a/unk", match("a/unk", MatchResult.Verdict.UNKNOWN, List.of(), List.of(),
                MatchProblem.WEAK_EVIDENCE, 0, false, 0, 0, 0, 3.0));
        MatchReport report = new MatchReport(result(classes, Map.of()), null);
        Assert.assertEquals(report.verdictsLine(),
                "verdicts: LIBRARY 1, APP 0, MIXED 1, UNKNOWN 1, LIKELY_LIBRARY 0",
                "the contributor verdict of the task 4.2 stands in the counters");
        Assert.assertEquals(report.problemsLine(), "problems: M-PARTIAL 1, M-WEAK-EVIDENCE 1",
                "M-PARTIAL joins the census of the reasons");
    }

    public void theContributorRowCarriesTheSourcesInTheStatsCellAndNoName() {
        MatchResult.ClassMatch merged = match("a/merged", MatchResult.Verdict.LIBRARY,
                List.of(), List.of(), "", 0, false, 1.0, 0.0, 4, 9.0,
                List.of(new MatchResult.Source("lib/donor/Alpha", 0.5),
                        new MatchResult.Source("lib/donor/Beta", 0.5)), 1.0);
        MatchResult.ClassMatch partial = match("a/partial", MatchResult.Verdict.MIXED,
                List.of(), List.of(), MatchProblem.PARTIAL, 0, false, 0.7, 0.0, 3, 9.0,
                List.of(new MatchResult.Source("lib/donor/Alpha", 0.4),
                        new MatchResult.Source("lib/donor/Beta", 0.3)), 0.7);
        MatchReport report = new MatchReport(result(Map.of("a/merged", merged,
                "a/partial", partial), Map.of()), null);
        Assert.assertEquals(report.row(merged),
                "a/merged\tLIBRARY\tmerged\t\t\t\tcov=1,00 src lib/donor/Alpha=0,50"
                        + " lib/donor/Beta=0,50\t",
                "the names cell stays empty — a contributor is not a name — and the sources"
                        + " with their shares stand in the stats cell, two donors: the merged kind");
        Assert.assertEquals(report.row(partial),
                "a/partial\tMIXED\tmerged\t\t\t\tM-PARTIAL cov=0,70 src lib/donor/Alpha=0,40"
                        + " lib/donor/Beta=0,30\t",
                "the code and the numbers share the cell by the convention of the rules");
    }

    public void thePartialProblemWarnsOnlyForTheMixedVerdict() {
        MatchOptions options = MatchOptions.DEFAULTS;
        MatchResult.ClassMatch mixed = match("a/mixed", MatchResult.Verdict.MIXED,
                List.of(), List.of(), MatchProblem.PARTIAL, 0, false, 0.7, 0.0, 3, 9.0,
                List.of(new MatchResult.Source("lib/a", 0.4),
                        new MatchResult.Source("lib/b", 0.3)), 0.7);
        MatchResult.ClassMatch decided = match("a/decided", MatchResult.Verdict.LIBRARY,
                List.of(), List.of(), MatchProblem.PARTIAL, 0, false, 0.92, 0.0, 3, 9.0,
                List.of(new MatchResult.Source("lib/a", 0.5),
                        new MatchResult.Source("lib/b", 0.42)), 0.92);
        MatchReport report = new MatchReport(result(Map.of("a/mixed", mixed,
                "a/decided", decided), Map.of()), null);
        MatchProblem mixedProblem = report.problems(mixed).get(0);
        Assert.assertTrue(mixedProblem.isWarning(),
                "a contested outcome warns: the sources argue about the kind or fall short");
        Assert.assertTrue(mixedProblem.message().contains("libShare 0,85"), mixedProblem.message());
        Assert.assertEquals(mixedProblem.location(), "a/mixed");
        MatchProblem decidedProblem = report.problems(decided).get(0);
        Assert.assertFalse(decidedProblem.isWarning(),
                "the verdict was obtained: the residue only informs");
        Assert.assertTrue(decidedProblem.message().contains("0,92"), decidedProblem.message());
    }

    public void theTruthColumnsFillFromTheTruth() throws Exception {
        Path mappingFile = Files.createTempDirectory("match-report").resolve("mapping.txt");
        Files.writeString(mappingFile, "app.one.One -> a.x:\n", StandardCharsets.UTF_8);
        MatchTruth truth = MatchTruth.builder()
                .mapping(MappingFile.parse(mappingFile))
                .appClasses(List.of("app/one/One"))
                .build();
        MatchResult.ClassMatch hit = match("a/x", MatchResult.Verdict.APP,
                List.of("app/one/One"), List.of("app/one/One"), "", 0, false, 1.0, 1.0, 2, 7.0);
        MatchResult.ClassMatch miss = match("a/out", MatchResult.Verdict.UNKNOWN,
                List.of(), List.of(), MatchProblem.NO_CANDIDATE, 0, false, 0.0, 0.0, 0, 7.0);
        MatchReport report = new MatchReport(result(Map.of("a/x", hit, "a/out", miss), Map.of()), truth);
        Assert.assertEquals(report.row(hit),
                "a/x\tAPP\tfull\tapp/one/One\t2\tAPP\t1,00/1,00/2/1\t[app/one/One]",
                "the category of the mapping, the verdict of the truth, the contributors");
        Assert.assertEquals(report.row(miss),
                "a/out\tUNKNOWN\tnone\t\t\t\tM-NO-CANDIDATE\t",
                "the truth says nothing credible about the class: its cells stay empty");
    }

    public void everyCodeGivesAProblemWithTheRuleAndTheLocation() {
        MatchOptions options = MatchOptions.DEFAULTS;
        List<MatchResult.ClassMatch> matches = List.of(
                match("a/w", MatchResult.Verdict.UNKNOWN, List.of(), List.of(),
                        MatchProblem.WEAK_EVIDENCE, 0, false, 0, 0, 0, 3.0),
                match("a/n", MatchResult.Verdict.UNKNOWN, List.of(), List.of(),
                        MatchProblem.NO_CANDIDATE, 0, false, 0, 0, 0, 6.5),
                match("a/s", MatchResult.Verdict.UNKNOWN, List.of(), List.of(),
                        MatchProblem.STRUCTURE, 0, false, 0, 0, 0, 6.5),
                match("a/r", MatchResult.Verdict.UNKNOWN, List.of(), List.of(),
                        MatchProblem.RECALL, 0, false, 0.5, 1.0, 1, 6.5),
                match("a/p", MatchResult.Verdict.UNKNOWN, List.of(), List.of(),
                        MatchProblem.PRECISION, 0, false, 0.9, 0.03, 2, 6.5),
                match("a/q", MatchResult.Verdict.UNKNOWN, List.of(), List.of(),
                        MatchProblem.RARE, 0, false, 0.9, 1.0, 1, 6.5),
                match("a/g", MatchResult.Verdict.UNKNOWN, List.of(), List.of("a/one", "a/two"),
                        MatchProblem.AMBIGUOUS, 0, false, 0.9, 1.0, 2, 6.5),
                match("a/k", MatchResult.Verdict.UNKNOWN, List.of(), List.of("app/k", "lib/k"),
                        MatchProblem.TWO_KINDS, 0, false, 0.9, 1.0, 2, 6.5),
                match("a/m", MatchResult.Verdict.LIBRARY, List.of(), List.of("lib/pa/D", "lib/pb/D"),
                        MatchProblem.NAME_AMBIGUOUS, 0, false, 1.0, 1.0, 2, 6.5),
                match("a/t", MatchResult.Verdict.LIBRARY, List.of(), List.of("lib/w"),
                        MatchProblem.TAKEN, 0, false, 1.0, 1.0, 2, 6.5));
        for (MatchResult.ClassMatch match : matches) {
            List<MatchProblem> problems = new MatchReport(result(Map.of(match.obf(), match), Map.of()),
                    null).problems(match);
            Assert.assertEquals(problems.size(), 1, match.obf());
            MatchProblem problem = problems.get(0);
            Assert.assertEquals(problem.code(), match.problem(), match.obf());
            Assert.assertEquals(problem.location(), match.obf(),
                    "the location of a class-level problem is the class of the input");
            Assert.assertFalse(problem.message().isBlank(), match.obf());
            boolean contested = problem.code().equals(MatchProblem.STRUCTURE)
                    || problem.code().equals(MatchProblem.PRECISION)
                    || problem.code().equals(MatchProblem.AMBIGUOUS)
                    || problem.code().equals(MatchProblem.TWO_KINDS);
            Assert.assertEquals(problem.isWarning(), contested,
                    "the contested outcomes warn, the plain ones inform: " + problem);
            Assert.assertTrue(problem.toString().startsWith(problem.code() + " " + problem.location()),
                    "the record reads like the problems of the renaming: " + problem);
        }
        // a twin carries the twin group in its message, a verdict without a name the band
        MatchResult.ClassMatch twin = match("a/tw", MatchResult.Verdict.LIBRARY, List.of(),
                List.of("a/p/T", "a/q/T"), MatchProblem.NAME_AMBIGUOUS, 1, false, 1.0, 1.0, 2, 6.5);
        MatchProblem problem = new MatchReport(result(Map.of("a/tw", twin), Map.of()), null)
                .problems(twin).get(0);
        Assert.assertTrue(problem.message().contains("twin"), problem.message());
        MatchResult.ClassMatch band = match("a/bd", MatchResult.Verdict.LIBRARY, List.of(),
                List.of("lib/pa/D", "lib/pb/D"), MatchProblem.NAME_AMBIGUOUS, 0, false, 1.0, 1.0, 2, 6.5);
        MatchProblem bandProblem = new MatchReport(result(Map.of("a/bd", band), Map.of()), null)
                .problems(band).get(0);
        Assert.assertTrue(bandProblem.message().contains("2"), bandProblem.message());
    }

    public void theSummaryCountsTheVerdictsAndTheReasons() {
        Map<String, MatchResult.ClassMatch> classes = new TreeMap<>();
        classes.put("a/full", match("a/full", MatchResult.Verdict.LIBRARY, List.of("lib/X"),
                List.of("lib/X"), "", 0, false, 1.0, 1.0, 2, 7.0));
        classes.put("a/app", match("a/app", MatchResult.Verdict.APP, List.of("app/Y"),
                List.of("app/Y"), "", 0, false, 1.0, 1.0, 2, 7.0));
        classes.put("a/weak", match("a/weak", MatchResult.Verdict.UNKNOWN, List.of(), List.of(),
                MatchProblem.WEAK_EVIDENCE, 0, false, 0, 0, 0, 3.0));
        classes.put("a/weak2", match("a/weak2", MatchResult.Verdict.UNKNOWN, List.of(), List.of(),
                MatchProblem.WEAK_EVIDENCE, 0, false, 0, 0, 0, 3.0));
        classes.put("a/rare", match("a/rare", MatchResult.Verdict.UNKNOWN, List.of(), List.of(),
                MatchProblem.RARE, 0, false, 0.9, 1.0, 1, 6.5));
        MatchReport report = new MatchReport(result(classes, Map.of("kept/N", "kept/N")), null);
        Assert.assertEquals(report.verdictsLine(), "verdicts: LIBRARY 1, APP 1, MIXED 0, UNKNOWN 3, LIKELY_LIBRARY 0",
                "the contributor verdict of the task 4.2 stands in the counters, here zero");
        Assert.assertEquals(report.problemsLine(),
                "problems: M-WEAK-EVIDENCE 2, M-RARE 1",
                "the counts descend, the codes break the ties");
        Assert.assertEquals(report.anchorsLine(), "anchors: 1");
        Assert.assertEquals(report.twinsLine(), "twins: 0 classes in 0 groups");
        Assert.assertEquals(report.rulesLine(), "rules: " + MatchOptions.DEFAULTS.serialize());
        Assert.assertEquals(MatchReport.resultLine(0), "RESULT: OK");
        Assert.assertEquals(MatchReport.resultLine(2), "RESULT: FAILURES=2");
        MatchResult.ClassMatch twin = match("a/t1", MatchResult.Verdict.LIBRARY, List.of(),
                List.of("a/p/T", "a/q/T"), MatchProblem.NAME_AMBIGUOUS, 1, false, 1.0, 1.0, 2, 9.0);
        MatchResult.ClassMatch twin2 = match("a/t2", MatchResult.Verdict.LIBRARY, List.of(),
                List.of("a/p/T", "a/q/T"), MatchProblem.NAME_AMBIGUOUS, 1, false, 1.0, 1.0, 2, 9.0);
        MatchReport twins = new MatchReport(result(new TreeMap<>(Map.of("a/t1", twin, "a/t2", twin2)),
                Map.of()), null);
        Assert.assertEquals(twins.twinsLine(), "twins: 2 classes in 1 group");
    }

    public void theTsvIsTheHeaderAndTheSortedRows() {
        Map<String, MatchResult.ClassMatch> classes = new TreeMap<>();
        classes.put("b/second", match("b/second", MatchResult.Verdict.LIBRARY, List.of("lib/B"),
                List.of("lib/B"), "", 0, false, 1.0, 1.0, 2, 7.0));
        classes.put("a/first", match("a/first", MatchResult.Verdict.UNKNOWN, List.of(), List.of(),
                MatchProblem.NO_CANDIDATE, 0, false, 0, 0, 0, 6.5));
        String tsv = new MatchReport(result(classes, Map.of()), null).tsv();
        Assert.assertEquals(tsv, MatchReport.HEADER + "\n"
                        + "a/first\tUNKNOWN\tnone\t\t\t\tM-NO-CANDIDATE\t\n"
                        + "b/second\tLIBRARY\tfull\tlib/B\t\t\t1,00/1,00/2/1\t\n",
                "the header, one row per class in the sorted order of the names, one newline at the end");
    }

    public void theAnchorsLineSpellsTheCountsByPass() {
        Map<String, MatchResult.ClassMatch> classes = new TreeMap<>();
        classes.put("a/full", match("a/full", MatchResult.Verdict.LIBRARY, List.of("lib/X"),
                List.of("lib/X"), "", 0, false, 1.0, 1.0, 2, 7.0));
        // the per-pass record of the stage 4: the pass 0 count first, then the map after
        // every pass a next pass followed — the stop left the last two entries equal
        MatchResult grown = new MatchResult(new TreeMap<>(classes),
                new TreeMap<>(Map.of("kept/N", "kept/N", "a/full", "lib/X")),
                MatchOptions.DEFAULTS, List.of(1, 1, 2, 2));
        Assert.assertEquals(new MatchReport(grown, null).anchorsLine(),
                "anchors: 2 (pass 0: 1, pass 1: 1, pass 2: 2, pass 3: 2)",
                "the growth of the anchor map by the passes");
    }

    // ------------------------------------------------- the kinds and the primary (4.3)

    public void anAnchorAndANamedDecisionArePrimaryWithTheFullKind() {
        // the pass 0 anchor: its preserved name is the proven primary (the reading 2 of
        // the stage file), the same as the name a pass awarded
        MatchResult.ClassMatch anchor = match("kept/Name", MatchResult.Verdict.LIBRARY,
                List.of("kept/Name"), List.of(), "", 0, true, 0.0, 0.0, 0, 0.0);
        MatchResult.ClassMatch named = match("a/x", MatchResult.Verdict.LIBRARY,
                List.of("lib/X"), List.of("lib/X"), "", 0, false, 1.0, 0.5, 2, 7.0);
        MatchReport report = new MatchReport(result(Map.of("kept/Name", anchor, "a/x", named),
                Map.of("kept/Name", "kept/Name")), null);
        for (MatchResult.ClassMatch one : List.of(anchor, named)) {
            Assert.assertEquals(one.primaryDecision(), MatchResult.PrimaryDecision.PRIMARY,
                    "the awarded name is the proven primary: " + one);
            Assert.assertEquals(report.row(one).split("\t")[2], "full",
                    "the primary-full kind: " + report.row(one));
        }
    }

    public void aVerdictWithoutANameClaimsNothingAboutThePrimary() {
        // the uniqueness lost the name; the verdict and the numbers stay — but the
        // primary is not proven, and the kind stays the verdict-only one
        MatchResult.ClassMatch taken = match("a/t", MatchResult.Verdict.LIBRARY,
                List.of(), List.of("lib/w"), MatchProblem.TAKEN, 0, false, 1.0, 1.0, 2, 6.5);
        Assert.assertEquals(taken.primaryDecision(), MatchResult.PrimaryDecision.UNKNOWN,
                "a verdict-only outcome claims no primary");
        Assert.assertEquals(new MatchReport(result(Map.of("a/t", taken), Map.of()), null)
                        .row(taken).split("\t")[2], "verdict",
                "the pass wrote the row, the kind stays the verdict-only one");
    }

    public void aContributorWithOneSourceIsContributorOnlyWithTheContributorKind() {
        MatchResult.ClassMatch single = match("a/wide", MatchResult.Verdict.MIXED,
                List.of(), List.of(), MatchProblem.PARTIAL, 0, false, 0.6, 0.0, 3, 9.0,
                List.of(new MatchResult.Source("lib/donor/Alpha", 0.6)), 0.6);
        MatchReport report = new MatchReport(result(Map.of("a/wide", single), Map.of()), null);
        Assert.assertEquals(single.primaryDecision(),
                MatchResult.PrimaryDecision.CONTRIBUTOR_ONLY,
                "the contributors explain the class, the name is not given out");
        Assert.assertEquals(report.row(single),
                "a/wide\tMIXED\tcontributor\t\t\t\tM-PARTIAL cov=0,60 src lib/donor/Alpha=0,60\t",
                "the single-source contributor kind, the names cell empty, the sources in"
                        + " the stats cell");
    }

    public void aContributorWithTwoSourcesIsContributorOnlyWithTheMergedKind() {
        MatchResult.ClassMatch merged = match("a/merged", MatchResult.Verdict.LIBRARY,
                List.of(), List.of(), "", 0, false, 1.0, 0.0, 4, 9.0,
                List.of(new MatchResult.Source("lib/donor/Alpha", 0.5),
                        new MatchResult.Source("lib/donor/Beta", 0.5)), 1.0);
        MatchReport report = new MatchReport(result(Map.of("a/merged", merged), Map.of()), null);
        Assert.assertEquals(merged.primaryDecision(),
                MatchResult.PrimaryDecision.CONTRIBUTOR_ONLY,
                "a merged class holds no single primary: the donors are contributors (D24)");
        Assert.assertEquals(report.row(merged),
                "a/merged\tLIBRARY\tmerged\t\t\t\tcov=1,00 src lib/donor/Alpha=0,50"
                        + " lib/donor/Beta=0,50\t",
                "the merged kind of two and more sources");
    }

    public void anUnexplainedClassCarriesTheNoneKindAndTheUnknownPrimary() {
        MatchResult.ClassMatch none = match("a/o", MatchResult.Verdict.UNKNOWN,
                List.of(), List.of(), MatchProblem.NO_CANDIDATE, 0, false, 0, 0, 0, 6.5);
        MatchReport report = new MatchReport(result(Map.of("a/o", none), Map.of()), null);
        Assert.assertEquals(none.primaryDecision(), MatchResult.PrimaryDecision.UNKNOWN);
        Assert.assertEquals(report.row(none),
                "a/o\tUNKNOWN\tnone\t\t\t\tM-NO-CANDIDATE\t",
                "no explanation at all: the none kind");
    }

    // ----------------------------------------------- the experimental wave (4.4)

    public void theVerdictsLineCountsTheLikelyLibrary() {
        Map<String, MatchResult.ClassMatch> classes = new TreeMap<>();
        classes.put("a/lib", match("a/lib", MatchResult.Verdict.LIBRARY, List.of("lib/X"),
                List.of("lib/X"), "", 0, false, 1.0, 1.0, 2, 7.0));
        classes.put("a/likely", match("a/likely", MatchResult.Verdict.LIKELY_LIBRARY,
                List.of(), List.of(), "", 0, false, 0.52, 0.4, 1, 6.5));
        classes.put("a/unk", match("a/unk", MatchResult.Verdict.UNKNOWN, List.of(), List.of(),
                MatchProblem.WEAK_EVIDENCE, 0, false, 0, 0, 0, 3.0));
        MatchReport report = new MatchReport(result(classes, Map.of()), null);
        Assert.assertEquals(report.verdictsLine(),
                "verdicts: LIBRARY 1, APP 0, MIXED 0, UNKNOWN 1, LIKELY_LIBRARY 1",
                "the experimental verdict of the wave stands in the counters");
        Assert.assertEquals(report.row(classes.get("a/likely")),
                "a/likely\tLIKELY_LIBRARY\tverdict\t\t\t\t0,52/0,40/1/0\t",
                "the wave row: no name, no band, the numbers of the wave decision");
    }

    public void theWave2LineSpellsTheStateAndTheCount() {
        Map<String, MatchResult.ClassMatch> off = new TreeMap<>();
        off.put("a/unk", match("a/unk", MatchResult.Verdict.UNKNOWN, List.of(), List.of(),
                MatchProblem.WEAK_EVIDENCE, 0, false, 0, 0, 0, 3.0));
        Assert.assertEquals(new MatchReport(result(off, Map.of()), null).wave2Line(),
                "wave2: off", "the default run carries no wave");
        Map<String, MatchResult.ClassMatch> on = new TreeMap<>();
        on.put("a/likely", match("a/likely", MatchResult.Verdict.LIKELY_LIBRARY,
                List.of(), List.of(), "", 0, false, 0.52, 0.4, 1, 6.5));
        on.put("a/likely2", match("a/likely2", MatchResult.Verdict.LIKELY_LIBRARY,
                List.of(), List.of(), "", 0, false, 0.55, 0.3, 1, 6.5));
        MatchReport waved = new MatchReport(new MatchResult(new TreeMap<>(on), new TreeMap<>(),
                MatchOptions.parse("wave2=true")), null);
        Assert.assertEquals(waved.wave2Line(), "wave2: 2 LIKELY_LIBRARY",
                "the summary publishes the count of the wave on its own line");
    }

    // ---------------------------------------------------------------- helpers

    /** One class of the input with the decision the test spells. */
    private static MatchResult.ClassMatch match(String obf, MatchResult.Verdict verdict,
                                                List<String> names, List<String> alternatives,
                                                String problem, int twinGroup, boolean anchor,
                                                double recall, double precision, int rareMatched,
                                                double evidenceWeight) {
        return new MatchResult.ClassMatch(obf, verdict, names, alternatives, problem, twinGroup,
                anchor, recall, precision, rareMatched, evidenceWeight);
    }

    /** The same with the sources of a contributor outcome (the task 4.2). */
    private static MatchResult.ClassMatch match(String obf, MatchResult.Verdict verdict,
                                                List<String> names, List<String> alternatives,
                                                String problem, int twinGroup, boolean anchor,
                                                double recall, double precision, int rareMatched,
                                                double evidenceWeight,
                                                List<MatchResult.Source> sources,
                                                double coverage) {
        return new MatchResult.ClassMatch(obf, verdict, names, alternatives, problem, twinGroup,
                anchor, recall, precision, rareMatched, evidenceWeight, sources, coverage);
    }

    /** A result over the given classes. */
    private static MatchResult result(Map<String, MatchResult.ClassMatch> classes,
                                      Map<String, String> anchors) {
        return new MatchResult(new TreeMap<>(classes), new TreeMap<>(anchors), MatchOptions.DEFAULTS);
    }
}
