package annotate4j.classfile.manipulator.match;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.nio.file.Path;

/**
 * The evaluation against the bench dataset of the plan (stage 1, task 1.3): the reports
 * of the fresh checks of 2026-12-12 re-evaluated under the truth model of this
 * repository. The counts differ from the fresh-checks report where that one counted
 * with the prototype evaluator's member-gated sources; the order of the conclusions is
 * the same and the gates hold. Runs only when {@code bench.dataset} names the dataset
 * directory; without it the test says so explicitly and skips.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class MatchEvaluationBenchTest {

    private static void requireDataset() {
        if (!MatchBench.available()) {
            throw new org.testng.SkipException(
                    "bench.dataset is not set: the bench tests need the aligned dataset directory");
        }
    }

    @Test
    public void theSafeDefaultKeepsEveryGate() throws Exception {
        requireDataset();
        MatchEvaluation e = MatchEvaluation.evaluate(MatchBench.report("safe-r60"),
                MatchBench.truth(), null);
        Assert.assertEquals(e.inputClasses(), 3969);
        Assert.assertEquals(e.credible(), 3969);
        Assert.assertEquals(e.libraryTruth(), 3332);
        Assert.assertEquals(e.appTruth(), 573);
        Assert.assertEquals(e.vendoredTruth(), 64);
        Assert.assertEquals(e.vendoredLibraryVerdicts(), 62);
        Assert.assertEquals(e.libraryRecallCurrent(), 935,
                "the executable recall of the safe default: 28.0% of the library truth");
        Assert.assertEquals(e.libraryRecallPerMille(), 280);
        Assert.assertEquals(e.falseLibraryOnApp(), 0,
                "the hard gate of the plan: no false LIBRARY on application truth");
        Assert.assertEquals(e.wrongOtherKind(), 0, "the second hard gate");
        Assert.assertEquals(e.top1ExactPrimary(), 864);
        Assert.assertEquals(e.fullRows(), 897);
        Assert.assertEquals(e.top1ExactPerMille(), 963);
        Assert.assertEquals(e.sourceMicroRecallPerMille(), 917);
        Assert.assertEquals(e.sourceMicroPrecisionPerMille(), 835);
    }

    @Test
    public void theMinFloorCostsTwoFalseVerdicts() throws Exception {
        requireDataset();
        MatchEvaluation e = MatchEvaluation.evaluate(MatchBench.report("best5-nw"),
                MatchBench.truth(), null);
        Assert.assertEquals(e.libraryRecallCurrent(), 1089);
        Assert.assertEquals(e.falseLibraryOnApp(), 2,
                "minR 0.50 costs the two false verdicts the safe default does not have");
        Assert.assertEquals(e.wrongOtherKind(), 1);
    }

    @Test
    public void wave2AddsRecallWithoutNewFalseVerdicts() throws Exception {
        requireDataset();
        MatchEvaluation e = MatchEvaluation.evaluate(MatchBench.report("best5"),
                MatchBench.truth(), MatchBench.report("best5-nw"));
        Assert.assertEquals(e.wave2Additions(), 231);
        Assert.assertEquals(e.libraryRecallCurrent(), 1296);
        Assert.assertEquals(e.libraryRecallExcludingWave2(), 1093);
        Assert.assertEquals(e.falseLibraryOnApp(), 2);
        Assert.assertEquals(e.falseLibraryFromWave2(), 0,
                "the wave added no false LIBRARY on application truth");
        Assert.assertEquals(e.wave2RecallBuckets().get(">=0.81"), 142L);
    }

    @Test
    public void withoutTheApplicationBaseTheSafetyDrops() throws Exception {
        requireDataset();
        MatchEvaluation e = MatchEvaluation.evaluate(MatchBench.report("best5-libonly"),
                MatchBench.truth(), null);
        Assert.assertEquals(e.libraryRecallCurrent(), 1298);
        Assert.assertEquals(e.falseLibraryOnApp(), 5,
                "without the application base the false verdicts grow from two to five");
        Assert.assertEquals(e.appTruth(), 573);
    }
}
