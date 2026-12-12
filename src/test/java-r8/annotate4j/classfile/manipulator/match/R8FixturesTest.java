package annotate4j.classfile.manipulator.match;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The R8 fixture generator of the known-class match plan (stage 1, task 1.1). The fixture
 * application of {@code src/test/resources/match/fixture-app} is compiled, jarred and
 * obfuscated by the pinned R8 inside this profile; every profile of the stage must give
 * its observable preconditions, or the test says which one failed — a generator regression
 * must not disguise itself as a matcher regression.
 *
 * <p>These tests compile and run only under {@code -Pr8-fixtures}: the R8 artifact and the
 * {@code src/test/java-r8} source root exist only in that profile, so an ordinary offline
 * build neither downloads nor compiles nor runs them.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class R8FixturesTest {

    /** The classes the fixture application compiles into, including the anonymous comparator. */
    private static final int INPUT_CLASSES = 11;

    /** The classes the keep rules protect: the entry point and the kept interface. */
    private static final List<String> KEPT = List.of(
            "com/example/fixture/Main",
            "com/example/fixture/Greeter");

    /** A class line of an R8 mapping: {@code original -> obfuscated:}. */
    private static final Pattern CLASS_LINE = Pattern.compile("^([^\\s:]+) -> ([^\\s:]+):$");

    /** A member line whose owner is outside its own class line: the inlining evidence. */
    private static final Pattern INLINE_OWNER = Pattern.compile(
            "^\\s+\\d+:\\d+:\\S+ com\\.example\\.fixture\\.Shape\\.describe\\(\\):\\d+:\\d+ -> ",
            Pattern.MULTILINE);

    public void renameOnlyKeepsEveryClassAndRenamesTheRest() throws Exception {
        R8Fixtures.Result result = R8Fixtures.obfuscate(R8Fixtures.Profile.RENAME_ONLY,
                Files.createTempDirectory("r8-fixtures"));
        Map<String, String> originalToObfuscated = classLines(result.mapping());
        Assert.assertEquals(originalToObfuscated.size(), INPUT_CLASSES,
                "the renaming profile shrinks nothing: every input class survives");
        long renamed = originalToObfuscated.entrySet().stream()
                .filter(e -> !KEPT.contains(e.getKey()))
                .filter(e -> !e.getValue().equals(e.getKey().replace('/', '.')))
                .count();
        Assert.assertTrue(renamed >= 6,
                "the unkept classes are renamed: " + originalToObfuscated);
        Assert.assertTrue(entries(result.jar()).size() >= INPUT_CLASSES,
                "no entry is removed without shrinking: " + entries(result.jar()).size());
        Assert.assertTrue(readableByTheModel(result.jar()),
                "the obfuscated jar loads back through the model");
    }

    public void shrinkRemovesTheUnusedClassAndTheUnusedMethod() throws Exception {
        R8Fixtures.Result result = R8Fixtures.obfuscate(R8Fixtures.Profile.SHRINK_ONLY,
                Files.createTempDirectory("r8-fixtures"));
        Map<String, String> originalToObfuscated = classLines(result.mapping());
        Assert.assertFalse(originalToObfuscated.containsKey("com/example/fixture/Unused"),
                "the unreferenced class is gone with shrinking on");
        Assert.assertFalse(mappingText(result.mapping()).contains("unusedHelper"),
                "the method no code calls is gone with shrinking on");
        Assert.assertTrue(originalToObfuscated.containsKey("com/example/fixture/Main"),
                "the kept entry point survives");
    }

    public void optimizeReshapesTheProgram() throws Exception {
        R8Fixtures.Result result = R8Fixtures.obfuscate(R8Fixtures.Profile.OPTIMIZE,
                Files.createTempDirectory("r8-fixtures"));
        String mapping = mappingText(result.mapping());
        Map<String, String> originalToObfuscated = classLines(result.mapping());
        Assert.assertTrue(INLINE_OWNER.matcher(mapping).find(),
                "the optimising profile inlines: a member line names an owner outside "
                        + "its own class line");
        long gone = java.util.stream.Stream.of("Greeters", "Strings", "Unused")
                .filter(c -> !originalToObfuscated.containsKey("com/example/fixture/" + c))
                .count();
        Assert.assertTrue(gone >= 2,
                "the optimising profile inlines whole classes away, at least two of the three "
                        + "inlining candidates disappear from the mapping");
        Assert.assertTrue(originalToObfuscated.containsKey("com/example/fixture/Main")
                        && originalToObfuscated.containsKey("com/example/fixture/Greeter"),
                "the kept classes survive the optimising profile");
    }

    public void twoRunsGiveTheSameJarEntriesAndTheSameMapping() throws Exception {
        Path first = Files.createTempDirectory("r8-fixtures");
        Path second = Files.createTempDirectory("r8-fixtures");
        R8Fixtures.Result a = R8Fixtures.obfuscate(R8Fixtures.Profile.RENAME_ONLY, first);
        R8Fixtures.Result b = R8Fixtures.obfuscate(R8Fixtures.Profile.RENAME_ONLY, second);
        Assert.assertEquals(mappingText(a.mapping()), mappingText(b.mapping()),
                "the mapping of two runs of the same input and the same pinned R8");
        Assert.assertEquals(entries(a.jar()), entries(b.jar()),
                "the entries of two runs: the same names and the same unpacked content");
    }

    // ---------------------------------------------------------------- helpers

    private static Map<String, String> classLines(Path mapping) throws Exception {
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (String line : Files.readAllLines(mapping, StandardCharsets.UTF_8)) {
            Matcher m = CLASS_LINE.matcher(line);
            if (m.matches()) {
                out.put(m.group(1).replace('.', '/'), m.group(2));
            }
        }
        return out;
    }

    private static String mappingText(Path mapping) throws Exception {
        return Files.readString(mapping, StandardCharsets.UTF_8);
    }

    private static List<String> entries(Path jar) throws Exception {
        List<String> out = new java.util.ArrayList<String>();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                out.add(e.getName() + ":" + e.getSize());
            }
        }
        return out;
    }

    private static boolean readableByTheModel(Path jar) {
        try (annotate4j.classfile.tests.corpus.LoaderWarnings ignored
                     = annotate4j.classfile.tests.corpus.LoaderWarnings.silence()) {
            annotate4j.classfile.manipulator.space.ClassSpace space
                    = annotate4j.classfile.manipulator.space.ClassSpace.load(jar);
            return space != null;
        } catch (Exception e) {
            Assert.fail("the obfuscated jar must load through the model: " + e, e);
            return false;
        }
    }
}
