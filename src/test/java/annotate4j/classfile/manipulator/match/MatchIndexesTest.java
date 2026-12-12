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
 * The relational indexes of the input (stage 2, task 2.3), on classes the testkit
 * compiles without R8: the index «owner → referencers» holds every class that
 * references a member of the owner, the created and the cast classes stand in different
 * lists of one class ({@code new} against {@code checkcast}/{@code instanceof}), and the
 * index «supertype → subtypes» restores both sides of the relation for the fixture
 * interface {@code Greeter} with its implementation and for the fixture {@code Shape}
 * with its two subclasses.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class MatchIndexesTest {

    /** The class the others create, cast and reference by its members. */
    private static final String WIDGET = """
            package rel;

            public class Widget {
                boolean used;
                int size() {
                    return 3;
                }
            }
            """;

    /** Creates the widget in the three creating ways, touches no member of it. */
    private static final String MAKER = """
            package rel;

            public class Maker {
                Widget single() {
                    return new Widget();
                }

                Widget[] row() {
                    return new Widget[2];
                }

                Widget[][] grid() {
                    return new Widget[2][3];
                }
            }
            """;

    /** Casts and tests the widget and references its members; never creates one. */
    private static final String USER = """
            package rel;

            public class User {
                boolean mark(Object given) {
                    return given instanceof Widget;
                }

                Widget cast(Object given) {
                    return (Widget) given;
                }

                int take(Widget w) {
                    w.used = true;
                    return w.size();
                }

                int far(int value) {
                    return Math.abs(value);
                }
            }
            """;

    /** A second referencing class: one more member call of the widget. */
    private static final String VIEWER = """
            package rel;

            public class Viewer {
                int peek(Widget w) {
                    return w.size();
                }
            }
            """;

    /** Creates and tests external classes: the kinds stand in the fingerprint itself. */
    private static final String DIVIDER = """
            package rel;

            public class Divider {
                Object fresh() {
                    return new Object();
                }

                boolean check(Object given) {
                    return given instanceof String;
                }
            }
            """;

    private Map<String, ClassFile> files;
    private MatchIndexes indexes;

    @BeforeClass
    public void compileTheFixtures() throws Exception {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("rel/Widget.java", WIDGET);
        sources.put("rel/Maker.java", MAKER);
        sources.put("rel/User.java", USER);
        sources.put("rel/Viewer.java", VIEWER);
        sources.put("rel/Divider.java", DIVIDER);
        sources.putAll(fixtureAppSources());
        Path classes = ClassFileFixtures.compileDirectory(sources, "--release", "8");
        Path jar = JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(Files.createTempDirectory("match-indexes").resolve("fixtures.jar"));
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

    public void theOwnerToReferencersIndexHoldsEveryReferencingClass() {
        // the internal owner: the reads of the relational scan, the F tokens name no
        // internal owner; the maker counts, for its `new` is a call of the constructor
        Assert.assertEquals(indexes.referencers("rel/Widget"), Set.of("rel/Maker", "rel/User", "rel/Viewer"),
                "the classes that call the members of the widget, the constructor call included");
        // the external owner: the F tokens of the fingerprints
        Assert.assertEquals(indexes.referencers("java/lang/Math"), Set.of("rel/User"),
                "the F token F:java/lang/Math.abs:(I)I of the user");
        Assert.assertTrue(indexes.referencers("java/lang/Object")
                        .containsAll(List.of("rel/Widget", "rel/Maker", "rel/User", "rel/Viewer",
                                "rel/Divider", "com/example/fixture/Main",
                                "com/example/fixture/Shape")),
                "every class whose constructor chain reaches the object references it: "
                        + indexes.referencers("java/lang/Object"));
        Assert.assertFalse(indexes.referencers("java/lang/Object").contains("com/example/fixture/Greeter"),
                "the interface has no constructor to call: " + indexes.referencers("java/lang/Object"));
    }

    public void theCreatorsAndTheCastersStandInDifferentLists() {
        Assert.assertEquals(indexes.creators("rel/Widget"), Set.of("rel/Maker"),
                "only the maker creates the widget");
        Assert.assertEquals(indexes.casters("rel/Widget"), Set.of("rel/User"),
                "only the user casts and tests the widget");
        Assert.assertTrue(indexes.creators("rel/Widget").stream().noneMatch(indexes.casters("rel/Widget")::contains),
                "the two lists of one class hold different classes");
        // the component class is what anewarray names — an internal operand; the array
        // class of the multianewarray is no member name of the input, so the C token of
        // the fingerprint spells it and the creators index reads it there
        Assert.assertEquals(indexes.creators("[[Lrel/Widget;"), Set.of("rel/Maker"), "multianewarray");
        // the kinds of every internal reference, in the instruction order
        Assert.assertEquals(indexes.relations("rel/Maker").classRefs(),
                List.of(
                        new ClassRelations.ClassRef("rel/Widget", "new"),
                        new ClassRelations.ClassRef("rel/Widget", "anewarray")),
                "the references of the maker: " + indexes.relations("rel/Maker"));
        Assert.assertEquals(indexes.print("rel/Maker").classSources().get("C:[[Lrel/Widget;"),
                Set.of("multianewarray"), "the array class stands in the fingerprint");
        Assert.assertEquals(indexes.relations("rel/User").classRefs(), List.of(
                new ClassRelations.ClassRef("rel/Widget", "instanceof"),
                new ClassRelations.ClassRef("rel/Widget", "checkcast")));
        // the external classes through the C-token kinds of the fingerprint itself; the
        // fixture lambdas and their bridge methods carry casts of their own, so the
        // fixture-wide sets are asserted by membership, the divider by exactness below
        Assert.assertTrue(indexes.creators("java/lang/Object").contains("rel/Divider"),
                "the new of the divider stands in the creators: " + indexes.creators("java/lang/Object"));
        Assert.assertTrue(indexes.casters("java/lang/String").contains("rel/Divider"),
                "the instanceof of the divider stands in the casters: " + indexes.casters("java/lang/String"));
        Assert.assertEquals(indexes.print("rel/Divider").classSources().get("C:java/lang/Object"),
                Set.of("super", "new"), "the superclass and the new stand together");
        Assert.assertEquals(indexes.print("rel/Divider").classSources().get("C:java/lang/String"),
                Set.of("instanceof"));
    }

    public void theSupertypeAndTheSubtypesStandInBothDirections() {
        // the fixture interface of stage 1 and its implementation
        Assert.assertEquals(indexes.subtypes("com/example/fixture/Greeter"),
                Set.of("com/example/fixture/Greeters"));
        Assert.assertEquals(indexes.relations("com/example/fixture/Greeters").internalSupertypes(),
                List.of("com/example/fixture/Greeter"));
        // the fixture base of the shapes and its two subclasses
        Assert.assertEquals(indexes.subtypes("com/example/fixture/Shape"),
                Set.of("com/example/fixture/Circle", "com/example/fixture/Rect"));
        Assert.assertEquals(indexes.relations("com/example/fixture/Circle").internalSupertypes(),
                List.of("com/example/fixture/Shape"));
        Assert.assertEquals(indexes.relations("com/example/fixture/Rect").internalSupertypes(),
                List.of("com/example/fixture/Shape"));
        // a class of the input with no internal supertype stands in no list
        Assert.assertTrue(indexes.relations("com/example/fixture/Main").internalSupertypes().isEmpty());
        Assert.assertFalse(indexes.subtypes("com/example/fixture/Main").contains("com/example/fixture/Shape"));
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
            try (InputStream in = MatchIndexesTest.class.getResourceAsStream("/match/fixture-app/" + name)) {
                if (in == null) {
                    throw new IOException("the fixture source " + name + " is not on the class path");
                }
                out.put(name, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return out;
    }
}
