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
 * The dataset acceptance of the stage 3 (task 3.4; re-pinned by the stage 4 tasks 4.1
 * and 4.2): the real {@code KnownMatch} run over the bench dataset end to end — the 104
 * library jars of {@code known/lib} as the {@code --known} sources, {@code
 * app-classes.jar} as {@code --known-app}, the {@code obf-release.jar} as the input, the
 * mapping of the dataset given for {@code --expect-mapping} — over the safe defaults of
 * the plan (the stage 4 default: {@code minR} 0.60, {@code passes} 6 with the relational
 * passes and the growing anchors, the contributor analysis of the task 4.2 after the
 * passes, no wave). The hard gates of the plan section 6 are asserted as they stand: no
 * more than 1% false {@code LIBRARY} on the application truth and never a wrong-kind
 * name; the recall and the accuracy of the primary names are pinned at their measured
 * place, and the contributor verdicts — LIBRARY, APP and MIXED — are pinned beside them,
 * so the share of the recall the contributor analysis brings stays visible. The run
 * without the application base (libonly) publishes beside it: without the APP base the
 * false verdicts grow — the direction the fresh checks of 2026-12-12 taught for the
 * prototype — and the two runs of one command line write byte-identical reports. The
 * experimental wave of the task 4.4 runs beside them as a measurement: the same command
 * line with {@code --rule wave2=true}, its additions evaluated against the baseline
 * report of the safe default and pinned separately — the default run itself carries no
 * LIKELY_LIBRARY and its pins never read the wave.
 *
 * <p>The numbers are not assigned in advance: the first run publishes them on stdout,
 * the constants pin them afterwards. Until the pins stand the tests fall with the
 * explicit cause that the numbers are not taken yet. Runs only when {@code
 * bench.dataset} names the dataset directory (the aligned dataset of the plan decision
 * D26, the manifest of 2026-12-12); without it the class says so explicitly and skips,
 * and the ordinary offline build stays green.
 *
 * @author Eugene Savin
 */
@Test(groups = "bench")
public class KnownMatchBenchTest {

    /** Whether the measured numbers are pinned: the first run publishes, then this turns. */
    private static final boolean PINS_TAKEN = true;

    /**
     * The measured numbers of 2026-12-13 on {@code fresh-2026-12-12} (the safe default
     * of the stage 4 with the application base: {@code passes} 6, the relational passes
     * 2..K, the contributor analysis of the task 4.2): the LIBRARY verdicts on the
     * library truth (the recall), the false LIBRARY verdicts on the application truth,
     * the full rows with a unique primary original outside the synthesized classes and
     * of them the rows whose first name is that primary, and the contributor verdicts
     * the task 4.2 added (LIBRARY, APP, MIXED). The false counts are pinned exactly —
     * every change of a safety number is loud; the recall and the names carry an
     * interval of about one percentage point of their denominators, since the dataset is
     * fixed by its manifest and the run is byte-deterministic (two runs of this very
     * test write byte-identical reports), so the interval only admits a small
     * implementation drift. The stage 4.1 run of the same command line was recall 636
     * (19.0%), false 1, full 619, exact 606 and no contributor verdicts; the stage 3
     * baseline was recall 563 (16.8%), full 544, exact 532. The contributor analysis
     * added 73 verdicts — 5 LIBRARY (all on library truth, the recall 636 → 641), 14 APP
     * (12 on application truth, the safe direction) and 54 MIXED (all on library truth,
     * counted nowhere) — and moved no false verdict and no wrong-kind name.
     */
    private static final long PINNED_RECALL = 641;
    private static final long RECALL_SLACK = 35;
    private static final long PINNED_FALSE = 1;
    private static final long PINNED_FULL = 619;
    private static final long FULL_SLACK = 20;
    private static final long PINNED_EXACT = 606;
    private static final long EXACT_SLACK = 25;
    /** The libonly numbers: the false verdicts grow without the APP base. */
    private static final long PINNED_LIBONLY_FALSE = 2;
    /** The contributor verdicts of the task 4.2 over the dataset run, pinned beside the rest. */
    private static final long PINNED_CONTRIBUTOR_LIBRARY = 5;
    private static final long PINNED_CONTRIBUTOR_APP = 14;
    private static final long PINNED_CONTRIBUTOR_MIXED = 54;
    /** The slack of the contributor counts: two classes of a run of almost four thousand. */
    private static final long CONTRIBUTOR_SLACK = 2;

    /**
     * The measured numbers of the experimental wave (the task 4.4, {@code --rule
     * wave2=true}) on the same dataset, measured 2026-12-13 on {@code
     * fresh-2026-12-12} against the baseline report of the safe default: the additions,
     * their truth kinds and their R distribution. The run is byte-deterministic, so the
     * counts pin exactly. The comparison of the plan (D20): the BEST5 prototype marked
     * 207 wave2-LIBRARY, 85 of them merged classes and 35 with R under 0.60 — this
     * wave is smaller and cleaner: the merged classes the contributor analysis of the
     * task 4.2 explained first never reach the wave (73 verdicts there), the loosened
     * band stands at 32 rows with R in [0.50, 0.60), 31 rows carry the fired name rule
     * (the kind proven, the name not) and the verdict is never an executable LIBRARY —
     * the false LIBRARY verdicts of the run stay at one.
     */
    private static final boolean WAVE2_PINS_TAKEN = true;
    private static final long PINNED_WAVE2_ADDITIONS = 168;
    private static final long PINNED_WAVE2_ON_LIBRARY = 158;
    private static final long PINNED_WAVE2_ON_APP = 10;

    /** The exit code and the summary of one handler run. Immutable. */
    private static final class Run {
        final int exitCode;
        final String summary;

        Run(int exitCode, String summary) {
            this.exitCode = exitCode;
            this.summary = summary;
        }
    }

    /** The run with the application base: the numbers the gates and the pins read. */
    private MatchEvaluation full;
    private Run fullRun;
    private long fullMillis;
    /** The same command line once more: the byte-identity of the two reports. */
    private Path fullReport;
    private Path fullAgainReport;
    /** The run without the application base, evaluated against the same truth. */
    private MatchEvaluation libonly;
    private Run libonlyRun;
    private long libonlyMillis;
    /** The contributor verdicts of the task 4.2, counted from the report of the full run. */
    private long contributorLibrary;
    private long contributorApp;
    private long contributorMixed;
    /** The experimental wave: the same command line with the wave2 key turned on. */
    private Path wave2Report;
    private MatchEvaluation wave2;
    private Run wave2Run;
    private long wave2Millis;
    /** The LIKELY_LIBRARY rows of the wave report, counted from the TSV itself. */
    private long likelyRows;

    @BeforeClass
    public void runTheAcceptanceRuns() throws Exception {
        Path dataset = dataset();
        Path work = Files.createTempDirectory("known-match-bench");
        Path lib = dataset.resolve("known/lib");
        Path app = dataset.resolve("app-classes.jar");
        Path mapping = dataset.resolve("mapping.txt");
        Path input = dataset.resolve("obf-release.jar");
        this.fullReport = work.resolve("full.tsv");
        this.fullAgainReport = work.resolve("full-again.tsv");
        Path libonlyReport = work.resolve("libonly.tsv");
        String[] fullArgs = {
                "--known", lib.toString(), "--known-app", app.toString(),
                "--mapping", mapping.toString(), "--expect-mapping",
                "--report", fullReport.toString(), input.toString()};
        this.fullRun = run(fullArgs);
        long t1 = System.nanoTime();
        run(withReport(fullArgs, fullAgainReport));  // the second run of one command line
        this.fullMillis = (System.nanoTime() - t1) / 1_000_000;
        String[] libonlyArgs = {
                "--known", lib.toString(), "--mapping", mapping.toString(),
                "--report", libonlyReport.toString(), input.toString()};
        long t2 = System.nanoTime();
        this.libonlyRun = run(libonlyArgs);
        this.libonlyMillis = (System.nanoTime() - t2) / 1_000_000;
        // the experimental wave of the task 4.4: the owner turns it on for measurements
        String[] wave2Args = {"--known", lib.toString(), "--known-app", app.toString(),
                "--mapping", mapping.toString(), "--rule", "wave2=true",
                "--report", work.resolve("wave2.tsv").toString(), input.toString()};
        long t3 = System.nanoTime();
        this.wave2Run = run(wave2Args);
        this.wave2Millis = (System.nanoTime() - t3) / 1_000_000;
        this.wave2Report = work.resolve("wave2.tsv");
        this.full = MatchEvaluation.evaluate(fullReport, MatchBench.truth(), null);
        this.libonly = MatchEvaluation.evaluate(libonlyReport, MatchBench.truth(), null);
        // the additions of the wave against the baseline report of the safe default
        this.wave2 = MatchEvaluation.evaluate(wave2Report, MatchBench.truth(), fullReport);
        this.likelyRows = countVerdictRows(wave2Report, "LIKELY_LIBRARY");
        long[] contributors = countContributors(fullReport);
        this.contributorLibrary = contributors[0];
        this.contributorApp = contributors[1];
        this.contributorMixed = contributors[2];
    }

    public void theSafeDefaultHoldsTheHardGates() {
        publish();
        Assert.assertEquals(fullRun.exitCode, 0,
                "the gates of --expect-mapping pass: " + fullRun.summary);
        Assert.assertTrue(fullRun.summary.endsWith("RESULT: OK\n"), fullRun.summary);
        Assert.assertTrue(full.falseLibraryPerMille() <= 10,
                "the hard gate of the plan: false LIBRARY on application truth at most 1%, "
                        + "measured " + full.falseLibraryOnApp() + " of " + full.appTruth()
                        + " (" + full.falseLibraryPerMille() / 10.0 + "%)");
        Assert.assertEquals(full.wrongOtherKind(), 0L,
                "the second hard gate: a wrong-kind name never stands in a report row");
        if (!PINS_TAKEN) {
            Assert.fail("the numbers of the dataset run are not taken yet (measured recall="
                    + full.libraryRecallCurrent() + " of " + full.libraryTruth() + ", false="
                    + full.falseLibraryOnApp() + " of " + full.appTruth() + ", wrongOtherKind="
                    + full.wrongOtherKind() + ", full=" + full.fullRows() + ", exact="
                    + full.top1ExactPrimary() + ", vendored LIBRARY " + full.vendoredLibraryVerdicts()
                    + " of " + full.vendoredTruth() + ", contributors LIBRARY " + contributorLibrary
                    + ", APP " + contributorApp + ", MIXED " + contributorMixed
                    + ", libonly false=" + libonly.falseLibraryOnApp()
                    + "): the first run publishes them on stdout, the measured numbers go to "
                    + "docs/design/07-known-class-match.md and the constants of this test pin them");
        }
        Assert.assertTrue(Math.abs(full.libraryRecallCurrent() - PINNED_RECALL) <= RECALL_SLACK,
                "the recall stands at its pinned place: " + full.libraryRecallCurrent()
                        + " against " + PINNED_RECALL + " ±" + RECALL_SLACK);
        Assert.assertEquals(full.falseLibraryOnApp(), PINNED_FALSE,
                "the false verdicts stand at their pinned place");
        Assert.assertTrue(Math.abs(full.fullRows() - PINNED_FULL) <= FULL_SLACK
                        && Math.abs(full.top1ExactPrimary() - PINNED_EXACT) <= EXACT_SLACK,
                "the primary names stand at their pinned place: exact " + full.top1ExactPrimary()
                        + " of " + full.fullRows() + " full rows ("
                        + full.top1ExactPerMille() / 10.0 + "%) against " + PINNED_EXACT + " of "
                        + PINNED_FULL);
        Assert.assertEquals(full.vendoredLibraryVerdicts(), 0L,
                "the vendored classes stand in the application base (typed sources, D25), so "
                        + "the matcher that finds their preserved name gives them APP — no "
                        + "vendored class takes a LIBRARY verdict");
        Assert.assertTrue(Math.abs(contributorLibrary - PINNED_CONTRIBUTOR_LIBRARY) <= CONTRIBUTOR_SLACK
                        && Math.abs(contributorApp - PINNED_CONTRIBUTOR_APP) <= CONTRIBUTOR_SLACK
                        && Math.abs(contributorMixed - PINNED_CONTRIBUTOR_MIXED) <= CONTRIBUTOR_SLACK,
                "the contributor verdicts of the task 4.2 stand at their pinned place: LIBRARY "
                        + contributorLibrary + ", APP " + contributorApp + ", MIXED "
                        + contributorMixed + " against " + PINNED_CONTRIBUTOR_LIBRARY + "/"
                        + PINNED_CONTRIBUTOR_APP + "/" + PINNED_CONTRIBUTOR_MIXED);
    }

    public void twoRunsOfTheDatasetCommandLineWriteTheSameReport() throws Exception {
        Assert.assertEquals(Files.readAllBytes(fullAgainReport), Files.readAllBytes(fullReport),
                "two runs of one command line write byte-identical reports at the dataset scale");
    }

    public void withoutTheApplicationBaseTheFalseVerdictsGrow() {
        publish();
        System.out.println(String.format(Locale.ROOT,
                "== libonly: false LIBRARY %d of %d app truth (the full run: %d), recall %d of %d, %d ms",
                libonly.falseLibraryOnApp(), libonly.appTruth(), full.falseLibraryOnApp(),
                libonly.libraryRecallCurrent(), libonly.libraryTruth(), libonlyMillis));
        System.out.println(libonlyRun.summary.trim());
        Assert.assertTrue(libonly.falseLibraryOnApp() > full.falseLibraryOnApp(),
                "without the APP base the false verdicts grow: " + libonly.falseLibraryOnApp()
                        + " against " + full.falseLibraryOnApp() + " with the base");
        if (!PINS_TAKEN) {
            return;                          // the direction is pinned above; counts come later
        }
        Assert.assertEquals(libonly.falseLibraryOnApp(), PINNED_LIBONLY_FALSE,
                "the libonly false verdicts stand at their pinned place: "
                        + libonly.falseLibraryOnApp() + " against " + PINNED_LIBONLY_FALSE);
    }

    // ---------------------------------------------------------------- the wave (4.4)

    /**
     * The experimental wave, measured on the dataset (the owner turned it on for the
     * measurement): the default run carries no LIKELY_LIBRARY anywhere, the wave run
     * publishes its additions against the baseline report of the safe default — the
     * total, the truth kinds (the additions on the library truth against the ones on
     * the application truth, the wave's own risk line), the R distribution, the cost —
     * and the hard gates stay where they were, because the experimental verdict is no
     * executable LIBRARY. The comparison of the plan (D20): the BEST5 prototype marked
     * 207 wave2-LIBRARY, 85 of them merged classes and 35 with R under 0.60 — the
     * measured counts of this implementation stand beside it.
     */
    public void theWave2AdditionsPublishAgainstTheBaseline() throws IOException {
        System.out.println(String.format(Locale.ROOT,
                "== wave2: additions %d against the baseline (on library truth %d, on app"
                        + " truth %d), LIKELY_LIBRARY rows in the report %d, R distribution"
                        + " %s, false LIBRARY %d (the full run: %d), wave run %d ms",
                wave2.wave2Additions(), wave2.wave2OnLibraryTruth(), wave2.wave2OnAppTruth(),
                likelyRows, wave2.wave2RecallBuckets(), wave2.falseLibraryOnApp(),
                full.falseLibraryOnApp(), wave2Millis));
        System.out.println(wave2Run.summary.lines()
                .filter(line -> line.startsWith("verdicts:") || line.startsWith("wave2:")
                        || line.startsWith("rules:")).reduce((a, b) -> a + "\n" + b).orElse(""));
        Assert.assertEquals(likelyRows, wave2.wave2Additions(),
                "every LIKELY_LIBRARY row of the wave report is an addition against the"
                        + " baseline: the wave decided only classes the safe default left"
                        + " unknown");
        Assert.assertEquals(full.falseLibraryOnApp(), wave2.falseLibraryOnApp(),
                "the wave moves no false LIBRARY: its verdict is not an executable one");
        Assert.assertEquals(wave2.wrongOtherKind(), 0L,
                "the wave carries no name, so no wrong-kind name can stand");
        // the default run of the same command line: no LIKELY_LIBRARY anywhere
        Assert.assertEquals(countVerdictRows(fullReport, "LIKELY_LIBRARY"), 0L,
                "the safe default gives no LIKELY_LIBRARY: the wave is off by default");
        if (!WAVE2_PINS_TAKEN) {
            Assert.fail("the numbers of the wave2 run are not taken yet (measured"
                    + " additions=" + wave2.wave2Additions() + ", on library truth "
                    + wave2.wave2OnLibraryTruth() + ", on app truth " + wave2.wave2OnAppTruth()
                    + ", rows=" + likelyRows + ", buckets=" + wave2.wave2RecallBuckets()
                    + ", exit=" + wave2Run.exitCode + ", " + wave2Millis + " ms): the first"
                    + " run publishes them on stdout, the measured numbers go to"
                    + " docs/design/07-known-class-match.md and the constants of this test"
                    + " pin them");
        }
        Assert.assertEquals(wave2Run.exitCode, 0, "the wave run passes its own gates");
        Assert.assertEquals(wave2.wave2Additions(), PINNED_WAVE2_ADDITIONS,
                "the wave additions stand at their pinned place");
        Assert.assertEquals(wave2.wave2OnLibraryTruth(), PINNED_WAVE2_ON_LIBRARY,
                "the wave additions on the library truth stand at their pinned place");
        Assert.assertEquals(wave2.wave2OnAppTruth(), PINNED_WAVE2_ON_APP,
                "the wave additions on the application truth — the wave's own risk line"
                        + " — stand at their pinned place");
    }

    // ---------------------------------------------------------------- the runs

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

    /** One run of the handler: the exit code and the summary kept, the warnings silenced. */
    private static Run run(String[] args) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream stream = new PrintStream(out, true, StandardCharsets.UTF_8);
        int exitCode;
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            exitCode = new KnownMatch().run(args, stream);
        }
        return new Run(exitCode, out.toString(StandardCharsets.UTF_8));
    }

    /** The same command line with another report path: the TSV must not change. */
    private static String[] withReport(String[] args, Path report) {
        String[] out = args.clone();
        for (int i = 0; i < out.length - 1; i++) {
            if ("--report".equals(out[i])) {
                out[i + 1] = report.toString();
                return out;
            }
        }
        throw new IllegalArgumentException("no --report in the command line");
    }

    private void publish() {
        System.out.println(String.format(Locale.ROOT,
                "== full: recall %d of %d (%.1f%%), false LIBRARY %d of %d (%.1f%%), "
                        + "wrongOtherKind %d, full %d, exact primary %d (%.1f%%), "
                        + "vendored LIBRARY %d of %d, contributors LIBRARY %d, APP %d, "
                        + "MIXED %d, second run %d ms",
                full.libraryRecallCurrent(), full.libraryTruth(),
                full.libraryRecallPerMille() / 10.0,
                full.falseLibraryOnApp(), full.appTruth(), full.falseLibraryPerMille() / 10.0,
                full.wrongOtherKind(), full.fullRows(), full.top1ExactPrimary(),
                full.top1ExactPerMille() / 10.0,
                full.vendoredLibraryVerdicts(), full.vendoredTruth(),
                contributorLibrary, contributorApp, contributorMixed, fullMillis));
    }

    /**
     * The contributor verdicts of one report: the rows whose stats cell spells the
     * contributor shape ({@code cov=...}), counted by their verdict — LIBRARY, APP,
     * MIXED.
     */
    private static long[] countContributors(Path report) throws IOException {
        long library = 0;
        long app = 0;
        long mixed = 0;
        for (String line : Files.readAllLines(report, StandardCharsets.UTF_8)) {
            String[] cells = line.split("\t", -1);
            if (cells.length < 7 || !cells[6].contains("cov=")) {
                continue;                    // no contributor shape in the stats cell
            }
            switch (cells[1]) {
                case "LIBRARY" -> library++;
                case "APP" -> app++;
                case "MIXED" -> mixed++;
                default -> {                  // a contributor row is never UNKNOWN
                }
            }
        }
        return new long[] {library, app, mixed};
    }

    /** The rows of one report whose verdict column spells the given verdict. */
    private static long countVerdictRows(Path report, String verdict) throws IOException {
        long out = 0;
        for (String line : Files.readAllLines(report, StandardCharsets.UTF_8)) {
            String[] cells = line.split("\t", -1);
            if (cells.length > 2 && cells[1].equals(verdict)) {
                out++;
            }
        }
        return out;
    }
}
