package annotate4j.classfile.manipulator.match;

import org.testng.Assert;
import org.testng.SkipException;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/**
 * The form and the determinism of the method-region provenance spike over the bench
 * dataset (stage 6, task 6.4a): a limited run of the spike (the first classes of every
 * selected pool) over the real dataset base of the {@code bench.dataset} property. The
 * run publishes its measured numbers on stdout — the numbers of the spike are never
 * pinned by a threshold here (the reading 10 of the stage file: the first run
 * publishes, the report documents); the test pins the form only: the three report
 * files exist, the region rows spell the report-only verdicts, and two runs of the
 * same command line write byte-identical tables. The full-pool run of the spike lives
 * outside the tests, in {@code /tmp/classfile-match/stage6-verify/}, because the base
 * index of the dataset takes minutes and a bench test must not carry it on every
 * verification.
 *
 * <p>The pools come from a full match report of the safe default (the same TSV the
 * stage 5 baseline counted the blocker census from), given by the {@code
 * bench.matchReport} property; without it the class says so explicitly and skips.
 *
 * @author Eugene Savin
 */
@Test(groups = "bench")
public class RegionProvenanceSpikeTest {

    /** The first classes of every pool the limited run analyzes. */
    private static final int LIMIT = 40;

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
            throw new SkipException("bench.matchReport is not set: the spike pools come "
                    + "from a full match report of the safe default (the stage 5 baseline "
                    + "TSV), no pool census without it");
        }
        this.dataset = Path.of(dataset);
        this.matchReport = Path.of(report);
    }

    /** The limited run writes the three reports and repeats byte-identically. */
    public void theLimitedRunIsFormedAndRepeatsByteIdentically() throws Exception {
        Path out1 = Files.createTempDirectory("region-spike-bench");
        Path out2 = Files.createTempDirectory("region-spike-bench");
        String[] args = {
                "--input", dataset.resolve("obf-release.jar").toString(),
                "--known", dataset.resolve("known/lib").toString(),
                "--known-app", dataset.resolve("app-classes.jar").toString(),
                "--mapping", dataset.resolve("mapping.txt").toString(),
                "--match-report", matchReport.toString(),
                "--limit", Integer.toString(LIMIT),
                "--out", out1.toString()};
        long t = System.nanoTime();
        RegionProvenanceSpike.main(args);
        long millis = (System.nanoTime() - t) / 1_000_000;
        Assert.assertTrue(Files.isRegularFile(out1.resolve("regions.tsv")),
                "the spike wrote its region report");
        Assert.assertTrue(Files.isRegularFile(out1.resolve("classes.tsv")),
                "the spike wrote its class report");
        Assert.assertTrue(Files.isRegularFile(out1.resolve("metrics.txt")),
                "the spike wrote its metrics");
        String regions = Files.readString(out1.resolve("regions.tsv"), StandardCharsets.UTF_8);
        String[] lines = regions.split("\n", -1);
        Assert.assertTrue(lines.length > 1, "the region report holds rows beside its header");
        Set<String> allowed = Set.of("DIRECT", "INLINED", "AMBIGUOUS", "PARTIAL", "NONE");
        for (int i = 1; i < lines.length - 1; i++) {
            String[] cells = lines[i].split("\t", -1);
            Assert.assertTrue(cells.length >= 11, "the region row holds the full shape");
            Assert.assertTrue(allowed.contains(cells[5]),
                    "the verdict cell of the row " + i + " spells a report-only verdict: "
                            + cells[5]);
        }
        args[args.length - 1] = out2.toString();
        RegionProvenanceSpike.main(args);
        Assert.assertEquals(Files.readAllBytes(out2.resolve("regions.tsv")),
                Files.readAllBytes(out1.resolve("regions.tsv")),
                "two runs of the same command line write byte-identical region tables");
        Assert.assertEquals(Files.readAllBytes(out2.resolve("classes.tsv")),
                Files.readAllBytes(out1.resolve("classes.tsv")),
                "two runs of the same command line write byte-identical class tables");
        Assert.assertEquals(Files.readAllBytes(out2.resolve("metrics.txt")),
                Files.readAllBytes(out1.resolve("metrics.txt")),
                "two runs of the same command line write byte-identical metrics");
        System.out.println("== region spike: the limited run of " + LIMIT
                + " classes per pool took " + millis + " ms");
    }
}
