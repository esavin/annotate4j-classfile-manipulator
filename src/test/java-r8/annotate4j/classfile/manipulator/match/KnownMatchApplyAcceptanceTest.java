package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.manipulator.handler.KnownMatch;
import annotate4j.classfile.manipulator.rename.RenameOracles;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The end-to-end apply run of the stage 5 on the R8 fixtures (task 5.1, the fixture
 * half of the acceptance; no bench dataset needed): the obfuscated jar that
 * {@code R8Fixtures.obfuscate} wrote for the renaming profile is the input, the jar of
 * the original fixture classes stands in as the application base, and the run applies
 * its own verdicts with {@code --rename} — the requests of the {@code Renamer}, the
 * discard of what the mechanism refuses, the write of the jar and the post-check over
 * the jar read again. The gates of {@code --expect-mapping} stand as they stand; every
 * applied name is the exact primary truth the mapping of the same R8 run holds, so the
 * written jar is the restored application as far as the match proved it.
 *
 * <p>The counts are read from the run's own report, not pinned here: the pins of the
 * fixture acceptance belong to the task 5.5.
 *
 * @author Eugene Savin
 */
@Test(groups = "r8-fixtures")
public class KnownMatchApplyAcceptanceTest {

    private Path base;
    private Path input;
    private Path mapping;
    private Path report;
    private Path applyReport;
    private Path out;
    private String summary;
    private int exitCode;

    @BeforeClass
    public void runThePipeline() throws Exception {
        Map<String, String> sources = fixtureAppSources();
        Path classes = ClassFileFixtures.compileDirectory(sources, "--release", "8");
        Path work = Files.createTempDirectory("known-match-apply-acceptance");
        this.base = JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(work.resolve("fixture-original.jar"));
        Path dir = Files.createDirectories(work.resolve("renaming"));
        R8Fixtures.Result obfuscated = obfuscate(dir);
        this.input = obfuscated.jar();
        this.mapping = obfuscated.mapping();
        this.report = dir.resolve("match-report.tsv");
        this.applyReport = dir.resolve("match-report-apply.tsv");
        this.out = dir.resolve("restored.jar");
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        this.exitCode = run(new String[]{
                "--known-app", base.toString(),
                "--mapping", mapping.toString(), "--expect-mapping",
                "--report", report.toString(), "--rename", out.toString(),
                input.toString()},
                new PrintStream(sink, true, StandardCharsets.UTF_8));
        this.summary = sink.toString(StandardCharsets.UTF_8);
    }

    public void thePipelineRunsGreenEndToEnd() throws Exception {
        Assert.assertEquals(exitCode, 0, summary);
        Assert.assertTrue(summary.endsWith("RESULT: OK\n"), summary);
        Assert.assertTrue(summary.contains("publish: " + out), summary);
        Assert.assertTrue(Files.exists(out), "the destination is published");
        Assert.assertFalse(Files.exists(out.resolveSibling("." + out.getFileName() + ".staging.jar")),
                "the staging file is gone after the move");
        Assert.assertTrue(Files.exists(applyReport), "the apply report is written");
    }

    public void everyAppliedNameIsTheExactPrimaryTruth() throws Exception {
        MappingFile truth = MappingFile.parse(mapping);
        List<String> rows = Files.readAllLines(applyReport, StandardCharsets.UTF_8);
        Assert.assertEquals(rows.get(0), "obf\taction\tnew\tcode", rows.toString());
        int renamed = 0;
        int keptNamed = 0;
        for (String row : rows.subList(1, rows.size())) {
            String[] cells = row.split("\t", -1);
            Assert.assertEquals(cells.length, 4, row);
            if (cells[1].equals("RENAMED")) {
                renamed++;
                Assert.assertTrue(truth.originals(cells[0]).contains(cells[2]),
                        "the applied name " + cells[2] + " of " + cells[0]
                                + " is an original of the truth mapping: " + row);
            } else if (cells[3].isEmpty() && cells[2].equals(cells[0])) {
                // a class R8 never obfuscated keeps its name: nothing to apply
                keptNamed++;
            } else {
                Assert.fail("the fixture refuses no request: " + row);
            }
        }
        long fullRows = Files.readAllLines(report, StandardCharsets.UTF_8).stream()
                .skip(1)
                .map(line -> line.split("\t", -1))
                .filter(cells -> cells.length > 2 && cells[2].equals("full"))
                .count();
        Assert.assertEquals(renamed + keptNamed, fullRows,
                "every full row of the report is a request, renamed or already named ("
                        + renamed + " renamed, " + keptNamed + " already named of " + fullRows + ")");
    }

    public void theWrittenJarHoldsTheAppliedNamesAndStaysGreen() throws Exception {
        MappingFile truth = MappingFile.parse(mapping);
        List<String> rows = Files.readAllLines(applyReport, StandardCharsets.UTF_8);
        Set<String> names = new LinkedHashSet<>();
        for (String row : rows.subList(1, rows.size())) {
            String[] cells = row.split("\t", -1);
            if (cells[1].equals("RENAMED")) {
                names.add(cells[2] + ".class");
            }
        }
        Set<String> written = entryNames(out);
        Assert.assertTrue(written.containsAll(names),
                "the jar holds every applied class under its new path: missing "
                        + new TreeSet<>(names).stream().filter(name -> !written.contains(name)).toList());
        annotate4j.classfile.manipulator.space.ClassSpace reloaded =
                annotate4j.classfile.manipulator.space.ClassSpace.load(out);
        Map<String, String> classes = new LinkedHashMap<>();
        for (String row : rows.subList(1, rows.size())) {
            String[] cells = row.split("\t", -1);
            if (cells[1].equals("RENAMED")) {
                classes.put(cells[0], cells[2]);
            }
        }
        Assert.assertTrue(RenameOracles.staleTypes(reloaded, classes).isEmpty(),
                "no old name is left in the written jar: " + RenameOracles.staleTypes(reloaded, classes));
        Assert.assertTrue(RenameOracles.referencesOutside(reloaded, classes).isEmpty());
        Assert.assertTrue(RenameOracles.redumpDifferences(reloaded).isEmpty());
        Assert.assertTrue(RenameOracles.newViolations(RenameOracles.baseline(
                        annotate4j.classfile.manipulator.space.ClassSpace.load(input)),
                RenameOracles.state(reloaded, invert(classes))).isEmpty(),
                "the validator finds no new violations on the written jar");
        Assert.assertEquals(truth.classes().isEmpty(), false,
                "the truth mapping of the fixture is read");
    }

    // ---------------------------------------------------------------- helpers

    private static Map<String, String> invert(Map<String, String> classes) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : classes.entrySet()) {
            out.put(entry.getValue(), entry.getKey());
        }
        return out;
    }

    private static Set<String> entryNames(Path jar) throws IOException {
        Set<String> out = new LinkedHashSet<>();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                if (!e.isDirectory()) {
                    out.add(e.getName());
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
                "com/example/fixture/Unused.java",
                "com/example/fixture/Lambdas.java",
                "com/example/fixture/Strings.java",
                "com/example/fixture/Branches.java",
                "com/example/fixture/Main.java");
        for (String name : names) {
            try (java.io.InputStream in =
                         KnownMatchApplyAcceptanceTest.class.getResourceAsStream("/match/fixture-app/" + name)) {
                if (in == null) {
                    throw new IOException("the fixture source " + name + " is not on the class path");
                }
                out.put(name, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return out;
    }
}
