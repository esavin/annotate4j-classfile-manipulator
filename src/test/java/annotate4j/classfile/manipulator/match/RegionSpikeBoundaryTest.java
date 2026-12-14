package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.manipulator.handler.KnownMatch;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The report-only boundary of the method-region provenance spike (stage 6, task 6.4a):
 * the spike reads jars, writes its own report into its own directory and touches nothing
 * else — a region match of the spike gives a {@code DIRECT} row of the spike report and
 * not a single change of the matcher. The proof runs the dataset pipeline of the default
 * options before and after the spike over one synthetic mini fixture (a renamed copy of
 * a donor class whose body the spike must explain) and requires the two match reports
 * byte-identical, the spike report holding the {@code DIRECT} region row, and the spike
 * having written only into its own output directory.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class RegionSpikeBoundaryTest {

    private static final String WIDGET = """
            package lib.wd;

            public class Widget {
                public int spin(int n) {
                    int s = 7;
                    for (int i = 0; i < n; i++) {
                        s += i * 3 - (s % 7);
                        if (s > 1000) {
                            s -= 99;
                        }
                    }
                    return s;
                }

                public String tag() {
                    return "widget-" + spin(3) + "-" + spin(11);
                }
            }
            """;

    private Path baseJar;
    private Path inputJar;
    private Path classes;

    @BeforeClass
    public void buildTheFixtures() throws Exception {
        Map<String, String> base = new LinkedHashMap<>();
        base.put("lib/wd/Widget.java", WIDGET);
        fillers(base);
        baseJar = JarFixtures.jar()
                .addAll(JarFixtures.classFiles(ClassFileFixtures.compileDirectory(base, "--release", "8")))
                .write(Files.createTempDirectory("region-spike-boundary").resolve("lib-base.jar"));

        // the input: a renamed copy of the donor class — the same bodies under another name
        Map<String, String> input = new LinkedHashMap<>();
        input.put("x/a.java", WIDGET.replace("lib.wd", "x").replace("Widget", "a"));
        classes = ClassFileFixtures.compileDirectory(input, "--release", "8");
        inputJar = JarFixtures.jar()
                .addAll(JarFixtures.classFiles(classes))
                .write(Files.createTempDirectory("region-spike-boundary").resolve("input.jar"));
    }

    /** A region match of the spike is a row of the spike report and nothing else. */
    public void theSpikeWritesItsReportAndLeavesTheMatchUntouched() throws Exception {
        Path work = Files.createTempDirectory("region-spike-boundary-run");
        Path before = work.resolve("match-before.tsv");
        Path after = work.resolve("match-after.tsv");
        Run first = run("--known", baseJar.toString(), "--report", before.toString(),
                inputJar.toString());
        Assert.assertEquals(first.exitCode, 0, "the match over the fixture exits green");

        Path out = work.resolve("spike-out");
        Path list = work.resolve("classes.txt");
        Files.writeString(list, "x/a\n", StandardCharsets.UTF_8);
        RegionProvenanceSpike.main(new String[] {
                "--input", inputJar.toString(),
                "--known", baseJar.toString(),
                "--classes", list.toString(),
                "--out", out.toString()});
        Assert.assertTrue(Files.isRegularFile(out.resolve("regions.tsv")),
                "the spike wrote its region report");
        Assert.assertTrue(Files.isRegularFile(out.resolve("classes.tsv")),
                "the spike wrote its class report");
        Assert.assertTrue(Files.isRegularFile(out.resolve("metrics.txt")),
                "the spike wrote its metrics");
        String regions = Files.readString(out.resolve("regions.tsv"), StandardCharsets.UTF_8);
        Assert.assertTrue(regions.contains("\tDIRECT\t"),
                "the renamed copy of the donor explains as a DIRECT region row:\n" + regions);

        Run second = run("--known", baseJar.toString(), "--report", after.toString(),
                inputJar.toString());
        Assert.assertEquals(second.exitCode, 0, "the match after the spike exits green");
        Assert.assertEquals(Files.readAllBytes(after), Files.readAllBytes(before),
                "the default match run is byte-identical before and after the spike: "
                        + "the spike report is report-only");

        // the spike wrote nothing outside its own output directory
        try (var walk = Files.walk(work)) {
            long stray = walk.filter(p -> !p.startsWith(out) && !p.equals(before)
                    && !p.equals(after) && !p.equals(list) && Files.isRegularFile(p)).count();
            Assert.assertEquals(stray, 0L,
                    "the spike created no file outside its own output directory");
        }
    }

    private record Run(int exitCode, String summary) {
    }

    private static Run run(String... args) throws IOException {
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(args, new PrintStream(sink, true, StandardCharsets.UTF_8));
        return new Run(exitCode, sink.toString(StandardCharsets.UTF_8));
    }

    private static void fillers(Map<String, String> into) {
        for (int i = 1; i <= 24; i++) {
            into.put("lib/fill/F" + i + ".java", """
                    package lib.fill;

                    public class F%d {
                        public String t() {
                            return "fill-%d";
                        }
                    }
                    """.formatted(i, i));
        }
    }
}
