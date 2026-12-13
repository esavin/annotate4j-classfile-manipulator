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
            + "                 [--rule <string>] [--report <path>] <input.jar>...\n"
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
            + "  --report <path>       the report TSV (default match-report.tsv)\n";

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
            return runEvaluate(options, out);
        }
        return runMatch(options, out);
    }

    /** The default mode: the base, the input, the matcher and the report of the plan. */
    private int runMatch(Options options, PrintStream out) throws IOException {
        if (options.inputs.isEmpty()) {
            throw new IllegalArgumentException("no <input.jar> given");
        }
        if (options.expectMapping && options.mapping == null) {
            throw new IllegalArgumentException("--expect-mapping needs --mapping");
        }
        // the preflight: the overrides are parsed before anything is read
        MatchOptions rules = MatchOptions.parse(options.rule);
        Fingerprinter fingerprinter = new Fingerprinter(options.platform == null
                ? Set.of() : PlatformNames.of(options.platform));
        StringBuilder summary = new StringBuilder();
        summary.append("known-class match\n");
        // the base: the typed sources of the plan, one read per artifact
        KnownIndex.Builder builder = new KnownIndex.Builder().fingerprinter(fingerprinter);
        options.known.forEach(builder::addLibrary);
        options.knownApp.forEach(builder::addApplication);
        KnownIndex base = builder.build();
        // the input: the models first, then the fingerprints and the relational reads
        // over the whole universe of each artifact
        Map<String, Fingerprint> input = new TreeMap<>();
        Map<String, annotate4j.classfile.manipulator.match.ClassRelations> relations =
                new TreeMap<>();
        for (Path path : options.inputs) {
            Map<String, ClassFile> models = inputModels(path);
            for (Map.Entry<String, ClassFile> model : models.entrySet()) {
                input.put(model.getKey(),
                        fingerprinter.fingerprint(model.getValue(), models.keySet()));
                relations.put(model.getKey(),
                        fingerprinter.relations(model.getValue(), models.keySet()));
            }
            summary.append("input ").append(path).append(": ").append(models.size())
                    .append(" classes\n");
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
        summary.append(MatchReport.resultLine(failures)).append('\n');
        out.print(summary);
        return failures == 0 ? 0 : 1;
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
     * The models of one input artifact, keyed by the binary name the space gives: the
     * base entry of every node, the module descriptors left out. The space keeps one
     * name per class — a repeat inside an input is an error, unlike in the base.
     */
    private static Map<String, ClassFile> inputModels(Path path) throws IOException {
        ClassSpace space;
        try {
            space = ClassSpace.load(path);
        } catch (Exception e) {
            throw new IOException("the input " + path + " cannot be read: " + e.getMessage(), e);
        }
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
