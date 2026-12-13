package annotate4j.classfile.manipulator.rename;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.manipulator.space.ClassSpace;
import annotate4j.classfile.utils.Descriptors;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * The boundaries of the name in the back-normalization of the oracle state (the
 * follow-up to the stage 5, tasks 5.1/5.2): {@code back} writes the new names of the
 * applied renames back to the old ones so that the state of the validator over the
 * written jar compares with the baseline, and the replacement happens only on the
 * boundary of a name. A new name that is a prefix of another class's name never
 * replaces inside it — the dataset case of 2026-12-13: the applied {@code w3 →
 * io/ktor/client/engine/android/Android} mangled the key of the untouched anchor
 * {@code io/ktor/client/engine/android/AndroidEngineContainer@base} into {@code
 * w3EngineContainer@base}, the strict criterion saw two false differences and refused
 * the publication of a jar that was green by every other oracle. The {@code $} of a
 * nested name is an identifier character and holds the replacement off; the {@code L}
 * of the descriptor form {@code L<name>;} and the separators ({@code ;}, {@code /},
 * {@code .}, {@code @}, …) stand on the boundary and let it through. The forward
 * rewriting of a descriptor reads the names whole, so it has no such collision.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class RenameOraclesBoundaryTest {

    private static final String NEW_NAME = "io/ktor/client/engine/android/Android";
    private static final String NEIGHBOR = "io/ktor/client/engine/android/AndroidEngineContainer@base";

    private ClassSpace space;

    @BeforeClass
    public void buildTheFixture() throws Exception {
        // one class under the long name of the dataset case, nothing else
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("io/ktor/client/engine/android/AndroidEngineContainer.java", """
                package io.ktor.client.engine.android;

                public class AndroidEngineContainer {
                    public String engine() {
                        return "container-engine";
                    }
                }
                """);
        Path classes = ClassFileFixtures.compileDirectory(sources, "--release", "8");
        Path jar = JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(Files.createTempDirectory("oracles-boundary").resolve("neighbor.jar"));
        space = ClassSpace.load(jar);
    }

    // ------------------------------------------------------- the dataset case

    public void thePrefixOfAnotherNameDoesNotReplaceInsideIt() {
        Map<String, String> newToOld = new LinkedHashMap<>();
        newToOld.put(NEW_NAME, "w3");
        Assert.assertEquals(RenameOracles.back(NEIGHBOR, newToOld), NEIGHBOR,
                "the applied name " + NEW_NAME + " is a prefix of the neighbor's name:"
                        + " no replacement inside it");
        // the class that IS the renamed one still maps back
        Assert.assertEquals(RenameOracles.back(NEW_NAME + "@base", newToOld), "w3@base");
    }

    public void theStateKeysOfTheUntouchedNeighborStayWhole() {
        RenameOracles.Baseline state = RenameOracles.state(space,
                Map.of(NEW_NAME, "w3"));
        Assert.assertEquals(state.violations().keySet(), Set.of(NEIGHBOR),
                "the key of the untouched class survives the back-normalization: "
                        + state.violations().keySet());
        // and with the whole oracle: no false difference between the space and itself
        RenameOracles.Baseline baseline = RenameOracles.baseline(space);
        Assert.assertTrue(RenameOracles.newViolations(baseline, state).isEmpty(),
                "the space compared with itself through the back-normalization is green: "
                        + RenameOracles.newViolations(baseline, state));
    }

    // ------------------------------------------------------- the boundaries

    public void theReplacementRespectsTheBoundariesOfTheName() {
        Map<String, String> one = Map.of("com/foo/Base", "old");
        // the $ of a nested name is an identifier character: no replacement
        Assert.assertEquals(RenameOracles.back("Outer$Holder", Map.of("Holder", "old")),
                "Outer$Holder");
        Assert.assertEquals(RenameOracles.back("com/foo/Base$Inner@base", one),
                "com/foo/Base$Inner@base");
        // a letter, a digit, an underscore hold it off as well
        Assert.assertEquals(RenameOracles.back("Base2", Map.of("Base", "old")), "Base2");
        Assert.assertEquals(RenameOracles.back("Base_x", Map.of("Base", "old")), "Base_x");
        // the L of the descriptor form L<name>; wraps the whole name: replacement
        Assert.assertEquals(RenameOracles.back("Lcom/foo/Base;", one), "Lold;");
        Assert.assertEquals(RenameOracles.back("[Lcom/foo/Base;", one), "[Lold;");
        // a separator after the name is the boundary: replacement
        Assert.assertEquals(RenameOracles.back("com/foo/Base;x", one), "old;x");
        Assert.assertEquals(RenameOracles.back("com/foo/Base@base", one), "old@base");
        Assert.assertEquals(RenameOracles.back("(com/foo/Base)", one), "(old)");
        // the slash after the name separates packages: replacement (the reading of the
        // owner: a/b/c with a/b applied is old/c)
        Assert.assertEquals(RenameOracles.back("a/b/c", Map.of("a/b", "old")), "old/c");
        // and the same on the other side of the name (the slash is a boundary there too)
        Assert.assertEquals(RenameOracles.back("x/a/b", Map.of("a/b", "old")), "x/old");
        // the exact match replaces
        Assert.assertEquals(RenameOracles.back("com/foo/Base", one), "old");
    }

    public void theDottedFormRespectsTheSameBoundaries() {
        Map<String, String> one = Map.of("com/foo/Base", "old");
        Assert.assertEquals(RenameOracles.back("com.foo.BaseX", one), "com.foo.BaseX",
                "the dotted form of another class does not replace either");
        Assert.assertEquals(RenameOracles.back("com.foo.Base.toString()", one), "old.toString()");
        Assert.assertEquals(RenameOracles.back("Lcom.foo.Base;", one), "Lold;");
        Assert.assertEquals(RenameOracles.back("com.foo.Base$Inner", one), "com.foo.Base$Inner");
    }

    // ------------------------------------------------------- the forward form

    public void theForwardRewriteReadsWholeNames() {
        UnaryOperator<String> forward = name -> name.equals("com/foo/Base") ? "com/foo/New" : name;
        Assert.assertEquals(Descriptors.rewrite("Lcom/foo/Base;", forward),
                java.util.Optional.of("Lcom/foo/New;"));
        Assert.assertEquals(Descriptors.rewrite("[Lcom/foo/BaseX;", forward),
                java.util.Optional.of("[Lcom/foo/BaseX;"),
                "the descriptor parser reads the type whole: no prefix collision forward");
        Assert.assertEquals(Descriptors.rewrite("(Lcom/foo/Base;)V", forward),
                java.util.Optional.of("(Lcom/foo/New;)V"));
    }
}
