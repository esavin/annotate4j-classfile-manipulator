package annotate4j.classfile.manipulator.handler;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.manipulator.link.Linker;
import annotate4j.classfile.manipulator.rename.RenameOracles;
import annotate4j.classfile.structure.ClassFile;
import annotate4j.classfile.structure.constantpool.ClassInfo;
import annotate4j.classfile.structure.constantpool.ConstantPoolItem;
import annotate4j.classfile.structure.constantpool.Utf8Info;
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
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The apply pipeline of the stage 5 (task 5.1): the flag {@code --rename <out.jar>}
 * turns the verdicts of the match into the requests of {@code Renamer}, refuses what
 * the mechanism cannot do (with its codes in the apply report), writes the jar and
 * publishes the destination only after the green post-check over the jar read again.
 * Pinned on synthetic bases: the happy path (one PRIMARY renamed in every reference,
 * the unchanged entries byte-identical, the staging gone after the move), the refused
 * request (a package-private use from a class the run does not rename), the rows that
 * give no requests (contributor, MIXED, verdict-only, LIKELY_LIBRARY, the nameless,
 * the twins of the task 5.2 while it is not in), the determinism of two runs, the
 * post-check that refuses the destination, the gates that block the apply, the
 * preflight of one input, and the signatures that are removed when a class changes.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class KnownMatchApplyTest {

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

    /** The package-private library class the input Hidden explains. */
    private static final String HIDDEN = """
            package lib.hidden;

            class Hidden {
                public String one() {
                    return "hidden-one";
                }

                public String two() {
                    return "hidden-two";
                }
            }
            """;

    /** The input class that matches the library Greeter. */
    private static final String GREETER_LIKE = GREETER.replace("lib.greeter", "a");

    /** The input twin of the library Hidden: package-private as the original is. */
    private static final String HIDDEN_LIKE = HIDDEN.replace("lib.hidden", "a");

    /** The input class that uses the package-private Hidden: renaming Hidden breaks it. */
    private static final String USE = """
            package a;

            class Use {
                static int use() {
                    return new Hidden().one().length();
                }
            }
            """;

    /** The client of Greeter: its reference must follow the renaming. */
    private static final String CLIENT = """
            package a;

            public class Client {
                public Object make() {
                    return new Greeter().hello();
                }
            }
            """;

    /** The original the obfuscated w3 explains: the name is a prefix of the neighbor's. */
    private static final String ANDROID = """
            package pkg;

            public class Android {
                public String os() {
                    return "android-os";
                }

                public String sdk() {
                    return "android-sdk";
                }
            }
            """;

    /** The preserved-name class whose name holds the applied name as a prefix. */
    private static final String CONTAINER = """
            package pkg;

            public class AndroidEngineContainer {
                public String engine() {
                    return "container-engine";
                }

                public String factory() {
                    return "container-factory";
                }
            }
            """;

    /** The obfuscated mirror of the original Android: the dataset case, at home scale. */
    private static final String W3 = """
            public class w3 {
                public String os() {
                    return "android-os";
                }

                public String sdk() {
                    return "android-sdk";
                }
            }
            """;

    /** The holder of the string the wave test needs. */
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

    private static final String BASE_CLASS = """
            package a;

            public class Base {
            }
            """;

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

    // ------------------------------------------------- the relational fixture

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

    // ------------------------------------------------- the wave fixture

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

    private static final String DUP = """
            package %s;

            public class Dup {
                public String mark() {
                    return "dup-mark";
                }

                public String mark2() {
                    return "dup-mark2";
                }
            }
            """;

    private static final String KIND = """
            package %s;

            public class %s {
                public String mark() {
                    return "kind-mark";
                }

                public String mark2() {
                    return "kind-mark2";
                }
            }
            """;

    // ------------------------------------------------- the mixed fixture

    /** A library donor: two methods over two distinctive strings. */
    private static String donor(String pkg, String name, String one, String two) {
        return "package " + pkg + ";\n\npublic class " + name + " {\n"
                + "    public String first() {\n        return \"" + one + "\";\n    }\n\n"
                + "    public String second() {\n        return \"" + two + "\";\n    }\n}\n";
    }

    /** A heavy donor: thirty methods over thirty distinctive strings. */
    private static String big(String pkg, String name) {
        StringBuilder out = new StringBuilder("package ").append(pkg)
                .append(";\n\npublic class ").append(name).append(" {\n");
        for (int i = 1; i <= 30; i++) {
            out.append("    public String m").append(i)
                    .append("() { return \"big-").append(i).append("\"; }\n");
        }
        return out.append("}\n").toString();
    }

    /** The merged input class: two donors explain four of its five strings. */
    private static final String PART_MIX = """
            package a;

            public class PartMix {
                public String m0() {
                    return "alpha-one";
                }

                public String m1() {
                    return "alpha-two";
                }

                public String m2() {
                    return "beta-one";
                }

                public String m3() {
                    return "beta-two";
                }

                public String m4() {
                    return "part-own";
                }
            }
            """;

    private static Path libBase;
    private static Path hubBase;
    private static Path mixedBase;
    private static Path mixedInput;
    private static Path waveLibBase;
    private static Path waveAppBase;
    private static Path happyInput;
    private static Path accessInput;
    private static Path relInput;
    private static Path waveInput;
    private static Path prefixBase;
    private static Path prefixInput;
    /** The sources of the relational input, kept for the variants of the fixture. */
    private static Map<String, String> relInputSources;

    @BeforeClass
    public void buildTheFixtures() throws Exception {
        Map<String, String> lib = new LinkedHashMap<>();
        lib.put("lib/greeter/Greeter.java", GREETER);
        lib.put("lib/hidden/Hidden.java", HIDDEN);
        lib.put("lib/rc/RcOne.java", RC_ONE);
        fillers(lib);
        libBase = jarOf(ClassFileFixtures.compileDirectory(lib, "--release", "8"), "lib-base.jar");

        Map<String, String> rel = new LinkedHashMap<>();
        rel.put("lib/hub/Hub.java", HUB);
        rel.put("lib/impl/Impl.java", derived("lib.impl", "Impl", "lib.hub.Hub", "impl-mark"));
        rel.put("lib/peer/Peer.java", derived("lib.peer", "Peer", "lib.hub.Hub", "peer-mark"));
        rel.put("lib/pair/Pair.java", derived("lib.pair", "Pair", "lib.hub.Hub", "pair-mark"));
        rel.put("lib/extra/Kept.java", KEPT);
        rel.put("lib/extra/KeptUser.java", derived("lib.extra", "KeptUser", "lib.extra.Kept", "kept-mark"));
        fillers(rel);
        hubBase = jarOf(ClassFileFixtures.compileDirectory(rel, "--release", "8"), "hub-base.jar");

        Map<String, String> relInput = new LinkedHashMap<>();
        relInput.put("a/HubLike.java", HUB.replace("lib.hub", "a").replace("Hub", "HubLike"));
        relInput.put("a/Impl2.java", """
                package a;

                public class Impl2 extends HubLike {
                    public String mark() {
                        return "impl-mark";
                    }

                    void touch(Holder holder) {
                        holder.grab();
                    }
                }
                """);
        relInput.put("a/Peer2.java", """
                package a;

                public class Peer2 extends HubLike {
                    public String mark() {
                        return "peer-mark";
                    }

                    void poke(Holder holder) {
                        holder.grab();
                    }
                }
                """);
        relInput.put("a/Pair1.java", derived("a", "Pair1", "HubLike", "pair-mark"));
        relInput.put("a/Pair2.java", derived("a", "Pair2", "HubLike", "pair-mark"));
        relInput.put("a/Holder.java", """
                package a;

                public class Holder {
                    public void grab() {
                    }
                }
                """);
        relInput.put("lib/extra/Kept.java", KEPT);
        relInput.put("a/KeptUser.java", derived("a", "KeptUser", "lib.extra.Kept", "kept-mark"));
        relInputSources = relInput;
        this.relInput = jarOf(ClassFileFixtures.compileDirectory(relInput, "--release", "8"), "rel-input.jar");

        Map<String, String> waveLib = new LinkedHashMap<>();
        waveLib.put("lib/rc/RcOne.java", RC_ONE);
        waveLib.put("lib/clean/Clean.java", CLEAN);
        waveLib.put("lib/pa/Dup.java", DUP.formatted("lib.pa"));
        waveLib.put("lib/pb/Dup.java", DUP.formatted("lib.pb"));
        waveLib.put("lib/kk/KindA.java", KIND.formatted("lib.kk", "KindA"));
        fillers(waveLib);
        waveLibBase = jarOf(ClassFileFixtures.compileDirectory(waveLib, "--release", "8"), "wave-lib-base.jar");

        // the mixed fixture: the merged class over two donors and an own string is
        // explained by the contributor analysis as MIXED (M-PARTIAL, no name), the
        // mirror of Clean beside it is a full row with a name
        Map<String, String> mixedLib = new LinkedHashMap<>();
        mixedLib.put("lib/donor/Alpha.java", donor("lib.donor", "Alpha", "alpha-one", "alpha-two"));
        mixedLib.put("lib/donor/Beta.java", donor("lib.donor", "Beta", "beta-one", "beta-two"));
        mixedLib.put("lib/rival/Ra.java", donor("lib.rival", "Ra", "rival-one", "rival-two"));
        mixedLib.put("lib/rival/Rb.java", donor("lib.rival", "Rb", "rival-one", "rival-two"));
        mixedLib.put("lib/clean/Clean.java", CLEAN);
        mixedLib.put("lib/bg/Big.java", big("lib.bg", "Big"));
        fillers(mixedLib);
        mixedBase = jarOf(ClassFileFixtures.compileDirectory(mixedLib, "--release", "8"), "mixed-base.jar");
        Map<String, String> mixedSources = new LinkedHashMap<>();
        mixedSources.put("a/PartMix.java", PART_MIX);
        mixedSources.put("a/Clean.java", CLEAN.replace("lib.clean", "a"));
        mixedInput = jarOf(ClassFileFixtures.compileDirectory(mixedSources, "--release", "8"), "mixed-input.jar");

        Map<String, String> waveApp = new LinkedHashMap<>();
        waveApp.put("app/kk/KindB.java", KIND.formatted("app.kk", "KindB"));
        waveAppBase = jarOf(ClassFileFixtures.compileDirectory(waveApp, "--release", "8"), "wave-app-base.jar");

        Map<String, String> waveInput = new LinkedHashMap<>();
        waveInput.put("a/RcLike.java", RC_LIKE.replace("rc-two", "wave-own"));
        waveInput.put("a/RcUser.java", """
                package a;

                public class RcUser extends RcLike {
                    public String own() {
                        return "rcuser-mark";
                    }
                }
                """);
        waveInput.put("a/DupLike.java", DUP.formatted("a").replace("class Dup", "class DupLike"));
        waveInput.put("a/KindLike.java", KIND.formatted("a", "KindLike"));
        waveInput.put("a/Clean.java", CLEAN.replace("lib.clean", "a"));
        this.waveInput = jarOf(ClassFileFixtures.compileDirectory(waveInput, "--release", "8"), "wave-input.jar");

        Map<String, String> happy = new LinkedHashMap<>();
        happy.put("a/Base.java", BASE_CLASS);
        happy.put("a/Greeter.java", GREETER_LIKE);
        happy.put("a/Client.java", CLIENT);
        happy.put("a/RcLike.java", RC_LIKE);
        happy.put("a/Stranger.java", STRANGER);
        happyInput = jarOf(ClassFileFixtures.compileDirectory(happy, "--release", "8"), "happy-input.jar");

        Map<String, String> access = new LinkedHashMap<>();
        access.put("a/Greeter.java", GREETER_LIKE);
        access.put("a/Hidden.java", HIDDEN_LIKE);
        access.put("a/Use.java", USE);
        accessInput = jarOf(ClassFileFixtures.compileDirectory(access, "--release", "8"), "access-input.jar");

        // the prefix collision of the dataset (the follow-up to the tasks 5.1/5.2): the
        // applied name pkg/Android is a prefix of the preserved name
        // pkg/AndroidEngineContainer, and the post-check must stay green on it
        Map<String, String> prefixBase = new LinkedHashMap<>();
        prefixBase.put("pkg/Android.java", ANDROID);
        prefixBase.put("pkg/AndroidEngineContainer.java", CONTAINER);
        fillers(prefixBase);
        this.prefixBase = jarOf(ClassFileFixtures.compileDirectory(prefixBase, "--release", "8"),
                "prefix-base.jar");
        Map<String, String> prefixInput = new LinkedHashMap<>();
        prefixInput.put("w3.java", W3);
        prefixInput.put("pkg/AndroidEngineContainer.java", CONTAINER);
        this.prefixInput = jarOf(ClassFileFixtures.compileDirectory(prefixInput, "--release", "8"),
                "prefix-input.jar");
    }

    /** A jar over one compiled directory. */
    private static Path jarOf(Path classes, String name) throws IOException {
        return JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(Files.createTempDirectory("known-match-apply").resolve(name));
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

    // ------------------------------------------------------------------ (a)

    public void theRenameFlagWritesTheAppliedJar() throws Exception {
        Path work = Files.createTempDirectory("known-match-apply");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", libBase.toString(), "--report", report.toString(),
                "--rename", out.toString(), happyInput.toString()},
                new PrintStream(sink, true, StandardCharsets.UTF_8));
        String summary = sink.toString(StandardCharsets.UTF_8);
        Assert.assertEquals(exitCode, 0, summary);
        Assert.assertTrue(summary.endsWith("RESULT: OK\n"), summary);
        Assert.assertTrue(summary.contains("rename: requested 1, applied 1, refused 0"),
                "the summary counts the pipeline: " + summary);
        Assert.assertTrue(summary.contains("write: " + out), "the summary names the written jar: " + summary);
        Assert.assertTrue(summary.contains("publish: " + out), "the summary names the published jar: " + summary);
        Assert.assertTrue(Files.exists(out), "the destination is published");
        Assert.assertFalse(Files.exists(work.resolve(".out.jar.staging.jar")),
                "the staging file is gone after the move");
        // the written jar: the class under its new name, no old path, the unchanged
        // entries from the original bytes, the reference of the client rewritten
        Map<String, byte[]> written = unpacked(out);
        Assert.assertTrue(written.containsKey("lib/greeter/Greeter.class"), written.keySet().toString());
        Assert.assertFalse(written.containsKey("a/Greeter.class"), written.keySet().toString());
        Map<String, byte[]> original = unpacked(happyInput);
        for (String unchanged : List.of("a/Base.class", "a/RcLike.class", "a/Stranger.class")) {
            Assert.assertTrue(written.containsKey(unchanged), written.keySet().toString());
            Assert.assertEquals(written.get(unchanged), original.get(unchanged),
                    unchanged + " is written from its original bytes");
        }
        // the reference of the client followed the renaming: its file changed
        Assert.assertFalse(Arrays.equals(written.get("a/Client.class"), original.get("a/Client.class")),
                "the client of the renamed class is rewritten");
        // the oracles of the renaming are green on the jar read again
        annotate4j.classfile.manipulator.space.ClassSpace reloaded =
                annotate4j.classfile.manipulator.space.ClassSpace.load(out);
        Map<String, String> classes = Map.of("a/Greeter", "lib/greeter/Greeter");
        Assert.assertTrue(RenameOracles.staleTypes(reloaded, classes).isEmpty(),
                "no old name is left: " + RenameOracles.staleTypes(reloaded, classes));
        Assert.assertTrue(RenameOracles.referencesOutside(reloaded, classes).isEmpty());
        Assert.assertTrue(RenameOracles.redumpDifferences(reloaded).isEmpty());
        // the apply report: one row per request
        List<String> lines = Files.readAllLines(applyReportOf(report), StandardCharsets.UTF_8);
        Assert.assertEquals(lines, List.of(
                "obf\taction\tnew\tcode",
                "a/Greeter\tRENAMED\tlib/greeter/Greeter\t"), lines.toString());
    }

    // ------------------------------------------------------------------ (b)

    public void aRefusedRequestIsReportedAndTheRestIsApplied() throws Exception {
        Path work = Files.createTempDirectory("known-match-apply");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", libBase.toString(), "--report", report.toString(),
                "--rename", out.toString(), accessInput.toString()},
                new PrintStream(sink, true, StandardCharsets.UTF_8));
        String summary = sink.toString(StandardCharsets.UTF_8);
        Assert.assertEquals(exitCode, 0, "a refused request is no failure of the run: " + summary);
        Assert.assertTrue(summary.endsWith("RESULT: OK\n"), summary);
        Assert.assertTrue(summary.contains("rename: requested 2, applied 1, refused 1"),
                "the summary counts the refusal: " + summary);
        Assert.assertTrue(summary.contains("E-ACCESS-BROKEN"), "the census of the refusal codes: " + summary);
        Assert.assertTrue(Files.exists(out));
        Map<String, byte[]> written = unpacked(out);
        Assert.assertTrue(written.containsKey("lib/greeter/Greeter.class"), written.keySet().toString());
        Assert.assertTrue(written.containsKey("a/Hidden.class"),
                "the refused class keeps its name: " + written.keySet());
        List<String> lines = Files.readAllLines(applyReportOf(report), StandardCharsets.UTF_8);
        Assert.assertEquals(lines, List.of(
                "obf\taction\tnew\tcode",
                "a/Greeter\tRENAMED\tlib/greeter/Greeter\t",
                "a/Hidden\tKEPT\t\tE-ACCESS-BROKEN"), lines.toString());
    }

    // ------------------------------------------------------------------ (c)

    public void rowsWithoutANameGiveNoRequests() throws Exception {
        Path work = Files.createTempDirectory("known-match-apply");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", waveLibBase.toString(), "--known-app", waveAppBase.toString(),
                "--rule", "wave2=true", "--report", report.toString(),
                "--rename", out.toString(), waveInput.toString()},
                new PrintStream(sink, true, StandardCharsets.UTF_8));
        String summary = sink.toString(StandardCharsets.UTF_8);
        Assert.assertEquals(exitCode, 0, summary);
        // only a/Clean is full with a name: the LIKELY_LIBRARY row, the verdict-only
        // band of DupLike, the kind argument of KindLike and the unknown rows give none
        Assert.assertTrue(summary.contains("rename: requested 1, applied 1, refused 0"),
                "the wave row and the nameless give no requests: " + summary);
        List<String> lines = Files.readAllLines(applyReportOf(report), StandardCharsets.UTF_8);
        Assert.assertEquals(lines, List.of(
                "obf\taction\tnew\tcode",
                "a/Clean\tRENAMED\tlib/clean/Clean\t"), lines.toString());
    }

    /**
     * The mixed border of the acceptance checklist (the plan, the stage 5 check): a
     * {@code MIXED} row carries no name by construction, so it gives no request, is
     * never renamed, spells no mapping line and lands in the rest part of the split.
     */
    public void aMixedRowGivesNoRequestAndStaysOutOfTheLibraryPart() throws Exception {
        Path work = Files.createTempDirectory("known-match-mixed");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        Path mapping = work.resolve("applied-mapping.txt");
        Path split = Files.createDirectory(work.resolve("split"));
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", mixedBase.toString(), "--report", report.toString(),
                "--rename", out.toString(), "--mapping-out", mapping.toString(),
                "--split", split.toString(), mixedInput.toString()},
                new PrintStream(sink, true, StandardCharsets.UTF_8));
        String summary = sink.toString(StandardCharsets.UTF_8);
        Assert.assertEquals(exitCode, 0, summary);
        // the fixture holds the MIXED row: the contributor analysis explains four of
        // the five strings over two donors and leaves a residue above libShare
        Map<String, String> byObf = new TreeMap<>();
        for (String line : Files.readAllLines(report, StandardCharsets.UTF_8)) {
            String[] cells = line.split("\t", -1);
            if (cells.length >= 3 && !cells[0].equals("obf")) {
                byObf.put(cells[0], cells[1]);
            }
        }
        Assert.assertEquals(byObf.get("a/PartMix"), "MIXED",
                "the fixture holds the MIXED row: " + byObf);
        // the MIXED row gives no request: the only request is the full a/Clean
        Assert.assertTrue(summary.contains("rename: requested 1, applied 1, refused 0"),
                "the MIXED row gives no request: " + summary);
        List<String> lines = Files.readAllLines(applyReportOf(report), StandardCharsets.UTF_8);
        Assert.assertEquals(lines, List.of(
                "obf\taction\tnew\tcode",
                "a/Clean\tRENAMED\tlib/clean/Clean\t"), lines.toString());
        // the written jar keeps the MIXED class under its own path and original bytes
        Map<String, byte[]> written = unpacked(out);
        Map<String, byte[]> input = unpacked(mixedInput);
        Assert.assertTrue(written.containsKey("a/PartMix.class"), written.keySet().toString());
        Assert.assertEquals(written.get("a/PartMix.class"), input.get("a/PartMix.class"),
                "the MIXED class is not renamed and keeps its original bytes");
        // the mapping holds the applied renames only: no line for the MIXED row
        Assert.assertEquals(Files.readAllLines(mapping, StandardCharsets.UTF_8),
                List.of("lib.clean.Clean -> a.Clean:"),
                "the mapping holds the applied renames only");
        // the split follows the verdicts: the MIXED class belongs to the rest part
        Map<String, byte[]> library = unpacked(split.resolve("library.jar"));
        Map<String, byte[]> rest = unpacked(split.resolve("rest.jar"));
        Assert.assertEquals(library.keySet(), Set.of("lib/clean/Clean.class"),
                "the library part holds the LIBRARY verdict class under its new name");
        Assert.assertEquals(rest.get("a/PartMix.class"), input.get("a/PartMix.class"),
                "the rest part holds the MIXED class under its own name");
    }

    public void twinRowsJoinTheRequestsSinceTheTaskFiveTwo() throws Exception {
        Path work = Files.createTempDirectory("known-match-apply");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", hubBase.toString(), "--report", report.toString(),
                "--rename", out.toString(), relInput.toString()},
                new PrintStream(sink, true, StandardCharsets.UTF_8));
        String summary = sink.toString(StandardCharsets.UTF_8);
        Assert.assertEquals(exitCode, 0, summary);
        // the full rows are HubLike, Impl2, Peer2 and KeptUser; the twins Pair1/Pair2
        // join them since the task 5.2 (the conscious re-take of the stage 5.1 border:
        // the 5.1 run pinned the twin-free requests and the task 5.2 turned them on),
        // the taken Holder gives none, the kept anchor is already named
        Assert.assertTrue(summary.contains("rename: requested 7, applied 6, refused 0"),
                "the twins join the requests: " + summary);
        Assert.assertTrue(summary.contains("rename: unchanged 1 already named"),
                "the kept anchor is spelled as unchanged: " + summary);
        List<String> lines = Files.readAllLines(applyReportOf(report), StandardCharsets.UTF_8);
        Assert.assertEquals(lines, List.of(
                "obf\taction\tnew\tcode",
                "a/HubLike\tRENAMED\tlib/hub/Hub\t",
                "a/Impl2\tRENAMED\tlib/impl/Impl\t",
                "a/KeptUser\tRENAMED\tlib/extra/KeptUser\t",
                "a/Pair1\tRENAMED\tlib/pair/Pair$$twin1\t",
                "a/Pair2\tRENAMED\tlib/pair/Pair$$twin2\t",
                "a/Peer2\tRENAMED\tlib/peer/Peer\t",
                "lib/extra/Kept\tKEPT\tlib/extra/Kept\t"), lines.toString());
    }

    // ------------------------------------------------------------------ twins (5.2)

    public void twinGroupsAreRenamedToThePrefixAndTheTwinSuffix() throws Exception {
        Path work = Files.createTempDirectory("known-match-apply");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", hubBase.toString(), "--report", report.toString(),
                "--rename", out.toString(), relInput.toString()},
                new PrintStream(sink, true, StandardCharsets.UTF_8));
        String summary = sink.toString(StandardCharsets.UTF_8);
        Assert.assertEquals(exitCode, 0, summary);
        // the twin group of the fixture: a/Pair1 and a/Pair2, one band of alternatives
        // (lib/pair/Pair), the names the matcher took away (M-NAME-AMBIGUOUS). The task
        // 5.2 (D7: «всегда») renames them despite the UNKNOWN primary: the common
        // prefix of the alternatives and the suffix $$twin<N>, N by the sorted obf
        Assert.assertTrue(summary.contains("twins: 2 classes in 1 group"),
                "the fixture holds the twin group: " + summary);
        Assert.assertTrue(summary.contains("rename: requested 7, applied 6, refused 0"),
                "the twins join the requests: " + summary);
        Assert.assertTrue(summary.contains("rename: unchanged 1 already named"), summary);
        Map<String, byte[]> written = unpacked(out);
        Assert.assertTrue(written.containsKey("lib/pair/Pair$$twin1.class"), written.keySet().toString());
        Assert.assertTrue(written.containsKey("lib/pair/Pair$$twin2.class"), written.keySet().toString());
        Assert.assertFalse(written.containsKey("lib/pair/Pair.class"),
                "the true (guessed) candidate never becomes a name of a twin: " + written.keySet());
        // the alternatives stay in the match report (the names cell of the verdict rows)
        List<String> match = Files.readAllLines(report, StandardCharsets.UTF_8);
        Assert.assertTrue(match.contains("a/Pair1\tLIBRARY\tverdict\tlib/pair/Pair\t\t\t"
                        + "M-NAME-AMBIGUOUS 1,00/1,00/3/1\t"),
                "the band of the twins stays in the report: " + match);
        List<String> lines = Files.readAllLines(applyReportOf(report), StandardCharsets.UTF_8);
        Assert.assertEquals(lines, List.of(
                "obf\taction\tnew\tcode",
                "a/HubLike\tRENAMED\tlib/hub/Hub\t",
                "a/Impl2\tRENAMED\tlib/impl/Impl\t",
                "a/KeptUser\tRENAMED\tlib/extra/KeptUser\t",
                "a/Pair1\tRENAMED\tlib/pair/Pair$$twin1\t",
                "a/Pair2\tRENAMED\tlib/pair/Pair$$twin2\t",
                "a/Peer2\tRENAMED\tlib/peer/Peer\t",
                "lib/extra/Kept\tKEPT\tlib/extra/Kept\t"), lines.toString());
    }

    public void aTwinRequestParticipatesInTheDiscard() throws Exception {
        Path work = Files.createTempDirectory("known-match-apply");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        // the input holds a class under the name the first twin would take: the twin
        // request is refused on the common grounds, its group member is renamed
        Map<String, String> sources = new LinkedHashMap<>(relInputSources);
        sources.put("lib/pair/Pair$$twin1.java", "package lib.pair;\n\npublic class Pair$$twin1 {\n}\n");
        Path input = jarOf(ClassFileFixtures.compileDirectory(sources, "--release", "8"),
                "rel-input-taken.jar");
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", hubBase.toString(), "--report", report.toString(),
                "--rename", out.toString(), input.toString()},
                new PrintStream(sink, true, StandardCharsets.UTF_8));
        String summary = sink.toString(StandardCharsets.UTF_8);
        Assert.assertEquals(exitCode, 0, "a refused twin is no failure of the run: " + summary);
        Assert.assertTrue(summary.contains("rename: requested 7, applied 5, refused 1"),
                "the taken twin name refuses the first member only: " + summary);
        Assert.assertTrue(summary.contains("E-NAME-TAKEN"), summary);
        Map<String, byte[]> written = unpacked(out);
        Assert.assertTrue(written.containsKey("lib/pair/Pair$$twin1.class"), written.keySet().toString());
        Assert.assertTrue(written.containsKey("lib/pair/Pair$$twin2.class"), written.keySet().toString());
        List<String> lines = Files.readAllLines(applyReportOf(report), StandardCharsets.UTF_8);
        Assert.assertTrue(lines.contains("a/Pair1\tKEPT\t\tE-NAME-TAKEN"), lines.toString());
        Assert.assertTrue(lines.contains("a/Pair2\tRENAMED\tlib/pair/Pair$$twin2\t"), lines.toString());
    }

    public void theTwinNameIsTheCommonPrefixAndTheSuffix() {
        // the LCP of the alternatives of the group, character-wise; the fallback of the
        // stage reading 4 guards an empty prefix with the word twin
        Assert.assertEquals(KnownMatchApply.twinName(List.of("lib/pa/Dup", "lib/pb/Dup"), 1),
                "lib/p$$twin1");
        Assert.assertEquals(KnownMatchApply.twinName(List.of("lib/pa/Dup", "lib/pb/Dup"), 12),
                "lib/p$$twin12");
        Assert.assertEquals(KnownMatchApply.twinName(List.of("lib/pair/Pair"), 1),
                "lib/pair/Pair$$twin1",
                "one alternative: the prefix is the alternative itself");
        Assert.assertEquals(KnownMatchApply.twinName(List.of("aaa/Same", "bbb/Same"), 2),
                "twin$$twin2",
                "an empty LCP falls back to the prefix twin: twin$$twin2");
        Assert.assertEquals(KnownMatchApply.twinName(List.of(), 3), "twin$$twin3",
                "no alternatives: the same fallback");
    }

    public void aContributorRowGivesNoRequestAtOnePass() throws Exception {
        Path work = Files.createTempDirectory("known-match-apply");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", hubBase.toString(), "--rule", "passes=1", "--report", report.toString(),
                "--rename", out.toString(), relInput.toString()},
                new PrintStream(sink, true, StandardCharsets.UTF_8));
        String summary = sink.toString(StandardCharsets.UTF_8);
        Assert.assertEquals(exitCode, 0, summary);
        // at one pass KeptUser is a contributor row: explained, without a name, no request
        Assert.assertTrue(summary.contains("rename: requested 2, applied 1, refused 0"),
                "the contributor row gives no request: " + summary);
        List<String> lines = Files.readAllLines(applyReportOf(report), StandardCharsets.UTF_8);
        Assert.assertEquals(lines, List.of(
                "obf\taction\tnew\tcode",
                "a/HubLike\tRENAMED\tlib/hub/Hub\t",
                "lib/extra/Kept\tKEPT\tlib/extra/Kept\t"), lines.toString());
    }

    // ------------------------------------------------------------------ (d)

    public void twoRunsWriteTheSameJarAndTheSameApplyReport() throws Exception {
        Path work = Files.createTempDirectory("known-match-apply");
        Path first = work.resolve("first.jar");
        Path second = work.resolve("second.jar");
        Path firstReport = work.resolve("first.tsv");
        Path secondReport = work.resolve("second.tsv");
        PrintStream sink = new PrintStream(OutputStreamNull.INSTANCE);
        String[] args = new String[]{"--known", hubBase.toString(),
                "--report", firstReport.toString(), "--rename", first.toString(), relInput.toString()};
        int firstExit = new KnownMatch().run(args, sink);
        Assert.assertEquals(firstExit, 0);
        Assert.assertEquals(new KnownMatch().run(new String[]{"--known", hubBase.toString(),
                "--report", secondReport.toString(), "--rename", second.toString(),
                relInput.toString()}, sink), 0);
        Map<String, byte[]> firstJar = unpacked(first);
        Map<String, byte[]> secondJar = unpacked(second);
        Assert.assertEquals(firstJar.keySet(), secondJar.keySet(),
                "two runs of one command line write the same entries");
        Assert.assertTrue(differing(firstJar, secondJar).isEmpty(),
                "two runs of one command line write the same jar by entries and unpacked content; differing: "
                        + differing(firstJar, secondJar));
        Assert.assertEquals(Files.readAllBytes(applyReportOf(firstReport)),
                Files.readAllBytes(applyReportOf(secondReport)),
                "two runs write byte-identical apply reports");
    }

    /** The entries whose unpacked content differs, for the message of a failed comparison. */
    private static List<String> differing(Map<String, byte[]> one, Map<String, byte[]> other) {
        List<String> out = new ArrayList<>();
        for (String name : one.keySet()) {
            if (!Arrays.equals(one.get(name), other.get(name))) {
                out.add(name);
            }
        }
        for (String name : other.keySet()) {
            if (!one.containsKey(name)) {
                out.add(name + " (only in the second jar)");
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ (e)

    public void aFailedPostCheckPublishesNothing() throws Exception {
        Path work = Files.createTempDirectory("known-match-apply");
        Path out = work.resolve("out.jar");
        Path apply = work.resolve("apply.tsv");
        annotate4j.classfile.manipulator.space.ClassSpace space =
                annotate4j.classfile.manipulator.space.ClassSpace.load(happyInput);
        Map<String, String> renames = new LinkedHashMap<>();
        renames.put("a/Greeter", "lib/greeter/Greeter");
        KnownMatchApply pipeline = new KnownMatchApply(space, renames, List.of(), out, apply, null);
        final List<String> broken = List.of("lib/greeter/Greeter");
        pipeline.hook(new KnownMatchApply.Hook() {
            @Override
            public void afterApply(annotate4j.classfile.manipulator.space.ClassSpace applied,
                    Map<String, String> done) {
                Assert.assertEquals(done, renames, "the hook sees the applied renames");
                corruptThisClass(applied, broken.get(0));
            }
        });
        KnownMatchApply.Outcome outcome = pipeline.run();
        Assert.assertFalse(outcome.published(), "the destination is not published");
        Assert.assertFalse(outcome.failures().isEmpty(), "the post-check found the corruption: "
                + outcome.summary());
        Assert.assertFalse(Files.exists(out), "the destination is absent");
        Assert.assertFalse(Files.exists(work.resolve(".out.jar.staging.jar")),
                "the staging file is deleted after the failed post-check");
        Assert.assertTrue(outcome.summary().stream().anyMatch(line -> line.startsWith("publish: not published")),
                "the summary marks the run not published: " + outcome.summary());
    }

    // ------------------------------------------------------------------ (f)

    public void failedGatesBlockTheRename() throws Exception {
        Path work = Files.createTempDirectory("known-match-apply");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        Path mapping = work.resolve("mapping.txt");
        Files.writeString(mapping, "app/one/One -> a/Greeter:\n", StandardCharsets.UTF_8);
        Path fakeApp = JarFixtures.jar()
                .add(JarFixtures.file("app/one/One.class", new byte[]{(byte) 0xCA, (byte) 0xFE, 0, 0}))
                .write(work.resolve("fake-app.jar"));
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", libBase.toString(), "--known-app", fakeApp.toString(),
                "--mapping", mapping.toString(), "--expect-mapping",
                "--report", report.toString(), "--rename", out.toString(), happyInput.toString()},
                new PrintStream(sink, true, StandardCharsets.UTF_8));
        String summary = sink.toString(StandardCharsets.UTF_8);
        Assert.assertEquals(exitCode, 1, "the gate of the plan fails: " + summary);
        Assert.assertTrue(summary.contains("rename: blocked by the failed gates"),
                "the summary says the apply is blocked: " + summary);
        Assert.assertFalse(Files.exists(out), "nothing is written when the gates fail");
        Assert.assertFalse(Files.exists(applyReportOf(report)),
                "no apply report when the apply is blocked");
    }

    // ------------------------------------------------------------------ (g)

    public void theRenameFlagNeedsExactlyOneInput() throws Exception {
        Path report = Files.createTempDirectory("known-match-apply").resolve("report.tsv");
        Assert.assertThrows(IllegalArgumentException.class,
                () -> new KnownMatch().run(new String[]{
                        "--rename", report.toString(), happyInput.toString(), accessInput.toString()},
                        new PrintStream(OutputStreamNull.INSTANCE)));
    }

    public void theRenameFlagCannotCombineWithEvaluate() {
        Assert.assertThrows(IllegalArgumentException.class,
                () -> new KnownMatch().run(new String[]{
                        "--rename", "out.jar", "--evaluate", "report.tsv", "--mapping", "mapping.txt",
                        happyInput.toString()}, new PrintStream(OutputStreamNull.INSTANCE)));
    }

    // ------------------------------------------------------------------ signatures

    public void thePrefixCollisionOfTheDatasetStaysGreen() throws Exception {
        // the dataset case of 2026-12-13 at home scale: the applied name pkg/Android is
        // a prefix of the preserved name pkg/AndroidEngineContainer — the state keys of
        // the oracle must not mangle the neighbor, and the post-check must stay green
        Path work = Files.createTempDirectory("known-match-apply");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", prefixBase.toString(), "--report", report.toString(),
                "--rename", out.toString(), prefixInput.toString()},
                new PrintStream(sink, true, StandardCharsets.UTF_8));
        String summary = sink.toString(StandardCharsets.UTF_8);
        Assert.assertEquals(exitCode, 0, summary);
        Assert.assertTrue(summary.endsWith("RESULT: OK\n"), summary);
        Assert.assertTrue(summary.contains("publish: " + out), "the destination is published: " + summary);
        Assert.assertTrue(summary.contains("rename: requested 2, applied 1, refused 0"), summary);
        Assert.assertTrue(Files.exists(out));
        Map<String, byte[]> written = unpacked(out);
        Assert.assertTrue(written.containsKey("pkg/Android.class"), written.keySet().toString());
        Assert.assertTrue(written.containsKey("pkg/AndroidEngineContainer.class"), written.keySet().toString());
        Assert.assertFalse(written.containsKey("w3.class"), written.keySet().toString());
        List<String> lines = Files.readAllLines(applyReportOf(report), StandardCharsets.UTF_8);
        Assert.assertEquals(lines, List.of(
                "obf\taction\tnew\tcode",
                "pkg/AndroidEngineContainer\tKEPT\tpkg/AndroidEngineContainer\t",
                "w3\tRENAMED\tpkg/Android\t"), lines.toString());
    }

    public void renamingASignedJarRemovesTheSignatures() throws Exception {
        Path work = Files.createTempDirectory("known-match-apply");
        Path signed = JarFixtures.jar().addAll(JarFixtures.classFiles(
                        ClassFileFixtures.compileDirectory(Map.of(
                                "a/Greeter.java", GREETER_LIKE,
                                "a/Base.java", BASE_CLASS), "--release", "8")))
                .write(work.resolve("signed-input.jar"));
        Assert.assertTrue(JarFixtures.sign(signed), "the fixture jar is signed");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(new String[]{
                "--known", libBase.toString(), "--report", report.toString(),
                "--rename", out.toString(), signed.toString()},
                new PrintStream(sink, true, StandardCharsets.UTF_8));
        String summary = sink.toString(StandardCharsets.UTF_8);
        Assert.assertEquals(exitCode, 0, summary);
        Assert.assertTrue(summary.matches("(?s).*write: \\S+ \\(W-SIGNATURES-REMOVED [1-9][0-9]*\\).*"),
                "the summary counts the removed signatures: " + summary);
        Map<String, byte[]> written = unpacked(out);
        for (String path : written.keySet()) {
            Assert.assertFalse(path.startsWith("META-INF/") && (path.endsWith(".SF")
                    || path.endsWith(".RSA") || path.endsWith(".DSA") || path.endsWith(".EC")),
                    "the signature entries are gone: " + path);
        }
    }

    // ---------------------------------------------------------------- helpers

    /** The apply report path the handler writes beside the match report. */
    private static Path applyReportOf(Path report) {
        String name = report.getFileName().toString();
        String base = name.endsWith(".tsv") ? name.substring(0, name.length() - 4) : name;
        return report.resolveSibling(base + "-apply.tsv");
    }

    /** The entries of a jar by path, unpacked, in the order of the central directory. */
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

    /**
     * Breaks the model of one class: its {@code this_class} name is corrupted, so the
     * jar written after the hook holds a class file that no longer declares the name
     * the renaming gave it — the post-check must see it.
     */
    static void corruptThisClass(annotate4j.classfile.manipulator.space.ClassSpace space, String name) {
        for (annotate4j.classfile.manipulator.space.StoredEntry stored : space.entries()) {
            if (!(stored instanceof annotate4j.classfile.manipulator.space.ClassFileEntry file)
                    || !file.binaryName().equals(name)) {
                continue;
            }
            ClassFile model = file.classFile();
            List<ConstantPoolItem> pool = model.getConstantPoolList();
            for (ConstantPoolItem item : pool) {
                if (item instanceof ClassInfo info) {
                    int index = info.getNameIndex() & 0xFFFF;
                    Utf8Info utf8 = (Utf8Info) pool.get(index - 1);
                    if (utf8.getBytesStr().equals(name)) {
                        byte[] bytes = "corrupted/Name".getBytes(StandardCharsets.UTF_8);
                        utf8.setBytes(bytes);
                        utf8.setLength((short) bytes.length);
                    }
                }
            }
            space.markChanged(file);
        }
    }

    /** An output stream that forgets: for the runs a test does not read. */
    private static final class OutputStreamNull extends java.io.OutputStream {
        static final OutputStreamNull INSTANCE = new OutputStreamNull();

        @Override
        public void write(int b) {
        }
    }
}
