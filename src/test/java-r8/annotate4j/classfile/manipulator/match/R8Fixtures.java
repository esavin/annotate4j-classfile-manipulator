package annotate4j.classfile.manipulator.match;

import com.android.tools.r8.ClassFileConsumer;
import com.android.tools.r8.CompilationFailedException;
import com.android.tools.r8.CompilationMode;
import com.android.tools.r8.Diagnostic;
import com.android.tools.r8.DiagnosticsHandler;
import com.android.tools.r8.JdkClassFileProvider;
import com.android.tools.r8.R8;
import com.android.tools.r8.R8Command;
import com.android.tools.r8.StringConsumer;
import com.android.tools.r8.origin.Origin;
import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The R8 fixture generator of the known-class match plan (stage 1, task 1.1). The small
 * Java application of {@code src/test/resources/match/fixture-app} is compiled through the
 * {@link ClassFileFixtures} of the testkit, jarred through {@link JarFixtures} and
 * obfuscated by the pinned R8 of this profile in memory; the emitted mapping is captured
 * for the match truth tests. The default output of the run is a Java classfile jar
 * ({@code --classfile}), so the default pipeline needs no dex converter; the dex step of
 * the bench belongs to the {@code dex2jar} profile.
 *
 * <p>This class exists only under {@code -Pr8-fixtures}: the R8 artifact is resolved
 * solely inside that profile, so an ordinary offline build never sees this code.
 *
 * @author Eugene Savin
 */
public final class R8Fixtures {

    /** The directory of the fixture application sources, relative to the test resources. */
    private static final String SOURCES = "/match/fixture-app/";

    /** The classes the keep rules protect: the entry point and the kept interface. */
    private static final List<String> KEPT = List.of("Main", "Greeter");

    /** The release the fixture application compiles with: Java 8 bytecode for every R8. */
    private static final String RELEASE = "8";

    /** The three profiles of the stage. */
    public enum Profile {
        /** (a) renaming only: nothing is removed and nothing is optimized. */
        RENAME_ONLY("-dontshrink", "-dontoptimize"),
        /** (b) shrinking without optimization: unused classes and members are removed. */
        SHRINK_ONLY("-dontoptimize"),
        /** (c) the default optimization: shrinking, optimization, inlining and merging. */
        OPTIMIZE();

        private final List<String> rules;

        Profile(String... rules) {
            this.rules = List.of(rules);
        }
    }

    /** The result of one run: the obfuscated jar, the captured mapping and the warnings. */
    public static final class Result {
        private final Path jar;
        private final Path mapping;
        private final List<String> warnings;

        Result(Path jar, Path mapping, List<String> warnings) {
            this.jar = jar;
            this.mapping = mapping;
            this.warnings = warnings;
        }

        /** The obfuscated jar R8 wrote, readable by the model. */
        public Path jar() {
            return jar;
        }

        /** The mapping R8 emitted, in the 2.x format. */
        public Path mapping() {
            return mapping;
        }

        /** The warnings R8 reported during the run, in their order. */
        public List<String> warnings() {
            return warnings;
        }
    }

    private R8Fixtures() {
    }

    /**
     * Obfuscates the fixture application with the profile rules into {@code workDir}: the
     * sources are compiled with {@code --release 8}, jarred, and given to the pinned R8;
     * the result holds the obfuscated jar, the mapping and the warnings R8 gave.
     *
     * @param profile the rules profile: renaming only, shrinking or the full optimization
     * @param workDir an existing directory for the input jar, the output jar and the mapping
     * @return the jar, the mapping and the warnings of the run
     * @throws IOException                  when a source, a jar or the mapping cannot be written or read
     * @throws CompilationFailedException   when R8 fails; the diagnostics name the reason
     */
    public static Result obfuscate(Profile profile, Path workDir)
            throws IOException, CompilationFailedException {
        Path outputJar = workDir.resolve("obfuscated.jar");
        return run(profile, workDir, new ClassFileConsumer.ArchiveConsumer(outputJar), outputJar);
    }

    /**
     * The same run with the DEX output of R8: the consumer writes a zip that holds the
     * {@code classes.dex} — the shape the bench pipeline feeds to the dex converter (the
     * {@code dex2jar} profile). The mapping is captured the same way.
     *
     * @param profile the rules profile: renaming only, shrinking or the full optimization
     * @param workDir an existing directory for the input jar, the output zip and the mapping
     * @return the output zip (the dex container), the mapping and the warnings of the run
     * @throws IOException                when a source, a jar or the mapping cannot be written or read
     * @throws CompilationFailedException when R8 fails; the diagnostics name the reason
     */
    public static Result obfuscateDex(Profile profile, Path workDir)
            throws IOException, CompilationFailedException {
        Path outputZip = workDir.resolve("obfuscated-dex.zip");
        return run(profile, workDir, new com.android.tools.r8.DexIndexedConsumer.ArchiveConsumer(outputZip),
                outputZip, new String[]{"--min-api", "1"});
    }

    private static Result run(Profile profile, Path workDir, com.android.tools.r8.ProgramConsumer consumer,
                              Path outputPath, String[]... extraArguments)
            throws IOException, CompilationFailedException {
        Path inputJar = JarFixtures.jar()
                .addAll(JarFixtures.classFiles(ClassFileFixtures.compileDirectory(sources(), "--release", RELEASE)))
                .write(workDir.resolve("fixture.jar"));
        Path mapping = workDir.resolve("mapping.txt");
        List<String> rules = new ArrayList<String>(profile.rules);
        rules.addAll(List.of(
                "-keep public class com.example.fixture.Main {",
                "    public static void main(java.lang.String[]);",
                "}",
                "-keep public interface com.example.fixture.Greeter"));
        List<String> warnings = new ArrayList<String>();
        DiagnosticsHandler handler = new DiagnosticsHandler() {
            @Override
            public void info(Diagnostic diagnostic) {
                // the informational diagnostics of a green run stay silent
            }

            @Override
            public void warning(Diagnostic diagnostic) {
                warnings.add(diagnostic.getDiagnosticMessage());
            }

            @Override
            public void error(Diagnostic diagnostic) {
                warnings.add("ERROR " + diagnostic.getDiagnosticMessage());
            }
        };
        // the dex pipeline parses the extra arguments of the bench shape: --min-api 1 pins
        // the old target runtime, so the lambdas desugar the way the bench pipeline makes
        // them desugar and the mapping holds the synthesized classes
        R8Command.Builder builder = extraArguments.length > 0
                ? R8Command.parse(extraArguments[0], Origin.unknown(), handler)
                : R8Command.builder(handler);
        R8Command command = builder
                .addProgramFiles(inputJar)
                .addLibraryResourceProvider(JdkClassFileProvider.fromSystemJdk())
                .setMode(CompilationMode.RELEASE)
                .setProgramConsumer(consumer)
                .setProguardMapConsumer(new StringConsumer.FileConsumer(mapping))
                .addProguardConfiguration(rules, Origin.unknown())
                .build();
        R8.run(command);
        return new Result(outputPath, mapping, warnings);
    }

    /** The fixture application sources: a relative file name to its content. */
    private static Map<String, String> sources() throws IOException {
        Map<String, String> out = new LinkedHashMap<String, String>();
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
            try (InputStream in = R8Fixtures.class.getResourceAsStream(SOURCES + name)) {
                if (in == null) {
                    throw new IOException("the fixture source " + SOURCES + name + " is not on the class path");
                }
                out.put(name, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return out;
    }
}
