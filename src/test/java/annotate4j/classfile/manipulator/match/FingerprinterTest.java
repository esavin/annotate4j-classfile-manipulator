package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.ClassFileFixtures.ClassFileBuilder;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.manipulator.space.ClassFileEntry;
import annotate4j.classfile.manipulator.space.ClassSpace;
import annotate4j.classfile.structure.ClassFile;
import annotate4j.classfile.tests.corpus.LoaderWarnings;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The local tokens and the facts of the fingerprint (stage 2, task 2.1): one test per
 * type of token of the plan section 4.3 on classes the {@code ClassFileFixtures} of the
 * model testkit compile — {@code S} as the strings are, {@code N} of integers by value
 * and of fractional numbers by bits, {@code C} from every source the plan names and
 * never for a class of the input itself, {@code F} with the owner, the name and the
 * descriptor whole, {@code D} with the descriptor shape and only the names no program
 * may change, {@code V} as the descriptor shape — plus the structural facts, the
 * operands the rare opcodes carry, and the policy of a {@code code[]} array the
 * {@code InstructionWalker} of the model cannot decode: tokens up to the problem offset
 * and the fact that the read was cut short.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class FingerprinterTest {

    /** The class exercising every source of every token; its facts are pinned below. */
    private static final String SHAPE_TOKEN = """
            package fp;

            import java.io.Serializable;
            import java.util.ArrayList;
            import java.util.List;

            public class ShapeToken extends ArrayList<String> implements Serializable, Cloneable, Runnable {

                private int pushed = 7;
                private List<String> holder;
                private int[] grid;

                public ShapeToken() {
                }

                static {
                    System.out.println("boot");
                }

                public void run() {
                }

                public int pushes() {
                    int minusOne = -1;
                    int six = 6;
                    int wide = 3000;
                    int big = 100000;
                    long one = 1L;
                    long huge = 4000000000L;
                    float half = 1.5f;
                    double quarter = 2.5;
                    return minusOne + six + wide + big + (int) one + (int) huge + (int) half + (int) quarter;
                }

                public Object makes(Object given) {
                    Object fresh = new Object();
                    Object[] grown = new Object[2];
                    int[][] cube = new int[2][3];
                    Class<?> named = String.class;
                    boolean mark = grown instanceof Object[];
                    String down = (String) given;
                    Runnable dead = (Runnable) null;
                    TokenMate mate = new TokenMate();
                    return new Object[] {fresh, grown, cube, named, mark, down, dead, mate};
                }

                public int risky() throws java.io.IOException, java.sql.SQLException {
                    holder.add("added");
                    pushed = Math.abs(pushed);
                    String text = "label-42";
                    System.out.println(text);
                    return text.length();
                }

                public String shape() {
                    return pushed > 0 ? "wide" : "tight";
                }

                public boolean same(Object other) {
                    return other instanceof ShapeToken;
                }
            }
            """;

    /** A class of the input that no token may name. */
    private static final String TOKEN_MATE = """
            package fp;

            public class TokenMate {
                public int twice(int value) {
                    return value + value;
                }
            }
            """;

    private static final String TOKEN_FACE = """
            package fp;

            public interface TokenFace {
                int SIZE = 4;
                String label(String text);
            }
            """;

    private static final String TOKEN_MARK = """
            package fp;

            import java.lang.annotation.Retention;
            import java.lang.annotation.RetentionPolicy;

            @Retention(RetentionPolicy.RUNTIME)
            public @interface TokenMark {
                String value() default "none";
            }
            """;

    private static final String TOKEN_COLOR = """
            package fp;

            public enum TokenColor {
                RED, GREEN
            }
            """;

    private Map<String, ClassFile> files;
    private Set<String> inputNames;

    @BeforeClass
    public void compileTheFixtures() throws Exception {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("fp/ShapeToken.java", SHAPE_TOKEN);
        sources.put("fp/TokenMate.java", TOKEN_MATE);
        sources.put("fp/TokenFace.java", TOKEN_FACE);
        sources.put("fp/TokenMark.java", TOKEN_MARK);
        sources.put("fp/TokenColor.java", TOKEN_COLOR);
        Path classes = ClassFileFixtures.compileDirectory(sources, "--release", "8");
        Path jar = JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(Files.createTempDirectory("fp-tokens").resolve("fixtures.jar"));
        ClassSpace space = space(jar);
        inputNames = names(space);
        Map<String, ClassFile> read = new LinkedHashMap<>();
        for (annotate4j.classfile.manipulator.space.ClassNode node : space.classes()) {
            if (!node.isModule()) {
                read.put(node.name(), node.files().get(0).classFile());
            }
        }
        this.files = read;
    }

    public void stringConstantsGiveTheSTokenAsTheyAre() {
        List<String> tokens = print("fp/ShapeToken").tokens();
        Assert.assertTrue(tokens.contains("S:boot"), tokens.toString());
        Assert.assertTrue(tokens.contains("S:label-42"), tokens.toString());
        Assert.assertTrue(tokens.contains("S:added"), tokens.toString());
        Assert.assertTrue(tokens.contains("S:wide"), tokens.toString());
        Assert.assertTrue(tokens.contains("S:tight"), tokens.toString());
    }

    public void integerConstantsGiveTheNTokenByValueAndFractionalOnesByBits() {
        List<String> tokens = print("fp/ShapeToken").tokens();
        Assert.assertTrue(tokens.contains("N:i:-1"), "iconst_m1: " + tokens);
        Assert.assertTrue(tokens.contains("N:i:7"), "bipush: " + tokens);
        Assert.assertTrue(tokens.contains("N:i:3000"), "sipush: " + tokens);
        Assert.assertTrue(tokens.contains("N:i:100000"), "ldc of an integer: " + tokens);
        Assert.assertTrue(tokens.contains("N:i:1"), "lconst_1: " + tokens);
        Assert.assertTrue(tokens.contains("N:i:4000000000"), "ldc2_w of a long: " + tokens);
        Assert.assertTrue(tokens.contains("N:f:" + Float.floatToRawIntBits(1.5f)),
                "ldc of a float holds its bits: " + tokens);
        Assert.assertTrue(tokens.contains("N:d:" + Double.doubleToRawLongBits(2.5)),
                "ldc2_w of a double holds its bits: " + tokens);
    }

    public void externalClassesGiveTheCTokenFromEverySource() {
        List<String> tokens = print("fp/ShapeToken").tokens();
        Assert.assertTrue(tokens.contains("C:java/util/ArrayList"), "the superclass: " + tokens);
        Assert.assertTrue(tokens.contains("C:java/io/Serializable"), "an interface: " + tokens);
        Assert.assertTrue(tokens.contains("C:java/lang/Cloneable"), "an interface: " + tokens);
        Assert.assertTrue(tokens.contains("C:java/lang/Runnable"), "an interface: " + tokens);
        Assert.assertTrue(tokens.contains("C:java/io/IOException"), "the Exceptions attribute: " + tokens);
        Assert.assertTrue(tokens.contains("C:java/sql/SQLException"), "the Exceptions attribute: " + tokens);
        Assert.assertTrue(tokens.contains("C:java/lang/Object"), "new, anewarray and checkcast: " + tokens);
        Assert.assertTrue(tokens.contains("C:[[I"), "multianewarray names the array class: " + tokens);
        Assert.assertTrue(tokens.contains("C:java/lang/String"), "the class literal is an ldc of a class: " + tokens);
        Assert.assertTrue(tokens.contains("C:[Ljava/lang/Object;"), "instanceof of an array type: " + tokens);
    }

    public void classesOfTheInputGiveNoCTokenAndTheirMembersNoFToken() {
        List<String> tokens = print("fp/ShapeToken").tokens();
        Assert.assertFalse(tokens.contains("C:fp/TokenMate"), "a new of an internal class: " + tokens);
        Assert.assertFalse(tokens.contains("C:fp/ShapeToken"), "an instanceof of the class itself: " + tokens);
        Assert.assertTrue(tokens.stream().noneMatch(token -> token.startsWith("F:fp/")),
                "the members of internal owners are not F tokens: " + tokens);
    }

    public void externalMembersGiveTheFTokenWhole() {
        List<String> tokens = print("fp/ShapeToken").tokens();
        Assert.assertTrue(tokens.contains("F:java/lang/Object.<init>:()V"), "invokespecial: " + tokens);
        Assert.assertTrue(tokens.contains("F:java/lang/Math.abs:(I)I"), "invokestatic: " + tokens);
        Assert.assertTrue(tokens.contains("F:java/util/List.add:(Ljava/lang/Object;)Z"), "invokeinterface: " + tokens);
        Assert.assertTrue(tokens.contains("F:java/lang/System.out:Ljava/io/PrintStream;"), "getstatic: " + tokens);
        Assert.assertTrue(tokens.contains("F:java/io/PrintStream.println:(Ljava/lang/String;)V"), "invokevirtual: " + tokens);
        Assert.assertTrue(tokens.contains("F:java/lang/String.length:()I"), "invokevirtual: " + tokens);
    }

    public void theRareOpcodesGiveTheirTokensFromTheOperands() throws Exception {
        // a hand-built class: ldc_w of a string whose index no ldc can name, a putstatic
        // and a putfield to external members — three opcodes no fixture source above
        // reaches
        ClassFileBuilder builder = new ClassFileFixtures.ClassFileBuilder();
        for (int pad = 0; pad < 255; pad++) {
            builder.utf8("pad" + pad);
        }
        int text = builder.utf8("wide-ldc");
        int string = builder.string(text);
        int systemClass = builder.classEntry(builder.utf8("java/lang/System"));
        int out = builder.utf8("out");
        int printStream = builder.utf8("Ljava/io/PrintStream;");
        int outRef = builder.reference(9, systemClass, builder.nameAndType(out, printStream));
        int pointClass = builder.classEntry(builder.utf8("java/awt/Point"));
        int x = builder.utf8("x");
        int intType = builder.utf8("I");
        int xRef = builder.reference(9, pointClass, builder.nameAndType(x, intType));
        builder.method(0x0009, "go", "()V").code(new byte[] {
                0x13, (byte) (string >>> 8), (byte) string,        // ldc_w the string above 255
                (byte) 0xB3, (byte) (outRef >>> 8), (byte) outRef, // putstatic
                (byte) 0xB5, (byte) (xRef >>> 8), (byte) xRef,     // putfield
                (byte) 0xB1,                                       // return
        });
        ClassFile file = ClassFileFixtures.load(builder.build(52, 0));
        List<String> tokens = new Fingerprinter().fingerprint(file, Set.of("sample/Sample")).tokens();
        Assert.assertTrue(tokens.contains("S:wide-ldc"), "ldc_w: " + tokens);
        Assert.assertTrue(tokens.contains("F:java/lang/System.out:Ljava/io/PrintStream;"), "putstatic: " + tokens);
        Assert.assertTrue(tokens.contains("F:java/awt/Point.x:I"), "putfield: " + tokens);
    }

    public void declaredMethodsGiveTheDTokenWithTheDescriptorShape() {
        List<String> tokens = print("fp/ShapeToken").tokens();
        Assert.assertTrue(tokens.contains("D:<init>:()V"), "the constructor keeps its name: " + tokens);
        Assert.assertTrue(tokens.contains("D:<clinit>:()V"), "the static initializer keeps its name: " + tokens);
        Assert.assertTrue(tokens.contains("D:()V"), "a dropped name leaves the shape: " + tokens);
        Assert.assertTrue(tokens.contains("D:()I"), tokens.toString());
        Assert.assertTrue(tokens.contains("D:(L*;)L*;"), "the shape puts L*; for every class type: " + tokens);
        Assert.assertTrue(tokens.contains("D:(L*;)Z"), tokens.toString());
        Assert.assertTrue(tokens.contains("D:()L*;"), tokens.toString());
        Assert.assertFalse(tokens.contains("D:run:()V"),
                "without a platform no method name but <init> and <clinit> is kept: " + tokens);
    }

    public void aPlatformNameIsKeptInTheDToken() {
        List<String> tokens = new Fingerprinter(Set.of("run"))
                .fingerprint(files.get("fp/ShapeToken"), inputNames).tokens();
        Assert.assertTrue(tokens.contains("D:run:()V"), "the platform name survives: " + tokens);
        Assert.assertFalse(tokens.contains("D:()V"), tokens.toString());
    }

    public void declaredFieldsGiveTheVTokenShape() {
        List<String> tokens = print("fp/ShapeToken").tokens();
        Assert.assertTrue(tokens.contains("V:I"), "a primitive field: " + tokens);
        Assert.assertTrue(tokens.contains("V:[I"), "an array field: " + tokens);
        Assert.assertTrue(tokens.contains("V:L*;"), "an object field: " + tokens);
    }

    public void theStructuralFactsHold() {
        Fingerprint print = print("fp/ShapeToken");
        Assert.assertEquals(print.kind(), Fingerprint.Kind.CLASS);
        Assert.assertEquals(print.superCategory(), Fingerprint.SuperCategory.EXTERNAL,
                "the superclass ArrayList is not in the input");
        Assert.assertEquals(print.interfaceCount(), 3);
        Assert.assertEquals(print.fieldCount(), 3);
        Assert.assertEquals(print.methodCount(), 8);
        Assert.assertEquals(print.constructorCount(), 1);
        Assert.assertTrue(print.fullyDecoded(), "every fixture code[] decodes");
        Assert.assertTrue(print.incompleteCode().isEmpty());
        Assert.assertThrows(UnsupportedOperationException.class, () -> print.tokens().add("x"));
        Assert.assertEquals(print.count("S:wide"), 1);
        Assert.assertEquals(print.count("D:()V"), 1);
    }

    public void theKindsOfTheClassFilesHold() {
        Assert.assertEquals(print("fp/TokenFace").kind(), Fingerprint.Kind.INTERFACE);
        Assert.assertEquals(print("fp/TokenFace").superCategory(), Fingerprint.SuperCategory.OBJECT,
                "an interface has java/lang/Object as its superclass");
        Assert.assertEquals(print("fp/TokenMark").kind(), Fingerprint.Kind.ANNOTATION);
        Assert.assertEquals(print("fp/TokenColor").kind(), Fingerprint.Kind.ENUM);
        Assert.assertEquals(print("fp/TokenColor").superCategory(), Fingerprint.SuperCategory.EXTERNAL,
                "the superclass java/lang/Enum is not in the input");
        Assert.assertEquals(print("fp/TokenColor").constructorCount(), 1,
                "the compiler gives the enum one <init> per constant pair");
    }

    public void anUndecodableCodeGivesTheTokensBeforeTheProblemAndTheFact() throws Exception {
        ClassFileBuilder builder = new ClassFileFixtures.ClassFileBuilder();
        builder.method(0x0009, "broken", "()V").code(new byte[] {
                0x04,          // iconst_1: the token before the problem
                (byte) 0xCB,   // an undefined opcode: the walk stops here
                0x01, 0x01,    // what the walk never reaches
        });
        ClassFile file = ClassFileFixtures.load(builder.build(52, 0));
        Fingerprint print = new Fingerprinter().fingerprint(file, Set.of("sample/Sample"));
        Assert.assertFalse(print.fullyDecoded(), "the code was read not in whole");
        Assert.assertEquals(print.incompleteCode().size(), 1);
        Fingerprint.IncompleteCode fact = print.incompleteCode().get(0);
        Assert.assertEquals(fact.offset(), 1, "the walk stopped at the undefined opcode");
        Assert.assertEquals(fact.member(), "broken:()V");
        Assert.assertTrue(fact.problem().contains("undefined opcode 203"),
                "the fact carries the text of the walk: " + fact.problem());
        Assert.assertTrue(print.tokens().contains("N:i:1"),
                "the tokens before the problem offset stand: " + print);
    }

    // ---------------------------------------------------------------- helpers

    private Fingerprint print(String className) {
        return new Fingerprinter().fingerprint(files.get(className), inputNames);
    }

    private static ClassSpace space(Path jar) throws IOException {
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            return ClassSpace.load(jar);
        } catch (annotate4j.core.bin.exceptions.FieldReadException e) {
            throw new IOException("a fixture class file cannot be read", e);
        }
    }

    private static Set<String> names(ClassSpace space) {
        Collection<annotate4j.classfile.manipulator.space.ClassNode> nodes = space.classes();
        Set<String> names = new LinkedHashSet<>();
        for (annotate4j.classfile.manipulator.space.ClassNode node : nodes) {
            if (!node.isModule()) {
                names.add(node.name());
            }
        }
        return names;
    }
}
