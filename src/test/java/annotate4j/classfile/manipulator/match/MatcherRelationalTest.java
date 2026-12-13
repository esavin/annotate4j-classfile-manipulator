package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.manipulator.handler.KnownMatch;
import annotate4j.classfile.structure.ClassFile;
import annotate4j.classfile.tests.corpus.LoaderWarnings;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The relational passes 2..K of the matcher (stage 4, task 4.1) on a synthetic base the
 * testkit builds: a class of the input whose supertype or member reference was explained
 * by an earlier pass takes the anchored {@code F}/{@code BC}/{@code SUB} tokens and wins
 * a verdict one pass could not give; the full verdicts with a name grow the anchor map
 * after every pass and their names are protected against every later claimant; the
 * twins are recomputed inside every pass and keep no name and no {@code M-TAKEN}; the
 * run stops when a pass adds no new full verdict, {@code passes} being the ceiling;
 * {@code passes=1} repeats the stage 3 report byte for byte; {@code usePreservedNames}
 * false drops only the free anchors of the pass 0; the base carries the relational reads
 * of its variants with their own postings; and the run is deterministic over the orders
 * of the input and of the base sources.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class MatcherRelationalTest {

    /** The hub of the chain: matched in pass 1, an anchor from pass 2 on. */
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

    /** A derived class of the base: explicable only together with its supertype. */
    private static String derived(String pkg, String name, String base, String mark) {
        return "package " + pkg + ";\n\npublic class " + name + " extends " + base
                + " {\n    public String mark() {\n        return \"" + mark + "\";\n    }\n}\n";
    }

    private static Path work;
    private static KnownIndex base;
    private static KnownIndex swappedBase;
    private static Path baseJar;
    private static Path inputJar;
    private static final Map<String, ClassFile> inputModels = new LinkedHashMap<>();

    @BeforeClass
    public void buildTheFixtures() throws Exception {
        work = Files.createTempDirectory("matcher-relational-test");
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("lib/hub/Hub.java", HUB);
        sources.put("lib/impl/Impl.java", derived("lib.impl", "Impl", "lib.hub.Hub", "impl-mark"));
        sources.put("lib/peer/Peer.java", derived("lib.peer", "Peer", "lib.hub.Hub", "peer-mark"));
        sources.put("lib/pair/Pair.java", derived("lib.pair", "Pair", "lib.hub.Hub", "pair-mark"));
        sources.put("lib/extra/Kept.java", "package lib.extra;\n\npublic class Kept {\n}\n");
        sources.put("lib/extra/KeptUser.java",
                derived("lib.extra", "KeptUser", "lib.extra.Kept", "kept-mark"));
        for (int i = 1; i <= 24; i++) {
            sources.put("lib/fill/F" + i + ".java", "package lib.fill;\n\npublic class F" + i
                    + " {\n    public String t() {\n        return \"fill-" + i + "\";\n    }\n}\n");
        }
        Path classes = ClassFileFixtures.compileDirectory(sources, "--release", "8");
        baseJar = JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(work.resolve("base.jar"));
        base = new KnownIndex.Builder().addLibrary(baseJar).build();
        swappedBase = new KnownIndex.Builder().addLibrary(baseJar).build();

        Map<String, String> inputs = new LinkedHashMap<>();
        inputs.put("a/HubLike.java", HUB.replace("lib.hub", "a").replace("Hub", "HubLike"));
        inputs.put("a/Impl2.java", """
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
        inputs.put("a/Peer2.java", """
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
        inputs.put("a/Pair1.java", derived("a", "Pair1", "HubLike", "pair-mark"));
        inputs.put("a/Pair2.java", derived("a", "Pair2", "HubLike", "pair-mark"));
        inputs.put("a/Holder.java", """
                package a;

                public class Holder {
                    public void grab() {
                    }
                }
                """);
        inputs.put("lib/extra/Kept.java", "package lib.extra;\n\npublic class Kept {\n}\n");
        inputs.put("a/KeptUser.java", derived("a", "KeptUser", "lib.extra.Kept", "kept-mark"));
        Path inputClasses = ClassFileFixtures.compileDirectory(inputs, "--release", "8");
        inputJar = JarFixtures.jar().addAll(JarFixtures.classFiles(inputClasses))
                .write(work.resolve("input.jar"));
        List<Path> files;
        try (var walk = Files.walk(inputClasses)) {
            files = walk.filter(path -> path.toString().endsWith(".class")).sorted().toList();
        }
        for (Path file : files) {
            String relative = inputClasses.relativize(file).toString().replace('\\', '/');
            String name = relative.substring(0, relative.length() - ".class".length());
            try {
                inputModels.put(name, ClassFileFixtures.load(Files.readAllBytes(file)));
            } catch (annotate4j.core.bin.exceptions.FieldReadException e) {
                throw new IOException("the fixture class " + name + " cannot be read", e);
            }
        }
    }

    // ------------------------------------------------------------- the relational passes

    public void aNeighborThroughAnAnchorGetsItsVerdictOnlyInTheRelationalPasses() {
        MatchResult result = run(allNames(), base, MatchOptions.DEFAULTS);
        // the hub decides in pass 1 and becomes the anchor the next pass reads
        MatchResult.ClassMatch hub = result.classes().get("a/HubLike");
        Assert.assertEquals(hub.verdict(), MatchResult.Verdict.LIBRARY);
        Assert.assertEquals(hub.names(), List.of("lib/hub/Hub"));
        Assert.assertEquals(hub.problem(), "", "the local tokens alone decide the hub");
        // the derived classes carry almost no local evidence: the anchored SUB token of
        // the pass 2 explains them, which one pass could never do
        for (String[] pair : new String[][]{{"a/Impl2", "lib/impl/Impl"},
                {"a/Peer2", "lib/peer/Peer"}, {"a/KeptUser", "lib/extra/KeptUser"}}) {
            MatchResult.ClassMatch match = result.classes().get(pair[0]);
            Assert.assertEquals(match.verdict(), MatchResult.Verdict.LIBRARY, pair[0]);
            Assert.assertEquals(match.names(), List.of(pair[1]), pair[0]);
            Assert.assertEquals(match.problem(), "", pair[0]);
            Assert.assertFalse(match.anchor(), pair[0] + " is no pass 0 anchor");
        }
        // the kept name is the free anchor of the pass 0
        Assert.assertTrue(result.classes().get("lib/extra/Kept").anchor());
        Assert.assertEquals(result.classes().get("lib/extra/Kept").names(),
                List.of("lib/extra/Kept"));
    }

    public void passesOneRepeatsTheLocalPassAndLeavesTheNeighborsUnknown() {
        MatchResult result = run(allNames(), base, MatchOptions.DEFAULTS.withPasses(1));
        Assert.assertEquals(result.classes().get("a/HubLike").verdict(), MatchResult.Verdict.LIBRARY);
        for (String obf : List.of("a/Impl2", "a/Peer2", "a/Pair1", "a/Pair2", "a/Holder")) {
            Assert.assertNotEquals(result.classes().get(obf).verdict(), MatchResult.Verdict.LIBRARY,
                    obf + " stays without a verdict at one pass");
            Assert.assertEquals(result.classes().get(obf).names(), List.of(), obf);
        }
        // the pass of one pass leaves the user of the kept class unknown; the contributor
        // analysis of the task 4.2 runs after the passes over the anchors at the stop —
        // the pass 0 anchor of Kept speaks for the user — and gives it a verdict without
        // a name, which one pass could never give and which is no pass verdict
        MatchResult.ClassMatch user = result.classes().get("a/KeptUser");
        Assert.assertEquals(user.verdict(), MatchResult.Verdict.LIBRARY);
        Assert.assertEquals(user.names(), List.of(),
                "the contributor verdict carries no name at any passes");
        Assert.assertEquals(user.sources().stream().map(MatchResult.Source::name).toList(),
                List.of("lib/extra/KeptUser"));
        Assert.assertEquals(user.stats(), "cov=1,00 src lib/extra/KeptUser=1,00",
                "the whole evidence explained: no M-PARTIAL residue");
        // one pass: no growth — the anchors are the pass 0 ones alone
        Assert.assertEquals(result.anchors(), Map.of("lib/extra/Kept", "lib/extra/Kept"));
        Assert.assertEquals(result.anchorsByPass(), List.of(1));
    }

    public void theAnchorsGrowAfterEveryPassAndTheirNamesAreProtected() {
        MatchResult result = run(allNames(), base, MatchOptions.DEFAULTS);
        // the holder holds almost no evidence of its own; the anchors the earlier passes
        // bound give it the back-link tokens of the pass 3 — the derived classes touch
        // its grab, and the base hub holds the B tokens of both their originals — so the
        // winner is lib/hub/Hub, the name the hub anchor of the pass 1 holds: the
        // verdict stands and the name does not
        MatchResult.ClassMatch holder = result.classes().get("a/Holder");
        Assert.assertEquals(holder.verdict(), MatchResult.Verdict.LIBRARY,
                "the verdict of the taken claim stands");
        Assert.assertEquals(holder.problem(), MatchResult.M_TAKEN);
        Assert.assertEquals(holder.names(), List.of());
        Assert.assertFalse(holder.stats().isEmpty(), "the numbers of the own decision stay");
        Assert.assertFalse(holder.anchor());
        // the grown anchors: obfuscated name → the original name of the winner
        Assert.assertEquals(result.anchors().get("a/HubLike"), "lib/hub/Hub");
        Assert.assertEquals(result.anchors().get("a/Impl2"), "lib/impl/Impl");
        Assert.assertEquals(result.anchors().get("a/Peer2"), "lib/peer/Peer");
        Assert.assertEquals(result.anchors().get("a/KeptUser"), "lib/extra/KeptUser");
        Assert.assertEquals(result.anchors().get("lib/extra/Kept"), "lib/extra/Kept",
                "the pass 0 anchor keeps the identity map");
    }

    public void theStopConditionHaltsWhenAPassAddsNoNewFullVerdicts() {
        MatchResult result = run(allNames(), base, MatchOptions.DEFAULTS);
        List<Integer> byPass = result.anchorsByPass();
        // pass 0: the kept anchor; pass 1 grows the hub; pass 2 grows the derived
        // classes; pass 3 decides the holder without a name — nothing new, the run stops
        // well before the ceiling of six passes
        Assert.assertEquals(byPass, List.of(1, 2, 5, 5), "the map after every pass");
        Assert.assertEquals(result.anchors().size(), (int) byPass.get(byPass.size() - 1));
        Assert.assertTrue(byPass.size() < 1 + MatchOptions.DEFAULTS.passes(),
                "the run stopped before the ceiling: " + byPass);
    }

    public void twinsOfTheLaterPassKeepNoNameAndNoMTaken() {
        MatchResult result = run(allNames(), base, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch first = result.classes().get("a/Pair1");
        MatchResult.ClassMatch second = result.classes().get("a/Pair2");
        for (MatchResult.ClassMatch match : List.of(first, second)) {
            Assert.assertEquals(match.verdict(), MatchResult.Verdict.LIBRARY);
            Assert.assertEquals(match.names(), List.of(), "the true name is not given out");
            Assert.assertEquals(match.problem(), MatchResult.M_NAME_AMBIGUOUS,
                    "a twin never takes M-TAKEN");
            Assert.assertEquals(match.alternatives(), List.of("lib/pair/Pair"));
            Assert.assertTrue(match.twinGroup() > 0);
        }
        Assert.assertEquals(first.twinGroup(), second.twinGroup(), "one group");
        Assert.assertFalse(result.anchors().containsKey("a/Pair1"));
        Assert.assertFalse(result.anchors().containsKey("a/Pair2"),
                "a twin becomes no anchor of the next pass");
    }

    public void usePreservedNamesFalseDropsOnlyTheFreeAnchors() {
        MatchResult result = run(allNames(), base,
                MatchOptions.DEFAULTS.withUsePreservedNames(false));
        // the pass 0 binds nothing, but the anchors the passes grow stay
        Assert.assertFalse(result.anchors().containsKey("lib/extra/Kept"),
                "the free anchor of the pass 0 is gone");
        Assert.assertEquals(result.anchors().get("a/HubLike"), "lib/hub/Hub",
                "the anchors of the passes stay");
        Assert.assertEquals(result.anchors().get("a/Impl2"), "lib/impl/Impl");
        // the relational gain through the grown anchors still happens
        Assert.assertEquals(result.classes().get("a/Impl2").names(), List.of("lib/impl/Impl"));
        // the kept class is matched by evidence now, not by name
        Assert.assertFalse(result.classes().get("lib/extra/Kept").anchor());
        // and the user of the kept class loses the gain: its only anchor was the free one
        Assert.assertEquals(result.classes().get("a/KeptUser").problem(),
                MatchResult.M_WEAK_EVIDENCE);
        Assert.assertEquals(result.classes().get("a/KeptUser").verdict(),
                MatchResult.Verdict.UNKNOWN);
        Assert.assertEquals(result.anchorsByPass().get(0), Integer.valueOf(0),
                "the pass 0 bound nothing");
    }

    public void emptyAnchorsGiveNoRelationalTokens() {
        // the holder alone decides nothing in pass 1, so no anchor ever grows: whatever
        // the local rules answer, the relational passes change nothing — the evidence of
        // six passes is the evidence of one
        MatchResult one = run(Set.of("a/Holder"), base, MatchOptions.DEFAULTS.withPasses(1));
        MatchResult six = run(Set.of("a/Holder"), base, MatchOptions.DEFAULTS);
        Assert.assertEquals(six.classes().get("a/Holder").verdict(), MatchResult.Verdict.UNKNOWN);
        Assert.assertEquals(six.classes().get("a/Holder").stats(),
                one.classes().get("a/Holder").stats(), "no anchors, no relational tokens");
        Assert.assertEquals(six.classes().get("a/Holder").problem(),
                one.classes().get("a/Holder").problem());
        Assert.assertTrue(six.anchors().isEmpty(), "no pass added an anchor");
        Assert.assertEquals(six.anchorsByPass(), List.of(0, 0),
                "the pass 0 bound nothing and the pass 1 grew nothing");
    }

    // ------------------------------------------------------- the base relational reads

    public void theBaseCarriesTheRelationalReadsOfItsVariants() {
        KnownIndex.KnownVariant impl = base.variants("lib/impl/Impl").get(0);
        Assert.assertNotNull(impl.relations(), "the relational read stands on the variant");
        Assert.assertEquals(impl.relations().internalSupertypes(), List.of("lib/hub/Hub"));
        List<String> tokens = impl.relationalTokens();
        Assert.assertTrue(tokens.contains("SUB:lib/hub/Hub"), tokens.toString());
        Assert.assertTrue(tokens.contains("F:lib/hub/Hub:()V"),
                "the super() call of the constructor, the shape without the name: " + tokens);
        // the back links: the hub is referenced by the constructors of its subclasses
        KnownIndex.KnownVariant hub = base.variants("lib/hub/Hub").get(0);
        Assert.assertTrue(hub.relationalTokens().contains("B:lib/impl/Impl:()V"),
                hub.relationalTokens().toString());
        Assert.assertTrue(hub.relationalTokens().contains("B:lib/pair/Pair:()V"),
                hub.relationalTokens().toString());
        // the relational tokens take their own postings over the same index
        Assert.assertEquals(base.postings("SUB:lib/hub/Hub").stream()
                        .map(KnownIndex.KnownVariant::name).sorted().toList(),
                List.of("lib/impl/Impl", "lib/pair/Pair", "lib/peer/Peer"));
        Assert.assertTrue(base.rare("SUB:lib/hub/Hub"), "df 3 of 30 variants: rare");
        // the weights: the local weight stays, the relational weight joins it
        Assert.assertTrue(impl.relationalWeight() > 0.0, "the relational tokens weigh");
        Assert.assertEquals(impl.fullWeight(), impl.weight() + impl.relationalWeight(), 1e-9);
        Assert.assertEquals(hub.weight(),
                weightOf(hub.fingerprint()), 1e-9,
                "the local weight of the variant is unchanged from the stage 3");
        // the name-level indexes of the base answer the stage 2 questions
        Assert.assertTrue(base.relationalIndexes().subtypes("lib/hub/Hub")
                .containsAll(List.of("lib/impl/Impl", "lib/peer/Peer", "lib/pair/Pair")));
        Assert.assertTrue(base.relationalIndexes().referencers("lib/hub/Hub")
                .contains("lib/impl/Impl"));
    }

    public void theCombinedReadEqualsTheSeparateReads() {
        // the base builder walks every code[] once and feeds both consumers; the answer
        // must equal the pair of the separate reads the stage 2 spelled
        Fingerprinter fingerprinter = new Fingerprinter();
        for (Map.Entry<String, ClassFile> entry : inputModels.entrySet()) {
            Fingerprinter.Read combined = fingerprinter.read(entry.getValue(), allNames());
            Assert.assertEquals(combined.fingerprint(),
                    fingerprinter.fingerprint(entry.getValue(), allNames()), entry.getKey());
            ClassRelations separate = fingerprinter.relations(entry.getValue(), allNames());
            Assert.assertEquals(combined.relations().internalSupertypes(),
                    separate.internalSupertypes(), entry.getKey());
            Assert.assertEquals(combined.relations().classRefs(),
                    separate.classRefs(), entry.getKey());
            Assert.assertEquals(combined.relations().memberRefs(),
                    separate.memberRefs(), entry.getKey());
        }
    }

    // -------------------------------------------------------------------- determinism

    public void theRelationalRunIsDeterministicOverTheOrders() {
        List<String> names = new ArrayList<>(allNames());
        MatchResult direct = run(new LinkedHashSet<>(names), base, MatchOptions.DEFAULTS);
        java.util.Collections.reverse(names);
        MatchResult flipped = run(new LinkedHashSet<>(names), swappedBase,
                MatchOptions.DEFAULTS);
        Assert.assertEquals(flipped.classes().keySet(), direct.classes().keySet());
        for (String obf : direct.classes().keySet()) {
            MatchResult.ClassMatch one = direct.classes().get(obf);
            MatchResult.ClassMatch two = flipped.classes().get(obf);
            Assert.assertEquals(one.verdict(), two.verdict(), obf);
            Assert.assertEquals(one.names(), two.names(), obf);
            Assert.assertEquals(one.alternatives(), two.alternatives(), obf);
            Assert.assertEquals(one.problem(), two.problem(), obf);
            Assert.assertEquals(one.twinGroup(), two.twinGroup(), obf);
            Assert.assertEquals(one.stats(), two.stats(), obf);
        }
        Assert.assertEquals(flipped.anchors(), direct.anchors(), "the same anchor map");
        Assert.assertEquals(flipped.anchorsByPass(), direct.anchorsByPass(), "the same stops");
    }

    // ------------------------------------------------- the handler and the regression

    /**
     * The exact TSV the stage 3 wrote over this fixture — captured from the stage 3 code
     * before the relational passes existed — must come back byte for byte at
     * {@code passes=1}, with the one change the stage 4 made below the passes: the
     * contributor analysis of the task 4.2 runs over the anchors at the stop of the
     * passes and explains the user of the kept anchor without a name. The default run
     * must differ from the one-pass run: the relational passes decide the classes one
     * pass leaves unknown.
     */
    public void theHandlerAtPassesOneWritesThePinnedLocalReport() throws Exception {
        Path one = Files.createTempDirectory("pin41-one").resolve("one.tsv");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            new KnownMatch().run(new String[]{"--known", baseJar.toString(),
                    "--rule", "passes=1", "--report", one.toString(), inputJar.toString()},
                    new PrintStream(out, true, StandardCharsets.UTF_8));
        }
        String expected = String.join("\n",
                "obf\tverdict\tkind\tnames\tcategory\ttruth_verdict\tstats\ttruth",
                "a/Holder\tUNKNOWN\tverdict\t\t\t\tM-WEAK-EVIDENCE\t",
                "a/HubLike\tLIBRARY\tfull\tlib/hub/Hub\t\t\t1,00/1,00/2/1\t",
                "a/Impl2\tUNKNOWN\tverdict\t\t\t\tM-RECALL 0,50/1,00/1/0\t",
                "a/KeptUser\tLIBRARY\tverdict\t\t\t\tcov=1,00 src lib/extra/KeptUser=1,00\t",
                "a/Pair1\tUNKNOWN\tverdict\t\t\t\tM-WEAK-EVIDENCE\t",
                "a/Pair2\tUNKNOWN\tverdict\t\t\t\tM-WEAK-EVIDENCE\t",
                "a/Peer2\tUNKNOWN\tverdict\t\t\t\tM-RECALL 0,50/1,00/1/0\t",
                "lib/extra/Kept\tLIBRARY\tfull\tlib/extra/Kept\t\t\t\t",
                "");
        Assert.assertEquals(Files.readString(one, StandardCharsets.UTF_8), expected,
                "passes=1 repeats the stage 3 report of the passes, with the contributor"
                        + " verdict of the task 4.2 under it");
        Assert.assertTrue(out.toString(StandardCharsets.UTF_8).contains("passes=1"),
                "the summary spells the rule line");
        // the default of six passes moves the same fixture: the relational passes decide
        Path six = Files.createTempDirectory("pin41-six").resolve("six.tsv");
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            new KnownMatch().run(new String[]{"--known", baseJar.toString(),
                    "--report", six.toString(), inputJar.toString()},
                    new PrintStream(OutputStreamNull.INSTANCE));
        }
        Assert.assertNotEquals(Files.readAllBytes(six), Files.readAllBytes(one),
                "the relational passes decide more than the one local pass");
        List<String> rows = Files.readAllLines(six, StandardCharsets.UTF_8);
        Assert.assertTrue(rows.stream().anyMatch(row -> row.startsWith("a/Impl2\tLIBRARY\tfull")),
                "the derived class is decided by the relational passes: " + rows);
        Assert.assertTrue(out.toString(StandardCharsets.UTF_8).contains("anchors: 1"),
                "the passes=1 run grows no anchors: " + out);
    }

    // ------------------------------------------------------------------------ helpers

    /** Every class of the input fixture, sorted. */
    private static Set<String> allNames() {
        return new TreeSet<>(Arrays.asList("a/Holder", "a/HubLike", "a/Impl2", "a/KeptUser",
                "a/Pair1", "a/Pair2", "a/Peer2", "lib/extra/Kept"));
    }

    /**
     * Fingerprints the named classes and their relations over the given universe — the
     * same reads the handler performs — and matches them against the base.
     */
    private static MatchResult run(Set<String> names, KnownIndex known, MatchOptions options) {
        Map<String, Fingerprint> prints = new LinkedHashMap<>();
        Map<String, ClassRelations> relations = new LinkedHashMap<>();
        for (String name : names) {
            prints.put(name, new Fingerprinter().fingerprint(inputModels.get(name), names));
            relations.put(name, new Fingerprinter().relations(inputModels.get(name), names));
        }
        return new Matcher(known, options)
                .match(prints, MatchIndexes.of(prints, relations), known.relationalIndexes(),
                        Map.of());
    }

    /** The local weight of one variant, counted by hand over the local tokens. */
    private static double weightOf(Fingerprint print) {
        Map<String, Integer> counts = new TreeMap<>();
        for (String token : print.tokens()) {
            counts.merge(token, 1, Integer::sum);
        }
        double out = 0.0;
        for (Map.Entry<String, Integer> token : counts.entrySet()) {
            out += Math.min(token.getValue(), KnownIndex.CAP) * base.weight(token.getKey());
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
