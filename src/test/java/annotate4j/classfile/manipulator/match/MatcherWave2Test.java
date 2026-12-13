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
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The experimental wave of the stage 4 (task 4.4; the plan decision D20) on a synthetic
 * base the testkit builds: the classes the passes and the contributor analysis both left
 * without a verdict are re-decided under the wave thresholds — {@code minR} 0.50,
 * {@code minRare} 1, {@code minP} 0.08 — on a copy of the options, and the passing ones
 * take {@code LIKELY_LIBRARY}, never LIBRARY. The wave is off by default: the default
 * run gives no LIKELY_LIBRARY anywhere; the run turns it on only by the {@code wave2}
 * rule key. The borders hold hard: the wave gives no name and publishes no band, anchors
 * nothing — a neighbour cannot follow on it — leaves every verdict the passes or the
 * contributor analysis wrote untouched, decides nothing its own rules did not decide
 * (a kind argument stays UNKNOWN), and the run stays deterministic.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class MatcherWave2Test {

    /** The wave donor: one method over one string the base alone holds. */
    private static final String RC_ONE = """
            package lib.rc;

            public class RcOne {
                public String t() {
                    return "rc-one";
                }
            }
            """;

    /** The input half-explained by RcOne: the recall stands at 0.50, the rare match at one. */
    private static final String RC_LIKE = """
            package a;

            public class RcLike {
                public String one() {
                    return "rc-one";
                }

                public String two() {
                    return "wave-own";
                }
            }
            """;

    /** A neighbour through the wave class: no anchor, no relational gain, ever. */
    private static final String RC_USER = """
            package a;

            public class RcUser extends RcLike {
                public String own() {
                    return "rcuser-mark";
                }
            }
            """;

    /** The same body compiled into two packages: the alternatives argue about the name. */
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

    /** One body in a LIBRARY and an APP source: the alternatives argue about the kind. */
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

    /** A clean class the pass decides: the wave never touches a decided row. */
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

    private static Path work;
    private static KnownIndex base;
    private static KnownIndex swappedBase;
    private static final Map<String, ClassFile> inputModels = new LinkedHashMap<>();

    @BeforeClass
    public void buildTheFixtures() throws Exception {
        work = Files.createTempDirectory("matcher-wave2-test");
        Map<String, String> lib = new LinkedHashMap<>();
        lib.put("lib/rc/RcOne.java", RC_ONE);
        lib.put("lib/clean/Clean.java", CLEAN);
        lib.put("lib/pa/Dup.java", DUP.formatted("lib.pa"));
        lib.put("lib/pb/Dup.java", DUP.formatted("lib.pb"));
        lib.put("lib/kk/KindA.java", KIND.formatted("lib.kk", "KindA"));
        for (int i = 1; i <= 24; i++) {
            lib.put("lib/fill/F" + i + ".java", "package lib.fill;\n\npublic class F" + i
                    + " {\n    public String t() {\n        return \"fill-" + i + "\";\n    }\n}\n");
        }
        Path libClasses = ClassFileFixtures.compileDirectory(lib, "--release", "8");
        Path libJar = JarFixtures.jar().addAll(JarFixtures.classFiles(libClasses))
                .write(work.resolve("lib.jar"));
        Map<String, String> app = new LinkedHashMap<>();
        app.put("app/kk/KindB.java", KIND.formatted("app.kk", "KindB"));
        Path appClasses = ClassFileFixtures.compileDirectory(app, "--release", "8");
        Path appJar = JarFixtures.jar().addAll(JarFixtures.classFiles(appClasses))
                .write(work.resolve("app.jar"));
        base = new KnownIndex.Builder().addLibrary(libJar).addApplication(appJar).build();
        swappedBase = new KnownIndex.Builder().addLibrary(libJar).addApplication(appJar).build();

        Map<String, String> inputs = new LinkedHashMap<>();
        inputs.put("a/RcLike.java", RC_LIKE);
        inputs.put("a/RcUser.java", RC_USER);
        inputs.put("a/DupLike.java", DUP.formatted("a").replace("class Dup", "class DupLike"));
        inputs.put("a/KindLike.java", KIND.formatted("a", "KindLike"));
        inputs.put("a/Clean.java", CLEAN.replace("lib.clean", "a"));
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

    // -------------------------------------------------------------- off by default

    public void theDefaultRunGivesNoLikelyLibraryAnywhere() {
        MatchResult result = run(allNames(), base, MatchOptions.DEFAULTS);
        Assert.assertFalse(MatchOptions.DEFAULTS.wave2(),
                "the wave is off by default: the plan decision D20");
        for (MatchResult.ClassMatch match : result.classes().values()) {
            Assert.assertNotEquals(match.verdict(), MatchResult.Verdict.LIKELY_LIBRARY,
                    "no LIKELY_LIBRARY without the explicit key: " + match);
        }
        Assert.assertFalse(new MatchReport(result, null).tsv().contains("LIKELY_LIBRARY"),
                "no LIKELY_LIBRARY in the report of the default run");
        Assert.assertEquals(result.classes().get("a/RcLike").verdict(), MatchResult.Verdict.UNKNOWN,
                "the safe default holds the half-explained class back");
        Assert.assertEquals(result.classes().get("a/RcLike").problem(), MatchResult.M_RECALL);
    }

    public void theWaveTurnsOnOnlyByTheExplicitKey() {
        Assert.assertFalse(MatchOptions.parse("").wave2(), "a blank rule keeps the wave off");
        Assert.assertTrue(MatchOptions.parse("wave2=true").wave2(),
                "the explicit --rule wave2=true turns the wave on");
        Assert.assertFalse(MatchOptions.parse("wave2=false").wave2());
        Assert.assertThrows(IllegalArgumentException.class,
                () -> MatchOptions.parse("wave2=maybe"));
    }

    // ------------------------------------------------------------------- the wave

    public void theWaveMarksTheClassTheThresholdsHeldBack() {
        MatchResult result = run(allNames(), base, MatchOptions.parse("wave2=true"));
        MatchResult.ClassMatch match = result.classes().get("a/RcLike");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.LIKELY_LIBRARY,
                "the wave thresholds (minR 0.50, minRare 1, minP 0.08) explain the class:"
                        + " R 0.50, one rare match, the winner shows its whole self");
        Assert.assertNotEquals(match.verdict(), MatchResult.Verdict.LIBRARY,
                "the wave never gives the executable LIBRARY");
        Assert.assertEquals(match.names(), List.of(),
                "the wave gives no name: the D20 border");
        Assert.assertEquals(match.problem(), "",
                "the wave decided: no rule fired under the wave thresholds");
        Assert.assertEquals(match.stats(), "0,50/1,00/1/1",
                "the numbers of the wave decision stand in the stats cell for the R"
                        + " distribution of the additions — one alternative in the band"
                        + " of the wave decision, the name withheld");
        Assert.assertEquals(match.primaryDecision(), MatchResult.PrimaryDecision.UNKNOWN,
                "no name, no sources: nothing is claimed about the primary");
    }

    public void theWaveRowCarriesNoNameAndNoBandInTheReport() {
        MatchResult result = run(allNames(), base, MatchOptions.parse("wave2=true"));
        MatchReport report = new MatchReport(result, null);
        Assert.assertEquals(report.row(result.classes().get("a/RcLike")),
                "a/RcLike\tLIKELY_LIBRARY\tverdict\t\t\t\t0,50/1,00/1/1\t",
                "the kind stays the verdict-only one — never full — and the names cell"
                        + " stays empty");
        // a pass verdict-only row (the kinds agreed, only the name did not come out) is
        // not re-decided: the wave takes nothing the passes already decided, and its
        // band stays in the names cell as every verdict-only row keeps it
        MatchResult.ClassMatch dupLike = result.classes().get("a/DupLike");
        Assert.assertEquals(dupLike.verdict(), MatchResult.Verdict.LIBRARY,
                "the pass decided the kind all along");
        Assert.assertEquals(dupLike.problem(), MatchResult.M_NAME_AMBIGUOUS);
        Assert.assertEquals(report.row(dupLike),
                "a/DupLike\tLIBRARY\tverdict\tlib/pa/Dup|lib/pb/Dup\t\t\t"
                        + "M-NAME-AMBIGUOUS 1,00/1,00/2/2\t",
                "the pass row stays as it was, the band of the passes in the names cell");
        // the nameless wave outcome renders by the same convention — the code of the
        // fired name rule and the numbers in the stats cell, no band in the names cell
        // (pinned at the report level: the band of the wave is not published)
        MatchResult.ClassMatch nameless = new MatchResult.ClassMatch("a/nameless",
                MatchResult.Verdict.LIKELY_LIBRARY, List.of(), List.of("lib/pa/Dup", "lib/pb/Dup"),
                MatchResult.M_NAME_AMBIGUOUS, 0, false, 0.55, 1.0, 2, 7.0);
        Assert.assertEquals(report.row(nameless),
                "a/nameless\tLIKELY_LIBRARY\tverdict\t\t\t\t"
                        + "M-NAME-AMBIGUOUS 0,55/1,00/2/2\t",
                "the wave verdict without the name: the fired code and the numbers stand,"
                        + " the band does not");
    }

    public void theWaveDecidesNothingItsOwnRulesDidNotDecide() {
        MatchResult result = run(allNames(), base, MatchOptions.parse("wave2=true"));
        MatchResult.ClassMatch match = result.classes().get("a/KindLike");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.UNKNOWN,
                "the band argues about LIBRARY and APP under the wave thresholds all the same");
        Assert.assertEquals(match.problem(), MatchResult.M_TWO_KINDS,
                "the row of the passes stays");
        Assert.assertEquals(match.names(), List.of());
    }

    public void theWaveGivesNoAnchorAndTheNeighbourGainsNothing() {
        MatchResult plain = run(allNames(), base, MatchOptions.DEFAULTS);
        MatchResult waved = run(allNames(), base, MatchOptions.parse("wave2=true"));
        Assert.assertEquals(waved.anchors(), plain.anchors(),
                "the wave adds nothing to the anchor map: no name, no anchor");
        Assert.assertFalse(waved.anchors().containsKey("a/RcLike"));
        // a next class cannot pretend through the wave verdict: there is no later pass
        // that could read it, and the neighbour's row is the same row the plain run wrote
        Assert.assertEquals(waved.classes().get("a/RcUser").verdict(),
                plain.classes().get("a/RcUser").verdict(),
                "the neighbour of the wave class gains nothing");
        Assert.assertEquals(waved.classes().get("a/RcUser").names(), List.of());
    }

    public void aDecidedClassIsNeverReDecidedByTheWave() {
        MatchResult result = run(allNames(), base, MatchOptions.parse("wave2=true"));
        MatchResult.ClassMatch match = result.classes().get("a/Clean");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.LIBRARY,
                "the pass decided the class and the wave never touches it");
        Assert.assertEquals(match.names(), List.of("lib/clean/Clean"));
        Assert.assertEquals(match.primaryDecision(), MatchResult.PrimaryDecision.PRIMARY);
        Assert.assertEquals(match.stats(), "1,00/1,00/2/1", "the pass shape of the stats cell");
    }

    public void theWaveRunIsDeterministicOverTheOrders() {
        LinkedHashSet<String> direct = new LinkedHashSet<>(allNames());
        LinkedHashSet<String> flipped = new LinkedHashSet<>(allNames());
        MatchResult one = run(direct, base, MatchOptions.parse("wave2=true"));
        MatchResult two = run(flipped, swappedBase, MatchOptions.parse("wave2=true"));
        Assert.assertEquals(two.classes().keySet(), one.classes().keySet());
        for (String obf : one.classes().keySet()) {
            MatchResult.ClassMatch a = one.classes().get(obf);
            MatchResult.ClassMatch b = two.classes().get(obf);
            Assert.assertEquals(a.verdict(), b.verdict(), obf);
            Assert.assertEquals(a.names(), b.names(), obf);
            Assert.assertEquals(a.problem(), b.problem(), obf);
            Assert.assertEquals(a.stats(), b.stats(), obf);
        }
        Assert.assertEquals(two.anchors(), one.anchors());
    }

    // ------------------------------------------------------------------------ helpers

    /** Every class of the input fixture, sorted. */
    private static Set<String> allNames() {
        return new TreeSet<>(Arrays.asList("a/RcLike", "a/RcUser", "a/DupLike",
                "a/KindLike", "a/Clean"));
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
