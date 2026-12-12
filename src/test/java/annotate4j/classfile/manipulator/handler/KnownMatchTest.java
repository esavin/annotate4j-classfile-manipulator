package annotate4j.classfile.manipulator.handler;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * The skeleton of the known-class match handler (stage 1, task 1.4): the command line
 * rejects what it cannot run (exit 2), the run marks every class UNKNOWN and ends with
 * {@code RESULT: OK} (exit 0), the same command line twice writes the same report, and
 * the evaluation mode fails the run when the acceptance gates of the plan fail (exit 1).
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class KnownMatchTest {

    private static final String MAPPING = String.join("\n",
            "app.one.One -> a.a:",
            "app.two.Two -> a.b:",
            "lib.many.Many -> a.c:",
            "lib.many.Many2 -> a.c:",
            "");

    private static final String REPORT = String.join("\n",
            "obf\tverdict\tkind\tnames\tcategory\ttruth_verdict\tstats\ttruth",
            "a/a\tLIBRARY\tfull\tapp/one/One\t2\tAPP\t0,90/0,80/5/1\t[]",
            "a/b\tLIBRARY\tfull\tapp/two/Two\t2\tAPP\t0,80/0,70/4/1\t[]",
            "a/c\tLIBRARY\tfull\tlib/many/Many\t3\tLIBRARY\t0,70/0,60/3/1\t[]",
            "");

    public void aRunWithoutABaseMarksEveryClassUnknown() throws Exception {
        Path input = inputJar();
        Path report = Files.createTempDirectory("known-match").resolve("match-report.tsv");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--report", report.toString(), input.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        Assert.assertEquals(exitCode, 0, "ordinary UNKNOWN verdicts are fine");
        Assert.assertTrue(out.toString(StandardCharsets.UTF_8).endsWith("RESULT: OK\n"),
                out.toString(StandardCharsets.UTF_8));
        List<String> lines = Files.readAllLines(report, StandardCharsets.UTF_8);
        Assert.assertEquals(lines.get(0), "obf\tverdict\tkind\tnames\tcategory\ttruth_verdict\tstats\ttruth");
        Assert.assertEquals(lines.size() - 1, 3, "every class of the input is one row");
        for (String line : lines.subList(1, lines.size())) {
            Assert.assertTrue(line.contains("\tUNKNOWN\tverdict\t"), line);
            Assert.assertTrue(line.contains("M-NOT-BUILT"), line);
        }
    }

    public void theSameCommandLineWritesTheSameReport() throws Exception {
        Path input = inputJar();
        Path first = Files.createTempDirectory("known-match").resolve("first.tsv");
        Path second = Files.createTempDirectory("known-match").resolve("second.tsv");
        PrintStream sink = new PrintStream(OutputStreamNull.INSTANCE);
        new KnownMatch().run(new String[]{"--report", first.toString(), input.toString()}, sink);
        new KnownMatch().run(new String[]{"--report", second.toString(), input.toString()}, sink);
        Assert.assertEquals(Files.readAllBytes(first), Files.readAllBytes(second),
                "two runs of one input give byte-identical reports");
    }

    public void theCommandLineRejectsWhatItCannotRun() {
        Assert.assertThrows(IllegalArgumentException.class,
                () -> new KnownMatch().run(new String[0], new PrintStream(OutputStreamNull.INSTANCE)));
        Assert.assertThrows(IllegalArgumentException.class,
                () -> new KnownMatch().run(new String[]{"--nope", "x"}, new PrintStream(OutputStreamNull.INSTANCE)));
        Assert.assertThrows(IllegalArgumentException.class,
                () -> new KnownMatch().run(new String[]{"--expect-mapping", inputJar().toString()},
                        new PrintStream(OutputStreamNull.INSTANCE)));
        Assert.assertThrows(IllegalArgumentException.class,
                () -> new KnownMatch().run(new String[]{"--evaluate", "/nonexistent/report.tsv",
                        "--mapping", "/nonexistent/mapping.txt"}, new PrintStream(OutputStreamNull.INSTANCE)));
    }

    public void thePlatformOptionIsRecordedInTheSummary() throws Exception {
        Path input = inputJar();
        Path platform = JarFixtures.jar()
                .add(JarFixtures.file("android/view/View.class", new byte[]{(byte) 0xCA, (byte) 0xFE, 0, 0}))
                .write(Files.createTempDirectory("known-match").resolve("android.jar"));
        Path report = Files.createTempDirectory("known-match").resolve("match-report.tsv");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--report", report.toString(), "--platform", platform.toString(), input.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        Assert.assertEquals(exitCode, 0, "the platform of the run is fine for the skeleton");
        Assert.assertTrue(out.toString(StandardCharsets.UTF_8).contains("platform: " + platform),
                "the effective options name the platform: " + out.toString(StandardCharsets.UTF_8));
    }

    public void theRunWithoutAPlatformRecordsNoPlatform() throws Exception {
        Path input = inputJar();
        Path report = Files.createTempDirectory("known-match").resolve("match-report.tsv");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--report", report.toString(), input.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        Assert.assertEquals(exitCode, 0);
        Assert.assertFalse(out.toString(StandardCharsets.UTF_8).contains("platform:"),
                "without --platform the summary names no platform: " + out.toString(StandardCharsets.UTF_8));
    }

    public void expectMappingEvaluatesTheOwnReport() throws Exception {
        Path input = inputJar();
        Path report = Files.createTempDirectory("known-match").resolve("match-report.tsv");
        Path mapping = Files.createTempDirectory("known-match").resolve("mapping.txt");
        Files.writeString(mapping, MAPPING, StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--report", report.toString(), "--mapping", mapping.toString(),
                "--expect-mapping", "--known-app", input.toString(), input.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        Assert.assertEquals(exitCode, 0,
                "the skeleton has no false verdicts, so the hard gates pass");
        Assert.assertTrue(out.toString(StandardCharsets.UTF_8).contains("truth kinds:"),
                "the evaluation is part of the summary");
        Assert.assertTrue(out.toString(StandardCharsets.UTF_8).endsWith("RESULT: OK\n"));
    }

    public void evaluateModeFailsTheRunWhenTheGatesFail() throws Exception {
        Path report = Files.createTempDirectory("known-match").resolve("report.tsv");
        Path mapping = Files.createTempDirectory("known-match").resolve("mapping.txt");
        Files.writeString(report, REPORT, StandardCharsets.UTF_8);
        Files.writeString(mapping, MAPPING, StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--evaluate", report.toString(), "--mapping", mapping.toString(),
                "--known-app", appBaseJar().toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        Assert.assertEquals(exitCode, 1, "two false LIBRARY on two application classes: past the gate");
        Assert.assertTrue(out.toString(StandardCharsets.UTF_8).endsWith("RESULT: FAILURES=1\n"),
                out.toString(StandardCharsets.UTF_8));
    }

    public void evaluateModePassesAGreenReport() throws Exception {
        Path report = Files.createTempDirectory("known-match").resolve("report.tsv");
        Path mapping = Files.createTempDirectory("known-match").resolve("mapping.txt");
        // the same rows with the verdicts the truth names: APP on app truth, LIBRARY on lib
        String green = String.join("\n",
                "obf\tverdict\tkind\tnames\tcategory\ttruth_verdict\tstats\ttruth",
                "a/a\tAPP\tfull\tapp/one/One\t2\tAPP\t0,90/0,80/5/1\t[]",
                "a/b\tAPP\tfull\tapp/two/Two\t2\tAPP\t0,80/0,70/4/1\t[]",
                "a/c\tLIBRARY\tfull\tlib/many/Many\t3\tLIBRARY\t0,70/0,60/3/1\t[]",
                "");
        Files.writeString(report, green, StandardCharsets.UTF_8);
        Files.writeString(mapping, MAPPING, StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--evaluate", report.toString(), "--mapping", mapping.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        Assert.assertEquals(exitCode, 0);
        Assert.assertTrue(out.toString(StandardCharsets.UTF_8).endsWith("RESULT: OK\n"));
    }

    // ---------------------------------------------------------------- helpers

    /** A small input jar: three classes the skeleton marks UNKNOWN. */
    private static Path inputJar() throws IOException {
        Path classes = ClassFileFixtures.compileDirectory(java.util.Map.of(
                "p/Sample.java", "package p;\npublic class Sample { public int one() { return 1; } }\n",
                "p/Other.java", "package p;\npublic class Other { public String two() { return \"2\"; } }\n",
                "p/Third.java", "package p;\nfinal class Third { int three() { return 3; } }\n"),
                "--release", "8");
        return JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(Files.createTempDirectory("known-match").resolve("input.jar"));
    }

    /** The application base of the mapping: the entries name the application classes. */
    private static Path appBaseJar() throws IOException {
        return JarFixtures.jar()
                .add(JarFixtures.file("app/one/One.class", new byte[]{(byte) 0xCA, (byte) 0xFE, 0, 0}))
                .add(JarFixtures.file("app/two/Two.class", new byte[]{(byte) 0xCA, (byte) 0xFE, 0, 1}))
                .write(Files.createTempDirectory("known-match").resolve("app-base.jar"));
    }

    /** An output stream that forgets: for the runs a test does not read. */
    private static final class OutputStreamNull extends java.io.OutputStream {
        static final OutputStreamNull INSTANCE = new OutputStreamNull();

        @Override
        public void write(int b) {
        }
    }
}
