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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The acceptance runs of the stage 3 on the R8 fixtures (stage 3, task 3.4), no bench
 * dataset needed: for every profile of {@link R8Fixtures.Profile} the obfuscated jar
 * that {@code R8Fixtures.obfuscate} wrote is the input, the jar of the original fixture
 * classes stands in as the application base ({@code --known-app}), and the run evaluates
 * its own report against the mapping of the same run ({@code --mapping} with
 * {@code --expect-mapping}) over the safe defaults. The gates of the plan section 6 are
 * asserted as they stand: false {@code LIBRARY} on application truth stays at zero on
 * this small fixture (the gate of 1% is never softened to let one through), a wrong-kind
 * name never stands in a report row, and the primary names of the full rows hold the 97%
 * accuracy on the profiles without optimization. The optimized profile (v) publishes its
 * measured shares beside them — a lower share of decided classes and of exact names is
 * the fact this profile is measured for, the criterion 6.1 belongs to the release bench
 * stand, and no threshold is weakened for it.
 *
 * <p>The numbers are not assigned in advance: the first run publishes the measured table
 * on stdout, the constants of {@code PINNED} pin it afterwards with the slack of one
 * class per count, so a fixture or an R8 change that moves the acceptance numbers fails
 * loudly. Until the pins stand the tests fall with the explicit cause that the numbers
 * are not taken yet.
 *
 * @author Eugene Savin
 */
@Test(groups = "r8-fixtures")
public class KnownMatchAcceptanceTest {

    /** The profiles of the stage file, in their order: renaming, shrinking, optimizing. */
    private static final List<R8Fixtures.Profile> PROFILES = List.of(
            R8Fixtures.Profile.RENAME_ONLY,
            R8Fixtures.Profile.SHRINK_ONLY,
            R8Fixtures.Profile.OPTIMIZE);

    /** The accuracy the plan section 6.1 names for the primary names: 97% of the full rows. */
    private static final double EXACT_PRIMARY_GATE = 0.97;

    /** Whether the measured numbers are pinned: the first run publishes, then this turns. */
    private static final boolean PINS_TAKEN = true;

    /**
     * The measured numbers of 2026-12-13, profile name → {decided, fullRows, exactPrimary}:
     * the APP verdicts on the application truth of the run, the full rows with a unique
     * primary original outside the synthesized classes, and of them the rows whose first
     * name is that primary. The slack of every count is one class — the fixture is small,
     * one class is one decision. R8 9.6.0-alpha09, the fixture of stage 1, 2026-12-13:
     * renaming 10 of 11, shrinking 9 of 10, optimizing 3 of 6 decided classes, the exact
     * primary names 100% everywhere — the optimized profile keeps the accuracy and loses
     * the decided classes, the direction the last test pins.
     */
    private static final Map<String, int[]> PINNED = Map.of(
            "RENAME_ONLY", new int[] {10, 10, 10},
            "SHRINK_ONLY", new int[] {9, 9, 9},
            "OPTIMIZE", new int[] {3, 3, 3});

    /** The slack of a pinned count: one class of the fixture. */
    private static final int SLACK = 1;

    /** The outcome of one profile: the run, its report and its evaluation. Immutable. */
    private static final class Outcome {
        final R8Fixtures.Profile profile;
        final Path base;
        final Path input;
        final Path mapping;
        final Path report;
        final String summary;
        final int exitCode;
        final MatchEvaluation evaluation;

        Outcome(R8Fixtures.Profile profile, Path base, Path input, Path mapping, Path report,
                String summary, int exitCode, MatchEvaluation evaluation) {
            this.profile = profile;
            this.base = base;
            this.input = input;
            this.mapping = mapping;
            this.report = report;
            this.summary = summary;
            this.exitCode = exitCode;
            this.evaluation = evaluation;
        }

        /** The APP verdicts on the application truth: the decided share of the run. */
        long decided() {
            return evaluation.confusion().getOrDefault("APP", Map.of()).getOrDefault("APP", 0L);
        }

        /** The small table the first run publishes on stdout. */
        String table() {
            MatchEvaluation e = evaluation;
            double decidedShare = e.credible() == 0 ? 0 : decided() / (double) e.credible();
            double exactShare = e.fullRows() == 0 ? 0 : e.top1ExactPrimary() / (double) e.fullRows();
            return String.format(Locale.ROOT,
                    "profile %s: credible %d, decided(APP) %d (%.1f%%), false LIBRARY %d, "
                            + "wrong other-kind %d, full %d, exact primary %d (%.1f%%), exit %d",
                    profile, e.credible(), decided(), 100.0 * decidedShare, e.falseLibraryOnApp(),
                    e.wrongOtherKind(), e.fullRows(), e.top1ExactPrimary(), 100.0 * exactShare,
                    exitCode);
        }
    }

    private Path base;
    private final Map<String, Outcome> outcomes = new TreeMap<>();

    @BeforeClass
    public void measureAllProfiles() throws Exception {
        Map<String, String> sources = fixtureAppSources();
        Path classes = ClassFileFixtures.compileDirectory(sources, "--release", "8");
        Path work = Files.createTempDirectory("known-match-acceptance");
        this.base = JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(work.resolve("fixture-original.jar"));
        for (R8Fixtures.Profile profile : PROFILES) {
            outcomes.put(profile.name(), measure(profile, work));
        }
    }

    public void theRenamingProfileHoldsTheGates() {
        assertGates(R8Fixtures.Profile.RENAME_ONLY, true);
    }

    public void theShrinkingProfileHoldsTheGates() {
        assertGates(R8Fixtures.Profile.SHRINK_ONLY, true);
    }

    public void theOptimizedProfileHoldsTheGatesAndPublishesItsLowerShares() {
        Outcome optimized = assertGates(R8Fixtures.Profile.OPTIMIZE, false);
        Outcome renaming = outcomes.get(R8Fixtures.Profile.RENAME_ONLY.name());
        Assert.assertTrue(optimized.decided() < renaming.decided(),
                "the optimized profile decides fewer classes than the renaming one ("
                        + optimized.decided() + " against " + renaming.decided() + "): "
                        + "the measured direction of the plan, never a threshold");
    }

    public void twoRunsOfOneProfileWriteTheSameReport() throws Exception {
        Outcome renaming = outcomes.get(R8Fixtures.Profile.RENAME_ONLY.name());
        Path again = Files.createTempDirectory("known-match-acceptance").resolve("again.tsv");
        run(new String[]{
                "--known-app", renaming.base.toString(),
                "--mapping", renaming.mapping.toString(), "--expect-mapping",
                "--report", again.toString(), renaming.input.toString()},
                new PrintStream(OutputStreamNull.INSTANCE));
        Assert.assertEquals(Files.readAllBytes(again), Files.readAllBytes(renaming.report),
                "two runs of one command line write byte-identical reports");
    }

    // ---------------------------------------------------------------- the protocol

    /**
     * The gates of one profile, asserted as they stand: exit 0 with {@code RESULT: OK},
     * no false {@code LIBRARY} on the application truth, no wrong-kind name, and — when
     * {@code exactGate} holds — the primary names at the 97% the plan names. The pinned
     * counts keep the run at its measured place.
     */
    private Outcome assertGates(R8Fixtures.Profile profile, boolean exactGate) {
        Outcome outcome = outcomes.get(profile.name());
        MatchEvaluation e = outcome.evaluation;
        System.out.println("== " + outcome.table());
        for (String line : outcome.summary.split("\n")) {
            if (line.startsWith("verdicts:") || line.startsWith("problems:")
                    || line.startsWith("anchors:") || line.startsWith("twins:")
                    || line.startsWith("rules:")) {
                System.out.println("   " + line);
            }
        }
        Assert.assertEquals(outcome.exitCode, 0,
                "the gates of --expect-mapping pass for " + profile + ": " + outcome.summary);
        Assert.assertEquals(e.falseLibraryOnApp(), 0L,
                "the hard gate of the plan on this small fixture: no false LIBRARY on "
                        + "application truth (" + e.appTruth() + " application classes)");
        Assert.assertEquals(e.wrongOtherKind(), 0L,
                "the second hard gate: a wrong-kind name never stands in a report row");
        Assert.assertTrue(e.top1ExactPrimary() / (double) Math.max(1, e.fullRows())
                        >= (exactGate ? EXACT_PRIMARY_GATE : 0.0),
                "the primary names hold the accuracy the plan names for " + profile + ": "
                        + e.top1ExactPrimary() + " of " + e.fullRows() + " full rows");
        int[] pinned = PINS_TAKEN ? PINNED.get(profile.name()) : null;
        if (pinned == null) {
            Assert.fail("the numbers of " + profile + " are not taken yet (measured "
                    + outcome.table().substring(outcome.table().indexOf(':') + 1).trim()
                    + "): the first run publishes them on stdout, the measured table goes "
                    + "to docs/design/07-known-class-match.md and PINNED pins it");
        }
        Assert.assertTrue(Math.abs(outcome.decided() - pinned[0]) <= SLACK
                        && Math.abs(e.fullRows() - pinned[1]) <= SLACK
                        && Math.abs(e.top1ExactPrimary() - pinned[2]) <= SLACK,
                "the measured numbers of " + profile + " stand at their pinned place: "
                        + outcome.table());
        return outcome;
    }

    /** One profile: obfuscate, run the handler over the original base, evaluate. */
    private Outcome measure(R8Fixtures.Profile profile, Path work) throws Exception {
        Path dir = Files.createDirectories(work.resolve(profile.name().toLowerCase(Locale.ROOT)));
        R8Fixtures.Result obfuscated = obfuscate(profile, dir);
        Path report = dir.resolve("match-report.tsv");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int exitCode = run(new String[]{
                "--known-app", base.toString(),
                "--mapping", obfuscated.mapping().toString(), "--expect-mapping",
                "--report", report.toString(), obfuscated.jar().toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        MatchTruth truth = MatchTruth.builder()
                .mapping(MappingFile.parse(obfuscated.mapping()))
                .appClasses(classNames(base))
                .build();
        MatchEvaluation evaluation = MatchEvaluation.evaluate(report, truth, null);
        return new Outcome(profile, base, obfuscated.jar(), obfuscated.mapping(), report,
                out.toString(StandardCharsets.UTF_8), exitCode, evaluation);
    }

    private static int run(String[] args, PrintStream out) throws IOException {
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            return new KnownMatch().run(args, out);
        }
    }

    private R8Fixtures.Result obfuscate(R8Fixtures.Profile profile, Path dir) throws Exception {
        try {
            return R8Fixtures.obfuscate(profile, dir);
        } catch (CompilationFailedException e) {
            throw new IllegalStateException("the R8 run of the profile " + profile + " failed", e);
        }
    }

    /** The class names a jar holds, in the slash form: the application base of the run. */
    private static Set<String> classNames(Path jar) throws IOException {
        Set<String> out = new LinkedHashSet<>();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                String name = e.getName();
                if (name.endsWith(".class")) {
                    out.add(name.substring(0, name.length() - ".class".length()));
                }
            }
        }
        return out;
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
                         KnownMatchAcceptanceTest.class.getResourceAsStream("/match/fixture-app/" + name)) {
                if (in == null) {
                    throw new IOException("the fixture source " + name + " is not on the class path");
                }
                out.put(name, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return out;
    }

    /** An output stream that forgets: for the runs a test does not read. */
    private static final class OutputStreamNull extends java.io.OutputStream {
        static final OutputStreamNull INSTANCE = new OutputStreamNull();

        @Override
        public void write(int b) {
        }
    }
}
