package annotate4j.classfile.manipulator.match;

import org.testng.Assert;
import org.testng.annotations.Test;

/**
 * The parameters of the matcher (stage 3, task 3.2; the passes of the stage 4, task
 * 4.1): the safe defaults of the plan decision D14 and appendix B — {@code minEvidence}
 * 5, {@code minR} 0.60, {@code minP} 0.00, {@code minRare} 2, {@code gap} 0.15,
 * {@code beta} 0.50, {@code altR} 0.03, {@code maxAlt} 8, preserved names on, six
 * passes (the plan: K ≤ 6, the run stops when a pass adds no new anchor; the appendix B
 * re-runs took the K ≤ 6 of the prototype into the default) — the {@code with...}
 * copies that never mutate the object they start from, and the serialization
 * {@code key=value;...} the summary of the report prints, byte-stable for the same
 * options.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class MatchOptionsTest {

    public void theSafeDefaultsAreTheOnesOfThePlan() {
        MatchOptions options = new MatchOptions();
        Assert.assertEquals(options.minEvidence(), 5);
        Assert.assertEquals(options.minR(), 0.60, 1e-12);
        Assert.assertEquals(options.minP(), 0.00, 1e-12);
        Assert.assertEquals(options.minRare(), 2);
        Assert.assertEquals(options.gap(), 0.15, 1e-12);
        Assert.assertEquals(options.beta(), 0.50, 1e-12);
        Assert.assertEquals(options.altR(), 0.03, 1e-12);
        Assert.assertEquals(options.maxAlt(), 8);
        Assert.assertTrue(options.usePreservedNames(), "the pass 0 anchors are on by default");
        Assert.assertEquals(options.passes(), 6,
                "the relational passes are the default of the stage 4: K ≤ 6 with the stop"
                        + " condition of the plan");
        Assert.assertEquals(MatchOptions.DEFAULT_PASSES, 6);
        Assert.assertEquals(options, MatchOptions.DEFAULTS);
    }

    public void theWithersCopyAndNeverMutate() {
        MatchOptions options = new MatchOptions();
        MatchOptions tuned = options.withMinR(0.50).withMinRare(1).withMinP(0.08)
                .withGap(0.25).withBeta(0.75).withAltR(0.05).withMaxAlt(4)
                .withMinEvidence(3).withUsePreservedNames(false).withPasses(2);
        Assert.assertEquals(tuned.minR(), 0.50, 1e-12);
        Assert.assertEquals(tuned.minRare(), 1);
        Assert.assertEquals(tuned.minP(), 0.08, 1e-12);
        Assert.assertEquals(tuned.gap(), 0.25, 1e-12);
        Assert.assertEquals(tuned.beta(), 0.75, 1e-12);
        Assert.assertEquals(tuned.altR(), 0.05, 1e-12);
        Assert.assertEquals(tuned.maxAlt(), 4);
        Assert.assertEquals(tuned.minEvidence(), 3);
        Assert.assertFalse(tuned.usePreservedNames());
        Assert.assertEquals(tuned.passes(), 2);
        Assert.assertEquals(options, MatchOptions.DEFAULTS, "the original never changed");
        Assert.assertNotEquals(options, tuned);
    }

    public void theSerializationIsStableAndSpellsEveryParameter() {
        Assert.assertEquals(new MatchOptions().serialize(),
                "minEvidence=5;minR=0.60;minP=0.00;minRare=2;gap=0.15;beta=0.50;altR=0.03"
                        + ";maxAlt=8;usePreservedNames=true;passes=6");
        Assert.assertEquals(new MatchOptions().withMinR(0.5).withUsePreservedNames(false)
                        .withPasses(1).serialize(),
                "minEvidence=5;minR=0.50;minP=0.00;minRare=2;gap=0.15;beta=0.50;altR=0.03"
                        + ";maxAlt=8;usePreservedNames=false;passes=1");
        Assert.assertEquals(new MatchOptions().serialize(), new MatchOptions().serialize(),
                "two runs of the same options serialize to the same bytes");
    }

    public void theRuleOverridesParseIntoCopiesAndRejectTheUnknown() {
        Assert.assertSame(MatchOptions.parse(""), MatchOptions.DEFAULTS, "a blank rule gives the defaults");
        Assert.assertEquals(MatchOptions.parse("minR=0.05;minRare=1"),
                MatchOptions.DEFAULTS.withMinR(0.05).withMinRare(1), "two overrides compose");
        Assert.assertEquals(MatchOptions.parse("usePreservedNames=false;passes=2;minEvidence=3"),
                MatchOptions.DEFAULTS.withUsePreservedNames(false).withPasses(2).withMinEvidence(3));
        Assert.assertEquals(MatchOptions.parse("minR=0.50"), MatchOptions.DEFAULTS.withMinR(0.50),
                "the defaults stand under every override not named");
        Assert.assertThrows(IllegalArgumentException.class, () -> MatchOptions.parse("nope=1"));
        Assert.assertThrows(IllegalArgumentException.class, () -> MatchOptions.parse("minR"));
        Assert.assertThrows(IllegalArgumentException.class, () -> MatchOptions.parse("minR=x"));
        Assert.assertThrows(IllegalArgumentException.class, () -> MatchOptions.parse("minRare=1.5"));
        Assert.assertThrows(IllegalArgumentException.class, () -> MatchOptions.parse("usePreservedNames=maybe"));
    }
}
