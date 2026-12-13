package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.manipulator.handler.KnownMatch;
import annotate4j.classfile.tests.corpus.LoaderWarnings;
import com.android.tools.r8.CompilationFailedException;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The end-to-end run of the task 5.3 on the R8 fixtures (the fixture half of the
 * acceptance, no bench dataset needed): the obfuscated jar of the renaming profile is
 * matched, renamed and written with {@code --rename}, the mapping of the applied class
 * renames is written with {@code --mapping-out} and read back by the independent
 * consumer {@code MappingFile.parse}, and the jar is split with {@code --split} into
 * {@code library.jar} and {@code rest.jar} by the executable verdicts of the same run —
 * the classes of the LIBRARY rows in the library part under their renamed paths, the
 * rest in the other part. The counts are read from the run's own report, not pinned
 * here: the pins of the fixture acceptance belong to the task 5.5.
 *
 * @author Eugene Savin
 */
@Test(groups = "r8-fixtures")
public class KnownMatchSplitAcceptanceTest {

    private Path report;
    private Path applyReport;
    private Path mappingOut;
    private Path out;
    private Path split;
    private String summary;
    private int exitCode;

    @BeforeClass
    public void runThePipeline() throws Exception {
        Map<String, String> sources = fixtureAppSources();
        Path classes = ClassFileFixtures.compileDirectory(sources, "--release", "8");
        Path work = Files.createTempDirectory("known-match-split-acceptance");
        Path base = JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(work.resolve("fixture-original.jar"));
        Path dir = Files.createDirectories(work.resolve("renaming"));
        R8Fixtures.Result obfuscated = obfuscate(dir);
        this.report = dir.resolve("match-report.tsv");
        this.applyReport = dir.resolve("match-report-apply.tsv");
        this.mappingOut = dir.resolve("mapping-out.txt");
        this.out = dir.resolve("restored.jar");
        this.split = Files.createDirectory(work.resolve("split"));
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        this.exitCode = run(new String[]{
                "--known-app", base.toString(),
                "--mapping", obfuscated.mapping().toString(), "--expect-mapping",
                "--report", report.toString(), "--rename", out.toString(),
                "--mapping-out", mappingOut.toString(), "--split", split.toString(),
                obfuscated.jar().toString()},
                new PrintStream(sink, true, StandardCharsets.UTF_8));
        this.summary = sink.toString(StandardCharsets.UTF_8);
    }

    public void thePipelineRunsGreenEndToEnd() throws Exception {
        Assert.assertEquals(exitCode, 0, summary);
        Assert.assertTrue(summary.endsWith("RESULT: OK\n"), summary);
        Assert.assertTrue(summary.contains("publish: " + out), summary);
        Assert.assertTrue(Files.exists(out), "the destination is published");
        Assert.assertTrue(Files.exists(split.resolve("library.jar")), "the library part is written");
        Assert.assertTrue(Files.exists(split.resolve("rest.jar")), "the rest part is written");
        Assert.assertTrue(summary.contains("split: library "), "the split line is in the summary: "
                + summary);
        Assert.assertTrue(summary.contains("split verdicts: "), "the census is in the summary: "
                + summary);
    }

    public void theMappingOutPairsEveryAppliedRow() throws Exception {
        MappingFile mapping = MappingFile.parse(mappingOut);
        List<String> rows = Files.readAllLines(applyReport, StandardCharsets.UTF_8);
        int renamed = 0;
        for (String row : rows.subList(1, rows.size())) {
            String[] cells = row.split("\t", -1);
            if (cells[1].equals("RENAMED")) {
                renamed++;
                // the parse keys the class by the obfuscated side of its line, the
                // direction of the format: the pairing reads originals(obf)
                Assert.assertTrue(mapping.originals(cells[0]).contains(cells[2]),
                        "the independent consumer pairs " + cells[2] + " with " + cells[0]);
            }
        }
        Assert.assertTrue(renamed > 0, "the fixture renames something: " + rows);
        Assert.assertEquals(mapping.classes().size(), renamed,
                "the mapping out holds exactly the applied class renames");
        // the raw lines of the file: the direction restored -> obfuscated, the names
        // dotted, every line ending with the colon of the class line
        for (String line : Files.readAllLines(mappingOut, StandardCharsets.UTF_8)) {
            Assert.assertTrue(line.matches("[^/\\s]+ -> [^/\\s]+:"), line);
        }
    }

    public void thePartsSplitByTheVerdictsOfTheRun() throws Exception {
        Map<String, String> verdicts = new TreeMap<>();
        Map<String, String> newNames = new TreeMap<>();
        for (String line : Files.readAllLines(report, StandardCharsets.UTF_8)) {
            String[] cells = line.split("\t", -1);
            if (cells.length >= 3 && !cells[0].equals("obf")) {
                verdicts.put(cells[0], cells[1]);
            }
        }
        for (String row : Files.readAllLines(applyReport, StandardCharsets.UTF_8)) {
            String[] cells = row.split("\t", -1);
            if (cells.length == 4 && cells[1].equals("RENAMED")) {
                newNames.put(cells[0], cells[2]);
            }
        }
        // the run is matched against the application base alone: every verdict is APP or
        // UNKNOWN, no LIBRARY row exists, and the library part is the empty jar the plan
        // writes anyway (the reading 7 of the stage file) — the LIBRARY routing of the
        // split is pinned on the synthetic fixtures of the ordinary build
        Set<String> expectedLibrary = new TreeSet<>();
        Set<String> expectedRest = new TreeSet<>();
        for (Map.Entry<String, String> verdict : verdicts.entrySet()) {
            String path = newNames.getOrDefault(verdict.getKey(), verdict.getKey()) + ".class";
            (verdict.getValue().equals("LIBRARY") ? expectedLibrary : expectedRest).add(path);
        }
        Assert.assertTrue(expectedLibrary.isEmpty(), "the fixture run holds no LIBRARY verdicts");
        Assert.assertFalse(expectedRest.isEmpty(), "the fixture holds decided classes");
        Map<String, byte[]> library = unpacked(split.resolve("library.jar"));
        Map<String, byte[]> rest = unpacked(split.resolve("rest.jar"));
        Assert.assertTrue(library.isEmpty(), "the library part is the written empty jar: " + library);
        Assert.assertEquals(rest.keySet(), expectedRest,
                "the rest part holds every class under its own path");
        Assert.assertTrue(summary.contains("split: library 0 entries / 0 classes"),
                "the empty part is counted in the summary: " + summary);
        // the bytes of a renamed class are the renamed bytes of the published jar
        Map<String, byte[]> published = unpacked(out);
        for (Map.Entry<String, byte[]> entry : rest.entrySet()) {
            Assert.assertTrue(Arrays.equals(entry.getValue(), published.get(entry.getKey())),
                    entry.getKey() + " carries the renamed bytes of the published jar");
        }
        for (String part : List.of("library.jar", "rest.jar")) {
            for (String path : unpacked(split.resolve(part)).keySet()) {
                Assert.assertFalse(path.endsWith(".SF") || path.endsWith(".RSA")
                                || path.endsWith(".DSA") || path.endsWith(".EC"),
                        "no signature entry is carried into a part: " + path);
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private static Map<String, byte[]> unpacked(Path jar) throws IOException {
        Map<String, byte[]> out = new TreeMap<>();
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (ZipEntry entry : List.copyOf(java.util.Collections.list(zip.entries()))) {
                if (!entry.isDirectory()) {
                    try (var in = zip.getInputStream(entry)) {
                        out.put(entry.getName(), in.readAllBytes());
                    }
                }
            }
        }
        return out;
    }

    private static int run(String[] args, PrintStream out) throws IOException {
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            return new KnownMatch().run(args, out);
        }
    }

    private R8Fixtures.Result obfuscate(Path dir) throws Exception {
        try {
            return R8Fixtures.obfuscate(R8Fixtures.Profile.RENAME_ONLY, dir);
        } catch (CompilationFailedException e) {
            throw new IllegalStateException("the R8 run of the profile RENAME_ONLY failed", e);
        }
    }

    /** The fixture application of stage 1, from the test resources. */
    private static Map<String, String> fixtureAppSources() throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        List<String> names = List.of(
                "com/example/fixture/Greeter.java",
                "com/example/fixture/Greeters.java",
                "com/example/fixture/Shape.java",
                "com/example/fixture/Circle.java",
                "com/example/fixture/Rect.java",
                "com/example/fixture/Branches.java",
                "com/example/fixture/Strings.java",
                "com/example/fixture/Lambdas.java",
                "com/example/fixture/Main.java",
                "com/example/fixture/Unused.java");
        for (String name : names) {
            try (java.io.InputStream in =
                         KnownMatchSplitAcceptanceTest.class.getResourceAsStream("/match/fixture-app/" + name)) {
                if (in == null) {
                    throw new IOException("the fixture source " + name + " is not on the class path");
                }
                out.put(name, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return out;
    }
}
