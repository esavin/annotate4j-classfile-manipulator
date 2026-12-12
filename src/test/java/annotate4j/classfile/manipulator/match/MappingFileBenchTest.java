package annotate4j.classfile.manipulator.match;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * The mapping reader against the bench dataset of the plan (stage 1, task 1.2): the
 * mapping of the dataset gives the category counts the fresh checks of 2026-12-12
 * measured. Runs only when {@code bench.dataset} names the dataset directory (the one
 * with {@code mapping.txt}); without it the test says so explicitly and skips, and the
 * ordinary offline build stays green.
 *
 * @author Eugene Savin
 */
@Test(groups = "focused")
public class MappingFileBenchTest {

    /** The dataset of the manifest of 2026-12-12: 4643 mapped classes. */
    private static final int CLASSES = 4643;
    /** The kept classes of the dataset mapping. */
    private static final int KEPT = 118;
    /** The renamed classes with one original. */
    private static final int PURE = 3379;
    /** The synthesized classes the mapping marks. */
    private static final int SYNTHESIZED = 1146;
    /** The removed-class slots of the dataset mapping. */
    private static final int REMOVED = 673;

    public void theDatasetMappingGivesTheFreshCheckCounts() throws Exception {
        Path mapping = datasetMapping();
        MappingFile file = MappingFile.parse(mapping);
        Assert.assertEquals(file.classes().size(), CLASSES, "the distinct obfuscated classes");
        Assert.assertEquals(count(file, MappingFile.Category.KEPT), KEPT, "the kept classes");
        Assert.assertEquals(count(file, MappingFile.Category.PURE), PURE, "the renamed pure classes");
        Assert.assertEquals(count(file, MappingFile.Category.SYNTHESIZED), SYNTHESIZED,
                "the synthesized classes");
        Assert.assertEquals(file.classes().stream().filter(file::isRemovedClass).count(), REMOVED,
                "the removed-class slots");
        Assert.assertEquals(count(file, MappingFile.Category.MERGED), 0,
                "the mapping of R8 9.5.29 never repeats a class line: a merge names its "
                        + "originals through the member owners, not through class lines");
    }

    private static long count(MappingFile mapping, MappingFile.Category category) {
        return mapping.classes().stream().filter(c -> mapping.category(c) == category).count();
    }

    /** The {@code mapping.txt} of the dataset directory, or a skip when it is absent. */
    private static Path datasetMapping() throws Exception {
        String dataset = System.getProperty("bench.dataset", "");
        if (dataset.isBlank()) {
            throw new org.testng.SkipException(
                    "bench.dataset is not set: the bench tests need the aligned dataset directory");
        }
        Path direct = Path.of(dataset, "mapping.txt");
        if (Files.isRegularFile(direct)) {
            return direct;
        }
        if (Files.isRegularFile(Path.of(dataset))) {
            return Path.of(dataset);
        }
        try (Stream<Path> walk = Files.walk(Path.of(dataset))) {
            Path found = walk.filter(p -> p.getFileName().toString().equals("mapping.txt")).findFirst()
                    .orElse(null);
            if (found != null) {
                return found;
            }
        }
        throw new org.testng.SkipException(
                "bench.dataset=" + dataset + " holds no mapping.txt: the bench test is skipped");
    }
}
