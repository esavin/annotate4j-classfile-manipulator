package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.manipulator.space.ClassNode;
import annotate4j.classfile.manipulator.space.ClassSpace;
import annotate4j.classfile.structure.ClassFile;
import annotate4j.classfile.tests.corpus.LoaderWarnings;
import com.android.tools.r8.CompilationFailedException;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The control shares of the fingerprints on the fixture of stage 1 (stage 2, task 2.4):
 * the fixture application is compiled without R8 for the source side and obfuscated by
 * the pinned R8 for the output side, the pairs come out of the class lines of the
 * mapping, and for every type {@code S}, {@code N}, {@code C}, {@code F} and {@code V}
 * the protocol of the stage file counts the share of the source weight the output still
 * holds («сохранилось») and the share of the output weight the source explains
 * («объяснено»), the weight of a token being its multiplicity bounded by three.
 *
 * <p>The numbers are not assigned in advance: the first run published the measured
 * table, the tables of {@code PINNED_RENAME_ONLY} and {@code PINNED_DIRECTION} pin it
 * afterwards (±5 percentage points, the tolerance of the stage file). Until the pins
 * stand the tests fall with the explicit cause that the numbers are not taken yet. The
 * directional assertion of the plan section 3.3 — «объяснено» ≥ «сохранилось» for every
 * type — is the property of the renaming profile and holds there without any number; on
 * the optimized profile the inlining moves the code of the removed classes into the
 * surviving ones, so the direction need not hold and the second test pins the lower
 * shares instead, never a threshold.
 *
 * @author Eugene Savin
 */
@Test(groups = "r8-fixtures")
public class FingerprintSurvivalTest {

    /** The types the protocol counts, in the order of the stage file. */
    private static final List<String> TYPES = List.of("S", "N", "C", "F", "V");

    /** The weight of a token: its multiplicity in the fingerprint, bounded by three. */
    private static final int CAP = 3;

    /** The pinning interval of the stage file: ±5 percentage points. */
    private static final double TOLERANCE = 0.05;

    /**
     * The shares of the renaming profile (a), measured 2026-12-13 on the fixture of
     * stage 1 and pinned with the tolerance of the stage file: type → {survived,
     * explained}. R8 canonicalizes the string concatenations even under
     * {@code -dontoptimize} ({@code new StringBuilder()} plus {@code append} becomes
     * {@code new StringBuilder(String)}), which is why {@code F} stands below one while
     * every other type holds its whole weight.
     */
    private static final Map<String, double[]> PINNED_RENAME_ONLY = Map.of(
            "S", new double[] {1.0000, 1.0000},
            "N", new double[] {1.0000, 1.0000},
            "C", new double[] {1.0000, 1.0000},
            "F", new double[] {0.8960, 0.9384},
            "V", new double[] {1.0000, 1.0000});

    /**
     * The direction of the optimized profile (v) against the renaming one, measured
     * 2026-12-13: every type loses both shares — the inlining moves the code into the
     * surviving classes and removes the classes whose sources explained it, so the
     * direction «объяснено ≥ сохранилось» of the plan section 3.3 holds for the renaming
     * profile and need not hold here; the test pins the lower shares, never a threshold.
     */
    private static final Map<String, String> PINNED_DIRECTION = Map.of(
            "S", "lower",
            "N", "lower",
            "C", "lower",
            "F", "lower",
            "V", "lower");

    private Map<String, Fingerprint> sourcePrints;
    private Map<String, Shares> renameShares;
    private Map<String, Shares> optimizeShares;

    /** The shares of one type over the pairs where the type stands. Immutable. */
    private static final class Shares {
        final String type;
        double survivedSum;
        double explainedSum;
        int pairs;
        int fullSurvived;
        int zeroSurvived;
        int fullExplained;
        int zeroExplained;

        Shares(String type) {
            this.type = type;
        }

        double survived() {
            return pairs == 0 ? Double.NaN : survivedSum / pairs;
        }

        double explained() {
            return pairs == 0 ? Double.NaN : explainedSum / pairs;
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT,
                    "%s  pairs=%d  survived=%.4f  explained=%.4f  full(s/e)=%d/%d  zero(s/e)=%d/%d",
                    type, pairs, survived(), explained(), fullSurvived, fullExplained,
                    zeroSurvived, zeroExplained);
        }
    }

    @BeforeClass
    public void measureBothProfiles() throws Exception {
        Map<String, String> sources = fixtureAppSources();
        Path classes = ClassFileFixtures.compileDirectory(sources, "--release", "8");
        Path workDir = Files.createTempDirectory("fingerprint-survival");
        Path inputJar = JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(workDir.resolve("fixture.jar"));
        this.sourcePrints = prints(inputJar);
        this.renameShares = measure(obfuscate(R8Fixtures.Profile.RENAME_ONLY, workDir.resolve("rename")));
        this.optimizeShares = measure(obfuscate(R8Fixtures.Profile.OPTIMIZE, workDir.resolve("optimize")));
    }

    public void theRenamingProfilePublishesAndPinsTheShares() {
        System.out.println("== the survival shares of the fixture, profile RENAME_ONLY (a) ==");
        print(renameShares);
        for (String type : TYPES) {
            Shares shares = renameShares.get(type);
            Assert.assertTrue(shares.pairs > 0, "the fixture carries the type " + type);
            Assert.assertTrue(shares.explained() + 1e-9 >= shares.survived(),
                    "the plan section 3.3: explained stands not below survived for " + type
                            + ": " + shares);
            double[] pinned = PINNED_RENAME_ONLY.get(type);
            if (pinned == null) {
                Assert.fail("the shares of " + type + " are not taken yet (measured survived="
                        + String.format(Locale.ROOT, "%.4f", shares.survived()) + " explained="
                        + String.format(Locale.ROOT, "%.4f", shares.explained())
                        + "): the first run publishes them in stdout, the measured table goes "
                        + "to docs/design/07-known-class-match.md and PINNED_RENAME_ONLY pins it");
            }
            Assert.assertEquals(shares.survived(), pinned[0], TOLERANCE,
                    "the survived share of " + type + " against the pinned one");
            Assert.assertEquals(shares.explained(), pinned[1], TOLERANCE,
                    "the explained share of " + type + " against the pinned one");
        }
    }

    public void theOptimizedProfileGivesTheLowerShares() {
        System.out.println("== the survival shares of the fixture, profile OPTIMIZE (v) ==");
        print(optimizeShares);
        // the direction «объяснено ≥ сохранилось» of the plan section 3.3 is the
        // property of the renaming profile; here the inlining moves the code into the
        // surviving classes, whose own sources do not explain it, so the shares of both
        // kinds go below the renaming profile's for every type — the direction the
        // measured table pinned, never a threshold
        for (String type : TYPES) {
            Shares shares = optimizeShares.get(type);
            Assert.assertTrue(shares.pairs > 0, "the fixture carries the type " + type);
            String direction = PINNED_DIRECTION.get(type);
            if (direction == null) {
                Assert.fail("the direction of " + type + " is not taken yet (measured survived="
                        + String.format(Locale.ROOT, "%.4f", shares.survived()) + " against the renaming profile's "
                        + String.format(Locale.ROOT, "%.4f", renameShares.get(type).survived())
                        + "): the first run publishes them in stdout, the measured table goes "
                        + "to docs/design/07-known-class-match.md and PINNED_DIRECTION pins it");
            }
            Assert.assertTrue(shares.survived() < renameShares.get(type).survived(),
                    "the optimized profile loses the survived share of " + type + " ("
                            + String.format(Locale.ROOT, "%.4f", shares.survived()) + " against "
                            + String.format(Locale.ROOT, "%.4f", renameShares.get(type).survived()) + ")");
            Assert.assertTrue(shares.explained() < renameShares.get(type).explained(),
                    "the optimized profile loses the explained share of " + type + " ("
                            + String.format(Locale.ROOT, "%.4f", shares.explained()) + " against "
                            + String.format(Locale.ROOT, "%.4f", renameShares.get(type).explained()) + ")");
        }
    }

    // ---------------------------------------------------------------- the protocol

    /**
     * The shares of one obfuscated run: the mapping pairs the original class of every
     * class line with the obfuscated one, both sides are fingerprinted, and per type the
     * weight of a token is its multiplicity bounded by three.
     */
    private Map<String, Shares> measure(R8Fixtures.Result result) throws Exception {
        MappingFile mapping = MappingFile.parse(result.mapping());
        Map<String, Fingerprint> outputPrints = prints(result.jar());
        Map<String, Shares> shares = new TreeMap<>();
        TYPES.forEach(type -> shares.put(type, new Shares(type)));
        int pairs = 0;
        for (String obf : mapping.classes()) {
            Set<String> originals = mapping.originals(obf);
            if (originals.size() != 1) {
                continue;                 // the pairs of the class lines: one original
            }
            Fingerprint source = sourcePrints.get(originals.iterator().next());
            Fingerprint output = outputPrints.get(obf);
            if (source == null || output == null) {
                continue;
            }
            pairs++;
            for (String type : TYPES) {
                weigh(shares.get(type), source, output, type);
            }
        }
        Assert.assertTrue(pairs > 0, "the mapping pairs the classes of the run: " + pairs);
        System.out.println("-- " + pairs + " pairs of the class lines");
        return shares;
    }

    /** Weighs one pair into the shares of one type: capped multiplicities, both shares. */
    private static void weigh(Shares shares, Fingerprint source, Fingerprint output, String type) {
        Map<String, Integer> sourceCounts = capped(source, type);
        Map<String, Integer> outputCounts = capped(output, type);
        int sourceTotal = sourceCounts.values().stream().mapToInt(Integer::intValue).sum();
        int outputTotal = outputCounts.values().stream().mapToInt(Integer::intValue).sum();
        if (sourceTotal == 0 && outputTotal == 0) {
            return;                       // the average goes over the pairs where it stands
        }
        int matched = 0;
        for (Map.Entry<String, Integer> entry : sourceCounts.entrySet()) {
            matched += Math.min(entry.getValue(), outputCounts.getOrDefault(entry.getKey(), 0));
        }
        double survived = sourceTotal == 0 ? 0.0 : matched / (double) sourceTotal;
        double explained = outputTotal == 0 ? 0.0 : matched / (double) outputTotal;
        shares.pairs++;
        shares.survivedSum += survived;
        shares.explainedSum += explained;
        if (survived >= 1.0) {
            shares.fullSurvived++;
        }
        if (survived <= 0.0) {
            shares.zeroSurvived++;
        }
        if (explained >= 1.0) {
            shares.fullExplained++;
        }
        if (explained <= 0.0) {
            shares.zeroExplained++;
        }
    }

    /** The tokens of one type of the fingerprint, the multiplicity bounded by three. */
    private static Map<String, Integer> capped(Fingerprint print, String type) {
        Map<String, Integer> counts = new TreeMap<>();
        String prefix = type + ":";
        for (String token : print.tokens()) {
            if (token.startsWith(prefix)) {
                counts.merge(token, 1, Integer::sum);
            }
        }
        counts.replaceAll((token, count) -> Math.min(count, CAP));
        return counts;
    }

    private static void print(Map<String, Shares> shares) {
        System.out.println("type  pairs  survived  explained  full(s/e)  zero(s/e)");
        for (String type : TYPES) {
            System.out.println(shares.get(type));
        }
    }

    // ---------------------------------------------------------------- the fixture

    private R8Fixtures.Result obfuscate(R8Fixtures.Profile profile, Path dir) throws Exception {
        Files.createDirectories(dir);
        try {
            return R8Fixtures.obfuscate(profile, dir);
        } catch (CompilationFailedException e) {
            throw new IllegalStateException("the R8 run of the profile " + profile + " failed", e);
        }
    }

    private Map<String, Fingerprint> prints(Path jar) throws Exception {
        Map<String, ClassFile> read = new LinkedHashMap<>();
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            ClassSpace space = ClassSpace.load(jar);
            Collection<ClassNode> nodes = space.classes();
            for (ClassNode node : nodes) {
                if (!node.isModule()) {
                    read.put(node.name(), node.files().get(0).classFile());
                }
            }
        } catch (annotate4j.core.bin.exceptions.FieldReadException e) {
            throw new IOException("a class file of the jar cannot be read", e);
        }
        Fingerprinter fingerprinter = new Fingerprinter();
        Set<String> inputNames = new LinkedHashSet<>(read.keySet());
        Map<String, Fingerprint> out = new LinkedHashMap<>();
        read.forEach((name, file) -> out.put(name, fingerprinter.fingerprint(file, inputNames)));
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
            try (InputStream in = FingerprintSurvivalTest.class.getResourceAsStream("/match/fixture-app/" + name)) {
                if (in == null) {
                    throw new IOException("the fixture source " + name + " is not on the class path");
                }
                out.put(name, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return out;
    }
}
