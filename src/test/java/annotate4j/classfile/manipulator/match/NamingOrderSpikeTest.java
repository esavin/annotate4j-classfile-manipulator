package annotate4j.classfile.manipulator.match;

import org.testng.Assert;
import org.testng.SkipException;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The form and the determinism of the R8 naming-order spike over the bench dataset
 * (stage 6, task 6.2b/6.2c): the light run of the spike — the mapping, the output jar
 * and the baseline match report of the stage 5 baseline given by {@code
 * bench.matchReport} — over the real dataset of the {@code bench.dataset} property.
 * The run publishes its measured numbers on stdout; the numbers of the spike are never
 * pinned by a threshold here (the reading 10 of the stage file: the first run
 * publishes, the report documents). The test pins the form only: the metrics exist,
 * the order table holds one row per renamed class, the counter cells decode, and two
 * runs of the same command line write byte-identical tables. The heavy variant of the
 * spike — the one that runs the matcher of the safe default for the exact anchors —
 * lives outside the tests, in {@code /tmp/classfile-match/stage6-verify/}, because the
 * base index of the dataset takes minutes and a bench test must not carry it on every
 * verification.
 *
 * @author Eugene Savin
 */
@Test(groups = "bench")
public class NamingOrderSpikeTest {

    private Path dataset;
    private Path matchReport;

    @BeforeClass
    public void findTheInputs() {
        String dataset = System.getProperty("bench.dataset", "");
        String report = System.getProperty("bench.matchReport", "");
        if (dataset.isBlank() || !Files.isDirectory(Path.of(dataset))) {
            throw new SkipException("bench.dataset is not set: the spike run needs the "
                    + "aligned dataset directory");
        }
        if (report.isBlank() || !Files.isRegularFile(Path.of(report))) {
            throw new SkipException("bench.matchReport is not set: the R3 anchors of the "
                    + "light run come from a full match report of the safe default (the "
                    + "stage 5 baseline TSV), no anchor metrics without it");
        }
        this.dataset = Path.of(dataset);
        this.matchReport = Path.of(report);
    }

    /** The light run writes the metrics and the order table, twice, byte-identically. */
    public void theLightRunIsFormedAndRepeatsByteIdentically() throws Exception {
        Path out1 = Files.createTempDirectory("naming-spike-bench");
        Path out2 = Files.createTempDirectory("naming-spike-bench");
        String[] args = {
                "--mapping", dataset.resolve("mapping.txt").toString(),
                "--jar", dataset.resolve("obf-release.jar").toString(),
                "--report", matchReport.toString(),
                "--known", dataset.resolve("known/lib").toString(),
                "--known-app", dataset.resolve("app-classes.jar").toString(),
                "--out", out1.toString()};
        long t = System.nanoTime();
        NamingOrderSpike.main(args);
        long millis = (System.nanoTime() - t) / 1_000_000;
        Assert.assertTrue(Files.isRegularFile(out1.resolve("metrics.txt")),
                "the spike wrote its metrics");
        Assert.assertTrue(Files.isRegularFile(out1.resolve("order.tsv")),
                "the spike wrote its per-class order table");
        String metrics = Files.readString(out1.resolve("metrics.txt"), StandardCharsets.UTF_8);
        Assert.assertTrue(metrics.contains("= clean"),
                "the metrics spell the clean renamed count");
        Assert.assertTrue(metrics.contains("R1 simulation"),
                "the metrics spell the R1 simulation result");
        Assert.assertTrue(metrics.contains("R2"),
                "the metrics spell the R2 order shares");
        Assert.assertTrue(metrics.contains("R3"),
                "the metrics spell the R3 anchor pairs");
        String[] lines = Files.readString(out1.resolve("order.tsv"), StandardCharsets.UTF_8)
                .split("\n", -1);
        Assert.assertTrue(lines.length > 10,
                "the order table holds rows beside its header: " + lines.length);
        for (int i = 1; i < lines.length - 1; i++) {
            String[] cells = lines[i].split("\t", -1);
            Assert.assertEquals(cells.length, 4,
                    "the order row holds orig, obf, counter and the step flag");
            Assert.assertTrue(cells[2].isEmpty() || cells[2].matches("\\d+"),
                    "the counter cell decodes or stays empty: " + cells[2]);
        }
        args[args.length - 1] = out2.toString();
        NamingOrderSpike.main(args);
        Assert.assertEquals(Files.readAllBytes(out2.resolve("metrics.txt")),
                Files.readAllBytes(out1.resolve("metrics.txt")),
                "two runs of the same command line write byte-identical metrics");
        Assert.assertEquals(Files.readAllBytes(out2.resolve("order.tsv")),
                Files.readAllBytes(out1.resolve("order.tsv")),
                "two runs of the same command line write byte-identical order tables");
        System.out.println("== naming order spike: the light run took " + millis + " ms");
    }
}
