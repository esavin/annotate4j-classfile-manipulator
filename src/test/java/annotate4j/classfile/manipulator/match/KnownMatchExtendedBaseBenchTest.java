package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.manipulator.handler.KnownMatch;
import annotate4j.classfile.tests.corpus.LoaderWarnings;
import org.testng.Assert;
import org.testng.SkipException;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * The extended-base check of the plan section 6.3 (the acceptance of the stage 4,
 * task 4.5): adding extraneous libraries — and other versions of the libraries the
 * base already holds — must not lower the safety of the run by more than one
 * percentage point. The base of the dataset run (the 104 jars of {@code known/lib},
 * 17536 variants) grows by six jars of the testkit corpus that the {@code pom.xml}
 * declares for exactly this purpose: four artifacts the dataset base never holds
 * (lucene-core 2.9.4, guava r07, jsr305 3.0.2, snakeyaml 2.3) and two other versions
 * of the coordinates it does hold (commons-lang3 3.4 against the 3.18.0 of the base,
 * kotlin-stdlib 1.0.7 against the 2.5.0 of the base). Every jar is found through the
 * class path of the test itself — the code source of one marker class per artifact —
 * so the versions are the declared corpus versions, never a machine-local guess.
 *
 * <p>The same command line as the full run of {@link KnownMatchBenchTest} with six
 * more {@code --known} sources, the same input and the same truth: the safety metric
 * of the check is the share of the false {@code LIBRARY} verdicts on the application
 * truth, 1 of 573 = 0.1% in the baseline run; the extended run must stay within one
 * percentage point of it (at most 6 rows of the 573), and no wrong-kind name may
 * stand anywhere — the hard gates as they stand, never softened. The recall may move
 * a little (the extra variants change the document frequencies and the weights of the
 * shared tokens; the posting policies DF_MAX/RARE_DF already guard the wide tokens),
 * so the recall and the names pin at their measured place with the same slack style
 * as the main bench test, and the safety numbers pin exactly.
 *
 * <p>The numbers are not assigned in advance: the first run publishes them on stdout,
 * the constants pin them afterwards. Until the pins stand the tests fall with the
 * explicit cause that the numbers are not taken yet. Runs only when {@code
 * bench.dataset} names the dataset directory, like every bench test; without it the
 * class says so explicitly and skips.
 *
 * @author Eugene Savin
 */
@Test(groups = "bench")
public class KnownMatchExtendedBaseBenchTest {

    /** Whether the measured numbers are pinned: the first run publishes, then this turns. */
    private static final boolean PINS_TAKEN = true;

    /**
     * The ceiling of the false LIBRARY verdicts on the application truth, the wording
     * of the plan section 6.3 read over the measured baseline: the safe default holds
     * 1 of 573 = 0.1% (the pin of {@link KnownMatchBenchTest}); one percentage point
     * above it is 1.1% of 573, which is 6 rows. The ceiling is absolute — it never
     * re-derives from the extended run's own numbers.
     */
    private static final long PINNED_FALSE_CEILING = 6;

    /**
     * The measured numbers of 2026-12-13 on {@code fresh-2026-12-12} with the extended
     * base (104 library jars + the six corpus jars = 19916 variants against the 17536
     * of the baseline): the false LIBRARY verdicts on the application truth — the same
     * single pass-decided class as without the extra jars, R 0.72 against 0.71 — the
     * wrong-kind names at zero, the vendored classes at zero LIBRARY verdicts, and the
     * recall with its slack. The safety numbers pin exactly; the recall moved 641 → 613
     * (−0.8 of a point, the safe direction): the added variants change the document
     * frequencies and the weights of the tokens the corpus jars share with the base, so
     * some decisions fall below the thresholds — the drift the check anticipates, and
     * the posting policies already guard the wide tokens.
     */
    private static final long PINNED_FALSE = 1;
    private static final long PINNED_WRONG_OTHER_KIND = 0;
    private static final long PINNED_VENDORED_LIBRARY = 0;
    private static final long PINNED_VARIANTS = 19916;
    private static final long PINNED_RECALL = 613;
    private static final long RECALL_SLACK = 35;

    /** The variants of the 104-jar baseline base (the pin of {@link KnownIndexBenchTest}). */
    private static final long BASELINE_VARIANTS = 17536;

    /** The exit code and the summary of one handler run. Immutable. */
    private static final class Outcome {
        final int exitCode;
        final String summary;
        final long variants;

        Outcome(int exitCode, String summary, long variants) {
            this.exitCode = exitCode;
            this.summary = summary;
            this.variants = variants;
        }
    }

    /** The extended-base run: the numbers the gates and the pins read. */
    private MatchEvaluation extended;
    private Outcome outcome;
    private long millis;

    @BeforeClass
    public void runTheExtendedBaseRun() throws Exception {
        Path dataset = dataset();
        Path work = Files.createTempDirectory("known-match-extended-base");
        Path report = work.resolve("extended.tsv");
        String[] args = extendedArgs(dataset, report);
        long t1 = System.nanoTime();
        this.outcome = run(args);
        this.millis = (System.nanoTime() - t1) / 1_000_000;
        this.extended = MatchEvaluation.evaluate(report, MatchBench.truth(), null);
    }

    /**
     * The hard gates of the plan over the extended base, asserted as they stand: exit 0
     * with {@code RESULT: OK}, the false LIBRARY verdicts on the application truth at
     * most one percentage point above the baseline share, never a wrong-kind name, and
     * no vendored class takes a LIBRARY verdict. The measured numbers pin beside them.
     */
    public void theExtendedBaseKeepsTheHardGates() {
        publish();
        Assert.assertEquals(outcome.exitCode, 0,
                "the gates of --expect-mapping pass over the extended base: " + outcome.summary);
        Assert.assertTrue(outcome.summary.endsWith("RESULT: OK\n"), outcome.summary);
        Assert.assertTrue(extended.falseLibraryOnApp() <= PINNED_FALSE_CEILING,
                "the hard gate of the check 6.3: the false LIBRARY verdicts stay within one"
                        + " percentage point of the baseline 0.1% (1 of 573) — measured "
                        + extended.falseLibraryOnApp() + " of " + extended.appTruth()
                        + ", the ceiling is " + PINNED_FALSE_CEILING);
        Assert.assertEquals(extended.wrongOtherKind(), 0L,
                "the second hard gate: a wrong-kind name never stands in a report row, the"
                        + " extra library sources name nothing of the application");
        if (!PINS_TAKEN) {
            Assert.fail("the numbers of the extended-base run are not taken yet (measured"
                    + " false=" + extended.falseLibraryOnApp() + " of " + extended.appTruth()
                    + ", wrongOtherKind=" + extended.wrongOtherKind() + ", vendored LIBRARY "
                    + extended.vendoredLibraryVerdicts() + " of " + extended.vendoredTruth()
                    + ", variants=" + outcome.variants + ", recall="
                    + extended.libraryRecallCurrent() + " of " + extended.libraryTruth()
                    + ", full=" + extended.fullRows() + ", exact=" + extended.top1ExactPrimary()
                    + ", exit=" + outcome.exitCode + ", " + millis
                    + " ms): the first run publishes them on stdout, the measured numbers go"
                    + " to docs/design/07-known-class-match.md and the constants of this test"
                    + " pin them");
        }
        Assert.assertEquals(extended.falseLibraryOnApp(), PINNED_FALSE,
                "the false verdicts of the extended run stand at their pinned place");
        Assert.assertEquals(extended.wrongOtherKind(), PINNED_WRONG_OTHER_KIND,
                "the wrong-kind names of the extended run stand at their pinned place");
        Assert.assertEquals(extended.vendoredLibraryVerdicts(), PINNED_VENDORED_LIBRARY,
                "no vendored class takes a LIBRARY verdict over the extended base either");
        Assert.assertTrue(Math.abs(extended.libraryRecallCurrent() - PINNED_RECALL) <= RECALL_SLACK,
                "the recall of the extended run stands at its pinned place: "
                        + extended.libraryRecallCurrent() + " against " + PINNED_RECALL + " ±"
                        + RECALL_SLACK);
    }

    /**
     * The extended base is really in the index: the run summary names seven library
     * sources (the known/lib directory plus the six corpus jars) and the variant count
     * grows past the 104-jar baseline by the variants the corpus jars brought — the two
     * same-coordinate jars contribute variants beside the versions the base already
     * holds, which is the norm the index exists for. The count is deterministic, so it
     * pins exactly.
     */
    public void theExtendedBaseIsReallyInTheIndex() {
        Assert.assertTrue(outcome.variants > BASELINE_VARIANTS,
                "the six corpus jars joined the base: " + outcome.variants + " variants against"
                        + " the " + BASELINE_VARIANTS + " of the 104-jar baseline");
        Assert.assertTrue(outcome.summary.contains("(7 library sources"),
                "the run read the known/lib directory plus the six corpus jars: "
                        + outcome.summary.lines().filter(l -> l.startsWith("known:"))
                                .findFirst().orElse(""));
        if (!PINS_TAKEN) {
            return;               // the presence is pinned above; the count comes later
        }
        Assert.assertEquals(outcome.variants, PINNED_VARIANTS,
                "the variant count of the extended base stands at its pinned place");
    }

    // ---------------------------------------------------------------- the protocol

    /**
     * The full command line of the dataset run with six more {@code --known} sources:
     * the four extraneous corpus artifacts and the two other versions of the coordinates
     * the base holds. Every jar is found through the code source of its marker class on
     * the test class path, so the versions are the declared corpus ones.
     */
    private static String[] extendedArgs(Path dataset, Path report) {
        return new String[]{
                "--known", dataset.resolve("known/lib").toString(),
                "--known", corpusJar(org.apache.lucene.index.IndexReader.class).toString(),
                "--known", corpusJar(com.google.common.collect.ImmutableList.class).toString(),
                "--known", corpusJar(javax.annotation.Nullable.class).toString(),
                "--known", corpusJar(org.yaml.snakeyaml.Yaml.class).toString(),
                "--known", corpusJar(org.apache.commons.lang3.StringUtils.class).toString(),
                "--known", corpusJar(kotlin.Triple.class).toString(),
                "--known-app", dataset.resolve("app-classes.jar").toString(),
                "--mapping", dataset.resolve("mapping.txt").toString(), "--expect-mapping",
                "--report", report.toString(), dataset.resolve("obf-release.jar").toString()};
    }

    /** One run of the handler: the exit code, the summary and the variants kept. */
    private static Outcome run(String[] args) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream stream = new PrintStream(out, true, StandardCharsets.UTF_8);
        int exitCode;
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            exitCode = new KnownMatch().run(args, stream);
        }
        String summary = out.toString(StandardCharsets.UTF_8);
        return new Outcome(exitCode, summary, variants(summary));
    }

    /** The variants count of the base, out of the {@code known:} line of the summary. */
    private static long variants(String summary) {
        return summary.lines()
                .filter(line -> line.startsWith("known:")).findFirst()
                .map(line -> {
                    int at = line.indexOf(", ") + 2;
                    return Long.parseLong(line.substring(at, line.indexOf(" variants", at)));
                }).orElse(-1L);
    }

    /** The dataset directory, or the explicit skip when {@code bench.dataset} is absent. */
    private static Path dataset() {
        String dataset = System.getProperty("bench.dataset", "");
        if (dataset.isBlank()) {
            throw new SkipException(
                    "bench.dataset is not set: the bench tests need the aligned dataset directory");
        }
        Path dir = Path.of(dataset);
        if (!Files.isDirectory(dir) || !Files.isRegularFile(dir.resolve("app-classes.jar"))
                || !Files.isDirectory(dir.resolve("known/lib"))
                || !Files.isRegularFile(dir.resolve("obf-release.jar"))
                || !Files.isRegularFile(dir.resolve("mapping.txt"))) {
            throw new SkipException("bench.dataset=" + dataset
                    + " holds no known/lib, app-classes.jar, obf-release.jar or mapping.txt: "
                    + "the bench test is skipped");
        }
        return dir;
    }

    /**
     * The jar that carries the given class on the test class path: the corpus jar of
     * the declared version, found through its code source — never a machine-local path.
     */
    private static Path corpusJar(Class<?> marker) {
        try {
            return Path.of(marker.getProtectionDomain().getCodeSource()
                    .getLocation().toURI());
        } catch (Exception e) {
            throw new IllegalStateException("the corpus jar of the marker class "
                    + marker.getName() + " is not on the test class path", e);
        }
    }

    /** The measured table of the run on stdout: the safety numbers and the recall. */
    private void publish() {
        System.out.println(String.format(Locale.ROOT,
                "== extended base: recall %d of %d (%.1f%%), false LIBRARY %d of %d"
                        + " (%.1f%%; the baseline: 1 of 573 = 0.1%%), wrongOtherKind %d,"
                        + " full %d, exact primary %d (%.1f%%), vendored LIBRARY %d of %d,"
                        + " variants %d (the baseline: 17536), %d ms",
                extended.libraryRecallCurrent(), extended.libraryTruth(),
                extended.libraryRecallPerMille() / 10.0,
                extended.falseLibraryOnApp(), extended.appTruth(),
                extended.falseLibraryPerMille() / 10.0,
                extended.wrongOtherKind(), extended.fullRows(), extended.top1ExactPrimary(),
                extended.top1ExactPerMille() / 10.0,
                extended.vendoredLibraryVerdicts(), extended.vendoredTruth(),
                outcome.variants, millis));
        System.out.println(outcome.summary.lines()
                .filter(line -> line.startsWith("known:") || line.startsWith("verdicts:")
                        || line.startsWith("problems:") || line.startsWith("anchors:")
                        || line.startsWith("rules:")).reduce((a, b) -> a + "\n" + b).orElse(""));
    }
}
