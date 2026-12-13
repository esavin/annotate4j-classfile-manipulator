package annotate4j.classfile.manipulator.handler;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.manipulator.match.MappingFile;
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
import java.util.List;
import java.util.Map;

/**
 * The mapping output of the apply pipeline (stage 5, task 5.3): {@code --mapping-out
 * <file>} writes the mapping of the R8/ProGuard format in the standard direction
 * {@code restored -> obfuscated:} over the applied class renames alone — the refused
 * requests and the already-named rows are out, the twins of the decision D7 are in
 * under their {@code $$twin<N>} names. The names are dotted, the file is sorted by the
 * restored name, UTF-8, without a header or a date, and two runs of one command line
 * write a byte-identical file. The file is written only after the destination of the
 * jar is published: the mapping always matches the written jar. {@code MappingFile.parse}
 * reads it as an independent consumer and pairs the names back.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class KnownMatchMappingTest {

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

    private static final String GREETER_LIKE = GREETER.replace("lib.greeter", "a");
    private static final String HIDDEN_LIKE = HIDDEN.replace("lib.hidden", "a");

    private static final String USE = """
            package a;

            class Use {
                static int use() {
                    return new Hidden().one().length();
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
    private static Path accessInput;
    private static Path relInput;
    private static Path waveInput;

    @BeforeClass
    public void buildTheFixtures() throws Exception {
        Map<String, String> lib = new LinkedHashMap<>();
        lib.put("lib/greeter/Greeter.java", GREETER);
        lib.put("lib/hidden/Hidden.java", HIDDEN);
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

        Map<String, String> happy = new LinkedHashMap<>();
        happy.put("a/Greeter.java", GREETER_LIKE);
        happyInput = jarOf(ClassFileFixtures.compileDirectory(happy, "--release", "8"), "happy-input.jar");

        Map<String, String> access = new LinkedHashMap<>();
        access.put("a/Greeter.java", GREETER_LIKE);
        access.put("a/Hidden.java", HIDDEN_LIKE);
        access.put("a/Use.java", USE);
        accessInput = jarOf(ClassFileFixtures.compileDirectory(access, "--release", "8"), "access-input.jar");

        Map<String, String> wave = new LinkedHashMap<>();
        wave.put("a/RcLike.java", RC_LIKE);
        wave.put("a/Clean.java", CLEAN.replace("lib.clean", "a"));
        waveInput = jarOf(ClassFileFixtures.compileDirectory(wave, "--release", "8"), "wave-input.jar");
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
                .write(Files.createTempDirectory("known-match-mapping").resolve(name));
    }

    /** Runs the handler with the given arguments and returns the pair exit code, summary. */
    private static Outcome run(String... args) throws IOException {
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exitCode = new KnownMatch().run(args, new PrintStream(sink, true, StandardCharsets.UTF_8));
        return new Outcome(exitCode, sink.toString(StandardCharsets.UTF_8));
    }

    private record Outcome(int exitCode, String summary) {
    }

    private static Path applyReportOf(Path report) {
        String name = report.getFileName().toString();
        String base = name.endsWith(".tsv") ? name.substring(0, name.length() - 4) : name;
        return report.resolveSibling(base + "-apply.tsv");
    }

    // ------------------------------------------------------------------ the file

    public void theMappingOutHoldsTheAppliedRenamesOnly() throws Exception {
        Path work = Files.createTempDirectory("known-match-mapping");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        Path mapping = work.resolve("mapping-out.txt");
        Outcome outcome = run("--known", libBase.toString(), "--report", report.toString(),
                "--rename", out.toString(), "--mapping-out", mapping.toString(),
                accessInput.toString());
        Assert.assertEquals(outcome.exitCode(), 0, outcome.summary());
        // a/Greeter is applied, a/Hidden is refused (E-ACCESS-BROKEN): the mapping
        // holds the applied one and never the refused one
        List<String> lines = Files.readAllLines(mapping, StandardCharsets.UTF_8);
        Assert.assertEquals(lines, List.of("lib.greeter.Greeter -> a.Greeter:"), lines.toString());
    }

    public void theMappingOutCarriesTheTwinsAndSkipsTheAlreadyNamed() throws Exception {
        Path work = Files.createTempDirectory("known-match-mapping");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        Path mapping = work.resolve("mapping-out.txt");
        Outcome outcome = run("--known", hubBase.toString(), "--report", report.toString(),
                "--rename", out.toString(), "--mapping-out", mapping.toString(),
                relInput.toString());
        Assert.assertEquals(outcome.exitCode(), 0, outcome.summary());
        // the twins are applied changes and take their $$twin<N> names; the kept anchor
        // lib/extra/Kept is already named and is not an applied change
        List<String> lines = Files.readAllLines(mapping, StandardCharsets.UTF_8);
        Assert.assertEquals(lines, List.of(
                "lib.extra.KeptUser -> a.KeptUser:",
                "lib.hub.Hub -> a.HubLike:",
                "lib.impl.Impl -> a.Impl2:",
                "lib.pair.Pair$$twin1 -> a.Pair1:",
                "lib.pair.Pair$$twin2 -> a.Pair2:",
                "lib.peer.Peer -> a.Peer2:"), lines.toString());
    }

    public void theIndependentConsumerPairsTheNamesWithTheApplyReport() throws Exception {
        Path work = Files.createTempDirectory("known-match-mapping");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        Path mapping = work.resolve("mapping-out.txt");
        Outcome outcome = run("--known", hubBase.toString(), "--report", report.toString(),
                "--rename", out.toString(), "--mapping-out", mapping.toString(),
                relInput.toString());
        Assert.assertEquals(outcome.exitCode(), 0, outcome.summary());
        MappingFile parsed = MappingFile.parse(mapping);
        List<String> rows = Files.readAllLines(applyReportOf(report), StandardCharsets.UTF_8);
        int renamed = 0;
        for (String row : rows.subList(1, rows.size())) {
            String[] cells = row.split("\t", -1);
            if (cells[1].equals("RENAMED")) {
                renamed++;
                // the parse keys every class by the obfuscated side of its line — the
                // direction of the format — so the pairing reads originals(obf) and
                // finds the restored name, exactly what the acceptance of 5.1 asks of
                // the truth mapping
                Assert.assertTrue(parsed.originals(cells[0]).contains(cells[2]),
                        "the independent consumer pairs " + cells[2] + " with " + cells[0]
                                + " (MappingFile.parse of the mapping out)");
                Assert.assertEquals(parsed.category(cells[0]), MappingFile.Category.PURE,
                        "one renamed original per applied class");
            }
        }
        Assert.assertEquals(renamed, 6, "every applied row pairs through the parsed mapping");
        Assert.assertEquals(parsed.classes().size(), renamed, "the mapping holds no other classes");
    }

    public void twoRunsWriteByteIdenticalMappingOut() throws Exception {
        Path work = Files.createTempDirectory("known-match-mapping");
        PrintStream sink = new PrintStream(NullOutputStream.INSTANCE, true);
        Path first = work.resolve("first.txt");
        Path second = work.resolve("second.txt");
        String[] args = new String[]{"--known", hubBase.toString(),
                "--report", work.resolve("first.tsv").toString(),
                "--rename", work.resolve("first.jar").toString(),
                "--mapping-out", first.toString(), relInput.toString()};
        Assert.assertEquals(new KnownMatch().run(args, sink), 0);
        Assert.assertEquals(new KnownMatch().run(new String[]{"--known", hubBase.toString(),
                "--report", work.resolve("second.tsv").toString(),
                "--rename", work.resolve("second.jar").toString(),
                "--mapping-out", second.toString(), relInput.toString()}, sink), 0);
        Assert.assertEquals(Files.readAllBytes(first), Files.readAllBytes(second),
                "two runs of one command line write a byte-identical mapping out");
    }

    public void theLikelyLibraryRowsGiveNoMappingLines() throws Exception {
        Path work = Files.createTempDirectory("known-match-mapping");
        Path out = work.resolve("out.jar");
        Path report = work.resolve("match-report.tsv");
        Path mapping = work.resolve("mapping-out.txt");
        Outcome outcome = run("--known", waveLibBase.toString(), "--rule", "wave2=true",
                "--report", report.toString(), "--rename", out.toString(),
                "--mapping-out", mapping.toString(), waveInput.toString());
        Assert.assertEquals(outcome.exitCode(), 0, outcome.summary());
        // a/Clean is the full row with a name; the LIKELY_LIBRARY row of a/RcLike and
        // the nameless rows never reach the mapping
        List<String> lines = Files.readAllLines(mapping, StandardCharsets.UTF_8);
        Assert.assertEquals(lines, List.of("lib.clean.Clean -> a.Clean:"), lines.toString());
    }

    public void theMappingOutIsWrittenOnlyAfterThePublish() throws Exception {
        Path work = Files.createTempDirectory("known-match-mapping");
        Path out = work.resolve("out.jar");
        Path apply = work.resolve("apply.tsv");
        Path mapping = work.resolve("mapping-out.txt");
        Map<String, String> renames = new LinkedHashMap<>();
        renames.put("a/Greeter", "lib/greeter/Greeter");
        // the red path: the post-check refuses the destination, and no mapping appears
        annotate4j.classfile.manipulator.space.ClassSpace broken =
                annotate4j.classfile.manipulator.space.ClassSpace.load(happyInput);
        KnownMatchApply pipeline = new KnownMatchApply(broken, renames, List.of(), out, apply,
                mapping, null);
        pipeline.hook(new KnownMatchApply.Hook() {
            @Override
            public void afterApply(annotate4j.classfile.manipulator.space.ClassSpace applied,
                    Map<String, String> done) {
                KnownMatchApplyTest.corruptThisClass(applied, "lib/greeter/Greeter");
            }
        });
        KnownMatchApply.Outcome outcome = pipeline.run();
        Assert.assertFalse(outcome.published(), "the post-check refused the destination");
        Assert.assertFalse(Files.exists(out), "the destination is absent");
        Assert.assertFalse(Files.exists(mapping),
                "no mapping is written when the destination is not published");
        // the green path over a fresh space: the file is written beside the published jar
        annotate4j.classfile.manipulator.space.ClassSpace green =
                annotate4j.classfile.manipulator.space.ClassSpace.load(happyInput);
        KnownMatchApply.Outcome greenOutcome = new KnownMatchApply(green, renames, List.of(),
                out, apply, mapping, null).run();
        Assert.assertTrue(greenOutcome.published(), greenOutcome.summary().toString());
        Assert.assertTrue(Files.exists(mapping), "the mapping is written after the publish");
        Assert.assertEquals(Files.readAllLines(mapping, StandardCharsets.UTF_8),
                List.of("lib.greeter.Greeter -> a.Greeter:"));
    }

    // ------------------------------------------------------------------ preflight

    public void theMappingOutNeedsTheRenameFlag() throws IOException {
        Path work = tempDirectory();
        try {
            new KnownMatch().run(new String[]{
                    "--known", libBase.toString(), "--report",
                    work.resolve("report.tsv").toString(), "--mapping-out",
                    work.resolve("mapping.txt").toString(), happyInput.toString()},
                    new PrintStream(NullOutputStream.INSTANCE));
            Assert.fail("--mapping-out without --rename is a wrong command line");
        } catch (IllegalArgumentException e) {
            Assert.assertTrue(e.getMessage().contains("--mapping-out"),
                    "the error names the flag: " + e.getMessage());
            Assert.assertTrue(e.getMessage().contains("--rename"),
                    "the error names the pairing: " + e.getMessage());
        }
    }

    public void theMappingOutNeedsExactlyOneInput() throws IOException {
        Path work = tempDirectory();
        try {
            new KnownMatch().run(new String[]{
                    "--known", libBase.toString(), "--report",
                    work.resolve("report.tsv").toString(), "--rename",
                    work.resolve("out.jar").toString(), "--mapping-out",
                    work.resolve("mapping.txt").toString(), happyInput.toString(),
                    accessInput.toString()}, new PrintStream(NullOutputStream.INSTANCE));
            Assert.fail("the apply flags rename one input jar, two are a wrong command line");
        } catch (IllegalArgumentException e) {
            Assert.assertTrue(e.getMessage().contains("exactly one input"),
                    "the error spells the one-input rule: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- helpers

    private static Path tempDirectory() {
        try {
            return Files.createTempDirectory("known-match-mapping");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** An output stream that forgets: for the runs a test does not read. */
    private static final class NullOutputStream extends java.io.OutputStream {
        static final NullOutputStream INSTANCE = new NullOutputStream();

        @Override
        public void write(int b) {
        }
    }
}
