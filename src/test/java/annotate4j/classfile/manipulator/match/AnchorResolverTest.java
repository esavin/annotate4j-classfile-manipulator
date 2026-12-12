package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.manipulator.space.ClassNode;
import annotate4j.classfile.manipulator.space.ClassSpace;
import annotate4j.classfile.structure.ClassFile;
import annotate4j.classfile.tests.corpus.LoaderWarnings;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The resolver of the anchors (stage 2, task 2.3): the anchors bound so far are a
 * parameter — the obfuscated name → the original name — and after an anchor is bound the
 * resolver gives the {@code F} token of the reference to the member of the anchor with
 * the original name of the anchor and the shape of the descriptor, while the
 * {@code B}/{@code BC}/{@code SUB} tokens carry the name of the anchor source. Without
 * anchors the resolver gives nothing.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class AnchorResolverTest {

    /** The class the user casts and tests; an anchor of the resolver test. */
    private static final String WIDGET = """
            package rel;

            public class Widget {
                boolean used;
                int size() {
                    return 3;
                }
            }
            """;

    /** Casts and tests the widget twice: two class references of the anchor. */
    private static final String USER = """
            package rel;

            public class User {
                boolean mark(Object given) {
                    return given instanceof Widget;
                }

                Widget cast(Object given) {
                    return (Widget) given;
                }
            }
            """;

    private Map<String, ClassFile> files;
    private MatchIndexes indexes;

    @BeforeClass
    public void compileTheFixtures() throws Exception {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("rel/Widget.java", WIDGET);
        sources.put("rel/User.java", USER);
        sources.putAll(fixtureAppSources());
        Path classes = ClassFileFixtures.compileDirectory(sources, "--release", "8");
        Path jar = JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(Files.createTempDirectory("match-anchor").resolve("fixtures.jar"));
        Map<String, ClassFile> read = new LinkedHashMap<>();
        Set<String> inputNames = new LinkedHashSet<>();
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            ClassSpace space = ClassSpace.load(jar);
            Collection<ClassNode> nodes = space.classes();
            for (ClassNode node : nodes) {
                if (!node.isModule()) {
                    read.put(node.name(), node.files().get(0).classFile());
                    inputNames.add(node.name());
                }
            }
        } catch (annotate4j.core.bin.exceptions.FieldReadException e) {
            throw new IOException("a fixture class file cannot be read", e);
        }
        this.files = read;
        Fingerprinter fingerprinter = new Fingerprinter();
        Map<String, Fingerprint> prints = new LinkedHashMap<>();
        Map<String, ClassRelations> relations = new LinkedHashMap<>();
        for (Map.Entry<String, ClassFile> entry : read.entrySet()) {
            prints.put(entry.getKey(), fingerprinter.fingerprint(entry.getValue(), inputNames));
            relations.put(entry.getKey(), fingerprinter.relations(entry.getValue(), inputNames));
        }
        this.indexes = MatchIndexes.of(prints, relations);
    }

    public void theResolverGivesTheFTokenWithTheOriginalNameAndTheShape() {
        // the anchor is bound: the obfuscated name speaks through its original name, here
        // a different one, so the token cannot be the input name by accident
        Map<String, String> anchors = Map.of(
                "com/example/fixture/Greeters", "com/example/orig/Greeters");
        List<String> tokens = new AnchorResolver(Set.of("greet"))
                .tokens("com/example/fixture/Main", anchors, indexes);
        Assert.assertTrue(tokens.contains("F:com/example/orig/Greeters.greet:()L*;"),
                "the original name of the anchor and the shape of the descriptor: " + tokens);
        Assert.assertTrue(tokens.contains("F:com/example/orig/Greeters:L*;"),
                "the field INSTANCE is no platform name, the shape alone stands: " + tokens);
        Assert.assertTrue(tokens.stream().noneMatch(token -> token.contains("com/example/fixture")),
                "no token spells the name of the input: " + tokens);
        Assert.assertTrue(tokens.stream().noneMatch(token -> token.contains("Lambdas")),
                "an internal owner that is no anchor stays unnamed: " + tokens);
        // without the platform names the member name is dropped, the shape stands
        List<String> plain = new AnchorResolver()
                .tokens("com/example/fixture/Main", anchors, indexes);
        Assert.assertTrue(plain.contains("F:com/example/orig/Greeters:()L*;"), plain.toString());
        Assert.assertFalse(plain.contains("F:com/example/orig/Greeters.greet:()L*;"), plain.toString());
    }

    public void theBackLinkTokensCarryTheNameOfTheAnchorSource() {
        Map<String, String> anchors = Map.of(
                "com/example/fixture/Greeter", "com/example/orig/Greeter",
                "com/example/fixture/Shape", "com/example/orig/Shape",
                "com/example/fixture/Circle", "com/example/orig/Circle",
                "com/example/fixture/Main", "com/example/orig/Main",
                "rel/Widget", "rel/orig/Widget");
        AnchorResolver resolver = new AnchorResolver(Set.of("greet"));
        // SUB: the greeters implement the anchored interface
        List<String> onGreeters = resolver.tokens("com/example/fixture/Greeters", anchors, indexes);
        Assert.assertTrue(onGreeters.contains("SUB:com/example/orig/Greeter"), onGreeters.toString());
        // BC: the main creates the anchored circle
        List<String> onMain = resolver.tokens("com/example/fixture/Main", anchors, indexes);
        Assert.assertTrue(onMain.contains("BC:com/example/orig/Circle"), onMain.toString());
        // BC: the user tests and casts the anchored widget — a token per reference
        Assert.assertEquals(resolver.tokens("rel/User", anchors, indexes).stream()
                .filter("BC:rel/orig/Widget"::equals).count(), 2L);
        // B: what the anchored main does with the greeters — it reads the INSTANCE field
        // and calls greet; the tokens spell the anchor source
        Assert.assertTrue(onGreeters.contains("B:com/example/orig/Main.greet:()L*;"),
                onGreeters.toString());
        Assert.assertTrue(onGreeters.contains("B:com/example/orig/Main:L*;"),
                "the field INSTANCE is no platform name: " + onGreeters);
        Assert.assertTrue(onGreeters.stream().noneMatch(token -> token.contains("com/example/fixture")),
                "no token spells the name of the input: " + onGreeters);
    }

    public void withoutAnchorsTheResolverGivesNothing() {
        Assert.assertTrue(new AnchorResolver()
                .tokens("com/example/fixture/Main", Map.of(), indexes).isEmpty(),
                "no anchor is bound, no relational token stands");
        Assert.assertTrue(new AnchorResolver()
                .tokens("no/such/Class", Map.of("a/b/C", "a/b/Orig"), indexes).isEmpty(),
                "a class outside the input holds no relational tokens");
    }

    // ---------------------------------------------------------------- helpers

    /** The fixture application of stage 1, from the test resources. */
    private static Map<String, String> fixtureAppSources() throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        List<String> names = List.of(
                "com/example/fixture/Greeter.java",
                "com/example/fixture/Greeters.java",
                "com/example/fixture/Shape.java",
                "com/example/fixture/Circle.java",
                "com/example/fixture/Rect.java",
                "com/example/fixture/Unused.java",
                "com/example/fixture/Lambdas.java",
                "com/example/fixture/Strings.java",
                "com/example/fixture/Branches.java",
                "com/example/fixture/Main.java");
        for (String name : names) {
            try (InputStream in = AnchorResolverTest.class.getResourceAsStream("/match/fixture-app/" + name)) {
                if (in == null) {
                    throw new IOException("the fixture source " + name + " is not on the class path");
                }
                out.put(name, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return out;
    }
}
