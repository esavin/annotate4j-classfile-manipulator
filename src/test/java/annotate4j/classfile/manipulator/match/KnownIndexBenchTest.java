package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.tests.corpus.LoaderWarnings;
import org.testng.Assert;
import org.testng.annotations.Test;
import org.testng.SkipException;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The known base over the bench dataset (stage 3, task 3.1): the 104 library jars of
 * {@code known/lib} as the LIBRARY sources and {@code app-classes.jar} as the APP one
 * index into one variant per class — the dataset holds no repeat of one binary name and
 * no class in both kinds — with no diagnostics, and the posting policy holds on the
 * widest token of the base. Runs only when {@code bench.dataset} names the dataset
 * directory; without it the test says so explicitly and skips, and the ordinary offline
 * build stays green. The numbers were taken from the first run of 2026-12-13 (the dataset
 * manifest of the plan decision D26; the 16 {@code module-info.class} files of the
 * library jars are no classes of the base and are skipped: 16714 entries read, 16698
 * classes kept).
 *
 * @author Eugene Savin
 */
@Test(groups = "bench")
public class KnownIndexBenchTest {

    /** The classes of the 104 library jars of the dataset. */
    private static final int LIBRARY_CLASSES = 16698;
    /** The classes of the application jar of the dataset. */
    private static final int APP_CLASSES = 838;
    /** The whole base: one variant per name, no repeats. */
    private static final int ALL_CLASSES = 17536;

    public void theDatasetBaseIndexesIntoVariantsWithoutConflicts() throws Exception {
        Path dataset = dataset();
        long t0 = System.nanoTime();
        KnownIndex index;
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            index = new KnownIndex.Builder()
                    .addLibrary(dataset.resolve("known/lib"))
                    .addApplication(dataset.resolve("app-classes.jar"))
                    .build();
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("known-index: built over " + dataset
                + " in " + ms + " ms, " + index.classCount() + " classes, "
                + index.variantCount() + " variants, " + index.kindConflicts() + " kind conflicts, "
                + index.diagnostics().size() + " diagnostics");
        Assert.assertEquals(index.variantCount(), ALL_CLASSES,
                "the variants of the base: the libraries and the application together");
        Assert.assertEquals(index.classCount(), ALL_CLASSES,
                "every variant carries a name of its own on this dataset");
        int library = 0;
        int application = 0;
        for (String name : index.names()) {
            KnownIndex.SourceKind kind = index.variants(name).get(0).kind();
            if (kind == KnownIndex.SourceKind.LIBRARY) {
                library++;
            } else {
                application++;
            }
        }
        Assert.assertEquals(library, LIBRARY_CLASSES, "the LIBRARY classes");
        Assert.assertEquals(application, APP_CLASSES, "the APP classes");
        Assert.assertEquals(index.kindConflicts(), 0, "no class stands in both kinds");
        Assert.assertTrue(index.diagnostics().isEmpty(), index.diagnostics().toString());
    }

    public void theWidestTokenOfTheBaseNamesNoCandidates() throws Exception {
        Path dataset = dataset();
        KnownIndex index;
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            index = new KnownIndex.Builder()
                    .addLibrary(dataset.resolve("known/lib"))
                    .addApplication(dataset.resolve("app-classes.jar"))
                    .build();
        }
        Assert.assertTrue(index.documentFrequency("C:java/lang/Object") > KnownIndex.DF_MAX,
                "df " + index.documentFrequency("C:java/lang/Object") + " exceeds DF_MAX "
                        + KnownIndex.DF_MAX);
        Assert.assertTrue(index.postings("C:java/lang/Object").isEmpty(),
                "a token wider than DF_MAX names no candidates");
    }

    /** The dataset directory, or an explicit skip when {@code bench.dataset} is absent. */
    private static Path dataset() {
        String dataset = System.getProperty("bench.dataset", "");
        if (dataset.isBlank()) {
            throw new SkipException(
                    "bench.dataset is not set: the bench tests need the aligned dataset directory");
        }
        Path dir = Path.of(dataset);
        if (!Files.isDirectory(dir) || !Files.isRegularFile(dir.resolve("app-classes.jar"))
                || !Files.isDirectory(dir.resolve("known/lib"))) {
            throw new SkipException("bench.dataset=" + dataset
                    + " holds no known/lib and app-classes.jar: the bench test is skipped");
        }
        return dir;
    }
}
