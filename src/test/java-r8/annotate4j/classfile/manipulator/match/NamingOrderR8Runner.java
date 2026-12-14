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
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The R2 fixture runner of the naming-order spike (stage 6, task 6.2b): the runner
 * synthesizes its own source set — forty-eight simple classes plus the kept {@code
 * Main}, more than the junior cycle of 26 — compiles it with {@code --release 8},
 * jars it and gives it to the pinned R8 of this profile in the RENAME_ONLY shape;
 * the emitted mapping is measured with the same R1/R2 metrics the dataset spike
 * ({@link NamingOrderSpike}) spells. The fixed list of {@code R8Fixtures.sources()}
 * and the fixture tests of the stage 1 stand untouched — the sources live here (the
 * reading 9 of the stage file). The class exists only under {@code -Pr8-fixtures}:
 * the R8 artifact is resolved solely inside that profile.
 *
 * @author Eugene Savin
 */
public final class NamingOrderR8Runner {

    /** The probes of the source set: forty-eight simple top-level classes. */
    private static final int PROBES = 48;
    /** The families of the source set: every eighth probe carries two inner classes. */
    private static final int FAMILY_STEP = 8;

    private NamingOrderR8Runner() {
    }

    /** The measured metrics of one pinned-version run. */
    public static final class Metrics {
        final String compilerVersion;
        final int renamed;
        final int undecodable;
        final int comparableSteps;
        final int increasing;
        final int inversions;
        final int seniorRuns;
        final int visible;
        final int descriptorExact;
        final boolean descriptorMonotone;
        final String firstNames;

        Metrics(String compilerVersion, int renamed, int undecodable, int comparableSteps,
                int increasing, int inversions, int seniorRuns, int visible,
                int descriptorExact, boolean descriptorMonotone, String firstNames) {
            this.compilerVersion = compilerVersion;
            this.renamed = renamed;
            this.undecodable = undecodable;
            this.comparableSteps = comparableSteps;
            this.increasing = increasing;
            this.inversions = inversions;
            this.seniorRuns = seniorRuns;
            this.visible = visible;
            this.descriptorExact = descriptorExact;
            this.descriptorMonotone = descriptorMonotone;
            this.firstNames = firstNames;
        }

        /** The metrics table on the given stream. */
        public void publish(PrintStream out) {
            out.println("== naming order fixtures, R8 " + compilerVersion);
            out.println(String.format(Locale.ROOT,
                    "renamed %d; undecodable %d; steps %d; increasing %d (%.1f%%); inversions %d; "
                            + "senior runs %d; descriptor-order simulation exact %d of %d, "
                            + "monotone %s; first names %s",
                    renamed, undecodable, comparableSteps, increasing,
                    100.0 * increasing / Math.max(1, comparableSteps), inversions, seniorRuns,
                    descriptorExact, visible, descriptorMonotone, firstNames));
        }

        /** The compiler version header of the mapping. */
        public String compilerVersion() {
            return compilerVersion;
        }

        /** The renamed non-synthesized non-removed classes. */
        public int renamed() {
            return renamed;
        }

        /** The renamed names that do not decode as counter names. */
        public int undecodable() {
            return undecodable;
        }

        /** The comparable adjacent steps of the simple-name order. */
        public int comparableSteps() {
            return comparableSteps;
        }

        /** The strictly increasing steps. */
        public int increasing() {
            return increasing;
        }

        /** The inversions of the simple-name order. */
        public int inversions() {
            return inversions;
        }

        /** The runs of the senior digit along the simple-name order. */
        public int seniorRuns() {
            return seniorRuns;
        }

        /** The classes the R1 simulation walked. */
        public int visible() {
            return visible;
        }

        /** The exact matches of the R1 descriptor-order simulation. */
        public int descriptorOrderExact() {
            return descriptorExact;
        }

        /** Whether the simulated counter never steps back. */
        public boolean descriptorOrderMonotone() {
            return descriptorMonotone;
        }

        /** The first generated names in assignment order. */
        public String firstNames() {
            return firstNames;
        }
    }

    /**
     * Runs the pinned R8 over the synthetic source set in {@code work} and measures the
     * mapping: the R2 order shares and the R1 simulation exactness.
     */
    public static Metrics run(Path work) throws IOException, CompilationFailedException {
        Path mappingFile = work.resolve("mapping.txt");
        Path outputJar = work.resolve("obfuscated.jar");
        Path inputJar = JarFixtures.jar()
                .addAll(JarFixtures.classFiles(
                        ClassFileFixtures.compileDirectory(sources(), "--release", "8")))
                .write(work.resolve("fixture.jar"));
        List<String> rules = new ArrayList<>(List.of("-dontshrink", "-dontoptimize"));
        rules.addAll(List.of(
                "-keep public class com.example.naming.Main {",
                "    public static void main(java.lang.String[]);",
                "}"));
        List<String> warnings = new ArrayList<>();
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
        R8Command command = R8Command.builder(handler)
                .addProgramFiles(inputJar)
                .addLibraryResourceProvider(JdkClassFileProvider.fromSystemJdk())
                .setMode(CompilationMode.RELEASE)
                .setProgramConsumer(new ClassFileConsumer.ArchiveConsumer(outputJar))
                .setProguardMapConsumer(new StringConsumer.FileConsumer(mappingFile))
                .addProguardConfiguration(rules, Origin.unknown())
                .build();
        R8.run(command);
        String mapping = Files.readString(mappingFile, StandardCharsets.UTF_8);
        return measure(mapping);
    }

    /** The metrics of one mapping text: the same R1/R2 reading as the dataset spike,
     * per namespace — the fixture keeps the package structure the dataset lacks. */
    static Metrics measure(String mapping) {
        String compilerVersion = "";
        Matcher header = Pattern.compile("^# compiler_version: (.*)$", Pattern.MULTILINE)
                .matcher(mapping);
        if (header.find()) {
            compilerVersion = header.group(1).trim();
        }
        List<String[]> renamed = new ArrayList<>();
        boolean synthesizedLine = false;
        for (String line : mapping.split("\n", -1)) {
            if (line.isBlank()) {
                continue;
            }
            char first = line.charAt(0);
            if (first == ' ' || first == '\t') {
                synthesizedLine = false;
                continue;
            }
            int comment = line.indexOf('#');
            String head = comment >= 0 ? line.substring(0, comment).trim() : line.trim();
            Matcher m = Pattern.compile("^(\\S+) -> (\\S+):$").matcher(head);
            if (m.matches()) {
                synthesizedLine = comment >= 0 && line.substring(comment).contains("synthesized");
                String orig = m.group(1);
                String obf = m.group(2);
                if (!orig.equals(obf) && !obf.startsWith("R8$$REMOVED$$") && !synthesizedLine) {
                    renamed.add(new String[]{orig, obf});
                }
            }
        }
        // the namespaces of the run: the obfuscated package prefix of every renamed class
        Set<String> namespaces = new TreeSet<>();
        Map<String, List<String[]>> byNamespace = new LinkedHashMap<>();
        for (String[] pair : renamed) {
            String dotted = pair[1].replace('/', '.');
            String simple = dotted.substring(dotted.lastIndexOf('.') + 1);
            String ns = dotted.substring(0, dotted.lastIndexOf('.'));
            namespaces.add(ns);
            byNamespace.computeIfAbsent(ns, k -> new ArrayList<>()).add(pair);
        }
        // the kept classes register their full names as used, in every namespace
        Set<String> used = new TreeSet<>();
        for (String[] pair : renamed) {
            if (pair[0].equals(pair[1])) {
                used.add(("L" + pair[0].replace('/', '.') + ";").toLowerCase(Locale.ROOT));
            }
        }
        int undecodable = 0;
        int steps = 0;
        int increasing = 0;
        int inversions = 0;
        int seniorRuns = 0;
        int exact = 0;
        int mismatches = 0;
        int visible = 0;
        boolean monotone = true;
        StringBuilder firstNames = new StringBuilder();
        for (String ns : namespaces) {
            List<String[]> group = byNamespace.get(ns);
            // the assignment order inside one namespace: the descriptor order
            List<String[]> ordered = new ArrayList<>(group);
            ordered.sort((a, b) -> ("L" + simple(a[0]) + ";").compareTo("L" + simple(b[0]) + ";"));
            int counter = 0;
            int prev = Integer.MIN_VALUE;
            String prevSenior = null;
            for (String[] pair : ordered) {
                Integer v = NamingOrderSpike.decode(simple(pair[1]));
                if (v == null) {
                    undecodable++;
                    continue;
                }
                if (firstNames.length() < 60) {
                    firstNames.append(firstNames.isEmpty() ? "" : " ")
                            .append(ns.isEmpty() ? "" : ns + ".").append(pair[1]);
                }
                visible++;
                String name;
                do {
                    counter++;
                    name = NamingOrderSpike.encode(counter);
                } while (name.equals("R")
                        || used.contains(("L" + name + ";").toLowerCase(Locale.ROOT)));
                if (counter != v) {
                    mismatches++;
                } else {
                    exact++;
                }
                if (prev != Integer.MIN_VALUE && counter < prev) {
                    monotone = false;
                }
                if (prev != Integer.MIN_VALUE) {
                    steps++;
                    if (v > prev) {
                        increasing++;
                    } else if (v < prev) {
                        inversions++;
                    }
                }
                if (prevSenior != null && !pair[1].endsWith(prevSenior)) {
                    seniorRuns++;
                }
                prevSenior = pair[1].substring(pair[1].length() - 1);
                prev = v;
            }
        }
        return new Metrics(compilerVersion, renamed.size(), undecodable, steps, increasing,
                inversions, seniorRuns, visible, exact, monotone, firstNames.toString());
    }

    /** The simple name of a dotted or slashed binary name. */
    private static String simple(String name) {
        String dotted = name.replace('/', '.');
        return dotted.substring(dotted.lastIndexOf('.') + 1);
    }

    /** The synthetic sources: forty-eight probes, families every eighth, plus Main. */
    private static Map<String, String> sources() {
        Map<String, String> out = new LinkedHashMap<>();
        StringBuilder main = new StringBuilder("package com.example.naming;\n\n"
                + "public class Main {\n"
                + "    public static void main(String[] args) {\n");
        for (int i = 1; i <= PROBES; i++) {
            String name = String.format(Locale.ROOT, "Probe%02d", i);
            StringBuilder src = new StringBuilder("package com.example.naming;\n\n"
                    + "public class " + name + " {\n"
                    + "    public int value" + i + ";\n"
                    + "    public int compute" + i + "(int x) {\n"
                    + "        return x * " + i + " + value" + i + ";\n"
                    + "    }\n");
            if (i % FAMILY_STEP == 0) {
                src.append("    public static class Inner {\n")
                   .append("        public int innerValue;\n")
                   .append("        public int inner(int x) { return x + innerValue; }\n")
                   .append("    }\n")
                   .append("    public static class SecondInner {\n")
                   .append("        public int second(int x) { return x - 1; }\n")
                   .append("    }\n");
                main.append("        total += new ").append(name).append(".Inner().inner(")
                    .append(i).append(");\n");
            }
            src.append("}\n");
            out.put("com/example/naming/" + name + ".java", src.toString());
            main.append("        total += new ").append(name)
                .append("().compute").append(i).append("(").append(i).append(");\n");
        }
        main.append("        System.out.println(total);\n        }\n}\n");
        out.put("com/example/naming/Main.java", main.toString().replace(
                "public static void main(String[] args) {",
                "public static void main(String[] args) {\n        int total = 0;"));
        return out;
    }
}
