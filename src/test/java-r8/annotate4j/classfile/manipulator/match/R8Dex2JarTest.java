package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.tests.corpus.LoaderWarnings;
import annotate4j.classfile.manipulator.space.ClassSpace;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The bench-like pipeline of the known-class match bench (stage 1, task 1.1): R8 writes
 * DEX, the installed dex converter turns the dex container back into a jar, and the jar
 * loads through the model — the same shape the bench dataset of the plan was built with.
 * Runs only with the converter in place: {@code -Ddex2jar.home=/path/to/dex-tools} (the
 * directory that holds {@code d2j-dex2jar.sh}); without it the test says so explicitly
 * and skips.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class R8Dex2JarTest {

    /** The classes the fixture application compiles into, including the anonymous comparator. */
    private static final int INPUT_CLASSES = 10;

    public void dexPipelineGivesAJarTheModelReads() throws Exception {
        Path converter = converterScript();
        R8Fixtures.Result result = R8Fixtures.obfuscateDex(R8Fixtures.Profile.RENAME_ONLY,
                Files.createTempDirectory("r8-dex"));
        // the DEX pipeline pins --min-api 1, so the lambdas desugar the way the bench
        // pipeline makes them desugar: the mapping holds the synthesized markers the
        // classfile output of the same profile does not have
        String mapping = Files.readString(result.mapping(), StandardCharsets.UTF_8);
        Assert.assertTrue(mapping.contains("com.android.tools.r8.synthesized"),
                "the DEX pipeline desugars the lambdas: the mapping holds synthesized markers");
        Path jar = convert(converter, result.jar());
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            ClassSpace space = ClassSpace.load(jar);
            // the desugared lambdas become synthesized classes: the dex container holds
            // more classes than the input, and every class the mapping names the jar must
            // hold under the same obfuscated name
            java.util.Set<String> mapped = new java.util.TreeSet<String>();
            java.util.Map<String, String> lines = classLinesOf(result.mapping());
            lines.values().forEach(name -> mapped.add(name.replace('.', '/')));
            java.util.Set<String> loaded = new java.util.TreeSet<String>();
            space.classes().forEach(node -> loaded.add(node.name()));
            Assert.assertEquals(loaded, mapped,
                    "the converter gives the dex classes back under the names the mapping spells");
            Assert.assertTrue(loaded.size() >= INPUT_CLASSES, "every input class survives the pipeline");
        }
    }

    /** The class lines of a mapping: {@code original -> obfuscated} in the slash form. */
    private static java.util.Map<String, String> classLinesOf(Path mapping) throws Exception {
        java.util.Map<String, String> out = new java.util.LinkedHashMap<String, String>();
        for (String line : Files.readAllLines(mapping, StandardCharsets.UTF_8)) {
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("^([^\\s:]+) -> ([^\\s:]+):$").matcher(line);
            if (m.matches()) {
                out.put(m.group(1).replace('.', '/'), m.group(2).replace('.', '/'));
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- helpers

    /** The {@code d2j-dex2jar.sh} of {@code dex2jar.home}, or a skip when it is absent. */
    private static Path converterScript() {
        String home = System.getProperty("dex2jar.home", "");
        if (home.isBlank()) {
            throw new org.testng.SkipException(
                    "dex2jar.home is not set: the bench-like dex pipeline needs an installed dex converter");
        }
        Path direct = Path.of(home, "d2j-dex2jar.sh");
        Path inBin = Path.of(home, "bin", "d2j-dex2jar.sh");
        if (Files.isRegularFile(direct)) {
            return direct;
        }
        if (Files.isRegularFile(inBin)) {
            return inBin;
        }
        throw new org.testng.SkipException(
                "dex2jar.home=" + home + " holds no d2j-dex2jar.sh: the dex pipeline test is skipped");
    }

    /** Runs the converter over the dex container and returns the jar it writes. */
    private static Path convert(Path script, Path dexContainer) throws Exception {
        Path out = Files.createTempDirectory("r8-dex").resolve("converted.jar");
        List<String> command = List.of("bash", script.toString(), "-f", "-o", out.toString(),
                dexContainer.toString());
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        List<String> output = new ArrayList<String>();
        try (var reader = new java.io.BufferedReader(
                new java.io.InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.add(line);
            }
        }
        boolean finished = process.waitFor(5, TimeUnit.MINUTES);
        if (!finished || process.exitValue() != 0 || !Files.exists(out)) {
            Assert.fail("the dex converter failed (exit " + (finished ? process.exitValue() : "timeout")
                    + "): " + String.join("\n", output));
        }
        return out;
    }
}
