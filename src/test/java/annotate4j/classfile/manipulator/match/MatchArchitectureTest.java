package annotate4j.classfile.manipulator.match;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * The architecture guard of the match package (stage 2, the architectural rule of the
 * stage): the package reads the operands of the instructions out of {@code code[]} at the
 * offsets {@code InstructionWalker.walk(byte[])} of the model gives and reads the
 * constant pool through the model itself — it never imports
 * {@code annotate4j.classfile.structure.operation}. The rule keeps every fingerprint and
 * every later match comparable with a walk of the same bytes.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class MatchArchitectureTest {

    /** An import statement of the operation model of the structure package: forbidden in match. */
    private static final java.util.regex.Pattern FORBIDDEN =
            java.util.regex.Pattern.compile("^\\s*import\\s+(?:static\\s+)?annotate4j\\.classfile\\.structure\\.operation\\b");

    public void theMatchPackageDoesNotImportTheOperationModel() throws IOException {
        Path root = basedir().resolve(Path.of("src", "main", "java", "annotate4j",
                "classfile", "manipulator", "match"));
        List<Path> sources;
        try (Stream<Path> files = Files.walk(root)) {
            sources = files.filter(path -> path.toString().endsWith(".java")).sorted().toList();
        }
        Assert.assertFalse(sources.isEmpty(),
                "the match package holds no sources under " + root);
        for (Path source : sources) {
            List<String> lines = Files.readAllLines(source);
            for (int number = 0; number < lines.size(); number++) {
                Assert.assertFalse(FORBIDDEN.matcher(lines.get(number)).find(), source
                        + ":" + (number + 1) + " imports the operation model: the match package"
                        + " reads code[] and the constant pool through the model only");
            }
        }
    }

    private static Path basedir() throws IOException {
        return new File(System.getProperty("basedir", ".")).getCanonicalFile().toPath();
    }
}
