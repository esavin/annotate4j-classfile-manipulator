package annotate4j.classfile.manipulator.handler;

import annotate4j.classfile.manipulator.match.Fingerprint;
import annotate4j.classfile.manipulator.match.Fingerprinter;
import annotate4j.classfile.manipulator.match.KnownIndex;
import annotate4j.classfile.manipulator.match.MappingFile;
import annotate4j.classfile.manipulator.match.MatchEvaluation;
import annotate4j.classfile.manipulator.match.MatchOptions;
import annotate4j.classfile.manipulator.match.MatchReport;
import annotate4j.classfile.manipulator.match.MatchResult;
import annotate4j.classfile.manipulator.match.MatchTruth;
import annotate4j.classfile.manipulator.match.Matcher;
import annotate4j.classfile.manipulator.match.PlatformNames;
import annotate4j.classfile.manipulator.link.CompositeExternalDeclarationProvider;
import annotate4j.classfile.manipulator.link.ExternalDeclarationProvider;
import annotate4j.classfile.manipulator.space.ClassFileEntry;
import annotate4j.classfile.manipulator.space.ClassNode;
import annotate4j.classfile.manipulator.space.ClassSpace;
import annotate4j.classfile.structure.ClassFile;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The handler of the known-class match (stage 1, task 1.4; the real matching — stage 3,
 * task 3.3; the relational passes — stage 4, task 4.1): the command line, the report and
 * the summary of the plan section 4.6. The default mode really matches: the base is
 * built by {@code KnownIndex} from the {@code --known} and {@code --known-app} sources —
 * the relational reads and the anchored tokens of the variants taken in the same run —
 * the classes of the input are fingerprinted and relationally read by the same
 * {@code Fingerprinter} the base was read with, the {@code MatchIndexes} of the input
 * are built beside the fingerprints, and the {@code Matcher} runs its pass 0 anchors,
 * its pass 1 and the relational passes 2..K (the default {@code passes} 6, the stop
 * when a pass adds no new full verdict) over both sides' indexes; {@code MatchReport}
 * writes the TSV and hands the counters to the summary. The thresholds of the rules
 * come from the safe defaults of the plan (D14) with the {@code --rule} overrides
 * applied; an unknown key is a wrong command line.
 *
 * <p>The exit codes of the plan: 2 when the command line or the preflight is wrong and
 * nothing ran, 1 when the run failed or the acceptance gates of the evaluation failed,
 * 0 when the run is fine — ordinary {@code UNKNOWN} verdicts and warnings are allowed.
 * With {@code --expect-mapping} the run evaluates its own report against the mapping
 * (the acceptance of the bench); with {@code --evaluate <report>} it evaluates a report
 * that exists, which is how the prototype reports of the bench are scored.
 *
 * @author Eugene Savin
 */
public final class KnownMatch {

    private static final String USAGE = "usage: KnownMatch [--known <path>]... [--known-app <path>]...\n"
            + "                 [--platform <path>] [--mapping <path>] [--expect-mapping]\n"
            + "                 [--evaluate <report.tsv>] [--vendored-prefix <prefix>]...\n"
            + "                 [--rule <string>] [--report <path>] [--rename <out.jar>]\n"
            + "                 [--mapping-out <file>] [--split <directory>] <input.jar>...\n"
            + "  --known <path>        the base of the libraries: a jar, a directory of jars or an .aar\n"
            + "  --known-app <path>    the base of the application: the same shapes\n"
            + "  --platform <path>     the platform jar the members are resolved against\n"
            + "  --mapping <path>      the mapping of the run, for the truth and the evaluation\n"
            + "  --expect-mapping      evaluate the report of the run against --mapping\n"
            + "  --evaluate <report>   evaluate an existing report against --mapping, match nothing\n"
            + "  --vendored-prefix <p> the vendored prefixes of the dataset manifest, slash form\n"
            + "  --rule <string>       the overrides of MatchOptions, key=value pairs joined by ;\n"
            + "                        (minEvidence, minR, minP, minRare, gap, beta, altR, maxAlt,\n"
            + "                        usePreservedNames, passes); an unknown key is an error\n"
            + "  --report <path>       the report TSV (default match-report.tsv)\n"
            + "  --rename <out.jar>    apply the verdicts: rename what the match proved and write the\n"
            + "                        jar; needs exactly one input (the apply of the stage 5)\n"
            + "  --mapping-out <file>  write the mapping of the applied renames (restored ->\n"
            + "                        obfuscated:); only together with --rename (the task 5.3)\n"
            + "  --split <directory>   write the parts library.jar and rest.jar by the executable\n"
            + "                        verdicts; needs exactly one input (the task 5.3)\n";

    /** The parsed command line of one run. */
    private static final class Options {
        final List<Path> known = new ArrayList<>();
        final List<Path> knownApp = new ArrayList<>();
        final List<String> vendoredPrefixes = new ArrayList<>();
        Path platform;
        Path mapping;
        boolean expectMapping;
        Path evaluate;
        String rule = "";
        Path report = Path.of("match-report.tsv");
        /** The apply of the stage 5: non-null when {@code --rename} was given. */
        Path rename;
        /** The mapping out of the task 5.3: non-null when {@code --mapping-out} was given. */
        Path mappingOut;
        /** The split of the task 5.3: non-null when {@code --split} was given. */
        Path split;
        final List<Path> inputs = new ArrayList<>();
    }

    /** The outcome of one run: the exit code and the summary it printed. */
    public static final class Run {
        final int exitCode;
        final String summary;

        Run(int exitCode, String summary) {
            this.exitCode = exitCode;
            this.summary = summary;
        }

        /** 0 fine, 1 failed run or failed gates, 2 bad command line. */
        public int exitCode() {
            return exitCode;
        }

        /** The whole summary, ending with the {@code RESULT:} line. */
        public String summary() {
            return summary;
        }
    }

    /** Creates the handler. */
    public KnownMatch() {
    }

    /** The seam of the tests: the hook of the apply pipeline, when one is injected. */
    private KnownMatchApply.Hook hook;

    /** Gives the apply pipeline its hook; the tests inject their failures with it. */
    KnownMatch hook(KnownMatchApply.Hook hook) {
        this.hook = java.util.Objects.requireNonNull(hook, "hook");
        return this;
    }

    /**
     * The entry point of the CLI.
     *
     * @param args the command line without the program name
     */
    public static void main(String[] args) {
        // a class file load always logs the injection warnings of core: the summary speaks
        java.util.logging.Logger.getLogger("annotate4j.core").setLevel(java.util.logging.Level.SEVERE);
        int exitCode;
        try {
            exitCode = new KnownMatch().run(args, System.out);
        } catch (IllegalArgumentException e) {
            System.err.println("KnownMatch: " + e.getMessage());
            System.err.print(USAGE);
            exitCode = 2;
        } catch (IOException e) {
            System.err.println("KnownMatch: " + e.getMessage());
            exitCode = 2;
        }
        System.exit(exitCode);
    }

    /**
     * Runs the command line and prints the summary.
     *
     * @param args the command line without the program name
     * @param out  where the summary goes
     * @return the exit code: 0 fine, 1 failed run or failed gates, 2 bad command line
     * @throws IllegalArgumentException when the command line or the preflight is wrong
     * @throws IOException              when the run itself fails
     */
    public int run(String[] args, PrintStream out) throws IOException {
        Options options = parse(args);
        if (options.evaluate != null) {
            if (options.rename != null) {
                throw new IllegalArgumentException("--rename cannot be combined with --evaluate:"
                        + " the evaluate mode matches nothing and applies nothing");
            }
            if (options.split != null) {
                throw new IllegalArgumentException("--split cannot be combined with --evaluate:"
                        + " the evaluate mode matches nothing and splits nothing");
            }
            if (options.mappingOut != null) {
                throw new IllegalArgumentException("--mapping-out cannot be combined with --evaluate:"
                        + " the evaluate mode matches nothing and applies nothing");
            }
            return runEvaluate(options, out);
        }
        return runMatch(options, out);
    }

    /** The default mode: the base, the input, the matcher and the report of the plan. */
    private int runMatch(Options options, PrintStream out) throws IOException {
        if (options.inputs.isEmpty()) {
            throw new IllegalArgumentException("no <input.jar> given");
        }
        boolean applyFlags = options.rename != null || options.split != null
                || options.mappingOut != null;
        if (applyFlags && options.inputs.size() != 1) {
            // the preflight of the apply (the reading 10 of the stage file): the flags of
            // the application --rename, --split and --mapping-out work over one input jar,
            // so more than one makes no sense
            throw new IllegalArgumentException("the apply flags need exactly one input jar, "
                    + options.inputs.size() + " given");
        }
        if (options.mappingOut != null && options.rename == null) {
            // the reading of the stage file, marked for the owner and resolved by it:
            // --mapping is the input of the truth, the output is --mapping-out, and in
            // v1 the mapping is written only together with the renamed jar
            throw new IllegalArgumentException("--mapping-out needs --rename: the mapping is"
                    + " written only with the jar of the applied renames");
        }
        if (options.expectMapping && options.mapping == null) {
            throw new IllegalArgumentException("--expect-mapping needs --mapping");
        }
        StringBuilder summary = new StringBuilder();
        summary.append("known-class match\n");
        // the match runs in a frame of its own: the base, the fingerprints and the
        // relational indexes of both sides die at its return, before the apply phase —
        // the apply holds the input space and the expected and the found link data of
        // the whole jar at once, and the memory of the match must not stand in their way
        Matched matched = match(options, summary);
        int failures = matched.gateFailures();
        boolean renamed = false;
        KnownMatchApply.Outcome applyOutcome = null;
        if (options.rename != null) {
            if (failures > 0) {
                // the reading of the stage file: the hard gates of the plan hold before
                // anything is applied — an unsafe report renames nothing
                summary.append("rename: blocked by the failed gates (failures ").append(failures)
                        .append(")\n");
            } else {
                KnownMatchApply.Requests requests = KnownMatchApply.requests(matched.result());
                ExternalDeclarationProvider externals = options.platform == null
                        ? null : new CompositeExternalDeclarationProvider(options.platform);
                KnownMatchApply apply = new KnownMatchApply(matched.inputSpace(), requests.renames(),
                        requests.unchanged(), options.rename, applyReportOf(options.report),
                        options.mappingOut, externals);
                if (hook != null) {
                    apply.hook(hook);
                }
                applyOutcome = apply.run();
                for (String line : applyOutcome.summary()) {
                    summary.append(line).append('\n');
                }
                // the failures of the post-check are published verbatim: the strict
                // criterion never waives a difference silently - the numbers go to the
                // summary and the owner decides
                for (String line : applyOutcome.failures()) {
                    summary.append("post-check: ").append(line).append('\n');
                }
                failures += applyOutcome.failures().size();
                renamed = applyOutcome.failures().isEmpty();
            }
        }
        if (options.split != null && (options.rename == null || renamed)) {
            // the reading 3 of the stage file: the split runs after the rename, over the
            // same (renamed) space, the classes addressed through the applied map
            // «new → obf» to the verdicts of the input rows; a failed apply never splits
            Map<String, String> newToObf = new TreeMap<>();
            if (applyOutcome != null) {
                for (Map.Entry<String, String> applied : applyOutcome.applied().entrySet()) {
                    newToObf.put(applied.getValue(), applied.getKey());
                }
            }
            KnownMatchSplit.Outcome split = KnownMatchSplit.split(matched.inputSpace(),
                    matched.result(), newToObf, options.split);
            for (String line : split.summary()) {
                summary.append(line).append('\n');
            }
            for (String line : split.failures()) {
                summary.append("split: ").append(line).append('\n');
            }
            failures += split.failures().size();
        }
        summary.append(MatchReport.resultLine(failures)).append('\n');
        out.print(summary);
        return failures == 0 ? 0 : 1;
    }

    /** What the match phase hands the rest of the run: the outcome, the space, the gates. */
    private record Matched(MatchResult result, ClassSpace inputSpace, int gateFailures) {
    }

    /** The match phase: the base, the input, the matcher, the report and the evaluation. */
    private Matched match(Options options, StringBuilder summary) throws IOException {
        // the preflight: the overrides are parsed before anything is read
        MatchOptions rules = MatchOptions.parse(options.rule);
        Fingerprinter fingerprinter = new Fingerprinter(options.platform == null
                ? Set.of() : PlatformNames.of(options.platform));
        // the base: the typed sources of the plan, one read per artifact
        KnownIndex.Builder builder = new KnownIndex.Builder().fingerprinter(fingerprinter);
        options.known.forEach(builder::addLibrary);
        options.knownApp.forEach(builder::addApplication);
        KnownIndex base = builder.build();
        // the input: the models first, then the fingerprints and the relational reads
        // over the whole universe of each artifact; with the apply of the stage 5 the
        // one loaded space stays for the whole run — the matcher and the Renamer read
        // the same objects
        Map<String, Fingerprint> input = new TreeMap<>();
        Map<String, annotate4j.classfile.manipulator.match.ClassRelations> relations =
                new TreeMap<>();
        ClassSpace inputSpace = null;
        for (Path path : options.inputs) {
            ClassSpace space;
            try {
                space = ClassSpace.load(path);
            } catch (Exception e) {
                throw new IOException("the input " + path + " cannot be read: " + e.getMessage(), e);
            }
            Map<String, ClassFile> models = models(space);
            for (Map.Entry<String, ClassFile> model : models.entrySet()) {
                input.put(model.getKey(),
                        fingerprinter.fingerprint(model.getValue(), models.keySet()));
                relations.put(model.getKey(),
                        fingerprinter.relations(model.getValue(), models.keySet()));
            }
            summary.append("input ").append(path).append(": ").append(models.size())
                    .append(" classes\n");
            if (options.rename != null || options.split != null || options.mappingOut != null) {
                inputSpace = space;
            }
        }
        MatchResult result = new Matcher(base, rules).match(input,
                annotate4j.classfile.manipulator.match.MatchIndexes.of(input, relations),
                base.relationalIndexes(), Map.of());
        MatchTruth truth = options.mapping == null ? null : truth(options);
        MatchReport report = new MatchReport(result, truth);
        Files.write(options.report, report.tsv().getBytes(StandardCharsets.UTF_8));
        summary.append("known: ").append(base.classCount()).append(" classes, ")
                .append(base.variantCount()).append(" variants of the base (")
                .append(options.known.size()).append(" library sources, ")
                .append(options.knownApp.size()).append(" application sources)\n");
        if (!base.diagnostics().isEmpty()) {
            summary.append("base diagnostics: ").append(base.diagnostics().size()).append('\n');
        }
        if (options.platform != null) {
            summary.append("platform: ").append(options.platform).append('\n');
        }
        summary.append(report.rulesLine()).append('\n');
        summary.append(report.verdictsLine()).append('\n');
        summary.append(report.problemsLine()).append('\n');
        summary.append(report.anchorsLine()).append('\n');
        summary.append(report.twinsLine()).append('\n');
        summary.append(report.wave2Line()).append('\n');
        summary.append("report: ").append(options.report.toAbsolutePath()).append('\n');
        int failures = 0;
        if (options.expectMapping) {
            MatchEvaluation evaluation = MatchEvaluation.evaluate(options.report, truth, null);
            failures += gateFailures(evaluation);
            summary.append(evaluation.render("expect-mapping", options.report));
        }
        return new Matched(result, inputSpace, failures);
    }

    private int runEvaluate(Options options, PrintStream out) throws IOException {
        if (options.mapping == null) {
            throw new IllegalArgumentException("--evaluate needs --mapping");
        }
        if (!Files.isRegularFile(options.evaluate)) {
            throw new IllegalArgumentException("--evaluate names a report that does not exist: " + options.evaluate);
        }
        MatchEvaluation evaluation = MatchEvaluation.evaluate(options.evaluate, truth(options), null);
        int failures = gateFailures(evaluation);
        StringBuilder summary = new StringBuilder();
        summary.append(evaluation.render("evaluate", options.evaluate));
        summary.append(MatchReport.resultLine(failures)).append('\n');
        out.print(summary);
        return failures == 0 ? 0 : 1;
    }

    /** The acceptance gates of the plan section 6: the two hard ones of the stage. */
    private int gateFailures(MatchEvaluation evaluation) {
        int failures = 0;
        if (evaluation.falseLibraryPerMille() > 10) {
            failures++;
        }
        if (evaluation.wrongOtherKind() > 0) {
            failures++;
        }
        return failures;
    }

    private MatchTruth truth(Options options) throws IOException {
        Set<String> appClasses = new LinkedHashSet<>();
        for (Path source : options.knownApp) {
            appClasses.addAll(classNames(source));
        }
        return MatchTruth.builder()
                .mapping(MappingFile.parse(options.mapping))
                .appClasses(appClasses)
                .vendoredPrefixes(options.vendoredPrefixes)
                .build();
    }

    /** The class names a base source holds: a jar, a directory of jars or an .aar. */
    private static Set<String> classNames(Path source) throws IOException {
        Set<String> out = new LinkedHashSet<>();
        String lower = source.toString().toLowerCase();
        if (Files.isDirectory(source)) {
            try (var walk = Files.walk(source)) {
                List<Path> jars = walk.filter(p -> p.toString().toLowerCase().endsWith(".jar")).toList();
                for (Path jar : jars) {
                    out.addAll(jarClassNames(jar));
                }
            }
            return out;
        }
        if (lower.endsWith(".aar")) {
            try (var zip = new java.util.zip.ZipInputStream(Files.newInputStream(source))) {
                java.util.zip.ZipEntry e;
                while ((e = zip.getNextEntry()) != null) {
                    if (e.getName().equals("classes.jar")) {
                        Path nested = Files.createTempDirectory("known-match").resolve("classes.jar");
                        Files.copy(zip, nested);
                        out.addAll(jarClassNames(nested));
                        return out;
                    }
                }
            }
            throw new IOException("the .aar " + source + " holds no classes.jar");
        }
        return jarClassNames(source);
    }

    /** The class entries of one jar, in the slash form. */
    private static Set<String> jarClassNames(Path jar) throws IOException {
        Set<String> out = new LinkedHashSet<>();
        try (var zip = new java.util.zip.ZipInputStream(Files.newInputStream(jar))) {
            java.util.zip.ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                String name = e.getName();
                if (!name.endsWith(".class")) {
                    continue;
                }
                String marker = "/classes/";
                if (name.contains(marker)) {
                    name = name.substring(name.lastIndexOf(marker) + marker.length());
                }
                out.add(name.substring(0, name.length() - ".class".length()));
            }
        }
        return out;
    }

    /**
     * The models of the loaded space, keyed by the binary name the space gives: the
     * base entry of every node, the module descriptors left out. The space keeps one
     * name per class — a repeat inside an input is an error, unlike in the base.
     */
    private static Map<String, ClassFile> models(ClassSpace space) {
        Map<String, ClassFile> out = new LinkedHashMap<>();
        for (ClassNode node : space.classes()) {
            if (node.isModule()) {
                continue;
            }
            ClassFileEntry entry = node.base().orElse(null);
            if (entry == null) {
                continue;
            }
            out.put(node.name(), entry.classFile());
        }
        return out;
    }

    /** The path of the apply report: beside the match report, {@code <name>-apply.tsv}. */
    private static Path applyReportOf(Path report) {
        String name = report.getFileName().toString();
        String base = name.endsWith(".tsv") ? name.substring(0, name.length() - ".tsv".length()) : name;
        return report.resolveSibling(base + "-apply.tsv");
    }

    /** The command line of the run. */
    private static Options parse(String[] args) {
        Options options = new Options();
        for (int i = 0; i < args.length; i++) {
            String option = args[i];
            switch (option) {
                case "--known" -> options.known.add(pathOf(args, ++i, option));
                case "--known-app" -> options.knownApp.add(pathOf(args, ++i, option));
                case "--platform" -> options.platform = pathOf(args, ++i, option);
                case "--mapping" -> options.mapping = pathOf(args, ++i, option);
                case "--report" -> options.report = pathOf(args, ++i, option);
                case "--rename" -> options.rename = pathOf(args, ++i, option);
                case "--mapping-out" -> options.mappingOut = pathOf(args, ++i, option);
                case "--split" -> options.split = pathOf(args, ++i, option);
                case "--evaluate" -> options.evaluate = pathOf(args, ++i, option);
                case "--vendored-prefix" -> options.vendoredPrefixes.add(valueOf(args, ++i, option));
                case "--rule" -> options.rule = valueOf(args, ++i, option);
                case "--expect-mapping" -> options.expectMapping = true;
                default -> {
                    if (option.startsWith("--")) {
                        throw new IllegalArgumentException("unknown option " + option);
                    }
                    options.inputs.add(Path.of(option));
                }
            }
        }
        return options;
    }

    private static Path pathOf(String[] args, int i, String option) {
        return Path.of(valueOf(args, i, option));
    }

    private static String valueOf(String[] args, int i, String option) {
        if (i >= args.length) {
            throw new IllegalArgumentException(option + " needs a value");
        }
        return args[i];
    }
}
