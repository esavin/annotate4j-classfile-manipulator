package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.ClassFileFixtures.ClassFileBuilder;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.tests.corpus.LoaderWarnings;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The typed base of the match bench (stage 3, task 3.1) on artifacts the testkit builds:
 * two versions of one binary name give one entry with two variants; a class in both a
 * LIBRARY and an APP source is a diagnosed kind conflict with both variants kept; an
 * {@code .aar} is read through its {@code classes.jar} and one without it is a
 * diagnostic; the document frequencies and the weights {@code ln(N/df)} hold on a hand
 * example, the token the base never holds included ({@code df = 0} is an explicit
 * policy, never {@code Infinity}); the postings find both variants of one name by a
 * common token; the {@code META-INF/versions/N} files are distinct variants; a class
 * repeated inside one artifact and a class file that cannot be read are diagnostics; the
 * class outside the base is absent from the postings.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class KnownIndexTest {

    /** The first version of a name a second jar holds too. */
    private static final String WIDGET_V1 = """
            package kn;

            public class Widget {
                public String tag() {
                    return "widget-v1";
                }

                public String shared() {
                    return "widget-shared";
                }
            }
            """;

    /** The second version of the same binary name, a different body. */
    private static final String WIDGET_V2 = """
            package kn;

            public class Widget {
                public String tag() {
                    return "widget-v2";
                }

                public String shared() {
                    return "widget-shared";
                }

                public int extra() {
                    return 1;
                }
            }
            """;

    /** The three classes of the hand example of the document frequencies. */
    private static final String ALPHA = """
            package kn;

            public class Alpha {
                public String a() {
                    return "alpha-only";
                }

                public String s() {
                    return "kn-shared";
                }
            }
            """;

    private static final String BETA = """
            package kn;

            public class Beta {
                public String b() {
                    return "beta-only";
                }

                public String s() {
                    return "kn-shared";
                }
            }
            """;

    private static final String GAMMA = """
            package kn;

            public class Gamma {
                public String g() {
                    return "gamma-only";
                }
            }
            """;

    /** A class the base never holds: no posting and no name may speak of it. */
    private static final String OUTSIDER = """
            package kn;

            public class Outsider {
                public String tag() {
                    return "outsider-token";
                }
            }
            """;

    /** The same binary name in a LIBRARY and in an APP source: the kind conflict. */
    private static final String CONFLICT = """
            package cf;

            public class Mix {
                public String mark() {
                    return "cf-mix";
                }
            }
            """;

    /** The base file of a multi-release pair and its version nine file. */
    private static final String MR_BASE = """
            package mr;

            public class Widget {
                public String tag() {
                    return "mr-base";
                }
            }
            """;

    private static final String MR_NINE = """
            package mr;

            public class Widget {
                public String tag() {
                    return "mr-nine";
                }
            }
            """;

    /** Two bodies of one name inside one artifact: the repeated class. */
    private static final String DUP_A = """
            package dup;

            public class Dup {
                public String tag() {
                    return "dup-a";
                }
            }
            """;

    private static final String DUP_B = """
            package dup;

            public class Dup {
                public String tag() {
                    return "dup-b";
                }
            }
            """;

    private static final String IN_AAR = """
            package aar;

            public class InAar {
                public String tag() {
                    return "in-aar";
                }
            }
            """;

    private static final String KEPT = """
            package good;

            public class Kept {
                public String tag() {
                    return "kept";
                }
            }
            """;

    private static final String SOLO = """
            package sa;

            public class Solo {
                public String tag() {
                    return "solo";
                }
            }
            """;

    private static final String BOLO = """
            package sb;

            public class Bolo {
                public String tag() {
                    return "bolo";
                }
            }
            """;

    private static final String TREZ = """
            package sc;

            public class Trez {
                public String tag() {
                    return "trez";
                }
            }
            """;

    private static final String QUAT = """
            package sd;

            public class Quat {
                public String tag() {
                    return "quat";
                }
            }
            """;

    private static final String SINGLE = """
            package se;

            public class Single {
                public String tag() {
                    return "single";
                }
            }
            """;

    /** A class whose entry sits under a {@code .../classes/} path prefix in its jar. */
    private static final String DEEP = """
            package kn;

            public class Deep {
                public String tag() {
                    return "deep";
                }
            }
            """;

    /** The ordinary companion of the hand-built class of the weight-cap test. */
    private static final String REP_MATE = """
            package kn;

            public class RepMate {
                public String tag() {
                    return "mate-only";
                }
            }
            """;

    private static Path work;

    @BeforeClass
    public void buildTheFixtures() throws Exception {
        work = Files.createTempDirectory("known-index-test");
        Map<String, String> plain = new java.util.LinkedHashMap<>();
        plain.put("kn/Alpha.java", ALPHA);
        plain.put("kn/Beta.java", BETA);
        plain.put("kn/Gamma.java", GAMMA);
        plain.put("kn/Outsider.java", OUTSIDER);
        plain.put("kn/RepMate.java", REP_MATE);
        plain.put("kn/Deep.java", DEEP);
        plain.put("cf/Mix.java", CONFLICT);
        plain.put("aar/InAar.java", IN_AAR);
        plain.put("good/Kept.java", KEPT);
        plain.put("sa/Solo.java", SOLO);
        plain.put("sb/Bolo.java", BOLO);
        plain.put("sc/Trez.java", TREZ);
        plain.put("sd/Quat.java", QUAT);
        plain.put("se/Single.java", SINGLE);
        Path plainClasses = ClassFileFixtures.compileDirectory(plain, "--release", "8");
        Path v1Classes = ClassFileFixtures.compileDirectory(Map.of("kn/Widget.java", WIDGET_V1), "--release", "8");
        Path v2Classes = ClassFileFixtures.compileDirectory(Map.of("kn/Widget.java", WIDGET_V2), "--release", "8");
        Path mrBase = ClassFileFixtures.compileDirectory(Map.of("mr/Widget.java", MR_BASE), "--release", "8");
        Path mrNine = ClassFileFixtures.compileDirectory(Map.of("mr/Widget.java", MR_NINE), "--release", "8");
        Path dupA = ClassFileFixtures.compileDirectory(Map.of("dup/Dup.java", DUP_A), "--release", "8");
        Path dupB = ClassFileFixtures.compileDirectory(Map.of("dup/Dup.java", DUP_B), "--release", "8");

        JarFixtures.jar().addAll(JarFixtures.classFiles(v1Classes)).write(work.resolve("widget-v1.jar"));
        JarFixtures.jar().addAll(JarFixtures.classFiles(v2Classes)).write(work.resolve("widget-v2.jar"));
        JarFixtures.jar()
                .add(file("kn/Alpha.class", plainClasses))
                .add(file("kn/Beta.class", plainClasses))
                .add(file("kn/Gamma.class", plainClasses))
                .write(work.resolve("hand.jar"));
        JarFixtures.jar().add(file("cf/Mix.class", plainClasses)).write(work.resolve("conflict-lib.jar"));
        JarFixtures.jar().add(file("cf/Mix.class", plainClasses)).write(work.resolve("conflict-app.jar"));
        JarFixtures.jar()
                .addAll(JarFixtures.classFiles(mrBase))
                .addAll(JarFixtures.versionedClassFiles(mrNine, 9))
                .write(work.resolve("multi-release.jar"));
        Files.write(work.resolve("dup.jar"), JarFixtures.zipWithOneNameTwice("dup/Dup.class",
                Files.readAllBytes(dupA.resolve("dup/Dup.class")),
                Files.readAllBytes(dupB.resolve("dup/Dup.class"))));
        byte[] inner = JarFixtures.jar()
                .add(file("aar/InAar.class", plainClasses))
                .bytes();
        JarFixtures.jar()
                .add(JarFixtures.file("classes.jar", inner))
                .add(JarFixtures.file("AndroidManifest.xml", "manifest".getBytes(StandardCharsets.UTF_8)))
                .write(work.resolve("good.aar"));
        JarFixtures.jar()
                .add(JarFixtures.file("AndroidManifest.xml", "manifest".getBytes(StandardCharsets.UTF_8)))
                .write(work.resolve("empty.aar"));
        JarFixtures.jar()
                .add(JarFixtures.file("bad/Broken.class",
                        "surely not a class file".getBytes(StandardCharsets.ISO_8859_1)))
                .add(file("good/Kept.class", plainClasses))
                .write(work.resolve("broken-class.jar"));
        Path many = work.resolve("many");
        JarFixtures.jar().add(file("sa/Solo.class", plainClasses)).write(many.resolve("inner").resolve("a.jar"));
        JarFixtures.jar().add(file("sb/Bolo.class", plainClasses)).write(many.resolve("inner").resolve("b.jar"));
        Files.write(many.resolve("c.zip"), JarFixtures.jar().add(file("sc/Trez.class", plainClasses)).bytes());
        Files.createDirectories(many.resolve("sd"));
        Files.write(many.resolve("sd").resolve("Quat.class"), Files.readAllBytes(plainClasses.resolve("sd/Quat.class")));
        Files.createDirectories(work.resolve("solo"));
        Files.copy(plainClasses.resolve("se/Single.class"), work.resolve("solo").resolve("Single.class"),
                StandardCopyOption.REPLACE_EXISTING);
        JarFixtures.jar()
                .add(JarFixtures.file("weird/build/out/classes/kn/Deep.class",
                        Files.readAllBytes(plainClasses.resolve("kn/Deep.class"))))
                .write(work.resolve("deep-path.jar"));
        ClassFileBuilder builder = new ClassFileBuilder();
        int string = builder.string(builder.utf8("rep"));
        byte[] code = new byte[11];
        int at = 0;
        for (int i = 0; i < 5; i++) {
            code[at++] = 0x12;                             // ldc
            code[at++] = (byte) (string & 0xFF);
        }
        code[at] = (byte) 0xB1;                            // return
        builder.method(0x0009, "go", "()V").code(code);
        byte[] repBytes = builder.build(52, 0);
        Assert.assertEquals(string, 6, "the string index the ldc operands carry");
        JarFixtures.jar()
                .add(JarFixtures.file("sample/Sample.class", repBytes))
                .add(file("kn/RepMate.class", plainClasses))
                .write(work.resolve("rep.jar"));
    }

    /** One compiled entry of the plain fixture classes, by its source path. */
    private static JarFixtures.Entry file(String path, Path plainClasses) throws IOException {
        return JarFixtures.file(path, Files.readAllBytes(plainClasses.resolve(path)));
    }

    public void twoVersionsOfOneNameGiveOneEntryWithTwoVariants() throws IOException {
        KnownIndex index = build(new KnownIndex.Builder()
                .addLibrary(work.resolve("widget-v1.jar"))
                .addLibrary(work.resolve("widget-v2.jar")));
        Assert.assertEquals(index.names(), Set.of("kn/Widget"), "one binary name, one entry");
        Assert.assertEquals(index.classCount(), 1);
        Assert.assertEquals(index.variantCount(), 2, "the two versions are two variants");
        List<KnownIndex.KnownVariant> variants = index.variants("kn/Widget");
        Assert.assertEquals(variants.size(), 2);
        Assert.assertEquals(variants.get(0).origin(), "widget-v1.jar", "the read order of the sources");
        Assert.assertEquals(variants.get(1).origin(), "widget-v2.jar");
        Assert.assertEquals(variants.get(0).kind(), KnownIndex.SourceKind.LIBRARY);
        Assert.assertEquals(variants.get(1).kind(), KnownIndex.SourceKind.LIBRARY);
        Assert.assertTrue(variants.get(0).fingerprint().tokens().contains("S:widget-v1"),
                variants.get(0).fingerprint().toString());
        Assert.assertTrue(variants.get(1).fingerprint().tokens().contains("S:widget-v2"),
                variants.get(1).fingerprint().toString());
        Assert.assertNotEquals(variants.get(0).fingerprint(), variants.get(1).fingerprint(),
                "the bodies differ, so the fingerprints do");
        Assert.assertThrows(UnsupportedOperationException.class, () -> index.names().add("x"));
        Assert.assertThrows(UnsupportedOperationException.class, () -> variants.add(variants.get(0)));
    }

    public void theKindConflictIsDiagnosedAndBothVariantsRemain() throws IOException {
        KnownIndex index = build(new KnownIndex.Builder()
                .addLibrary(work.resolve("conflict-lib.jar"))
                .addApplication(work.resolve("conflict-app.jar")));
        Assert.assertEquals(index.kindConflicts(), 1, "one name stands in both kinds");
        Assert.assertEquals(index.kindConflictNames(), List.of("cf/Mix"));
        List<KnownIndex.KnownVariant> variants = index.variants("cf/Mix");
        Assert.assertEquals(variants.size(), 2, "both variants stay in their kinds");
        Assert.assertEquals(variants.get(0).kind(), KnownIndex.SourceKind.LIBRARY);
        Assert.assertEquals(variants.get(1).kind(), KnownIndex.SourceKind.APP);
        Assert.assertTrue(index.diagnostics().stream().anyMatch(d ->
                        KnownIndex.KIND_CONFLICT.equals(d.code()) && d.message().contains("cf/Mix")),
                index.diagnostics().toString());
        Assert.assertTrue(index.names().contains("cf/Mix"));
    }

    public void anAarIsReadThroughItsClassesJar() throws IOException {
        KnownIndex index = build(new KnownIndex.Builder().addLibrary(work.resolve("good.aar")));
        Assert.assertEquals(index.names(), Set.of("aar/InAar"), "the classes of the nested jar");
        KnownIndex.KnownVariant variant = index.variants("aar/InAar").get(0);
        Assert.assertTrue(variant.fingerprint().tokens().contains("S:in-aar"), variant.fingerprint().toString());
        Assert.assertEquals(variant.version(), 0);
        Assert.assertTrue(index.diagnostics().isEmpty(), index.diagnostics().toString());
    }

    public void anAarWithoutClassesJarIsADiagnostic() throws IOException {
        KnownIndex index = build(new KnownIndex.Builder().addLibrary(work.resolve("empty.aar")));
        Assert.assertTrue(index.names().isEmpty(), "no classes came out of the archive");
        Assert.assertTrue(index.diagnostics().stream().anyMatch(d ->
                KnownIndex.AAR_WITHOUT_CLASSES.equals(d.code())), index.diagnostics().toString());
    }

    public void theDocumentFrequenciesAndTheWeightsHoldOnAHandExample() throws IOException {
        KnownIndex index = build(new KnownIndex.Builder().addLibrary(work.resolve("hand.jar")));
        Assert.assertEquals(index.variantCount(), 3, "N, the number of the variants of the base");
        Assert.assertEquals(index.classCount(), 3);
        Assert.assertEquals(index.documentFrequency("S:kn-shared"), 2, "Alpha and Beta hold it");
        Assert.assertEquals(index.weight("S:kn-shared"), Math.log(3.0 / 2), 1e-12, "ln(N/df)");
        Assert.assertEquals(index.documentFrequency("S:alpha-only"), 1);
        Assert.assertEquals(index.weight("S:alpha-only"), Math.log(3.0 / 1), 1e-12);
        Assert.assertEquals(index.documentFrequency("S:never-in-the-base"), 0,
                "the token the base does not hold at all");
        Assert.assertEquals(index.weight("S:never-in-the-base"), Math.log(3.0), 1e-12,
                "the explicit df=0 policy: df counts as one, the weight is never Infinity");
        Assert.assertTrue(index.rare("S:kn-shared"), "df 2 is at most RARE_DF 20");
        Assert.assertTrue(index.rare("S:never-in-the-base"));
    }

    public void thePostingsFindBothVariantsByACommonToken() throws IOException {
        KnownIndex index = build(new KnownIndex.Builder()
                .addLibrary(work.resolve("widget-v1.jar"))
                .addLibrary(work.resolve("widget-v2.jar")));
        List<KnownIndex.KnownVariant> found = index.postings("S:widget-shared");
        Assert.assertEquals(found.size(), 2, "both variants hold the token");
        Assert.assertEquals(found.get(0).name(), "kn/Widget");
        Assert.assertEquals(found.get(1).name(), "kn/Widget");
        Assert.assertNotEquals(found.get(0).fingerprint(), found.get(1).fingerprint());
        Assert.assertEquals(index.postings("S:widget-v1").size(), 1, "a token of one variant alone");
        Assert.assertTrue(found.get(0).weight() > 0, "the evidence weight of a variant is computed");
        Assert.assertTrue(index.postings("S:never-in-the-base").isEmpty());
    }

    public void theTokenOfAClassOutsideTheBaseIsAbsentFromThePostings() throws IOException {
        KnownIndex index = build(new KnownIndex.Builder().addLibrary(work.resolve("widget-v1.jar")));
        Assert.assertFalse(index.names().contains("kn/Outsider"), "the outsider was never added");
        Assert.assertFalse(index.names().contains("kn/Alpha"), "no class outside the sources");
        Assert.assertEquals(index.postings("S:outsider-token"), List.of());
        Assert.assertEquals(index.documentFrequency("S:outsider-token"), 0);
        Assert.assertEquals(index.variants("kn/Outsider"), List.of());
    }

    public void theMultiReleaseVariantsAreDistinct() throws IOException {
        KnownIndex index = build(new KnownIndex.Builder().addLibrary(work.resolve("multi-release.jar")));
        List<KnownIndex.KnownVariant> variants = index.variants("mr/Widget");
        Assert.assertEquals(variants.size(), 2, "the base file and the versioned file");
        Assert.assertEquals(variants.get(0).version(), 0, "the base file");
        Assert.assertEquals(variants.get(1).version(), 9, "the file of META-INF/versions/9");
        Assert.assertTrue(variants.get(0).fingerprint().tokens().contains("S:mr-base"),
                variants.get(0).fingerprint().toString());
        Assert.assertTrue(variants.get(1).fingerprint().tokens().contains("S:mr-nine"),
                variants.get(1).fingerprint().toString());
    }

    public void aDuplicateClassInsideOneArtifactIsDiagnosed() throws IOException {
        KnownIndex index = build(new KnownIndex.Builder().addLibrary(work.resolve("dup.jar")));
        Assert.assertEquals(index.variants("dup/Dup").size(), 2, "both physical reads stay");
        Assert.assertTrue(index.diagnostics().stream().anyMatch(d ->
                        KnownIndex.DUPLICATE_CLASS.equals(d.code()) && d.message().contains("dup/Dup")),
                index.diagnostics().toString());
    }

    public void anUnreadableClassEntryIsDiagnosedAndSkipped() throws IOException {
        KnownIndex index = build(new KnownIndex.Builder().addLibrary(work.resolve("broken-class.jar")));
        Assert.assertTrue(index.names().contains("good/Kept"), "the readable class still stands");
        Assert.assertFalse(index.names().contains("bad/Broken"), "the garbage entry named no class");
        Assert.assertTrue(index.diagnostics().stream().anyMatch(d ->
                KnownIndex.UNREADABLE_ENTRY.equals(d.code())), index.diagnostics().toString());
    }

    public void theSourcesAreAJarADirectoryAZipLooseClassesAndASingleClassFile() throws IOException {
        KnownIndex index = build(new KnownIndex.Builder()
                .addLibrary(work.resolve("many"))
                .addLibrary(work.resolve("solo/Single.class"))
                .addLibrary(work.resolve("deep-path.jar")));
        Assert.assertEquals(index.names(), Set.of(
                "sa/Solo", "sb/Bolo", "sc/Trez", "sd/Quat", "se/Single", "kn/Deep"));
        Assert.assertEquals(index.classCount(), 6);
        Assert.assertEquals(index.variantCount(), 6);
        Assert.assertTrue(index.diagnostics().isEmpty(), index.diagnostics().toString());
        Assert.assertEquals(index.variants("kn/Deep").get(0).name(), "kn/Deep",
                "the name comes from this_class, not from the .../classes/ path the entry sits under");
    }

    public void theEvidenceWeightCapsTheMultiplicityAtThree() throws IOException {
        KnownIndex index = build(new KnownIndex.Builder().addLibrary(work.resolve("rep.jar")));
        Assert.assertEquals(index.variantCount(), 2, "the hand-built class and its mate");
        KnownIndex.KnownVariant variant = index.variants("sample/Sample").get(0);
        Fingerprint print = variant.fingerprint();
        Assert.assertEquals(print.count("S:rep"), 5, "the code pushes the string five times");
        Assert.assertEquals(index.weight("S:rep"), Math.log(2.0 / 1), 1e-12,
                "the token stands in one variant out of two");
        double capped = print.tokens().stream().distinct().mapToDouble(token ->
                        Math.min(print.count(token), KnownIndex.CAP) * index.weight(token)).sum();
        Assert.assertEquals(variant.weight(), capped, 1e-9, "the weight sums the multiplicities capped at CAP");
        double uncapped = print.tokens().stream().distinct().mapToDouble(token ->
                (double) print.count(token) * index.weight(token)).sum();
        Assert.assertTrue(variant.weight() < uncapped,
                "five repetitions weigh no more than three: " + variant.weight() + " vs " + uncapped);
    }

    public void thePlatformNamesParameterizeTheFingerprintsOfTheBase() throws IOException {
        KnownIndex plain = build(new KnownIndex.Builder().addLibrary(work.resolve("widget-v1.jar")));
        Assert.assertFalse(plain.variants("kn/Widget").get(0).fingerprint().tokens().contains("D:tag:()L*;"),
                "without a platform no method name but the initializers is kept");
        KnownIndex indexed = build(new KnownIndex.Builder()
                .addLibrary(work.resolve("widget-v1.jar"))
                .fingerprinter(new Fingerprinter(Set.of("tag"))));
        Assert.assertTrue(indexed.variants("kn/Widget").get(0).fingerprint().tokens().contains("D:tag:()L*;"),
                "the platform name survives into the D token of the base");
    }

    /** Builds the index with the loader warnings of core silenced, like every match test. */
    private static KnownIndex build(KnownIndex.Builder builder) throws IOException {
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            return builder.build();
        }
    }
}
