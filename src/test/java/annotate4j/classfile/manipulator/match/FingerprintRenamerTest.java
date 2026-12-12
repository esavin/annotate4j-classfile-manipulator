package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.manipulator.link.ExternalDeclarationProvider;
import annotate4j.classfile.manipulator.rename.RenameOptions;
import annotate4j.classfile.manipulator.rename.Renamer;
import annotate4j.classfile.manipulator.space.ClassNode;
import annotate4j.classfile.manipulator.space.ClassSpace;
import annotate4j.classfile.tests.corpus.LoaderWarnings;
import annotate4j.core.bin.exceptions.FieldReadException;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * The renaming invariant of the fingerprint (stage 2, task 2.1): renaming a class of the
 * input through the {@code Renamer} of the manipulator — the class itself and every
 * reference to it — changes no local fingerprint of any class of the space. A token never
 * spells an internal name: the classes the renamed one names and its own descriptors
 * enter the tokens as shapes, and the names the fingerprints keep ({@code <init>},
 * {@code <clinit>} and the platform names) do not move.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class FingerprintRenamerTest {

    private static final Map<String, String> SOURCES = Map.of(
            "fp/Anchor.java", """
                    package fp;

                    public class Anchor {
                        public static final int LIMIT = 12;
                        private String tag = "anchor-tag";

                        public String tag() {
                            return tag;
                        }

                        public int limit() {
                            return LIMIT + 1;
                        }
                    }
                    """,
            "fp/User.java", """
                    package fp;

                    public class User {
                        private Anchor anchor = new Anchor();

                        public Anchor held() {
                            return anchor;
                        }

                        public boolean knows(Object other) {
                            return other instanceof Anchor;
                        }

                        public String use() {
                            return anchor.tag() + ":" + anchor.limit();
                        }
                    }
                    """);

    private Map<String, Fingerprint> before;
    private Map<String, Fingerprint> after;

    @BeforeClass
    public void renameTheAnchor() throws Exception {
        Path classes = ClassFileFixtures.compileDirectory(SOURCES, "--release", "8");
        Path jar = JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(Files.createTempDirectory("fp-rename").resolve("fixture.jar"));
        this.before = prints(space(jar));
        ClassSpace renamed = space(jar);
        new Renamer(renamed, RenameOptions.defaults(), ExternalDeclarationProvider.none())
                .renameClass("fp/Anchor", "moved/AnchorKept")
                .apply();
        Path output = Files.createTempDirectory("fp-rename").resolve("renamed.jar");
        renamed.write(output);
        this.after = prints(space(output));
    }

    public void theRenamedClassKeepsItsOwnFingerprint() {
        Fingerprint anchor = after.get("moved/AnchorKept");
        Assert.assertNotNull(anchor, "the renamed class is in the output space");
        Assert.assertEquals(anchor, before.get("fp/Anchor"),
                "renaming the class changed its local fingerprint");
    }

    public void theFingerprintsOfTheUsersHold() {
        Fingerprint user = after.get("fp/User");
        Assert.assertNotNull(user, "the user of the renamed class is in the output space");
        Assert.assertEquals(user, before.get("fp/User"),
                "renaming the class it names changed the fingerprint of the user");
    }

    public void thePrintsCompareRealTokensNotEmptyOnes() {
        Fingerprint anchor = before.get("fp/Anchor");
        Assert.assertTrue(anchor.tokens().contains("S:anchor-tag"),
                "the string constant stands: " + anchor);
        Assert.assertTrue(anchor.tokens().contains("D:<init>:()V"),
                "the constructor form stands: " + anchor);
        Assert.assertTrue(before.get("fp/Anchor").tokens().contains("C:java/lang/Object"),
                "the superclass of the anchor stands: " + before.get("fp/Anchor"));
        Assert.assertNotEquals(before.get("fp/Anchor"), before.get("fp/User"),
                "two different classes fingerprint differently");
    }

    // ---------------------------------------------------------------- helpers

    private static ClassSpace space(Path jar) throws IOException {
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            return ClassSpace.load(jar);
        } catch (FieldReadException e) {
            throw new IOException("a fixture class file cannot be read", e);
        }
    }

    private static Map<String, Fingerprint> prints(ClassSpace space) {
        Set<String> names = new LinkedHashSet<>();
        for (ClassNode node : space.classes()) {
            if (!node.isModule()) {
                names.add(node.name());
            }
        }
        Fingerprinter fingerprinter = new Fingerprinter();
        Map<String, Fingerprint> out = new LinkedHashMap<>();
        for (ClassNode node : space.classes()) {
            if (!node.isModule()) {
                out.put(node.name(), fingerprinter.fingerprint(node.files().get(0).classFile(), names));
            }
        }
        return out;
    }
}
