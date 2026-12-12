package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.structure.ClassFile;
import annotate4j.classfile.structure.Method;
import annotate4j.classfile.structure.attribute.Attribute;
import annotate4j.classfile.structure.attribute.CodeAttribute;
import annotate4j.classfile.utils.InstructionWalker;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The normalization sanity of the method hashes (stage 1, task 1.5; the seed of the P2
 * method-level index, plan decision D21): the fixture application is compiled twice
 * without R8, every method body is normalized into its opcode sequence through the
 * {@link InstructionWalker} of the model, and the share of the bodies that come out
 * identical is the seed number of the index. The methods with a catch and with a switch
 * are buckets of their own — the converter of the bench rebuilds exactly them, so they
 * are never excluded from the count.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class MethodHashSanityTest {

    /** The orientation of the plan: at least 85% of the short bodies come out identical. */
    private static final double SHORT_IDENTICAL_MIN = 85.0;

    public void theSameSourceCompilesToTheSameNormalizedBodies() throws Exception {
        Map<String, String> bodyHashesFirst = bodies(compile());
        Map<String, String> bodyHashesSecond = bodies(compile());
        Assert.assertEquals(bodyHashesFirst.keySet(), bodyHashesSecond.keySet(),
                "two compilations of one source: the same methods in the same order");

        int shortTotal = 0;
        int shortIdentical = 0;
        int catchTotal = 0;
        int catchIdentical = 0;
        int switchTotal = 0;
        int switchIdentical = 0;
        int identical = 0;
        for (var key : bodyHashesFirst.keySet()) {
            boolean same = bodyHashesFirst.get(key).equals(bodyHashesSecond.get(key));
            if (same) {
                identical++;
            }
            if (key.endsWith("|short")) {
                shortTotal++;
                shortIdentical += same ? 1 : 0;
            }
            if (key.contains("|catch")) {
                catchTotal++;
                catchIdentical += same ? 1 : 0;
            }
            if (key.contains("|switch")) {
                switchTotal++;
                switchIdentical += same ? 1 : 0;
            }
        }
        Assert.assertTrue(catchTotal > 0, "the fixture holds catch methods: " + bodyHashesFirst.keySet());
        Assert.assertTrue(switchTotal > 0, "the fixture holds switch methods: " + bodyHashesFirst.keySet());
        double shortShare = 100.0 * shortIdentical / Math.max(1, shortTotal);
        Assert.assertTrue(shortShare >= SHORT_IDENTICAL_MIN,
                "the short bodies of two compilations normalize identically: "
                        + shortIdentical + " of " + shortTotal + " = " + shortShare + "%");
        System.out.printf("[method-hash sanity] bodies %d identical %d (%.1f%%); short %d/%d (%.1f%%); "
                        + "catch %d/%d; switch %d/%d%n",
                bodyHashesFirst.size(), identical, 100.0 * identical / bodyHashesFirst.size(),
                shortIdentical, shortTotal, shortShare,
                catchIdentical, catchTotal, switchIdentical, switchTotal);
    }

    // ---------------------------------------------------------------- helpers

    /** The normalized body hash of every method of the fixture jar: key to digest. */
    private static Map<String, String> bodies(Path jar) throws Exception {
        annotate4j.classfile.manipulator.space.ClassSpace space;
        try (var ignored = annotate4j.classfile.tests.corpus.LoaderWarnings.silence()) {
            space = annotate4j.classfile.manipulator.space.ClassSpace.load(jar);
        }
        Map<String, String> out = new LinkedHashMap<>();
        space.classes().stream()
                .filter(node -> !node.isModule())
                .sorted((a, b) -> a.name().compareTo(b.name()))
                .forEach(node -> {
                    int methodIndex = 0;
                    for (ClassFileEntryHolder holder : files(node)) {
                        ClassFile file = holder.file();
                        for (Method method : file.getMethodList()) {
                            for (Attribute attribute : method.getAttributeList()) {
                                if (attribute instanceof CodeAttribute code) {
                                    out.putAll(bodiesOf(node.name(), methodIndex, code));
                                }
                            }
                            methodIndex++;
                        }
                    }
                });
        return out;
    }

    private static List<ClassFileEntryHolder> files(annotate4j.classfile.manipulator.space.ClassNode node) {
        List<ClassFileEntryHolder> out = new ArrayList<>();
        node.files().forEach(file -> out.add(new ClassFileEntryHolder(file.classFile())));
        return out;
    }

    private record ClassFileEntryHolder(ClassFile file) {
    }

    /** The body hash of the code of one method, bucketed by length and control flow. */
    private static Map<String, String> bodiesOf(String className, int methodIndex, CodeAttribute code) {
        Map<String, String> out = new HashMap<>();
        byte[] bytes = code.getCode();
        InstructionWalker.Walk walk = InstructionWalker.walk(bytes);
        List<Integer> opcodes = new ArrayList<>();
        int switchOpcodes = 0;
        for (int offset : walk.getOffsets()) {
            int opcode = bytes[offset] & 0xFF;
            opcodes.add(opcode);
            if (opcode == 0xAA || opcode == 0xAB) {
                switchOpcodes++;
            }
        }
        boolean hasCatch = !code.getExceptionTableList().isEmpty();
        String bucket = (opcodes.size() <= 8 ? "|short" : "")
                + (hasCatch ? "|catch" : "")
                + (switchOpcodes > 0 ? "|switch" : "");
        String digest;
        try {
            digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(opcodes.stream().map(Object::toString).reduce("", (a, b) -> a + b + " ")
                            .getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing from the runtime", e);
        }
        out.put(className + "#" + methodIndex + bucket, digest);
        return out;
    }

    /** The fixture application compiled fresh, as a jar. */
    private static Path compile() throws Exception {
        Map<String, String> sources = new LinkedHashMap<>();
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
            try (InputStream in = MethodHashSanityTest.class.getResourceAsStream("/match/fixture-app/" + name)) {
                Assert.assertNotNull(in, "the fixture source " + name + " is not on the class path");
                sources.put(name, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        Path classes = ClassFileFixtures.compileDirectory(sources, "--release", "8");
        return JarFixtures.jar().addAll(JarFixtures.classFiles(classes))
                .write(Files.createTempDirectory("method-hash").resolve("fixture.jar"));
    }
}
