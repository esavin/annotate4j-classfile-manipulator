package annotate4j.classfile.manipulator.match;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The R2 version-matrix cell of the fixture application (stage 6, task 6.2b): the
 * runner of {@link NamingOrderR8Runner} obfuscates its own synthetic source set —
 * forty-eight simple classes plus kept {@code Main}, more than the junior cycle of 26
 * the plan demands — with the pinned R8 of this profile in the RENAME_ONLY shape and
 * measures the naming-order metrics of the emitted mapping: the renamed count, the
 * share of classes whose name follows the original simple-name order, the runs of the
 * senior digit and the exactness of the R1 counter simulation. The fixed list of
 * {@code R8Fixtures.sources()} and the fixture tests of the stage 1 stand untouched —
 * this test carries its own sources (the reading 9 of the stage file). The measured
 * numbers are published on stdout, never pinned by a threshold; the test pins the
 * form: the mapping holds the compiler version header, more classes rename than the
 * junior cycle, every renamed name decodes as a counter name, and the descriptor-order
 * simulation is monotone. The second cell of the matrix (the version {@code 9.6.1})
 * is the same command line run with {@code -Dr8.version=9.6.1}.
 *
 * @author Eugene Savin
 */
@Test(groups = "bench")
public class NamingOrderFixtureTest {

    /** The metrics of one pinned-version run, read before the assertions. */
    private NamingOrderR8Runner.Metrics metrics;

    @Test(timeOut = 600_000)
    public void thePinnedVersionNamesInCounterOrder() throws Exception {
        Path work = Files.createTempDirectory("naming-order-fixture");
        metrics = NamingOrderR8Runner.run(work);
        metrics.publish(System.out);
        Assert.assertFalse(metrics.compilerVersion().isBlank(),
                "the mapping spells the compiler version header: " + metrics.compilerVersion());
        Assert.assertTrue(metrics.renamed() >= 40,
                "the fixture renames more classes than the junior cycle of 26, measured "
                        + metrics.renamed());
        Assert.assertEquals(metrics.undecodable(), 0,
                "every renamed name of the fixture decodes as a counter name");
        Assert.assertTrue(metrics.descriptorOrderExact() * 20 >= metrics.visible(),
                "the R1 descriptor-order simulation matches at least 95% of the visible "
                        + "classes: " + metrics.descriptorOrderExact() + " of " + metrics.visible());
        Assert.assertTrue(metrics.descriptorOrderMonotone(),
                "the counter of the descriptor order is monotone");
        Assert.assertTrue(metrics.seniorRuns() >= 1,
                "the senior digit changes at least once over the simple-name order");
    }
}
