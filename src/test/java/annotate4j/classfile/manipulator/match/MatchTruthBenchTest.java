package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.manipulator.space.ClassSpace;
import annotate4j.classfile.tests.corpus.LoaderWarnings;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The truth model against the bench dataset of the plan (stage 1, task 1.2a): the truth
 * of the input jar classes gives the counts the fresh checks of 2026-12-12 measured.
 * Runs only when {@code bench.dataset} names the dataset directory; without it the test
 * says so explicitly and skips.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class MatchTruthBenchTest {

    /** The input classes of the dataset: the dex-to-jar classes of the release build. */
    private static final int INPUT_CLASSES = 3969;
    /** The classes with credible truth: every input class has a class line in the mapping. */
    private static final int CREDIBLE = 3969;
    /** The truth kinds of the dataset under the truth model (class-line semantics). */
    private static final int LIBRARY = 3332;
    private static final int APP = 573;
    private static final int VENDORED = 64;
    /** The unique primaries outside the synthesized classes, and the rest. */
    private static final int PRIMARY_UNIQUE = 2823;
    private static final int MULTI_OR_SYNTHESIZED = 1146;

    public void theDatasetTruthGivesTheFreshCheckCounts() throws Exception {
        Path dataset = datasetDir();
        MatchTruth truth = MatchTruth.builder()
                .mapping(MappingFile.parse(dataset.resolve("mapping.txt")))
                .appClasses(appClasses(dataset.resolve("app-classes.jar")))
                .vendoredPrefixes(Set.of("com/k2fsa/"))
                .build();
        Set<String> input;
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            input = ClassSpace.load(dataset.resolve("obf-release.jar")).classes().stream()
                    .map(node -> node.name())
                    .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        }
        Assert.assertEquals(input.size(), INPUT_CLASSES, "the input classes of the dataset");

        int credible = 0;
        int library = 0;
        int app = 0;
        int vendored = 0;
        int primaryUnique = 0;
        int multiOrSynthesized = 0;
        for (String obf : input) {
            MatchTruth.ClassTruth t = truth.of(obf);
            if (t.completeness() == MatchTruth.Completeness.UNKNOWN) {
                continue;
            }
            credible++;
            MatchTruth.Kind kind = t.kind().orElseThrow();
            switch (kind) {
                case LIBRARY -> library++;
                case APP -> app++;
                case VENDORED -> vendored++;
            }
            if (t.primaryOriginal() != null && !t.synthesized()) {
                primaryUnique++;
            } else {
                multiOrSynthesized++;
            }
        }
        Assert.assertEquals(credible, CREDIBLE, "the classes with credible truth");
        Assert.assertEquals(library, LIBRARY, "the library kind");
        Assert.assertEquals(app, APP, "the application kind");
        Assert.assertEquals(vendored, VENDORED, "the vendored kind");
        Assert.assertEquals(primaryUnique, PRIMARY_UNIQUE, "the unique primaries");
        Assert.assertEquals(multiOrSynthesized, MULTI_OR_SYNTHESIZED,
                "the synthesized single-source classes and the multi-source classes");
        Assert.assertEquals(INPUT_CLASSES - credible, 0,
                "every input class is in the mapping of the dataset");
    }

    /** The application classes of the bench jar: the intermediates keep a task prefix. */
    private static Set<String> appClasses(Path jar) throws Exception {
        Set<String> out = new LinkedHashSet<>();
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(Files.newInputStream(jar))) {
            java.util.zip.ZipEntry e;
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
        }
        return out;
    }

    /** The dataset directory behind {@code bench.dataset}, or a skip when it is absent. */
    private static Path datasetDir() {
        String dataset = System.getProperty("bench.dataset", "");
        if (dataset.isBlank() || !Files.isDirectory(Path.of(dataset))) {
            throw new org.testng.SkipException(
                    "bench.dataset is not set: the bench tests need the aligned dataset directory");
        }
        return Path.of(dataset);
    }
}
