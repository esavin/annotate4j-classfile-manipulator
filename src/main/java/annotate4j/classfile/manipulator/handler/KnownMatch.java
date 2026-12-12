package annotate4j.classfile.manipulator.handler;

import annotate4j.classfile.manipulator.match.MappingFile;
import annotate4j.classfile.manipulator.match.MatchEvaluation;
import annotate4j.classfile.manipulator.match.MatchTruth;
import annotate4j.classfile.manipulator.space.ClassSpace;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The handler of the known-class match (stage 1, task 1.4): the command line, the report
 * and the summary of the plan section 4.6, over a matcher the stage 3 builds — the
 * skeleton marks every class of the input {@code UNKNOWN} with the code
 * {@code M-NOT-BUILT}, so the plumbing, the codes of the exit and the evaluation mode
 * {@code --evaluate} of the acceptance run exist before any candidate is ranked.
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
            + "  --platform <path>     the platform jar the members are resolved against (stage 2)\n"
            + "  --mapping <path>      the mapping of the run, for the truth and the evaluation\n"
            + "  --expect-mapping      evaluate the report of the run against --mapping\n"
            + "  --evaluate <report>   evaluate an existing report against --mapping, match nothing\n"
            + "  --vendored-prefix <p> the vendored prefixes of the dataset manifest, slash form\n"
            + "  --rule <string>       the rule overrides of the run, serialized into the summary\n"
            + "  --report <path>       the report TSV (default match-report.tsv)\n"
            + "  the stage 1 skeleton has no matcher: every class of the input is UNKNOWN\n";

    private static final String NOT_BUILT = "M-NOT-BUILT";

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

    private int runMatch(Options options, PrintStream out) throws IOException {
        if (options.inputs.isEmpty()) {
            throw new IllegalArgumentException("no <input.jar> given");
        }
        if (options.expectMapping && options.mapping == null) {
            throw new IllegalArgumentException("--expect-mapping needs --mapping");
        }
        List<String> inputClasses = new ArrayList<>();
        int failures = 0;
        StringBuilder summary = new StringBuilder();
        summary.append("known-class match (the stage 1 skeleton: no matcher yet)\n");
        for (Path input : options.inputs) {
            Set<String> classes;
            try {
                ClassSpace space = ClassSpace.load(input);
                classes = new LinkedHashSet<>();
                space.classes().forEach(node -> classes.add(node.name()));
            } catch (Exception e) {
                throw new IOException("the input " + input + " cannot be read: " + e.getMessage(), e);
            }
            inputClasses.addAll(classes);
            summary.append("input ").append(input).append(": ").append(classes.size()).append(" classes\n");
        }
        summary.append("known: ").append(options.known.size()).append(" library sources, ")
                .append(options.knownApp.size()).append(" application sources\n");
        if (options.platform != null) {
            summary.append("platform: ").append(options.platform).append('\n');
        }
        summary.append("rules: ").append(options.rule.isBlank() ? "the defaults of stage 3" : options.rule)
                .append('\n');
        List<String> lines = new ArrayList<>();
        lines.add("obf\tverdict\tkind\tnames\tcategory\ttruth_verdict\tstats\ttruth");
        for (String obf : inputClasses) {
            lines.add(obf + "\tUNKNOWN\tverdict\t\t\t\t" + NOT_BUILT + "\t");
        }
        Files.write(options.report, (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
        summary.append("verdicts: UNKNOWN ").append(inputClasses.size())
                .append(" (").append(NOT_BUILT).append(")\n");
        summary.append("report: ").append(options.report.toAbsolutePath()).append('\n');
        if (options.expectMapping) {
            MatchEvaluation evaluation = MatchEvaluation.evaluate(options.report,
                    truth(options), null);
            failures += gateFailures(evaluation);
            summary.append(evaluation.render("expect-mapping", options.report));
        }
        summary.append(failures == 0 ? "RESULT: OK" : "RESULT: FAILURES=" + failures).append('\n');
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
        summary.append(failures == 0 ? "RESULT: OK" : "RESULT: FAILURES=" + failures).append('\n');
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
