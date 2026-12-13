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

/**
 * The decision rules of the matcher, pass 1 (stage 3, task 3.2), on synthetic bases the
 * testkit builds: one test per rule and its code of the plan section 4.6 — the weak
 * evidence ({@code M-WEAK-EVIDENCE}), no candidate ({@code M-NO-CANDIDATE}), the
 * structurally incompatible best ({@code M-STRUCTURE}), the low recall
 * ({@code M-RECALL}), the single rare match ({@code M-RARE}), the missing gap
 * ({@code M-AMBIGUOUS}), the alternatives of two kinds ({@code M-TWO-KINDS}), the
 * alternatives of different packages ({@code M-NAME-AMBIGUOUS}), the precision rule
 * off by default ({@code M-PRECISION}) — plus the anchors of the pass 0 and
 * {@code usePreservedNames=false}, the twins of the decision D7 before
 * {@code M-TAKEN}, the uniqueness among the singletons and against an anchor, two
 * versions of one name giving one result, and the determinism over the orders of the
 * sources and of the input.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class MatcherTest {

    /** The library class a clean input match names. */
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

    /** The first version of the widget, the second adds a method over the same body. */
    private static final String WIDGET_V1 = """
            package lib.wd;

            public class Widget {
                public String tag() {
                    return "widget-v1";
                }

                public String shared() {
                    return "widget-shared";
                }
            }
            """;

    private static final String WIDGET_V2 = """
            package lib.wd;

            public class Widget {
                public String tag() {
                    return "widget-v1";
                }

                public String shared() {
                    return "widget-shared";
                }

                public int extra() {
                    return 1;
                }
            }
            """;

    /** The twin pair: two originals the content cannot tell apart. */
    private static final String TE_A = """
            package lib.twin;

            public class TeA {
                public String one() {
                    return "twin-a-only";
                }

                public String shared() {
                    return "twin-shared";
                }
            }
            """;

    private static final String TE_B = """
            package lib.twin;

            public class TeB {
                public String one() {
                    return "twin-b-only";
                }

                public String shared() {
                    return "twin-shared";
                }
            }
            """;

    /** The input the twins explain equally: it holds both distinctive strings and theirs. */
    private static final String TWIN_LIKE = """
            package a;

            public class %s {
                public String one() {
                    return "twin-a-only";
                }

                public String two() {
                    return "twin-b-only";
                }

                public String shared() {
                    return "twin-shared";
                }
            }
            """;

    /** The body of the twin TeA: a third input claims the name the twins reserve. */
    private static final String TE_LIKE = """
            package a;

            public class TeLike {
                public String one() {
                    return "twin-a-only";
                }

                public String shared() {
                    return "twin-shared";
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

    private static final String APP_SCREEN = """
            package app.ui;

            public class AppScreen {
                public String show() {
                    return "app-screen";
                }

                public String hide() {
                    return "app-screen2";
                }
            }
            """;

    /** Three methods over one string: the recall is whole, the rare matches are one. */
    private static final String RARE = """
            package %s;

            public class %s {
                public String one() {
                    return "rare-token";
                }

                public String two() {
                    return "rare-token";
                }

                public String three() {
                    return "rare-token";
                }
            }
            """;

    private static final String UNIQUE = """
            package lib.uq;

            public class Unique {
                public String one() {
                    return "uq-one";
                }

                public String two() {
                    return "uq-extra";
                }
            }
            """;

    /** The unique body plus a string twenty fillers hold: still the best, no longer perfect. */
    private static final String UNIQUE_EXTRA = """
            package a;

            public class UqExtra {
                public String one() {
                    return "uq-one";
                }

                public String two() {
                    return "uq-extra";
                }

                public String fill() {
                    return "fill-shared";
                }
            }
            """;

    /** The equal top explanations and the one just outside the R band. */
    private static final String AM_A = """
            package lib.am;

            public class AmA {
                public String one() {
                    return "ama-one";
                }

                public String two() {
                    return "ama-one";
                }

                public String three() {
                    return "ama-one";
                }
            }
            """;

    private static final String AM_C = """
            package a;

            public class AmLike {
                public String one() {
                    return "ama-one";
                }

                public String two() {
                    return "ama-one";
                }

                public String three() {
                    return "ama-one";
                }

                public String four() {
                    return "fill-shared";
                }
            }
            """;

    /** An interface the class StC explains perfectly: the best candidate of another kind. */
    private static final String ST_IFACE = """
            package a;

            public interface StI {
                default String tag() {
                    return "st-mark";
                }

                default String tag2() {
                    return "st-mark2";
                }
            }
            """;

    private static final String ST_CLASS = """
            package lib.st;

            public class StC {
                public String tag() {
                    return "st-mark";
                }

                public String tag2() {
                    return "st-mark2";
                }
            }
            """;

    /** Two strings, of which the base holds one: the recall falls under the threshold. */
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

    private static final String RC_ONE = """
            package lib.rc;

            public class RcOne {
                public String t() {
                    return "rc-one";
                }
            }
            """;

    /** An empty class: no evidence worth the name. */
    private static final String WEAK = """
            package a;

            public class W {
            }
            """;

    /** Two of the fifty strings of Big: the precision of the winner falls under 0.05. */
    private static final String BIG_USE = """
            package a;

            public class BigUse {
                public String a() {
                    return "big-7";
                }

                public String b() {
                    return "big-23";
                }
            }
            """;

    /**
     * The classes of the no-candidate rule: the base holds only marker interfaces — no
     * constructor, no method — while the input names both of its classes, so even the
     * superclass of Nd gives no token and every token stays outside the base.
     */
    private static final String ND_BASE = """
            package nd;

            public class InBase {
            }
            """;

    private static final String ND = """
            package nd;

            public class Nd extends InBase {
                public String t() {
                    return "nd-only";
                }
            }
            """;

    private static Path work;
    private static KnownIndex mainBase;
    private static KnownIndex markerBase;
    private static Path libJar;
    private static Path appJar;
    private static Path widgetV1Jar;
    private static Path widgetV2Jar;
    private static final Map<String, ClassFile> inputModels = new LinkedHashMap<>();

    @BeforeClass
    public void buildTheFixtures() throws Exception {
        work = Files.createTempDirectory("matcher-test");
        Map<String, String> base = new LinkedHashMap<>();
        base.put("lib/greeter/Greeter.java", GREETER);
        for (int i = 1; i <= 24; i++) {
            // nineteen fillers hold the shared string, so it stays rare with AmC (df = 20)
            String token = i <= 19 ? "fill-shared" : "fill-" + i;
            base.put("lib/fill/F" + i + ".java", """
                    package lib.fill;

                    public class F%d {
                        public String t() {
                            return "%s";
                        }
                    }
                    """.formatted(i, token));
        }
        base.put("lib/twin/TeA.java", TE_A);
        base.put("lib/twin/TeB.java", TE_B);
        base.put("lib/pa/Dup.java", DUP.formatted("lib.pa"));
        base.put("lib/pb/Dup.java", DUP.formatted("lib.pb"));
        base.put("lib/kk/KindA.java", KIND.formatted("lib.kk", "KindA"));
        base.put("app/kk/KindB.java", KIND.formatted("app.kk", "KindB"));
        base.put("app/ui/AppScreen.java", APP_SCREEN);
        base.put("lib/rw/RareHolder.java", RARE.formatted("lib.rw", "RareHolder"));
        base.put("lib/uq/Unique.java", UNIQUE);
        base.put("lib/am/AmA.java", AM_A);
        base.put("lib/am/AmB.java", AM_A.replace("AmA", "AmB"));
        base.put("lib/am/AmC.java", AM_C.replace("package a;", "package lib.am;")
                .replace("class AmLike", "class AmC"));
        base.put("cf/Mix.java", MIX);
        base.put("lib/st/StC.java", ST_CLASS);
        base.put("lib/rc/RcOne.java", RC_ONE);
        base.put("lib/bg/Big.java", big());
        Path baseClasses = ClassFileFixtures.compileDirectory(base, "--release", "8");
        libJar = selectiveJar(baseClasses, baseJarMembers());
        appJar = selectiveJar(baseClasses, List.of(
                "app/kk/KindB.class", "app/ui/AppScreen.class", "cf/Mix.class"));
        Path v1Classes = ClassFileFixtures.compileDirectory(Map.of("lib/wd/Widget.java", WIDGET_V1), "--release", "8");
        Path v2Classes = ClassFileFixtures.compileDirectory(Map.of("lib/wd/Widget.java", WIDGET_V2), "--release", "8");
        widgetV1Jar = JarFixtures.jar().addAll(JarFixtures.classFiles(v1Classes))
                .write(work.resolve("widget-v1.jar"));
        widgetV2Jar = JarFixtures.jar().addAll(JarFixtures.classFiles(v2Classes))
                .write(work.resolve("widget-v2.jar"));
        mainBase = new KnownIndex.Builder()
                .addLibrary(libJar)
                .addApplication(appJar)
                .addLibrary(widgetV1Jar)
                .addLibrary(widgetV2Jar)
                .build();

        // the base of the no-candidate rule: forty marker interfaces, no constructor,
        // no method — the only token they hold is the external java/lang/Object
        Map<String, String> markers = new LinkedHashMap<>();
        for (int i = 1; i <= 40; i++) {
            markers.put("mi/M" + i + ".java", """
                    package mi;

                    public interface M%d {
                    }
                    """.formatted(i));
        }
        Path markerClasses = ClassFileFixtures.compileDirectory(markers, "--release", "8");
        markerBase = new KnownIndex.Builder()
                .addLibrary(JarFixtures.jar().addAll(JarFixtures.classFiles(markerClasses))
                        .write(work.resolve("markers.jar")))
                .build();

        // the inputs: the claimed names of the pass 1 and the preserved names of the pass 0
        Map<String, String> inputs = new LinkedHashMap<>();
        inputs.put("a/Greeter.java", GREETER.replace("lib.greeter", "a"));
        inputs.put("a/Widget.java", WIDGET_V1.replace("lib.wd", "a"));
        inputs.put("a/Twin1.java", TWIN_LIKE.formatted("Twin1"));
        inputs.put("a/Twin2.java", TWIN_LIKE.formatted("Twin2"));
        inputs.put("a/TeLike.java", TE_LIKE);
        inputs.put("a/DupLike.java", DUP.formatted("a").replace("class Dup", "class DupLike"));
        inputs.put("a/KindLike.java", KIND.formatted("a", "KindLike"));
        inputs.put("a/Screen.java", APP_SCREEN.replace("app.ui", "a").replace("AppScreen", "Screen"));
        inputs.put("a/RareLike.java", RARE.formatted("a", "RareLike"));
        inputs.put("a/UqExact.java", UNIQUE.replace("lib.uq", "a").replace("Unique", "UqExact"));
        inputs.put("a/UqExtra.java", UNIQUE_EXTRA);
        inputs.put("a/AmLike.java", AM_C);
        inputs.put("a/StI.java", ST_IFACE);
        inputs.put("a/RcLike.java", RC_LIKE);
        inputs.put("a/W.java", WEAK);
        inputs.put("a/BigUse.java", BIG_USE);
        inputs.put("nd/InBase.java", ND_BASE);
        inputs.put("nd/Nd.java", ND);
        Map<String, String> anchors = new LinkedHashMap<>();
        anchors.put("lib/greeter/Greeter.java", GREETER);
        anchors.put("app/ui/AppScreen.java", APP_SCREEN);
        anchors.put("cf/Mix.java", MIX);
        anchors.put("a/Greeter.java", GREETER.replace("lib.greeter", "a"));
        Path inputClasses = ClassFileFixtures.compileDirectory(inputs, "--release", "8");
        Path anchorClasses = ClassFileFixtures.compileDirectory(anchors, "--release", "8");
        readModels(inputClasses);
        readModels(anchorClasses);
    }

    /** The kind-conflicted name: one class in a LIBRARY and an APP source at once. */
    private static final String MIX = """
            package cf;

            public class Mix {
                public String mark() {
                    return "cf-mix";
                }
            }
            """;

    /** Fifty methods over fifty unique strings: a heavy candidate with a tiny precision. */
    private static String big() {
        StringBuilder out = new StringBuilder("package lib.bg;\n\npublic class Big {\n");
        for (int i = 1; i <= 50; i++) {
            out.append("    public String m").append(i).append("() { return \"big-").append(i)
                    .append("\"; }\n");
        }
        return out.append("}\n").toString();
    }

    /** The members of the library jar: every base class but the application ones. */
    private static List<String> baseJarMembers() {
        List<String> members = new ArrayList<>(List.of(
                "lib/greeter/Greeter.class", "lib/twin/TeA.class", "lib/twin/TeB.class",
                "lib/pa/Dup.class", "lib/pb/Dup.class", "lib/kk/KindA.class",
                "lib/rw/RareHolder.class", "lib/uq/Unique.class",
                "lib/am/AmA.class", "lib/am/AmB.class", "lib/am/AmC.class",
                "cf/Mix.class", "lib/st/StC.class", "lib/rc/RcOne.class", "lib/bg/Big.class"));
        for (int i = 1; i <= 24; i++) {
            members.add("lib/fill/F" + i + ".class");
        }
        return members;
    }

    /** A jar over the chosen entries of one compiled directory. */
    private static Path selectiveJar(Path classes, List<String> members) throws IOException {
        JarFixtures.Jar jar = JarFixtures.jar();
        for (String member : members) {
            jar.add(JarFixtures.file(member, Files.readAllBytes(classes.resolve(member))));
        }
        return jar.write(Files.createTempFile(work, "base-", ".jar"));
    }

    /** Reads every compiled class of the directory into the input models, by binary name. */
    private static void readModels(Path classes) throws IOException {
        List<Path> files;
        try (var walk = Files.walk(classes)) {
            files = walk.filter(path -> path.toString().endsWith(".class")).sorted().toList();
        }
        for (Path file : files) {
            String relative = classes.relativize(file).toString().replace('\\', '/');
            String name = relative.substring(0, relative.length() - ".class".length());
            try {
                inputModels.put(name, ClassFileFixtures.load(Files.readAllBytes(file)));
            } catch (annotate4j.core.bin.exceptions.FieldReadException e) {
                throw new IOException("the fixture class " + name + " cannot be read", e);
            }
        }
    }

    // ---------------------------------------------------------------- the rules

    public void aCleanMatchAwardsTheNameOfTheWinnerWithItsNumbers() {
        MatchResult result = run(Set.of("a/Greeter"), mainBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch match = result.classes().get("a/Greeter");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.LIBRARY);
        Assert.assertEquals(match.names(), List.of("lib/greeter/Greeter"));
        Assert.assertEquals(match.alternatives(), List.of("lib/greeter/Greeter"));
        Assert.assertEquals(match.problem(), "", "no rule fired");
        Assert.assertEquals(match.recall(), 1.0, 1e-9, "the winner explains the whole evidence");
        Assert.assertEquals(match.precision(), 1.0, 1e-9);
        Assert.assertEquals(match.rareMatched(), 2, "both strings are rare (df = 1)");
        Assert.assertFalse(match.anchor());
        Assert.assertEquals(match.twinGroup(), 0);
        Assert.assertEquals(match.stats(), "1,00/1,00/2/1",
                "the stats cell of the stage 1: R/P/rare/alts with a decimal comma");
        Assert.assertTrue(result.anchors().isEmpty());
    }

    public void theKindOfTheWinnerGivesTheVerdict() {
        MatchResult result = run(Set.of("a/Screen"), mainBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch match = result.classes().get("a/Screen");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.APP,
                "the winner stands in an APP source");
        Assert.assertEquals(match.names(), List.of("app/ui/AppScreen"));
        Assert.assertEquals(match.problem(), "");
    }

    public void theWeightBelowTheMinimumFiresMWeakEvidence() {
        MatchResult result = run(Set.of("a/W"), mainBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch match = result.classes().get("a/W");
        Assert.assertEquals(match.problem(), MatchResult.M_WEAK_EVIDENCE);
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.UNKNOWN);
        Assert.assertEquals(match.names(), List.of());
        Assert.assertTrue(match.evidenceWeight() < 5.0, "the evidence is " + match.evidenceWeight());
    }

    public void noSharedTokenFiresMNoCandidate() {
        MatchResult result = run(Set.of("nd/Nd", "nd/InBase"), markerBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch match = result.classes().get("nd/Nd");
        Assert.assertEquals(match.problem(), MatchResult.M_NO_CANDIDATE,
                "every token of Nd is outside the marker base: no posting names a candidate");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.UNKNOWN);
        Assert.assertTrue(match.evidenceWeight() >= 5.0,
                "the evidence stands on the df=0 policy: " + match.evidenceWeight());
    }

    public void theIncompatibleBestFiresMStructureAndForbidsTheWin() {
        // the interface StI is explained perfectly by the class StC — but the kinds argue,
        // and the plan gives no victory to an incompatible best, whatever stands behind it
        MatchResult result = run(Set.of("a/StI"), mainBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch match = result.classes().get("a/StI");
        Assert.assertEquals(match.problem(), MatchResult.M_STRUCTURE);
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.UNKNOWN);
        Assert.assertEquals(match.names(), List.of());
        Assert.assertEquals(match.alternatives(), List.of());
    }

    public void theRecallUnderTheThresholdFiresMRecall() {
        MatchResult result = run(Set.of("a/RcLike"), mainBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch match = result.classes().get("a/RcLike");
        Assert.assertEquals(match.problem(), MatchResult.M_RECALL);
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.UNKNOWN);
        Assert.assertTrue(match.recall() < 0.60, "the recall is " + match.recall());
        // the thresholds are parameters: the loose profile carries the same class over
        MatchResult loose = run(Set.of("a/RcLike"), mainBase,
                MatchOptions.DEFAULTS.withMinR(0.05).withMinRare(1));
        Assert.assertEquals(loose.classes().get("a/RcLike").verdict(), MatchResult.Verdict.LIBRARY);
        Assert.assertEquals(loose.classes().get("a/RcLike").names(), List.of("lib/rc/RcOne"));
    }

    public void oneRareMatchFiresMRare() {
        MatchResult result = run(Set.of("a/RareLike"), mainBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch match = result.classes().get("a/RareLike");
        Assert.assertEquals(match.problem(), MatchResult.M_RARE);
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.UNKNOWN);
        Assert.assertTrue(match.recall() > 0.9, "the recall passed: " + match.recall());
        Assert.assertEquals(match.rareMatched(), 1, "only the string is rare; the shapes are wide");
    }

    public void aMissingGapFiresMAmbiguous() {
        MatchResult result = run(Set.of("a/AmLike"), mainBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch match = result.classes().get("a/AmLike");
        Assert.assertEquals(match.problem(), MatchResult.M_AMBIGUOUS);
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.UNKNOWN);
        Assert.assertEquals(match.names(), List.of());
        // AmC explains everything (R = 1), AmA and AmB miss only the one light string and
        // stand just outside the R band — the score gap of 0.08 is under the 0.15 minimum
        Assert.assertEquals(match.alternatives(), List.of("lib/am/AmC"));
    }

    public void alternativesOfTwoKindsFireMTwoKinds() {
        MatchResult result = run(Set.of("a/KindLike"), mainBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch match = result.classes().get("a/KindLike");
        Assert.assertEquals(match.problem(), MatchResult.M_TWO_KINDS);
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.UNKNOWN,
                "a kind argument leaves no verdict");
        Assert.assertEquals(match.alternatives(), List.of("app/kk/KindB", "lib/kk/KindA"),
                "the tie of the scores is broken by the binary name");
    }

    public void alternativesOfDifferentPackagesGiveTheVerdictWithoutTheName() {
        MatchResult result = run(Set.of("a/DupLike"), mainBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch match = result.classes().get("a/DupLike");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.LIBRARY,
                "the kinds agree, so the verdict stands");
        Assert.assertEquals(match.problem(), MatchResult.M_NAME_AMBIGUOUS);
        Assert.assertEquals(match.names(), List.of());
        Assert.assertEquals(match.alternatives(), List.of("lib/pa/Dup", "lib/pb/Dup"),
                "the tie of the scores is broken by the binary name");
    }

    public void thePrecisionRuleIsOffByDefaultAndFiresUnderTheStrictValue() {
        MatchResult result = run(Set.of("a/BigUse"), mainBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch match = result.classes().get("a/BigUse");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.LIBRARY,
                "minP 0.00 never fires");
        Assert.assertEquals(match.names(), List.of("lib/bg/Big"));
        Assert.assertTrue(match.precision() < 0.05,
                "the winner shows almost nothing of its own: " + match.precision());
        MatchResult strict = run(Set.of("a/BigUse"), mainBase, MatchOptions.DEFAULTS.withMinP(0.05));
        MatchResult.ClassMatch tuned = strict.classes().get("a/BigUse");
        Assert.assertEquals(tuned.problem(), MatchResult.M_PRECISION);
        Assert.assertEquals(tuned.verdict(), MatchResult.Verdict.UNKNOWN);
    }

    // ------------------------------------------------------------- twins, M-TAKEN

    public void twinsShareTheGroupAndKeepNeitherNameNorMTaken() {
        MatchResult result = run(Set.of("a/Twin1", "a/Twin2"), mainBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch first = result.classes().get("a/Twin1");
        MatchResult.ClassMatch second = result.classes().get("a/Twin2");
        for (MatchResult.ClassMatch match : List.of(first, second)) {
            Assert.assertEquals(match.verdict(), MatchResult.Verdict.LIBRARY);
            Assert.assertEquals(match.names(), List.of(), "the true name is not given out");
            Assert.assertEquals(match.problem(), MatchResult.M_NAME_AMBIGUOUS,
                    "a verdict without a name, and never M-TAKEN inside the group");
            Assert.assertEquals(match.alternatives(), List.of("lib/twin/TeA", "lib/twin/TeB"),
                    "the list of alternatives stays in the result (the decision D7)");
            Assert.assertTrue(match.twinGroup() > 0);
        }
        Assert.assertEquals(first.twinGroup(), second.twinGroup(), "one group");
        Assert.assertTrue(result.anchors().isEmpty());
    }

    public void aThirdClaimantOnTheTwinNameLosesIt() {
        MatchResult result = run(Set.of("a/Twin1", "a/Twin2", "a/TeLike"), mainBase,
                MatchOptions.DEFAULTS);
        MatchResult.ClassMatch third = result.classes().get("a/TeLike");
        Assert.assertEquals(third.problem(), MatchResult.M_TAKEN,
                "the twins reserve the name before the uniqueness rule");
        Assert.assertEquals(third.names(), List.of());
        Assert.assertEquals(third.verdict(), MatchResult.Verdict.LIBRARY, "the verdict stands");
        Assert.assertEquals(third.twinGroup(), 0, "the third is no twin");
        for (String twin : List.of("a/Twin1", "a/Twin2")) {
            Assert.assertNotEquals(result.classes().get(twin).problem(), MatchResult.M_TAKEN,
                    twin + " stays without M-TAKEN");
            Assert.assertTrue(result.classes().get(twin).twinGroup() > 0);
        }
    }

    public void amongTheSingletonClaimantsTheBestScoreKeepsTheName() {
        MatchResult result = run(Set.of("a/UqExact", "a/UqExtra"), mainBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch exact = result.classes().get("a/UqExact");
        Assert.assertEquals(exact.names(), List.of("lib/uq/Unique"));
        Assert.assertEquals(exact.problem(), "");
        MatchResult.ClassMatch extra = result.classes().get("a/UqExtra");
        Assert.assertEquals(extra.problem(), MatchResult.M_TAKEN);
        Assert.assertEquals(extra.names(), List.of(), "the name went to the better score");
        Assert.assertEquals(extra.verdict(), MatchResult.Verdict.LIBRARY);
        Assert.assertFalse(extra.stats().isEmpty(), "the numbers of the own decision stay");
        Assert.assertEquals(extra.twinGroup(), 0);
    }

    public void aClaimAgainstAnAnchorIsTaken() {
        MatchResult result = run(Set.of("lib/greeter/Greeter", "a/Greeter"), mainBase,
                MatchOptions.DEFAULTS);
        MatchResult.ClassMatch anchor = result.classes().get("lib/greeter/Greeter");
        Assert.assertTrue(anchor.anchor());
        Assert.assertEquals(anchor.names(), List.of("lib/greeter/Greeter"));
        Assert.assertEquals(anchor.problem(), "");
        MatchResult.ClassMatch claimant = result.classes().get("a/Greeter");
        Assert.assertFalse(claimant.anchor());
        Assert.assertEquals(claimant.problem(), MatchResult.M_TAKEN);
        Assert.assertEquals(claimant.names(), List.of());
        Assert.assertEquals(claimant.verdict(), MatchResult.Verdict.LIBRARY);
        Assert.assertEquals(result.anchors(), Map.of("lib/greeter/Greeter", "lib/greeter/Greeter"));
    }

    // ------------------------------------------------------------------ the pass 0

    public void anAnchorCarriesItsOwnNameAndNoDecisionNumbers() {
        MatchResult result = run(Set.of("lib/greeter/Greeter"), mainBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch match = result.classes().get("lib/greeter/Greeter");
        Assert.assertTrue(match.anchor());
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.LIBRARY);
        Assert.assertEquals(match.names(), List.of("lib/greeter/Greeter"));
        Assert.assertEquals(match.stats(), "", "the anchor has no numbers of its own");
        Assert.assertEquals(match.problem(), "");
        Assert.assertEquals(result.anchors(), Map.of("lib/greeter/Greeter", "lib/greeter/Greeter"));
    }

    public void anAnchorOfTheApplicationBaseAndOfAKindConflictIsApp() {
        MatchResult result = run(Set.of("app/ui/AppScreen", "cf/Mix"), mainBase, MatchOptions.DEFAULTS);
        Assert.assertEquals(result.classes().get("app/ui/AppScreen").verdict(),
                MatchResult.Verdict.APP);
        Assert.assertEquals(result.classes().get("cf/Mix").verdict(), MatchResult.Verdict.APP,
                "a name in both kinds answers as APP: an application variant stands in it");
        Assert.assertEquals(result.anchors(), Map.of(
                "app/ui/AppScreen", "app/ui/AppScreen", "cf/Mix", "cf/Mix"));
    }

    public void usePreservedNamesFalseGivesNoAnchorsAndKeepsTheVerdict() {
        MatchResult result = run(Set.of("lib/greeter/Greeter"), mainBase,
                MatchOptions.DEFAULTS.withUsePreservedNames(false));
        MatchResult.ClassMatch match = result.classes().get("lib/greeter/Greeter");
        Assert.assertFalse(match.anchor(), "the pass 0 gave no anchor");
        Assert.assertTrue(result.anchors().isEmpty());
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.LIBRARY,
                "the release verdict does not change");
        Assert.assertEquals(match.names(), List.of("lib/greeter/Greeter"));
        Assert.assertEquals(match.stats(), "1,00/1,00/2/1", "the decision numbers appear");
    }

    // ------------------------------------------------------------------ the shapes

    public void twoVersionsOfOneNameGiveOneResult() {
        Assert.assertEquals(mainBase.variants("lib/wd/Widget").size(), 2,
                "the base holds two variants of the widget");
        MatchResult result = run(Set.of("a/Widget"), mainBase, MatchOptions.DEFAULTS);
        MatchResult.ClassMatch match = result.classes().get("a/Widget");
        Assert.assertEquals(match.verdict(), MatchResult.Verdict.LIBRARY);
        Assert.assertEquals(match.names(), List.of("lib/wd/Widget"),
                "two variants fold into one name of the result");
        Assert.assertEquals(match.rareMatched(), 2);
    }

    public void theRunIsDeterministicOverTheOrdersOfTheSourcesAndOfTheInput()
            throws IOException {
        List<String> inputs = Arrays.asList("a/Twin1", "a/Twin2", "a/TeLike", "a/UqExact",
                "a/UqExtra", "a/DupLike", "a/KindLike", "a/AmLike", "a/RcLike", "a/RareLike",
                "a/BigUse", "a/Widget", "a/StI", "a/W", "a/Screen", "a/Greeter");
        // the same classes of the input, the first in the given order, the second reversed
        MatchResult direct = run(new LinkedHashSet<>(inputs), mainBase, MatchOptions.DEFAULTS);
        List<String> reversed = new ArrayList<>(inputs);
        java.util.Collections.reverse(reversed);
        MatchResult flipped = run(new LinkedHashSet<>(reversed), mainBase, MatchOptions.DEFAULTS);
        // and the same jars of the base, added in another order
        KnownIndex swapped = new KnownIndex.Builder()
                .addLibrary(widgetV2Jar)
                .addApplication(appJar)
                .addLibrary(widgetV1Jar)
                .addLibrary(libJar)
                .build();
        Assert.assertEquals(direct.classes().keySet(), flipped.classes().keySet());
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
        MatchResult overSwapped = run(new LinkedHashSet<>(inputs), swapped, MatchOptions.DEFAULTS);
        for (String obf : direct.classes().keySet()) {
            Assert.assertEquals(overSwapped.classes().get(obf).stats(),
                    direct.classes().get(obf).stats(), obf);
            Assert.assertEquals(overSwapped.classes().get(obf).names(),
                    direct.classes().get(obf).names(), obf);
            Assert.assertEquals(overSwapped.classes().get(obf).problem(),
                    direct.classes().get(obf).problem(), obf);
        }
    }

    // -------------------------------------------------------------------- helpers

    /**
     * Fingerprints the named classes over the given universe — the same read the base
     * was built with — and matches them against the base.
     */
    private static MatchResult run(Set<String> names, KnownIndex base, MatchOptions options) {
        Map<String, Fingerprint> input = new LinkedHashMap<>();
        for (String name : names) {
            input.put(name, new Fingerprinter().fingerprint(inputModels.get(name), names));
        }
        return new Matcher(base, options).match(input);
    }
}
