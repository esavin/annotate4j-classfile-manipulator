package annotate4j.classfile.manipulator.match;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * The evaluation of a match report (stage 1, task 1.3) on a report whose every metric is
 * computed by hand: the denominators skip the classes without credible truth, the
 * vendored kind stands beside the application kind, the synthesized classes stay outside
 * the name metrics, and the wave2 additions come from the baseline as nameless verdicts.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class MatchEvaluationTest {

    /** The truth: library, application, vendored and synthesized classes. */
    private static final String MAPPING = String.join("\n",
            "lib.kept.Maybe -> lib.kept.Maybe:",
            "lib.renamed.One -> a.a:",
            "app.renamed.Entry -> a.b:",
            "app.vendored.Vendor -> a.c:",
            "# {\"id\":\"com.android.tools.r8.synthesized\"}",
            "    1:1:void <init>():0:0 -> <init>",
            "lib.wave.Two -> a.d:",
            "app.wave.Three -> a.e:",
            "");

    /** The report: exact, wrong-kind, synthesized, two wave2 verdicts, one unmapped. */
    private static final String REPORT = String.join("\n",
            header(),
            "lib/kept/Maybe\tUNKNOWN\tnone\t\t1\tUNKNOWN\t\t[]",
            "a/a\tLIBRARY\tfull\tlib/renamed/One\t2\tLIBRARY\t0,90/0,80/5/1\t[]",
            "a/b\tLIBRARY\tfull\tapp/wrong/Name\t2\tAPP\t0,80/0,70/4/1\t[]",
            "a/c\tLIBRARY\tfull\tapp/vendored/Vendor\t4\tLIBRARY\t0,75/0,60/3/1\t[]",
            "a/d\tLIBRARY\tverdict\t\t5\tLIBRARY\t0,72/0,65/2/1\t[]",
            "a/e\tLIBRARY\tverdict\t\t5\tAPP\t0,77/0,55/2/1\t[]",
            "never/mapped\tUNKNOWN\tnone\t\t\t\t\t[]",
            "");

    /** The baseline: one wave earlier — only a/a was known. */
    private static final String BASELINE = String.join("\n",
            header(),
            "a/a\tLIBRARY\tfull\tlib/renamed/One\t2\tLIBRARY\t0,90/0,80/5/1\t[]",
            "");

    private static String header() {
        return "obf\tverdict\tkind\tnames\tcategory\ttruth_verdict\tstats\ttruth";
    }

    private static MatchTruth truth() throws IOException {
        Path file = Files.createTempDirectory("eval").resolve("mapping.txt");
        Files.writeString(file, MAPPING, StandardCharsets.UTF_8);
        return MatchTruth.builder()
                .mapping(MappingFile.parse(file))
                .appClasses(Set.of("app/renamed/Entry", "app/vendored/Vendor", "app/wave/Three"))
                .vendoredPrefixes(Set.of("app/vendored/"))
                .build();
    }

    public void everyMetricIsTheHandCount() throws Exception {
        MatchEvaluation evaluation = MatchEvaluation.evaluate(text(REPORT), truth(), null);
        Assert.assertEquals(evaluation.inputClasses(), 7);
        // the row outside the mapping leaves the denominators
        Assert.assertEquals(evaluation.credible(), 6);
        Assert.assertEquals(evaluation.libraryTruth(), 3);
        Assert.assertEquals(evaluation.appTruth(), 2);
        Assert.assertEquals(evaluation.vendoredTruth(), 1);
        Assert.assertEquals(evaluation.vendoredLibraryVerdicts(), 1,
                "the vendored class is called LIBRARY and that is correct");
        Assert.assertEquals(evaluation.libraryRecallCurrent(), 2);
        Assert.assertEquals(evaluation.libraryRecallExcludingWave2(), 2);
        Assert.assertEquals(evaluation.libraryRecallPerMille(), 2000 / 3);
        Assert.assertEquals(evaluation.falseLibraryOnApp(), 2,
                "a/b is a wrong full match and a/e a wave2 verdict on app truth");
        Assert.assertEquals(evaluation.falseLibraryPerMille(), 1000);
        // names: a/a exact, a/b wrong other-kind; the synthesized a/c stays outside
        Assert.assertEquals(evaluation.fullRows(), 2);
        Assert.assertEquals(evaluation.top1ExactPrimary(), 1);
        Assert.assertEquals(evaluation.wrongOtherKind(), 1);
        Assert.assertEquals(evaluation.wrongSameKind(), 0);
        Assert.assertEquals(evaluation.top1ExactPerMille(), 500);
        // sources: a/a hit, a/b miss, a/c hit; the wave2 verdicts have no names
        Assert.assertEquals(evaluation.sourceRows(), 3);
        Assert.assertEquals(evaluation.sourceAnyContained(), 2);
        Assert.assertEquals(evaluation.sourceExactSet(), 2);
        Assert.assertEquals(evaluation.sourceMicroRecallPerMille(), 2000 / 3);
    }

    public void wave2ComesFromTheBaseline() throws Exception {
        // the stage 4 reading: the wave answers LIKELY_LIBRARY, so the additions against
        // the baseline are the LIKELY_LIBRARY verdicts the baseline held UNKNOWN — not
        // the executable LIBRARY, whose recall the wave never joins
        String report = String.join("\n",
                header(),
                "a/a\tLIBRARY\tfull\tlib/renamed/One\t2\tLIBRARY\t0,90/0,80/5/1\t[]",
                "a/d\tLIKELY_LIBRARY\tverdict\t\t5\tLIBRARY\t0,52/0,30/1/0\t[]",
                "a/e\tLIKELY_LIBRARY\tverdict\t\t5\tAPP\t0,55/0,25/1/0\t[]",
                "");
        String baseline = String.join("\n",
                header(),
                "a/a\tLIBRARY\tfull\tlib/renamed/One\t2\tLIBRARY\t0,90/0,80/5/1\t[]",
                "a/d\tUNKNOWN\tnone\t\t5\tLIBRARY\tM-RECALL 0,52/0,30/1/0\t[]",
                "a/e\tUNKNOWN\tnone\t\t5\tAPP\tM-RECALL 0,55/0,25/1/0\t[]",
                "");
        MatchEvaluation evaluation = MatchEvaluation.evaluate(text(report), truth(),
                text(baseline));
        Assert.assertEquals(evaluation.wave2Additions(), 2,
                "a/d and a/e took the LIKELY_LIBRARY verdict against the UNKNOWN baseline");
        Assert.assertEquals(evaluation.wave2OnLibraryTruth(), 1, "a/d");
        Assert.assertEquals(evaluation.wave2OnAppTruth(), 1, "a/e");
        Assert.assertEquals(evaluation.falseLibraryFromWave2(), 0,
                "the experimental verdict is no executable LIBRARY: the hard gate counts"
                        + " none of it");
        Assert.assertEquals(evaluation.libraryRecallCurrent(), 1,
                "LIKELY_LIBRARY is not recall: only a/a explains the library truth"
                        + " executably");
        Assert.assertEquals(evaluation.libraryRecallExcludingWave2(), 1,
                "the executable recall is the same with the wave counted or excluded");
        Assert.assertEquals(evaluation.wave2RecallBuckets(), Map.of("0.50-0.60", 2L),
                "the R distribution of the additions reads the stats cell");
        Assert.assertEquals(evaluation.confusion().get("APP").get("LIKELY_LIBRARY"), 1L);
    }

    public void mixedIsNeitherRecallNorFalse() throws Exception {
        // the contributor verdict of the task 4.2: a MIXED row counts into no gate —
        // not into the recall on the library truth, not into the false LIBRARY on the
        // application truth, and it carries no name, so the primary metrics skip it
        String report = String.join("\n",
                header(),
                "a/a\tMIXED\tcontributor\t\t2\tLIBRARY\tM-PARTIAL cov=0,70 src lib/renamed/One=0,70\t[]",
                "a/b\tMIXED\tcontributor\t\t2\tAPP\tM-PARTIAL cov=0,75 src app/renamed/Entry=0,75\t[]",
                "");
        MatchEvaluation evaluation = MatchEvaluation.evaluate(text(report), truth(), null);
        Assert.assertEquals(evaluation.libraryRecallCurrent(), 0,
                "a MIXED verdict is no executable LIBRARY");
        Assert.assertEquals(evaluation.falseLibraryOnApp(), 0,
                "a MIXED verdict on the application truth is no false LIBRARY");
        Assert.assertEquals(evaluation.wave2Additions(), 0);
        Assert.assertEquals(evaluation.fullRows(), 0,
                "no name: the primary metrics stay out");
        Assert.assertEquals(evaluation.confusion().get("LIBRARY").get("MIXED"), 1L);
        Assert.assertEquals(evaluation.confusion().get("APP").get("MIXED"), 1L);
    }

    public void thePrimaryMetricsCountOnlyTheFullRows() throws Exception {
        // the contributor and the merged kinds of the task 4.3 never enter the primary
        // metrics of the evaluator: the names cell of such a row stays empty, the sources
        // live in the stats cell, and the exact-primary pins of the dataset run (606 of
        // 619 full rows) must not move when the kinds extend
        String report = String.join("\n",
                header(),
                "a/a\tLIBRARY\tfull\tlib/renamed/One\t2\tLIBRARY\t0,90/0,80/5/1\t[]",
                "a/d\tLIBRARY\tcontributor\t\t5\tLIBRARY\tcov=1,00 src lib/wave/Two=1,00\t[]",
                "a/e\tMIXED\tmerged\t\t5\tAPP\tM-PARTIAL cov=0,80 src app/wave/Three=0,40"
                        + " lib/wave/Two=0,40\t[]",
                "");
        MatchEvaluation evaluation = MatchEvaluation.evaluate(text(report), truth(), null);
        Assert.assertEquals(evaluation.fullRows(), 1,
                "only the full row enters the primary metrics");
        Assert.assertEquals(evaluation.top1ExactPrimary(), 1);
        Assert.assertEquals(evaluation.wrongOtherKind(), 0,
                "a contributor row carries no name, so it cannot misname");
        Assert.assertEquals(evaluation.libraryRecallCurrent(), 2,
                "the contributor LIBRARY verdicts count into the recall as before");
        Assert.assertEquals(evaluation.sourceRows(), 1,
                "the source metrics still read the names cell, which only the full row fills");
    }


    public void theWaveOffAgainstTheBaselineCountsNothing() throws Exception {
        // the report of the default run against the same baseline: no LIKELY_LIBRARY, no
        // additions — the wave line of the summary stays at zero
        MatchEvaluation evaluation = MatchEvaluation.evaluate(text(REPORT), truth(),
                text(BASELINE));
        Assert.assertEquals(evaluation.wave2Additions(), 0);
        Assert.assertEquals(evaluation.wave2OnLibraryTruth(), 0);
        Assert.assertEquals(evaluation.wave2OnAppTruth(), 0);
    }



    private static Path text(String text) throws IOException {
        Path file = Files.createTempDirectory("eval-report").resolve("report.tsv");
        Files.writeString(file, text, StandardCharsets.UTF_8);
        return file;
    }
}
