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
import java.util.ArrayList;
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
 * The split of the known class match (stage 5, task 5.3): {@code --split <directory>}
 * writes the two parts {@code library.jar} and {@code rest.jar} through the filtered
 * writer over the stored entries, by the executable verdicts of the match — the rows
 * with the verdict LIBRARY to {@code library.jar}, everything else (APP, MIXED,
 * UNKNOWN, LIKELY_LIBRARY, the twins) to {@code rest.jar}. The policy of the entries:
 * every non-class resource and directory entry goes to {@code rest.jar}, the signature
 * entries go to neither part, and a multi-release family follows its base class — one
 * class is never separated from its own versions. The classes are addressed through
 * the applied map «new → obf» when the run renamed before the split, so the counters
 * of the parts are counted by the verdicts of the input rows; the bytes are the
 * renamed ones. {@code --split} without {@code --rename} is legal and splits the input
 * space under its own names. An empty part is still written — an empty jar. A failed
 * rename post-check skips the split: an unpublished jar is not split.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class KnownMatchSplitTest {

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

    private static final String GREETER_LIKE = GREETER.replace("lib.greeter", "a");

    private static final String BASE_CLASS = """
            package a;

            public class Base {
            }
            """;

    private static final String CLIENT = """
            package a;

            public class Client {
                public Object make() {
                    return new Greeter().hello();
                }
            }
            """;

    private static final String STRANGER = """
            package a;

            public class Stranger {
                public int mark() {
                    return "str-one".length();
                }
            }
            """;

    private static final String HUB = """
            package lib.hub;

            public class Hub {
                public String alpha() {
                    return "hub-alpha";
                }

                public String beta() {
                    return "hub-beta";
                }
            }
            """;

    private static String derived(String pkg, String name, String base, String mark) {
        return "package " + pkg + ";\n\npublic class " + name + " extends " + base
                + " {\n    public String mark() {\n        return \"" + mark + "\";\n    }\n}\n";
    }

    private static final String KEPT = "package lib.extra;\n\npublic class Kept {\n}\n";

    private static final String CLEAN = """
            package lib.clean;

            public class Clean {
                public String t() {
                    return "clean-one";
                }

                public String s() {
                    return "clean-two";
                }
            }
            """;

    private static final String RC_ONE = """
            package lib.rc;

            public class RcOne {
                public String t() {
                    return "rc-one";
                }
            }
            """;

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

    private static Path libBase;
    private static Path hubBase;
    private static Path waveLibBase;
    private static Path happyInput;
    private static Path relInput;
    private static Path resourceInput;
    private static Path signedInput;
    private static Path multiReleaseInput;
    private static Path waveInput;
    private static Path singleInput;

    @BeforeClass
    public void buildTheFixtures() throws Exception {
        Map<String, String> lib = new LinkedHashMap<>();
        lib.put("lib/greeter/Greeter.java", GREETER);
        fillers(lib);
        libBase = jarOf(ClassFileFixtures.compileDirectory(lib, "--release", "8"), "lib-base.jar");

        Map<String, String> hub = new LinkedHashMap<>();
        hub.put("lib/hub/Hub.java", HUB);
        hub.put("lib/impl/Impl.java", derived("lib.impl", "Impl", "lib.hub.Hub", "impl-mark"));
        hub.put("lib/peer/Peer.java", derived("lib.peer", "Peer", "lib.hub.Hub", "peer-mark"));
        hub.put("lib/pair/Pair.java", derived("lib.pair", "Pair", "lib.hub.Hub", "pair-mark"));
        hub.put("lib/extra/Kept.java", KEPT);
        hub.put("lib/extra/KeptUser.java", derived("lib.extra", "KeptUser", "lib.extra.Kept", "kept-mark"));
        fillers(hub);
        hubBase = jarOf(ClassFileFixtures.compileDirectory(hub, "--release", "8"), "hub-base.jar");

        Map<String, String> rel = new LinkedHashMap<>();
        rel.put("a/HubLike.java", HUB.replace("lib.hub", "a").replace("Hub", "HubLike"));
        rel.put("a/Impl2.java", derived("a", "Impl2", "HubLike", "impl-mark"));
        rel.put("a/Peer2.java", derived("a", "Peer2", "HubLike", "peer-mark"));
        rel.put("a/Pair1.java", derived("a", "Pair1", "HubLike", "pair-mark"));
        rel.put("a/Pair2.java", derived("a", "Pair2", "HubLike", "pair-mark"));
        rel.put("lib/extra/Kept.java", KEPT);
        rel.put("a/KeptUser.java", derived("a", "KeptUser", "lib.extra.Kept", "kept-mark"));
        relInput = jarOf(ClassFileFixtures.compileDirectory(rel, "--release", "8"), "rel-input.jar");

        Map<String, String> waveLib = new LinkedHashMap<>();
        waveLib.put("lib/rc/RcOne.java", RC_ONE);
        waveLib.put("lib/clean/Clean.java", CLEAN);
        fillers(waveLib);
        waveLibBase = jarOf(ClassFileFixtures.compileDirectory(waveLib, "--release", "8"), "wave-lib-base.jar");
        Map<String, String> wave = new LinkedHashMap<>();
        wave.put("a/RcLike.java", RC_LIKE);
        wave.put("a/Clean.java", CLEAN.replace("lib.clean", "a"));
        waveInput = jarOf(ClassFileFixtures.compileDirectory(wave, "--release", "8"), "wave-input.jar");

        Map<String, String> happy = new LinkedHashMap<>();
        happy.put("a/Base.java", BASE_CLASS);
        happy.put("a/Greeter.java", GREETER_LIKE);
        happy.put("a/Client.java", CLIENT);
        happy.put("a/Stranger.java", STRANGER);
        happyInput = jarOf(ClassFileFixtures.compileDirectory(happy, "--release", "8"), "happy-input.jar");

        Map<String, String> single = new LinkedHashMap<>();
        single.put("a/Greeter.java", GREETER_LIKE);
        singleInput = jarOf(ClassFileFixtures.compileDirectory(single, "--release", "8"), "single-input.jar");

        // the resource input: classes, a manifest, a text resource and directory entries
        Path classes = ClassFileFixtures.compileDirectory(single, "--release", "8");
        resourceInput = JarFixtures.jar()
                .addAll(JarFixtures.classFiles(classes))
                .add(JarFixtures.file("META-INF/MANIFEST.MF", JarFixtures.manifest()))
                .add(JarFixtures.file("META-INF/README.txt", "not a class".getBytes(StandardCharsets.UTF_8)))
                .add(JarFixtures.directory("lib/"))
                .write(Files.createTempDirectory("known-match-split").resolve("resource-input.jar"));

        signedInput = JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(Files.createTempDirectory("known-match-split").resolve("signed-input.jar"));
        Assert.assertTrue(JarFixtures.sign(signedInput), "the fixture jar is signed");

        // the multi-release input: the family of a/Greeter — the base file and the file
        // of the version 9 — beside a stranger class
        byte[] greeter = Files.readAllBytes(classes.resolve("a/Greeter.class"));
        byte[] stranger = Files.readAllBytes(ClassFileFixtures.compileDirectory(Map.of(
                        "a/Stranger.java", STRANGER), "--release", "8").resolve("a/Stranger.class"));
        multiReleaseInput = JarFixtures.jar()
                .add(JarFixtures.file("a/Greeter.class", greeter))
                .add(JarFixtures.file("META-INF/versions/9/a/Greeter.class", greeter))
                .add(JarFixtures.file("a/Stranger.class", stranger))
                .write(Files.createTempDirectory("known-match-split").resolve("mr-input.jar"));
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

    private static Path jarOf(Path classes, String name) throws IOException {
        return JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(Files.createTempDirectory("known-match-split").resolve(name));
    }

    private record Run(int exitCode, String summary) {
    }

    private static Run run(String... args) throws IOException {
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(args, new PrintStream(sink, true, StandardCharsets.UTF_8));
        return new Run(exitCode, sink.toString(StandardCharsets.UTF_8));
    }

    /** The entries of a jar by path, unpacked; directory entries are not listed. */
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

    /** Whether the jar holds an entry under the path, including the directory entries. */
    private static boolean holds(Path jar, String path) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            return zip.getEntry(path) != null;
        }
    }

    /** The verdict of every class of the report, keyed by the obfuscated binary name. */
    private static Map<String, String> verdicts(Path report) throws IOException {
        Map<String, String> out = new TreeMap<>();
        for (String line : Files.readAllLines(report, StandardCharsets.UTF_8)) {
            String[] cells = line.split("\t", -1);
            if (cells.length >= 3 && !cells[0].equals("obf")) {
                out.put(cells[0], cells[1]);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ the parts

    public void theLibraryPartHoldsTheLibraryVerdictsAndTheRestTheOthers() throws Exception {
        Path work = Files.createTempDirectory("known-match-split");
        Path report = work.resolve("match-report.tsv");
        Path split = Files.createDirectory(work.resolve("split"));
        Run outcome = run("--known", libBase.toString(), "--report", report.toString(),
                "--split", split.toString(), happyInput.toString());
        Assert.assertEquals(outcome.exitCode(), 0, outcome.summary());
        Map<String, String> byObf = verdicts(report);
        Assert.assertEquals(byObf.get("a/Greeter"), "LIBRARY", "the fixture holds the LIBRARY row: "
                + byObf);
        Assert.assertTrue(byObf.containsValue("UNKNOWN"),
                "the fixture holds other verdicts beside the LIBRARY one: " + byObf);
        // the parts follow the verdicts of the report rows, one class file per class
        Map<String, byte[]> library = unpacked(split.resolve("library.jar"));
        Map<String, byte[]> rest = unpacked(split.resolve("rest.jar"));
        Set<String> expectedLibrary = new TreeSet<>();
        Set<String> expectedRest = new TreeSet<>();
        for (Map.Entry<String, String> row : byObf.entrySet()) {
            (row.getValue().equals("LIBRARY") ? expectedLibrary : expectedRest)
                    .add(row.getKey() + ".class");
        }
        Assert.assertEquals(library.keySet(), expectedLibrary,
                "the LIBRARY verdict classes are in library.jar");
        Assert.assertEquals(rest.keySet(), expectedRest,
                "every other verdict class is in rest.jar");
        // the bytes of both parts are the input bytes: the split without a rename
        // carries the obf space as it is
        Map<String, byte[]> input = unpacked(happyInput);
        Assert.assertEquals(library.get("a/Greeter.class"), input.get("a/Greeter.class"));
        Assert.assertEquals(rest.get("a/Base.class"), input.get("a/Base.class"));
    }

    public void theSummaryCountsThePartsAndTheirVerdicts() throws Exception {
        Path work = Files.createTempDirectory("known-match-split");
        Path report = work.resolve("match-report.tsv");
        Path split = Files.createDirectory(work.resolve("split"));
        Run outcome = run("--known", libBase.toString(), "--report", report.toString(),
                "--split", split.toString(), happyInput.toString());
        Assert.assertEquals(outcome.exitCode(), 0, outcome.summary());
        Map<String, String> byObf = verdicts(report);
        long libraryClasses = byObf.values().stream().filter("LIBRARY"::equals).count();
        long restClasses = byObf.size() - libraryClasses;
        Assert.assertTrue(outcome.summary().contains(
                        "split: library " + libraryClasses + " entries / " + libraryClasses
                                + " classes, rest " + restClasses + " entries / " + restClasses
                                + " classes"),
                "the split line counts the parts: " + outcome.summary());
        // the census of the verdicts of the parts, the fixed order of the verdicts,
        // only the non-zero counts: the counts follow the report rows
        StringBuilder census = new StringBuilder("split verdicts: library");
        appendCensus(census, byObf.values(), "LIBRARY");
        census.append("; rest");
        for (String verdict : List.of("APP", "MIXED", "UNKNOWN", "LIKELY_LIBRARY")) {
            appendCensus(census, byObf.values(), verdict);
        }
        Assert.assertTrue(outcome.summary().contains(census.toString()),
                "the verdict census is spelled: " + outcome.summary());
    }

    /** Appends one non-zero census segment to the line under construction. */
    private static void appendCensus(StringBuilder line, java.util.Collection<String> verdicts,
            String verdict) {
        long count = verdicts.stream().filter(verdict::equals).count();
        if (count > 0) {
            line.append(' ').append(verdict).append(' ').append(count);
        }
    }

    public void theResourcesAndDirectoriesGoToTheRestPart() throws Exception {
        Path work = Files.createTempDirectory("known-match-split");
        Path report = work.resolve("match-report.tsv");
        Path split = Files.createDirectory(work.resolve("split"));
        Run outcome = run("--known", libBase.toString(), "--report", report.toString(),
                "--split", split.toString(), resourceInput.toString());
        Assert.assertEquals(outcome.exitCode(), 0, outcome.summary());
        Assert.assertTrue(holds(split.resolve("rest.jar"), "META-INF/MANIFEST.MF"),
                "the manifest is a resource of the rest part");
        Assert.assertTrue(holds(split.resolve("rest.jar"), "META-INF/README.txt"),
                "the text resource is in the rest part");
        Assert.assertTrue(holds(split.resolve("rest.jar"), "lib/"),
                "the directory entries are in the rest part");
        Assert.assertFalse(holds(split.resolve("library.jar"), "META-INF/MANIFEST.MF"),
                "the library part holds no resources");
        Assert.assertTrue(unpacked(split.resolve("library.jar"))
                .containsKey("a/Greeter.class"), "the class is split by its verdict");
    }

    public void theSignaturesGoToNeitherPart() throws Exception {
        Path work = Files.createTempDirectory("known-match-split");
        Path report = work.resolve("match-report.tsv");
        Path split = Files.createDirectory(work.resolve("split"));
        Run outcome = run("--known", libBase.toString(), "--report", report.toString(),
                "--split", split.toString(), signedInput.toString());
        Assert.assertEquals(outcome.exitCode(), 0, outcome.summary());
        for (String part : List.of("library.jar", "rest.jar")) {
            for (String path : unpacked(split.resolve(part)).keySet()) {
                Assert.assertFalse(path.startsWith("META-INF/") && (path.endsWith(".SF")
                                || path.endsWith(".RSA") || path.endsWith(".DSA") || path.endsWith(".EC")),
                        "the signature entries are in no part: " + part + " holds " + path);
            }
        }
        // the signed input really held signatures the split had to leave out
        Assert.assertTrue(unpacked(signedInput).keySet().stream().anyMatch(
                        path -> path.endsWith(".SF") || path.endsWith(".RSA")),
                "the fixture input is signed");
    }

    public void theLikelyLibraryRowGoesToTheRestPart() throws Exception {
        Path work = Files.createTempDirectory("known-match-split");
        Path report = work.resolve("match-report.tsv");
        Path split = Files.createDirectory(work.resolve("split"));
        Run outcome = run("--known", waveLibBase.toString(), "--rule", "wave2=true",
                "--report", report.toString(), "--split", split.toString(), waveInput.toString());
        Assert.assertEquals(outcome.exitCode(), 0, outcome.summary());
        Map<String, String> byObf = verdicts(report);
        Assert.assertEquals(byObf.get("a/RcLike"), "LIKELY_LIBRARY",
                "the wave fixture holds the LIKELY_LIBRARY row: " + byObf);
        Map<String, byte[]> library = unpacked(split.resolve("library.jar"));
        Map<String, byte[]> rest = unpacked(split.resolve("rest.jar"));
        Assert.assertTrue(library.containsKey("a/Clean.class"), "the LIBRARY row is in the library part");
        Assert.assertTrue(rest.containsKey("a/RcLike.class"),
                "the LIKELY_LIBRARY row is in the rest part, never in library.jar");
        Assert.assertTrue(outcome.summary().contains("LIKELY_LIBRARY 1"),
                "the census spells the wave row in the rest part: " + outcome.summary());
    }

    public void theMultiReleaseFamilyIsNotSeparated() throws Exception {
        Path work = Files.createTempDirectory("known-match-split");
        Path report = work.resolve("match-report.tsv");
        Path split = Files.createDirectory(work.resolve("split"));
        Run outcome = run("--known", libBase.toString(), "--report", report.toString(),
                "--split", split.toString(), multiReleaseInput.toString());
        Assert.assertEquals(outcome.exitCode(), 0, outcome.summary());
        Map<String, byte[]> library = unpacked(split.resolve("library.jar"));
        Map<String, byte[]> rest = unpacked(split.resolve("rest.jar"));
        Assert.assertTrue(library.containsKey("a/Greeter.class"), "the base file is in the library part");
        Assert.assertTrue(library.containsKey("META-INF/versions/9/a/Greeter.class"),
                "the version 9 file follows its base: the family is not separated");
        Assert.assertTrue(rest.containsKey("a/Stranger.class"), "the stranger is in the rest part");
        Assert.assertFalse(rest.containsKey("META-INF/versions/9/a/Greeter.class"),
                "no version file is left in the rest part");
    }

    public void anEmptyPartIsWrittenAsAnEmptyJar() throws Exception {
        Path work = Files.createTempDirectory("known-match-split");
        Path report = work.resolve("match-report.tsv");
        // no class of the strangers input matches the greeter base: the library part is
        // written anyway, and it is an empty jar
        Map<String, String> strangers = new LinkedHashMap<>();
        strangers.put("a/Stranger.java", STRANGER);
        Path strangersInput = jarOf(ClassFileFixtures.compileDirectory(strangers, "--release", "8"),
                "strangers-input.jar");
        Path librarySplit = Files.createDirectory(work.resolve("library-split"));
        Run outcome = run("--known", libBase.toString(), "--report", report.toString(),
                "--split", librarySplit.toString(), strangersInput.toString());
        Assert.assertEquals(outcome.exitCode(), 0, outcome.summary());
        Assert.assertTrue(Files.exists(librarySplit.resolve("library.jar")), "the empty part is written");
        Assert.assertEquals(unpacked(librarySplit.resolve("library.jar")).keySet(), new TreeMap<>().keySet(),
                "the empty library part is an empty jar");
        // and the rest part of a jar whose every class is LIBRARY holds only the
        // non-class entries — without any, it is empty as well
        Path restSplit = Files.createDirectory(work.resolve("rest-split"));
        Path singleReport = work.resolve("single-report.tsv");
        Run single = run("--known", libBase.toString(), "--report", singleReport.toString(),
                "--split", restSplit.toString(), singleInput.toString());
        Assert.assertEquals(single.exitCode(), 0, single.summary());
        Assert.assertTrue(Files.exists(restSplit.resolve("rest.jar")), "the empty part is written");
        Assert.assertEquals(unpacked(restSplit.resolve("rest.jar")).keySet(), new TreeMap<>().keySet(),
                "the empty rest part is an empty jar");
        Assert.assertEquals(verdicts(singleReport).get("a/Greeter"), "LIBRARY",
                "the fixture is the all-LIBRARY one");
    }

    public void theSplitWithoutRenameIsLegalAndSplitsTheObfSpace() throws Exception {
        Path work = Files.createTempDirectory("known-match-split");
        Path report = work.resolve("match-report.tsv");
        Path split = Files.createDirectory(work.resolve("split"));
        Run outcome = run("--known", libBase.toString(), "--report", report.toString(),
                "--split", split.toString(), happyInput.toString());
        Assert.assertEquals(outcome.exitCode(), 0, outcome.summary());
        Assert.assertTrue(unpacked(split.resolve("library.jar")).containsKey("a/Greeter.class"),
                "without a rename the parts carry the input names");
        Assert.assertFalse(Files.exists(work.resolve("out.jar")), "no destination is written without --rename");
    }

    // ----------------------------------------------------- the rename combination

    public void theSplitAfterRenameUsesTheNewNamesAndTheInputVerdicts() throws Exception {
        // with a rename the parts hold the new names, the counters stay by the verdicts
        // of the input rows: the LIBRARY row a/Greeter lands in the library part under
        // lib/greeter/Greeter.class, the UNKNOWN classes keep their names in the rest
        Path work = Files.createTempDirectory("known-match-split");
        Path report = work.resolve("match-report.tsv");
        Path split = Files.createDirectory(work.resolve("split"));
        Path out = work.resolve("out.jar");
        Run outcome = run("--known", libBase.toString(), "--report", report.toString(),
                "--rename", out.toString(), "--split", split.toString(), happyInput.toString());
        Assert.assertEquals(outcome.exitCode(), 0, outcome.summary());
        Assert.assertTrue(outcome.summary().contains("publish: " + out), outcome.summary());
        Map<String, String> byObf = verdicts(report);
        Assert.assertEquals(byObf.get("a/Greeter"), "LIBRARY", "the fixture holds the LIBRARY row");
        long libraryClasses = byObf.values().stream().filter("LIBRARY"::equals).count();
        long restClasses = byObf.size() - libraryClasses;
        Assert.assertTrue(outcome.summary().contains(
                        "split: library " + libraryClasses + " entries / " + libraryClasses
                                + " classes, rest " + restClasses + " entries / " + restClasses
                                + " classes"),
                "the counters are the input verdicts, the bytes are the renamed ones: "
                        + outcome.summary());
        Map<String, byte[]> library = unpacked(split.resolve("library.jar"));
        Map<String, byte[]> rest = unpacked(split.resolve("rest.jar"));
        Set<String> expectedLibrary = new TreeSet<>();
        Set<String> expectedRest = new TreeSet<>();
        for (Map.Entry<String, String> row : byObf.entrySet()) {
            String path = row.getKey().equals("a/Greeter")
                    ? "lib/greeter/Greeter.class" : row.getKey() + ".class";
            (row.getValue().equals("LIBRARY") ? expectedLibrary : expectedRest).add(path);
        }
        Assert.assertEquals(library.keySet(), expectedLibrary,
                "the renamed LIBRARY class is in the library part under its new path, the others keep their input names");
        Assert.assertEquals(rest.keySet(), expectedRest,
                "the other classes keep their input names in the rest part");
        Map<String, byte[]> renamed = unpacked(out);
        Assert.assertEquals(library.get("lib/greeter/Greeter.class"),
                renamed.get("lib/greeter/Greeter.class"),
                "the library part carries the renamed bytes, not the input ones");

        // the twins: two LIBRARY rows renamed to lib/pair/Pair$$twin<N> — the verdict
        // of the input rows routes them, the parts hold the honest twin names
        Path twinSplit = Files.createDirectory(work.resolve("twin-split"));
        Path twinReport = work.resolve("twin-report.tsv");
        Path twinOut = work.resolve("twin.jar");
        Run twins = run("--known", hubBase.toString(), "--report", twinReport.toString(),
                "--rename", twinOut.toString(), "--split", twinSplit.toString(), relInput.toString());
        Assert.assertEquals(twins.exitCode(), 0, twins.summary());
        Map<String, byte[]> twinLibrary = unpacked(twinSplit.resolve("library.jar"));
        Assert.assertTrue(twinLibrary.containsKey("lib/pair/Pair$$twin1.class"),
                twinLibrary.keySet().toString());
        Assert.assertTrue(twinLibrary.containsKey("lib/pair/Pair$$twin2.class"),
                twinLibrary.keySet().toString());
        Assert.assertFalse(twinLibrary.containsKey("a/Pair1.class"),
                "the parts hold the renamed names: " + twinLibrary.keySet());
        long libraryRows = verdicts(twinReport).values().stream().filter("LIBRARY"::equals).count();
        long libraryPart = twinLibrary.keySet().stream().filter(p -> p.endsWith(".class")).count();
        Assert.assertEquals(libraryPart, libraryRows,
                "the class counters of the parts are counted by the verdicts of the input rows");
    }

    public void aFailedRenamePostCheckSkipsTheSplitAndFailsTheRun() throws Exception {
        Path work = Files.createTempDirectory("known-match-split");
        Path report = work.resolve("match-report.tsv");
        Path split = Files.createDirectory(work.resolve("split"));
        Path out = work.resolve("out.jar");
        KnownMatch handler = new KnownMatch();
        handler.hook(new KnownMatchApply.Hook() {
            @Override
            public void afterApply(annotate4j.classfile.manipulator.space.ClassSpace space,
                    Map<String, String> applied) {
                // the model is broken after the application: the class answers to its new
                // name already, so the corruption takes the applied name of the request
                KnownMatchApplyTest.corruptThisClass(space, applied.values().iterator().next());
            }
        });
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = handler.run(new String[]{
                "--known", libBase.toString(), "--report", report.toString(),
                "--rename", out.toString(), "--split", split.toString(),
                happyInput.toString()}, new PrintStream(sink, true, StandardCharsets.UTF_8));
        String summary = sink.toString(StandardCharsets.UTF_8);
        Assert.assertEquals(exitCode, 1, "the failed post-check fails the run: " + summary);
        Assert.assertFalse(Files.exists(out), "the destination is not published");
        Assert.assertFalse(Files.exists(split.resolve("library.jar")),
                "the split is not performed: no library part");
        Assert.assertFalse(Files.exists(split.resolve("rest.jar")),
                "the split is not performed: no rest part");
        Assert.assertFalse(summary.contains("split:"), "no split lines in the summary: " + summary);
        Assert.assertTrue(summary.contains("publish: not published"), summary);
    }

    public void twoRunsSplitDeterministically() throws Exception {
        Path work = Files.createTempDirectory("known-match-split");
        Path split = Files.createDirectory(work.resolve("split"));
        Run first = run("--known", hubBase.toString(), "--report",
                work.resolve("first.tsv").toString(), "--rename", work.resolve("first.jar").toString(),
                "--split", split.toString(), relInput.toString());
        Assert.assertEquals(first.exitCode(), 0, first.summary());
        // the second run over fresh parts: both parts are written again the same way
        Path secondSplit = Files.createDirectory(work.resolve("second-split"));
        Run second = run("--known", hubBase.toString(), "--report",
                work.resolve("second.tsv").toString(), "--rename", work.resolve("second.jar").toString(),
                "--split", secondSplit.toString(), relInput.toString());
        Assert.assertEquals(second.exitCode(), 0, second.summary());
        for (String part : List.of("library.jar", "rest.jar")) {
            Map<String, byte[]> one = unpacked(split.resolve(part));
            Map<String, byte[]> two = unpacked(secondSplit.resolve(part));
            Assert.assertEquals(one.keySet(), two.keySet(), part + " holds the same entries");
            for (String name : one.keySet()) {
                Assert.assertTrue(Arrays.equals(one.get(name), two.get(name)),
                        part + "! " + name + " is written the same both times");
            }
        }
    }

    // ------------------------------------------------------------------ preflight

    public void theSplitNeedsExactlyOneInput() {
        Path work = tempDirectory();
        try {
            run("--known", libBase.toString(), "--report", work.resolve("report.tsv").toString(),
                    "--split", work.resolve("split").toString(),
                    happyInput.toString(), singleInput.toString());
            Assert.fail("the split applies one input jar, two are a wrong command line");
        } catch (IllegalArgumentException e) {
            Assert.assertTrue(e.getMessage().contains("exactly one input"),
                    "the error spells the one-input rule: " + e.getMessage());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public void theSplitCannotCombineWithEvaluate() {
        Path work = tempDirectory();
        try {
            run("--known", libBase.toString(), "--report", work.resolve("report.tsv").toString(),
                    "--split", work.resolve("split").toString(), "--evaluate",
                    work.resolve("report.tsv").toString(), "--mapping",
                    work.resolve("mapping.txt").toString(), happyInput.toString());
            Assert.fail("the split matches nothing in the evaluate mode");
        } catch (IllegalArgumentException e) {
            Assert.assertTrue(e.getMessage().contains("--split"),
                    "the error names the flag: " + e.getMessage());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------------------------------------------------------------- helpers

    private static Path tempDirectory() {
        try {
            return Files.createTempDirectory("known-match-split");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
