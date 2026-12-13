package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.structure.ClassFile;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The contributor rules of the merged classes (stage 4, task 4.2) on a synthetic base
 * the testkit builds: a class of the input that holds the strings of two donors is taken
 * apart into its sources — two library donors with a full coverage give LIBRARY with no
 * name and the sources with their shares in the stats cell, an application donor among
 * the sources makes the verdict APP (the safe direction), a coverage of 60–84% stays
 * MIXED with {@code M-PARTIAL}; the rival logic stops only on a candidate that explains
 * <em>the same</em> tokens — the overlap is weighed, so a second candidate over other
 * tokens never blocks; {@code mixRare} and {@code mixMinP} cut a chance explanation; the
 * structure filter of the passes does not apply to a donor — the merged class holds more
 * methods than the donor and is accepted all the same; {@code maxSources} bounds the
 * search; a contributor verdict becomes no anchor and lends no name to a neighbour; a
 * class the passes decided keeps its row untouched; {@code passes=1} agrees with the
 * default run on purely local evidence; and the run is deterministic over the orders of
 * the input and of the base sources.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class ContributorRulesTest {

    /** A donor of the base: two methods over two distinctive strings. */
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

    /** A merged class of the input: one method over each of the given strings. */
    private static String merged(String name, String... strings) {
        StringBuilder out = new StringBuilder("package a;\n\npublic class ").append(name)
                .append(" {\n");
        for (int i = 0; i < strings.length; i++) {
            out.append("    public String m").append(i).append("() { return \"")
                    .append(strings[i]).append("\"; }\n");
        }
        return out.append("}\n").toString();
    }

    private static Path work;
    private static KnownIndex base;
    private static KnownIndex swappedBase;
    private static final Map<String, ClassFile> inputModels = new LinkedHashMap<>();

    @BeforeClass
    public void buildTheFixtures() throws Exception {
        work = Files.createTempDirectory("contributor-rules-test");
        Map<String, String> lib = new LinkedHashMap<>();
        lib.put("lib/donor/Alpha.java", donor("lib.donor", "Alpha", "alpha-one", "alpha-two"));
        lib.put("lib/donor/Beta.java", donor("lib.donor", "Beta", "beta-one", "beta-two"));
        lib.put("lib/rival/Ra.java", donor("lib.rival", "Ra", "rival-one", "rival-two"));
        // the twin body of Ra under another name: the rival of the mixGap rule
        lib.put("lib/rival/Rb.java", donor("lib.rival", "Rb", "rival-one", "rival-two"));
        lib.put("lib/clean/Clean.java", donor("lib.clean", "Clean", "clean-one", "clean-two"));
        lib.put("lib/bg/Big.java", big("lib.bg", "Big"));
        for (int i = 1; i <= 20; i++) {
            lib.put("lib/fill/F" + i + ".java", "package lib.fill;\n\npublic class F" + i
                    + " {\n    public String t() {\n        return \"fill-" + i + "\";\n    }\n}\n");
        }
        Path libClasses = ClassFileFixtures.compileDirectory(lib, "--release", "8");
        Path libJar = JarFixtures.jar().addAll(JarFixtures.classFiles(libClasses))
                .write(work.resolve("lib.jar"));
        Map<String, String> app = new LinkedHashMap<>();
        app.put("app/donor/Gamma.java", donor("app.donor", "Gamma", "gamma-one", "gamma-two"));
        Path appClasses = ClassFileFixtures.compileDirectory(app, "--release", "8");
        Path appJar = JarFixtures.jar().addAll(JarFixtures.classFiles(appClasses))
                .write(work.resolve("app.jar"));
        base = new KnownIndex.Builder().addLibrary(libJar).addApplication(appJar).build();
        swappedBase = new KnownIndex.Builder().addLibrary(libJar).addApplication(appJar).build();

        Map<String, String> inputs = new LinkedHashMap<>();
        inputs.put("a/Merged.java", merged("Merged", "alpha-one", "alpha-two",
                "beta-one", "beta-two"));
        inputs.put("a/AppMerge.java", merged("AppMerge", "gamma-one", "gamma-two",
                "alpha-one", "alpha-two"));
        inputs.put("a/PartMix.java", merged("PartMix", "alpha-one", "alpha-two",
                "beta-one", "beta-two", "part-own"));
        inputs.put("a/WideMerge.java", merged("WideMerge", "alpha-one", "alpha-two",
                "beta-one", "wide-own-1", "wide-own-2"));
        inputs.put("a/RivalLike.java", merged("RivalLike", "rival-one", "rival-two",
                "rival-own-one", "rival-own-two"));
        inputs.put("a/Solo.java", merged("Solo", "alpha-one"));
        inputs.put("a/BigPart.java", merged("BigPart", "big-1", "big-2",
                "bp-own-1", "bp-own-2"));
        inputs.put("a/Clean.java", donor("a", "Clean", "clean-one", "clean-two"));
        inputs.put("a/MergedUser.java", "package a;\n\npublic class MergedUser extends Merged"
                + " {\n    public String own() {\n        return \"muser-mark\";\n    }\n}\n");
        Path inputClasses = ClassFileFixtures.compileDirectory(inputs, "--release", "8");
        List<Path> files;
        try (var walk = Files.walk(inputClasses)) {
            files = walk.filter(path -> path.toString().endsWith(".class")).sorted().toList();
        }
        for (Path file : files) {
            String relative = inputClasses.relativize(file).toString().replace('\\', '/');
            String name = relative.substring(0, relative.length() - ".class".length());
            inputModels.put(name, ClassFileFixtures.load(Files.readAllBytes(file)));
        }
    }

    // ------------------------------------------------------- the verdicts and the sources

    public void mergedClassOfTwoLibraryDonorsIsLibraryWithSourcesAndNoName() {
        MatchResult.ClassMatch match = run(allNames(), base, MatchOptions.DEFAULTS).classes()
                .get("a/Merged");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.LIBRARY,
                "the two donors explain the whole evidence");
        Assert.assertEquals(match.names(), List.of(),
                "a contributor is not a name (the plan 4.5: род, имя и primary — разные результаты)");
        Assert.assertEquals(match.alternatives(), List.of(),
                "the band of the failed pass is not the explanation anymore");
        Assert.assertEquals(match.problem(), "", "the coverage is whole: no residue");
        Assert.assertEquals(match.sources().stream().map(MatchResult.Source::name).toList(),
                List.of("lib/donor/Alpha", "lib/donor/Beta"),
                "the sources in the search order: the foreign second of the step 1 (Beta,"
                        + " a near-equal score over other tokens) did not block the search");
        double sum = 0.0;
        for (MatchResult.Source source : match.sources()) {
            Assert.assertTrue(source.share() > 0.3 && source.share() < 0.7, source.toString());
            sum += source.share();
        }
        Assert.assertEquals(sum, match.coverage(), 1e-9,
                "the shares are disjoint and sum to the coverage");
        Assert.assertEquals(match.coverage(), 1.0, 1e-9);
        Assert.assertEquals(match.stats(),
                "cov=1,00 src lib/donor/Alpha=0,50 lib/donor/Beta=0,50",
                "the contributor shape of the stats cell with a decimal comma");
    }

    public void anApplicationDonorAmongSourcesMakesTheVerdictApp() {
        MatchResult.ClassMatch match = run(allNames(), base, MatchOptions.DEFAULTS).classes()
                .get("a/AppMerge");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.APP,
                "the APP source decides the kind, the safe direction: the class goes to the"
                        + " rest, never to the LIBRARY count");
        Assert.assertEquals(match.names(), List.of());
        Assert.assertEquals(match.sources().stream().map(MatchResult.Source::name).toList(),
                List.of("app/donor/Gamma", "lib/donor/Alpha"),
                "the search order holds at the tie: the binary names break it");
        Assert.assertEquals(match.coverage(), 1.0, 1e-9);
    }

    public void coverageBetweenSixtyAndEightyFourIsMixedWithPartial() {
        MatchResult.ClassMatch match = run(allNames(), base, MatchOptions.DEFAULTS).classes()
                .get("a/PartMix");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.MIXED,
                "the sources leave a residue above the libShare of 0.85");
        Assert.assertEquals(match.problem(), MatchResult.M_PARTIAL);
        Assert.assertEquals(match.names(), List.of());
        Assert.assertEquals(match.sources().size(), 2);
        Assert.assertTrue(match.coverage() >= 0.60 && match.coverage() < 0.85,
                "the measured coverage " + match.coverage() + " of five strings over two donors");
        Assert.assertEquals(match.stats(), "cov=0,80 src lib/donor/Alpha=0,40 lib/donor/Beta=0,40",
                "the numbers of the contributor shape with a decimal comma");
        Assert.assertEquals(new MatchReport(new MatchResult(
                        new java.util.TreeMap<>(Map.of("a/PartMix", match)), new java.util.TreeMap<>(),
                        MatchOptions.DEFAULTS), null)
                        .row(match),
                "a/PartMix\tMIXED\tmerged\t\t\t\tM-PARTIAL cov=0,80 src lib/donor/Alpha=0,40"
                        + " lib/donor/Beta=0,40\t",
                "the code and the numbers share the cell by the convention of the rules");
    }

    // ------------------------------------------------------------------- the rival logic

    public void aRivalExplainingTheSameTokensStopsTheSearch() {
        MatchResult result = run(allNames(), base, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch match = result.classes().get("a/RivalLike");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.UNKNOWN,
                "two candidates explain the same tokens: no verdict comes out of the argument");
        Assert.assertEquals(match.problem(), MatchResult.M_STRUCTURE,
                "the row of the passes stays: the search stopped at the rival");
        Assert.assertEquals(match.sources(), List.of());
        Assert.assertFalse(result.anchors().containsKey("a/RivalLike"));
    }

    public void aSingleRareMatchExplainsNothing() {
        MatchResult.ClassMatch match = run(allNames(), base, MatchOptions.DEFAULTS).classes()
                .get("a/Solo");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.UNKNOWN,
                "one rare token is a chance match: mixRare 2 holds");
        Assert.assertEquals(match.problem(), MatchResult.M_WEAK_EVIDENCE);
        Assert.assertEquals(match.sources(), List.of());
    }

    public void aCandidateShowingAlmostNothingExplainsNothing() {
        MatchResult.ClassMatch match = run(allNames(), base, MatchOptions.DEFAULTS).classes()
                .get("a/BigPart");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.UNKNOWN,
                "the heavy donor shows almost nothing of its own: mixMinP 0.20 holds");
        Assert.assertEquals(match.problem(), MatchResult.M_RECALL);
        Assert.assertEquals(match.sources(), List.of());
    }

    public void theStructureFilterOfThePassesDoesNotApplyToADonor() {
        MatchResult.ClassMatch match = run(allNames(), base, MatchOptions.DEFAULTS).classes()
                .get("a/WideMerge");
        // the merged class holds five methods, the donor two: the compatibility filter of
        // the passes (at most one method more than the candidate) would reject Alpha —
        // a merged input legitimately holds more members than any one of its donors
        Assert.assertEquals(match.sources().stream().map(MatchResult.Source::name).toList(),
                List.of("lib/donor/Alpha"),
                "the donor with fewer methods is accepted: no structure filter here");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.MIXED);
        Assert.assertEquals(match.problem(), MatchResult.M_PARTIAL);
    }

    public void maxSourcesBoundsTheSearch() {
        MatchResult.ClassMatch match = run(allNames(), base,
                MatchOptions.DEFAULTS.withMaxSources(1)).classes().get("a/Merged");
        Assert.assertEquals(match.sources().size(), 1,
                "one source, though the remainder still explains a second one");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.MIXED);
        Assert.assertEquals(match.problem(), MatchResult.M_PARTIAL);
        Assert.assertTrue(match.coverage() < 0.85);
    }

    // ------------------------------------------------------- the anchors and the borders

    public void aContributorVerdictBecomesNoAnchorAndLendsNoName() {
        MatchResult result = run(allNames(), base, MatchOptions.DEFAULTS);
        Assert.assertEquals(result.classes().get("a/Merged").verdict(),
                MatchResult.Verdict.LIBRARY);
        Assert.assertFalse(result.anchors().containsKey("a/Merged"),
                "a contributor outcome anchors nothing: the verdict without a name");
        Assert.assertFalse(result.anchors().containsKey("a/AppMerge"));
        // the neighbour through the merged class gains nothing: no anchor means no
        // relational token could spell its name for anybody
        MatchResult.ClassMatch user = result.classes().get("a/MergedUser");
        Assert.assertEquals(user.verdict(), MatchResult.Verdict.UNKNOWN);
        Assert.assertEquals(user.names(), List.of());
        Assert.assertEquals(user.sources(), List.of());
        // the only anchor of the run is the pass decision of a/Clean — every contributor
        // outcome stayed outside the map
        Assert.assertEquals(result.anchors(), Map.of("a/Clean", "lib/clean/Clean"));
    }

    public void aClassDecidedByThePassesIsNotTouched() {
        MatchResult.ClassMatch match = run(allNames(), base, MatchOptions.DEFAULTS).classes()
                .get("a/Clean");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.LIBRARY);
        Assert.assertEquals(match.names(), List.of("lib/clean/Clean"),
                "the pass decided it, the name stays");
        Assert.assertEquals(match.sources(), List.of(),
                "the contributor analysis never touches a decided class");
        Assert.assertEquals(match.stats(), "1,00/1,00/2/1",
                "the pass shape of the stats cell, not the contributor one");
    }

    // ------------------------------------------------ the kinds and the primary (4.3)

    public void thePassNamedClassIsPrimaryAndTheContributorsAreNot() {
        MatchResult result = run(allNames(), base, MatchOptions.DEFAULTS);
        Assert.assertEquals(result.classes().get("a/Clean").primaryDecision(),
                MatchResult.PrimaryDecision.PRIMARY,
                "the pass awarded the name: the proven primary");
        for (String obf : List.of("a/Merged", "a/AppMerge", "a/PartMix", "a/WideMerge")) {
            Assert.assertEquals(result.classes().get(obf).primaryDecision(),
                    MatchResult.PrimaryDecision.CONTRIBUTOR_ONLY,
                    "the contributors explain " + obf + ", the name is not given out");
        }
        Assert.assertEquals(result.classes().get("a/RivalLike").primaryDecision(),
                MatchResult.PrimaryDecision.UNKNOWN,
                "the passes and the analysis both left the class without an explanation");
    }

    public void theKindColumnCarriesTheSourceCountOfTheContributorOutcome() {
        MatchResult result = run(allNames(), base, MatchOptions.DEFAULTS);
        MatchReport report = new MatchReport(result, null);
        Assert.assertEquals(report.row(result.classes().get("a/Merged")).split("\t")[2],
                "merged", "two donors: the merged kind");
        Assert.assertEquals(report.row(result.classes().get("a/WideMerge")).split("\t")[2],
                "contributor", "one source: the contributor kind");
        Assert.assertEquals(report.row(result.classes().get("a/RivalLike")).split("\t")[2],
                "none", "the analysis explained nothing: the none kind");
        Assert.assertEquals(report.row(result.classes().get("a/Clean")).split("\t")[2],
                "full", "the pass decision with the name: the primary-full kind");
        // the whole rows, kind included — the sources stay in the stats cell
        Assert.assertEquals(report.row(result.classes().get("a/WideMerge")),
                "a/WideMerge\tMIXED\tcontributor\t\t\t\tM-PARTIAL cov=0,40"
                        + " src lib/donor/Alpha=0,40\t",
                "the single-source contributor row with its sources");
    }

    public void theWaveOfTheTaskNeverTakesAContributorClass() {
        // the reading of the line 392 of the plan («классы, не решённые проходами И
        // contributor-анализом»): the wave runs strictly after the contributor analysis
        // and re-decides only the classes it left without a verdict
        MatchResult result = run(allNames(), base, MatchOptions.parse("wave2=true"));
        Assert.assertEquals(result.classes().get("a/Merged").verdict(),
                MatchResult.Verdict.LIBRARY,
                "the contributor verdict of two donors stands: the wave did not take it");
        Assert.assertEquals(result.classes().get("a/Merged").sources().size(), 2,
                "the sources stay");
        Assert.assertEquals(result.classes().get("a/AppMerge").verdict(),
                MatchResult.Verdict.APP, "the APP contributor verdict stands");
        Assert.assertEquals(result.classes().get("a/PartMix").verdict(),
                MatchResult.Verdict.MIXED, "the MIXED contributor verdict stands");
        Assert.assertNotEquals(result.classes().get("a/Merged").verdict(),
                MatchResult.Verdict.LIKELY_LIBRARY);
    }

    public void passesOneAgreesWithTheDefaultRunOnLocalEvidence() {
        MatchResult one = run(allNames(), base, MatchOptions.DEFAULTS.withPasses(1));
        MatchResult six = run(allNames(), base, MatchOptions.DEFAULTS);
        // the anchors of this fixture are none at every passes value, so the evidence of
        // every class is purely local and both runs must agree row by row
        for (String obf : allNames()) {
            MatchResult.ClassMatch a = one.classes().get(obf);
            MatchResult.ClassMatch b = six.classes().get(obf);
            Assert.assertEquals(a.verdict(), b.verdict(), obf);
            Assert.assertEquals(a.names(), b.names(), obf);
            Assert.assertEquals(a.problem(), b.problem(), obf);
            Assert.assertEquals(a.sources(), b.sources(), obf);
            Assert.assertEquals(a.stats(), b.stats(), obf);
        }
        Assert.assertEquals(one.classes().get("a/Merged").sources().size(), 2,
                "the contributor analysis runs at passes=1 all the same");
    }

    // -------------------------------------------------------------------- determinism

    public void theContributorRunIsDeterministicOverTheOrders() {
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
            Assert.assertEquals(one.problem(), two.problem(), obf);
            Assert.assertEquals(one.sources(), two.sources(), obf);
            Assert.assertEquals(one.stats(), two.stats(), obf);
        }
        Assert.assertEquals(flipped.anchors(), direct.anchors());
    }

    // ------------------------------------------------------------------------ helpers

    /** Every class of the input fixture, sorted. */
    private static Set<String> allNames() {
        return new TreeSet<>(Arrays.asList("a/Merged", "a/AppMerge", "a/PartMix",
                "a/WideMerge", "a/RivalLike", "a/Solo", "a/BigPart", "a/Clean",
                "a/MergedUser"));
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
}
