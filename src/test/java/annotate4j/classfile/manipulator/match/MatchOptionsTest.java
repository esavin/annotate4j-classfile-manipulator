package annotate4j.classfile.manipulator.match;

import org.testng.Assert;
import org.testng.annotations.Test;

/**
 * The parameters of the matcher (stage 3, task 3.2; the passes of the stage 4, task
 * 4.1; the contributor rules of the stage 4, task 4.2): the safe defaults of the plan
 * decision D14 and appendix B — {@code minEvidence} 5, {@code minR} 0.60,
 * {@code minP} 0.00, {@code minRare} 2, {@code gap} 0.15, {@code beta} 0.50,
 * {@code altR} 0.03, {@code maxAlt} 8, preserved names on, six passes, and the
 * contributor keys of the task 4.2 — {@code mixMinR} 0.35, {@code mixMinP} 0.20,
 * {@code mixRare} 2, {@code mixGap} 0.15, {@code maxSources} 6, {@code libShare} 0.85 —
 * the {@code with...} copies that never mutate the object they start from, and the
 * serialization {@code key=value;...} the summary of the report prints, byte-stable for
 * the same options.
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

    public void theContributorDefaultsAreTheOnesOfTheAppendixB() {
        MatchOptions options = new MatchOptions();
        Assert.assertEquals(options.mixMinR(), 0.35, 1e-12,
                "the recall of a contributor step over the remainder");
        Assert.assertEquals(options.mixMinP(), 0.20, 1e-12,
                "the share of the source a step must explain");
        Assert.assertEquals(options.mixRare(), 2, "the rare tokens a step must match");
        Assert.assertEquals(options.mixGap(), 0.15, 1e-12,
                "the lead over a rival at a step");
        Assert.assertEquals(options.maxSources(), 6, "the plan: up to six sources");
        Assert.assertEquals(MatchOptions.DEFAULT_MAX_SOURCES, 6);
        Assert.assertEquals(options.libShare(), 0.85, 1e-12,
                "the LIBRARY threshold of the non-overlapping explanation");
    }

    public void theWithersCopyAndNeverMutate() {
        MatchOptions options = new MatchOptions();
        MatchOptions tuned = options.withMinR(0.50).withMinRare(1).withMinP(0.08)
                .withGap(0.25).withBeta(0.75).withAltR(0.05).withMaxAlt(4)
                .withMinEvidence(3).withUsePreservedNames(false).withPasses(2)
                .withMixMinR(0.40).withMixMinP(0.30).withMixRare(3).withMixGap(0.20)
                .withMaxSources(4).withLibShare(0.90);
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
        Assert.assertEquals(tuned.mixMinR(), 0.40, 1e-12);
        Assert.assertEquals(tuned.mixMinP(), 0.30, 1e-12);
        Assert.assertEquals(tuned.mixRare(), 3);
        Assert.assertEquals(tuned.mixGap(), 0.20, 1e-12);
        Assert.assertEquals(tuned.maxSources(), 4);
        Assert.assertEquals(tuned.libShare(), 0.90, 1e-12);
        Assert.assertEquals(options, MatchOptions.DEFAULTS, "the original never changed");
        Assert.assertNotEquals(options, tuned);
    }

    public void theSerializationIsStableAndSpellsEveryParameter() {
        Assert.assertEquals(new MatchOptions().serialize(),
                "minEvidence=5;minR=0.60;minP=0.00;minRare=2;gap=0.15;beta=0.50;altR=0.03"
                        + ";maxAlt=8;usePreservedNames=true;passes=6"
                        + ";mixMinR=0.35;mixMinP=0.20;mixRare=2;mixGap=0.15;maxSources=6"
                        + ";libShare=0.85;wave2=false");
        Assert.assertEquals(new MatchOptions().withMinR(0.5).withUsePreservedNames(false)
                        .withPasses(1).withLibShare(0.9).serialize(),
                "minEvidence=5;minR=0.50;minP=0.00;minRare=2;gap=0.15;beta=0.50;altR=0.03"
                        + ";maxAlt=8;usePreservedNames=false;passes=1"
                        + ";mixMinR=0.35;mixMinP=0.20;mixRare=2;mixGap=0.15;maxSources=6"
                        + ";libShare=0.90;wave2=false");
        Assert.assertEquals(new MatchOptions().serialize(), new MatchOptions().serialize(),
                "two runs of the same options serialize to the same bytes");
    }

    public void theWaveIsTheExperimentalKeyOffByDefault() {
        MatchOptions options = new MatchOptions();
        Assert.assertFalse(options.wave2(),
                "the wave D20 is off by default: no LIKELY_LIBRARY without the key");
        Assert.assertFalse(MatchOptions.DEFAULT_WAVE2);
        Assert.assertEquals(MatchOptions.WAVE_MIN_R, 0.50, 1e-12,
                "the candidate configuration of the plan for the wave");
        Assert.assertEquals(MatchOptions.WAVE_MIN_P, 0.08, 1e-12);
        Assert.assertEquals(MatchOptions.WAVE_MIN_RARE, 1);
        MatchOptions waved = options.withWave2(true);
        Assert.assertTrue(waved.wave2(), "the wither turns the wave on");
        Assert.assertEquals(waved.minR(), 0.60, 1e-12,
                "the wave thresholds are not the run thresholds: the wave re-decides on"
                        + " a copy, the defaults of the run never move");
        Assert.assertEquals(options, MatchOptions.DEFAULTS, "the original never changed");
        Assert.assertEquals(MatchOptions.parse("wave2=true"), waved, "the key parses");
        Assert.assertTrue(new MatchOptions().serialize().endsWith(";wave2=false"),
                "the effective options spell the wave key");
        Assert.assertTrue(MatchOptions.parse("wave2=true").serialize().endsWith(";wave2=true"));
        Assert.assertThrows(IllegalArgumentException.class,
                () -> MatchOptions.parse("wave2=on"));
    }

    public void theRuleOverridesParseIntoCopiesAndRejectTheUnknown() {        Assert.assertSame(MatchOptions.parse(""), MatchOptions.DEFAULTS, "a blank rule gives the defaults");
        Assert.assertEquals(MatchOptions.parse("minR=0.05;minRare=1"),
                MatchOptions.DEFAULTS.withMinR(0.05).withMinRare(1), "two overrides compose");
        Assert.assertEquals(MatchOptions.parse("usePreservedNames=false;passes=2;minEvidence=3"),
                MatchOptions.DEFAULTS.withUsePreservedNames(false).withPasses(2).withMinEvidence(3));
        Assert.assertEquals(MatchOptions.parse("minR=0.50"), MatchOptions.DEFAULTS.withMinR(0.50),
                "the defaults stand under every override not named");
        Assert.assertEquals(MatchOptions.parse(
                        "mixMinR=0.4;mixMinP=0.3;mixRare=3;mixGap=0.2;maxSources=4;libShare=0.9"),
                MatchOptions.DEFAULTS.withMixMinR(0.4).withMixMinP(0.3).withMixRare(3)
                        .withMixGap(0.2).withMaxSources(4).withLibShare(0.9),
                "the contributor keys parse like the rest");
        Assert.assertThrows(IllegalArgumentException.class, () -> MatchOptions.parse("nope=1"));
        Assert.assertThrows(IllegalArgumentException.class, () -> MatchOptions.parse("minR"));
        Assert.assertThrows(IllegalArgumentException.class, () -> MatchOptions.parse("minR=x"));
        Assert.assertThrows(IllegalArgumentException.class, () -> MatchOptions.parse("minRare=1.5"));
        Assert.assertThrows(IllegalArgumentException.class, () -> MatchOptions.parse("usePreservedNames=maybe"));
        Assert.assertThrows(IllegalArgumentException.class, () -> MatchOptions.parse("mixRare=1.5"));
        Assert.assertThrows(IllegalArgumentException.class, () -> MatchOptions.parse("libShare=maybe"));
    }
}
