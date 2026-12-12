package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.manipulator.space.ClassSpace;
import annotate4j.classfile.tests.corpus.LoaderWarnings;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The bench dataset behind the {@code bench.dataset} property of the match tests: the
 * aligned dataset of 2026-12-12 (the plan decision D26) with its mapping, its input jar
 * and its application classes. Every access gives an explicit skip reason when the
 * property is absent, so an ordinary offline build stays green.
 *
 * @author Eugene Savin
 */
public final class MatchBench {

    /** The vendored prefixes of the dataset: the sources the application vendored. */
    public static final Set<String> VENDORED_PREFIXES = Set.of("com/k2fsa/");

    private MatchBench() {
    }

    /** Whether the dataset is available for the run. */
    public static boolean available() {
        String dataset = System.getProperty("bench.dataset", "");
        return !dataset.isBlank() && Files.isDirectory(Path.of(dataset));
    }

    private static Path dir() {
        String dataset = System.getProperty("bench.dataset", "");
        if (dataset.isBlank() || !Files.isDirectory(Path.of(dataset))) {
            throw new Skip(
                    "bench.dataset is not set: the bench tests need the aligned dataset directory");
        }
        return Path.of(dataset);
    }

    /** The explicit skip of a bench test: the reason says what is missing. */
    public static final class Skip extends RuntimeException {
        Skip(String message) {
            super(message);
        }
    }

    /** The mapping of the dataset. */
    public static MappingFile mapping() {
        try {
            return MappingFile.parse(dir().resolve("mapping.txt"));
        } catch (Exception e) {
            throw new IllegalStateException("the dataset mapping cannot be read", e);
        }
    }

    /** The obfuscated input jar of the dataset. */
    public static Path inputJar() {
        return dir().resolve("obf-release.jar");
    }

    /** The classes of the input jar, in the slash form. */
    public static Set<String> inputClasses() {
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            Set<String> out = new LinkedHashSet<>();
            ClassSpace.load(inputJar()).classes().forEach(node -> out.add(node.name()));
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("the dataset input jar cannot be read", e);
        }
    }

    /** The application classes of the dataset, in the slash form. */
    public static Set<String> appClasses() {
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(dir().resolve("app-classes.jar")))) {
            Set<String> out = new LinkedHashSet<>();
            ZipEntry e;
            String marker = "/classes/";
            while ((e = zip.getNextEntry()) != null) {
                String name = e.getName();
                if (!name.endsWith(".class")) {
                    continue;
                }
                if (name.contains(marker)) {
                    name = name.substring(name.lastIndexOf(marker) + marker.length());
                }
                out.add(name.substring(0, name.length() - ".class".length()));
            }
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("the dataset application classes cannot be read", e);
        }
    }

    /** The truth of the dataset: the mapping, the application classes, the prefixes. */
    public static MatchTruth truth() {
        return MatchTruth.builder()
                .mapping(mapping())
                .appClasses(appClasses())
                .vendoredPrefixes(VENDORED_PREFIXES)
                .build();
    }

    /** The report TSV of the dataset reports directory, by its name without extension. */
    public static Path report(String name) {
        return dir().resolve("reports").resolve(name + ".tsv");
    }
}
