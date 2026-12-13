package annotate4j.classfile.manipulator.handler;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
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
import java.util.List;
import java.util.Map;

/**
 * The known-class match handler (stage 3, task 3.3): the default mode really matches —
 * the base is built from {@code --known}/{@code --known-app}, the input is fingerprinted,
 * the matcher of the stage 3 runs and the report of {@code MatchReport} lands on disk —
 * while the command line still rejects what it cannot run (exit 2) and the evaluation
 * modes fail the run when the acceptance gates fail (exit 1). Pinned on synthetic bases:
 * the TSV row of a decided class with its numbers, the class outside the base with the
 * code of the rule that fired, the byte-identical reports of two runs, the
 * {@code --rule} overrides that change the outcome, the truth columns of
 * {@code --expect-mapping} and the deterministic report.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class KnownMatchTest {

    /** The mapping of the accept scenario: two originals of the application base. */
    private static final String ACCEPT_MAPPING = String.join("\n",
            "app.one.One -> obf.one.One:",
            "app.two.Two -> obf.two.Two:",
            "");

    /** The mapping the evaluation mode reads without matching anything. */
    private static final String MAPPING = String.join("\n",
            "app.one.One -> a.a:",
            "app.two.Two -> a.b:",
            "lib.many.Many -> a.c:",
            "lib.many.Many2 -> a.c:",
            "");

    /** A report the evaluation mode reads without matching anything. */
    private static final String REPORT = String.join("\n",
            "obf\tverdict\tkind\tnames\tcategory\ttruth_verdict\tstats\ttruth",
            "a/a\tLIBRARY\tfull\tapp/one/One\t2\tAPP\t0,90/0,80/5/1\t[]",
            "a/b\tLIBRARY\tfull\tapp/two/Two\t2\tAPP\t0,80/0,70/4/1\t[]",
            "a/c\tLIBRARY\tfull\tlib/many/Many\t3\tLIBRARY\t0,70/0,60/3/1\t[]",
            "");

    /** The library class the input Greeter explains. */
    private static final String GREETER = """
            package lib.greeter;

            public class Greeter {
                public String hello() {
                    return "greeter-hello";
                }

                public String bye() {
                    return "greeter-bye";
                }
            }
            """;

    /** The holder of the string the recall test needs. */
    private static final String RC_ONE = """
            package lib.rc;

            public class RcOne {
                public String t() {
                    return "rc-one";
                }
            }
            """;

    /** The input class that matches the library Greeter. */
    private static final String GREETER_LIKE = GREETER.replace("lib.greeter", "a");

    /** The input class that explains only half of the RcOne string pair. */
    private static final String RC_LIKE = """
            package a;

            public class RcLike {
                public String one() {
                    return "rc-one";
                }

                public String two() {
                    return "rc-two";
                }
            }
            """;

    /** The internal superclass that keeps the tokens of Stranger out of the base. */
    private static final String BASE_CLASS = """
            package a;

            public class Base {
            }
            """;

    /** The class outside the base: every token misses the base, no posting names a candidate. */
    private static final String STRANGER = """
            package a;

            public class Stranger extends Base {
                public Stranger(int seed) {
                }

                public int mark() {
                    return "str-one".length();
                }

                public int tail() {
                    return "str-two".length();
                }
            }
            """;

    /** The application original the obfuscated One explains. */
    private static final String ONE_ORIG = """
            package app.one;

            public class One {
                public String first() {
                    return "one-one";
                }

                public String second() {
                    return "one-two";
                }
            }
            """;

    private static final String TWO_ORIG = """
            package app.two;

            public class Two {
                public String first() {
                    return "two-one";
                }

                public String second() {
                    return "two-two";
                }
            }
            """;

    private static Path libBase;
    private static Path appBase;
    private static Path matchInput;
    private static Path obfInput;

    @BeforeClass
    public void buildTheFixtures() throws Exception {
        Map<String, String> lib = new LinkedHashMap<>();
        lib.put("lib/greeter/Greeter.java", GREETER);
        for (int i = 1; i <= 24; i++) {
            lib.put("lib/fill/F" + i + ".java", """
                    package lib.fill;

                    public class F%d {
                        public String t() {
                            return "fill-%d";
                        }
                    }
                    """.formatted(i, i));
        }
        lib.put("lib/rc/RcOne.java", RC_ONE);
        libBase = jarOf(ClassFileFixtures.compileDirectory(lib, "--release", "8"), "lib-base.jar");

        Map<String, String> app = new LinkedHashMap<>();
        app.put("app/one/One.java", ONE_ORIG);
        app.put("app/two/Two.java", TWO_ORIG);
        appBase = jarOf(ClassFileFixtures.compileDirectory(app, "--release", "8"), "app-base.jar");

        Map<String, String> match = new LinkedHashMap<>();
        match.put("a/Base.java", BASE_CLASS);
        match.put("a/Greeter.java", GREETER_LIKE);
        match.put("a/RcLike.java", RC_LIKE);
        match.put("a/Stranger.java", STRANGER);
        matchInput = jarOf(ClassFileFixtures.compileDirectory(match, "--release", "8"), "match-input.jar");

        Map<String, String> obf = new LinkedHashMap<>();
        obf.put("obf/one/One.java", ONE_ORIG.replace("app.one", "obf.one"));
        obf.put("obf/two/Two.java", TWO_ORIG.replace("app.two", "obf.two"));
        obfInput = jarOf(ClassFileFixtures.compileDirectory(obf, "--release", "8"), "obf-input.jar");
    }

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
            Assert.assertTrue(line.contains("\tUNKNOWN\tnone\t"), line);
            Assert.assertTrue(line.contains("M-WEAK-EVIDENCE"),
                    "an empty base explains nothing: the weak-evidence rule names it: " + line);
        }
        Assert.assertFalse(out.toString(StandardCharsets.UTF_8).contains("M-NOT-BUILT"),
                "the skeleton code is gone from the summary");
        Assert.assertFalse(Files.readString(report, StandardCharsets.UTF_8).contains("M-NOT-BUILT"),
                "the skeleton code is gone from the report");
    }

    public void theReportCarriesTheVerdictTheNameAndTheNumbers() throws Exception {
        Path report = Files.createTempDirectory("known-match").resolve("match-report.tsv");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", libBase.toString(), "--report", report.toString(), matchInput.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        Assert.assertEquals(exitCode, 0);
        List<String> lines = Files.readAllLines(report, StandardCharsets.UTF_8);
        Assert.assertTrue(lines.contains("a/Greeter\tLIBRARY\tfull\tlib/greeter/Greeter\t\t\t1,00/1,00/2/1\t"),
                "the decided row with its verdict, name and numbers: " + lines);
        Assert.assertTrue(out.toString(StandardCharsets.UTF_8)
                        .contains("rules: minEvidence=5;minR=0.60;minP=0.00;minRare=2;gap=0.15"),
                "the summary spells the effective options: " + out);
    }

    public void aClassOutsideTheBaseStaysUnknownWithItsCode() throws Exception {
        Path report = Files.createTempDirectory("known-match").resolve("match-report.tsv");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", libBase.toString(), "--report", report.toString(), matchInput.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        Assert.assertEquals(exitCode, 0);
        List<String> lines = Files.readAllLines(report, StandardCharsets.UTF_8);
        Assert.assertTrue(lines.contains("a/Stranger\tUNKNOWN\tnone\t\t\t\tM-NO-CANDIDATE\t"),
                "no posting names a candidate: the rule names the unknown: " + lines);
        Assert.assertTrue(out.toString(StandardCharsets.UTF_8).contains("problems: M-NO-CANDIDATE 1"),
                "the summary counts the reasons: " + out);
    }

    public void theSameCommandLineWritesTheSameReport() throws Exception {
        Path first = Files.createTempDirectory("known-match").resolve("first.tsv");
        Path second = Files.createTempDirectory("known-match").resolve("second.tsv");
        PrintStream sink = new PrintStream(OutputStreamNull.INSTANCE);
        new KnownMatch().run(new String[]{"--known", libBase.toString(),
                "--report", first.toString(), matchInput.toString()}, sink);
        new KnownMatch().run(new String[]{"--known", libBase.toString(),
                "--report", second.toString(), matchInput.toString()}, sink);
        Assert.assertEquals(Files.readAllBytes(first), Files.readAllBytes(second),
                "two runs of one input and one base give byte-identical reports");
    }

    public void theRuleOverridesChangeTheOutcome() throws Exception {
        Path plain = Files.createTempDirectory("known-match").resolve("plain.tsv");
        new KnownMatch().run(new String[]{"--known", libBase.toString(),
                "--report", plain.toString(), matchInput.toString()},
                new PrintStream(OutputStreamNull.INSTANCE));
        Assert.assertTrue(Files.readAllLines(plain, StandardCharsets.UTF_8)
                        .contains("a/RcLike\tUNKNOWN\tnone\t\t\t\tM-RECALL 0,50/1,00/1/0\t"),
                "the safe default holds the half-explained class back: "
                        + Files.readAllLines(plain, StandardCharsets.UTF_8));
        Path tuned = Files.createTempDirectory("known-match").resolve("tuned.tsv");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", libBase.toString(), "--rule", "minR=0.05;minRare=1",
                "--report", tuned.toString(), matchInput.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        Assert.assertEquals(exitCode, 0);
        Assert.assertTrue(Files.readAllLines(tuned, StandardCharsets.UTF_8)
                        .contains("a/RcLike\tLIBRARY\tfull\tlib/rc/RcOne\t\t\t0,50/1,00/1/1\t"),
                "the loose profile carries the class over: "
                        + Files.readAllLines(tuned, StandardCharsets.UTF_8));
        Assert.assertTrue(out.toString(StandardCharsets.UTF_8).contains("minR=0.05")
                        && out.toString(StandardCharsets.UTF_8).contains("minRare=1"),
                "the summary spells the overrides: " + out);
    }

    public void theWave2RuleMarksTheHeldBackClassLikelyLibrary() throws Exception {
        // the experimental wave of the task 4.4, off by default: the same command line
        // with --rule wave2=true re-decides the class the safe thresholds held back and
        // marks it LIKELY_LIBRARY — no name, no kind=full, and the summary carries the
        // count on its own line; without the key the row stays UNKNOWN (pinned above)
        Path plain = Files.createTempDirectory("known-match").resolve("plain.tsv");
        new KnownMatch().run(new String[]{"--known", libBase.toString(),
                "--report", plain.toString(), matchInput.toString()},
                new PrintStream(OutputStreamNull.INSTANCE));
        Assert.assertFalse(Files.readString(plain, StandardCharsets.UTF_8)
                        .contains("LIKELY_LIBRARY"),
                "the default run gives no LIKELY_LIBRARY anywhere");
        Path waved = Files.createTempDirectory("known-match").resolve("waved.tsv");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", libBase.toString(), "--rule", "wave2=true",
                "--report", waved.toString(), matchInput.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        Assert.assertEquals(exitCode, 0);
        List<String> lines = Files.readAllLines(waved, StandardCharsets.UTF_8);
        Assert.assertTrue(lines.contains("a/RcLike\tLIKELY_LIBRARY\tverdict\t\t\t\t0,50/1,00/1/1\t"),
                "the wave verdict with its numbers and no name: " + lines);
        Assert.assertEquals(lines.stream().filter(line -> line.contains("a/Greeter")).findFirst()
                        .orElse(""),
                "a/Greeter\tLIBRARY\tfull\tlib/greeter/Greeter\t\t\t1,00/1,00/2/1\t",
                "the pass decision of the neighbour is untouched");
        String summary = out.toString(StandardCharsets.UTF_8);
        Assert.assertTrue(summary.contains("wave2=true"), "the rules line spells the key: " + summary);
        Assert.assertTrue(summary.contains("wave2: 1 LIKELY_LIBRARY"),
                "the summary publishes the wave count on its own line: " + summary);
    }

    public void expectMappingEvaluatesTheOwnReport() throws Exception {
        Path report = Files.createTempDirectory("known-match").resolve("match-report.tsv");
        Path mapping = Files.createTempDirectory("known-match").resolve("mapping.txt");
        Files.writeString(mapping, ACCEPT_MAPPING, StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", libBase.toString(), "--known-app", appBase.toString(),
                "--report", report.toString(), "--mapping", mapping.toString(),
                "--expect-mapping", obfInput.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        Assert.assertEquals(exitCode, 0, "both classes land on their APP truth: " + out);
        Assert.assertTrue(out.toString(StandardCharsets.UTF_8)
                        .contains("truth kinds: LIBRARY 0, APP 2, VENDORED 0"),
                "the evaluation of the real run names the truth kinds: " + out);
        Assert.assertTrue(out.toString(StandardCharsets.UTF_8).endsWith("RESULT: OK\n"));
        List<String> lines = Files.readAllLines(report, StandardCharsets.UTF_8);
        Assert.assertTrue(lines.contains("obf/one/One\tAPP\tfull\tapp/one/One\t2\tAPP\t1,00/1,00/2/1\t[app/one/One]"),
                "the full row of the real match: " + lines);
    }

    public void theTruthColumnsFillWhenTheMappingIsGiven() throws Exception {
        Path report = Files.createTempDirectory("known-match").resolve("match-report.tsv");
        Path mapping = Files.createTempDirectory("known-match").resolve("mapping.txt");
        Files.writeString(mapping, ACCEPT_MAPPING, StandardCharsets.UTF_8);
        new KnownMatch().run(new String[]{
                "--known", libBase.toString(), "--known-app", appBase.toString(),
                "--report", report.toString(), "--mapping", mapping.toString(), obfInput.toString()},
                new PrintStream(OutputStreamNull.INSTANCE));
        List<String> lines = Files.readAllLines(report, StandardCharsets.UTF_8);
        Assert.assertTrue(lines.contains("obf/one/One\tAPP\tfull\tapp/one/One\t2\tAPP\t1,00/1,00/2/1\t[app/one/One]"),
                "the truth columns of the mapping: category, verdict and contributors: " + lines);
    }

    public void theCommandLineRejectsWhatItCannotRun() throws Exception {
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
        Assert.assertThrows(IllegalArgumentException.class,
                () -> new KnownMatch().run(new String[]{"--rule", "nope=1", inputJar().toString()},
                        new PrintStream(OutputStreamNull.INSTANCE)));
        Assert.assertThrows(IllegalArgumentException.class,
                () -> new KnownMatch().run(new String[]{"--rule", "minR=x", inputJar().toString()},
                        new PrintStream(OutputStreamNull.INSTANCE)));
    }

    public void thePlatformOptionIsRecordedInTheSummary() throws Exception {
        Path input = inputJar();
        Path classes = ClassFileFixtures.compileDirectory(Map.of(
                "android/view/View.java", """
                        package android.view;

                        public class View {
                            public int id() {
                                return 1;
                            }
                        }
                        """), "--release", "8");
        Path platform = JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(Files.createTempDirectory("known-match").resolve("android.jar"));
        Path report = Files.createTempDirectory("known-match").resolve("match-report.tsv");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--report", report.toString(), "--platform", platform.toString(), input.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        Assert.assertEquals(exitCode, 0);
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

    /** A small input jar: three classes a run without a base marks UNKNOWN. */
    private static Path inputJar() throws IOException {
        Path classes = ClassFileFixtures.compileDirectory(java.util.Map.of(
                "p/Sample.java", "package p;\npublic class Sample { public int one() { return 1; } }\n",
                "p/Other.java", "package p;\npublic class Other { public String two() { return \"2\"; } }\n",
                "p/Third.java", "package p;\nfinal class Third { int three() { return 3; } }\n"),
                "--release", "8");
        return jarOf(classes, "input.jar");
    }

    /** The application base of the mapping: the entries name the application classes. */
    private static Path appBaseJar() throws IOException {
        return JarFixtures.jar()
                .add(JarFixtures.file("app/one/One.class", new byte[]{(byte) 0xCA, (byte) 0xFE, 0, 0}))
                .add(JarFixtures.file("app/two/Two.class", new byte[]{(byte) 0xCA, (byte) 0xFE, 0, 1}))
                .write(Files.createTempDirectory("known-match").resolve("app-entries.jar"));
    }

    /** A jar over one compiled directory. */
    private static Path jarOf(Path classes, String name) throws IOException {
        return JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(Files.createTempDirectory("known-match").resolve(name));
    }

    /** An output stream that forgets: for the runs a test does not read. */
    private static final class OutputStreamNull extends java.io.OutputStream {
        static final OutputStreamNull INSTANCE = new OutputStreamNull();

        @Override
        public void write(int b) {
        }
    }
}
