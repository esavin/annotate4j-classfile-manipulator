package annotate4j.classfile.manipulator.match;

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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The R8 naming-order spike of the stage 6 (tasks 6.2b and 6.2c). The spike reads a
 * mapping (the R8 2.2 format), the obfuscated output jar and — for the R3 anchors — a
 * match report TSV or the matcher itself, and measures the naming-order model:
 *
 * <ul>
 * <li><strong>R1 (the model, from the sources of the tags {@code 9.5.29} and the
 *     {@code 9.6} branch at the commit {@code 713d683b} that spells the fixture pin
 *     {@code 9.6.0-alpha09})</strong>: the generated name is a counter in the bijective
 *     numeration of {@code SymbolGenerationUtils.numberToIdentifier} with the mixed
 *     casing off — the position 0 cycles the base-26 alphabet {@code a..z} (the least
 *     significant digit, printed first), the positions 1+ cycle the base-36 alphabet
 *     {@code 0123456789a..z} digits first. The spike decodes every renamed name and
 *     simulates the counter over the true iteration order — the classes sorted by
 *     their repackaged descriptor, {@code L<simpleName>;}, for the classes renamed
 *     before the dangling pass.</li>
 * <li><strong>R2</strong>: the share of the renamed classes whose name follows the
 *     original simple-name order, the inversions beside it and the runs of the senior
 *     digit — the fragmentation metric of the 2026-12-11 research.</li>
 * <li><strong>R3</strong>: the anchors — the proven-name classes — pairwise adjacent
 *     by their counter values; a pair is value-consistent when every clean renamed
 *     class whose counter value lies strictly between the anchors carries a simple
 *     name strictly between the anchors' simple names. The oracle narrows the base
 *     dictionary (the variants of the known jars) to the simple names strictly between
 *     the anchors around an undecided class and checks the truth source inside.</li>
 * </ul>
 *
 * <p>The spike is report-only: it writes its own two files into its own output
 * directory and touches nothing of the matcher. The protocol constants were fixed
 * before the first measured run; the numbers of the run are taken, not assigned.
 *
 * @author Eugene Savin
 */
public final class NamingOrderSpike {

    /** The alphabet of the generated identifiers, digits first. */
    private static final String IDENT = "0123456789abcdefghijklmnopqrstuvwxyz";
    /** The junior (position 0) alphabet: the letters of {@link #IDENT}. */
    private static final String LOWER = IDENT.substring(10, 36);
    /** The senior alphabet: the digits-first 36 characters. */
    private static final String ALPHA36 = IDENT.substring(0, 36);
    /** The words the minifier never emits; every hit burns a counter value. */
    private static final Set<String> RESERVED = Set.of("boolean", "byte", "char", "double",
            "float", "int", "long", "short", "void", "it", "by", "do", "if");
    /** The prefix of the classes R8 merged away. */
    private static final String REMOVED = "R8$$REMOVED$$";
    /** The header of the order table. */
    private static final String ORDER_HEADER = "orig\tobf\tcounter\tstep";

    private NamingOrderSpike() {
    }

    /** The exact port of the R1 generator for the mixed casing off. */
    static String encode(int count) {
        final int maxChars = 36;
        final int firstChars = 26;
        final int nonAllowedFirst = 10;
        int number = count;
        int available = firstChars;
        int size = 1;
        while (number > available) {
            number = (number - 1) / available;
            available = maxChars;
            size++;
        }
        char[] chars = new char[size];
        number = count;
        int i = 0;
        available = firstChars;
        int padding = nonAllowedFirst;
        while (number > available) {
            chars[i++] = IDENT.charAt((number - 1) % available + padding);
            number = (number - 1) / available;
            available = maxChars;
            padding = 0;
        }
        chars[i] = IDENT.charAt(number - 1 + padding);
        return new String(chars);
    }

    /** The counter value of a generated name, or {@code null} of another shape. */
    static Integer decode(String name) {
        if (name.isEmpty() || name.charAt(0) < 'a' || name.charAt(0) > 'z') {
            return null;
        }
        int v = LOWER.indexOf(name.charAt(0)) + 1;
        int mult = 26;
        for (int i = 1; i < name.length(); i++) {
            int digit = ALPHA36.indexOf(name.charAt(i));
            if (digit < 0) {
                return null;
            }
            v += mult * (digit + 1);
            mult *= 36;
        }
        return v;
    }

    /** One class line of the mapping: the original name, the obfuscated name, the marker. */
    static final class MappingClass implements Comparable<MappingClass> {
        final String orig;
        final String obf;
        boolean synthesized;

        MappingClass(String orig, String obf) {
            this.orig = orig;
            this.obf = obf;
        }

        /** The original simple name: the last dot component. */
        String simple() {
            return orig.substring(orig.lastIndexOf('.') + 1);
        }

        @Override
        public int compareTo(MappingClass o) {
            int c = simple().compareTo(o.simple());
            return c != 0 ? c : orig.compareTo(o.orig);
        }
    }

    /** The per-class row of the order table. */
    static final class OrderRow implements Comparable<OrderRow> {
        final String orig;
        final String obf;
        final Integer counter;
        final String step;

        OrderRow(String orig, String obf, Integer counter, String step) {
            this.orig = orig;
            this.obf = obf;
            this.counter = counter;
            this.step = step;
        }

        String line() {
            return orig + "\t" + obf + "\t" + (counter == null ? "" : counter) + "\t" + step;
        }

        @Override
        public int compareTo(OrderRow o) {
            return orig.compareTo(o.orig) != 0 ? orig.compareTo(o.orig) : obf.compareTo(o.obf);
        }
    }

    /** The whole measured state of one dataset. */
    static final class Measurements {
        final List<MappingClass> classes = new ArrayList<>();
        final List<MappingClass> kept = new ArrayList<>();
        final List<MappingClass> removed = new ArrayList<>();
        final List<MappingClass> synthesized = new ArrayList<>();
        final List<MappingClass> renamed = new ArrayList<>();
        final List<MappingClass> clean = new ArrayList<>();
        final List<MappingClass> dangling = new ArrayList<>();
        final List<OrderRow> order = new ArrayList<>();
        final List<String> metrics = new ArrayList<>();
        // the R2 numbers
        int comparableSteps;
        int increasing;
        int inversions;
        int seniorRuns;
        int counterMin = Integer.MAX_VALUE;
        int counterMax = Integer.MIN_VALUE;
        // the R1 numbers
        int visible;
        int descriptorExact;
        boolean descriptorMonotone;
        int reservedBurns;
        final List<String> descriptorMismatches = new ArrayList<>();
    }

    /** The command line of the spike. */
    public static void main(String[] args) throws Exception {
        Path mapping = null;
        Path jar = null;
        Path report = null;
        Path known = null;
        Path knownApp = null;
        Path out = Path.of("naming-order-out");
        boolean matcher = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--mapping" -> mapping = Path.of(args[++i]);
                case "--jar" -> jar = Path.of(args[++i]);
                case "--report" -> report = Path.of(args[++i]);
                case "--known" -> known = Path.of(args[++i]);
                case "--known-app" -> knownApp = Path.of(args[++i]);
                case "--input" -> jar = Path.of(args[++i]);
                case "--matcher" -> matcher = true;
                case "--out" -> out = Path.of(args[++i]);
                default -> throw new IllegalArgumentException("unknown argument " + args[i]);
            }
        }
        if (mapping == null || jar == null) {
            throw new IllegalArgumentException("--mapping and --jar are required");
        }
        Measurements m = measure(mapping, jar, report, matcher, known, knownApp);
        Files.createDirectories(out);
        Files.write(out.resolve("metrics.txt"),
                (String.join("\n", m.metrics) + "\n").getBytes(StandardCharsets.UTF_8));
        List<String> orderLines = new ArrayList<>();
        orderLines.add(ORDER_HEADER);
        List<OrderRow> sorted = new ArrayList<>(m.order);
        sorted.sort(OrderRow::compareTo);
        for (OrderRow row : sorted) {
            orderLines.add(row.line());
        }
        Files.write(out.resolve("order.tsv"),
                (String.join("\n", orderLines) + "\n").getBytes(StandardCharsets.UTF_8));
    }

    /** The whole measurement over one dataset. */
    static Measurements measure(Path mapping, Path jar, Path report, boolean matcher,
                                Path known, Path knownApp) throws Exception {
        Measurements m = new Measurements();
        parseMapping(mapping, m);
        Set<String> jarNames = jarObfNames(jar);
        for (MappingClass c : m.classes) {
            if (c.orig.equals(c.obf)) {
                m.kept.add(c);
            } else if (c.obf.startsWith(REMOVED)) {
                m.removed.add(c);
            } else if (c.synthesized) {
                m.synthesized.add(c);
            } else {
                m.renamed.add(c);
                (jarNames.contains(c.obf) ? m.clean : m.dangling).add(c);
            }
        }
        m.metrics.add(String.format(Locale.ROOT,
                "classes: total %d; kept %d; removed %d; synthesized-renamed %d; renamed %d "
                        + "= clean %d + dangling %d",
                m.classes.size(), m.kept.size(), m.removed.size(), m.synthesized.size(),
                m.renamed.size(), m.clean.size(), m.dangling.size()));
        // the R2 measurement along the original simple-name order over the clean classes
        List<MappingClass> seq = new ArrayList<>(m.clean);
        seq.sort(MappingClass::compareTo);
        int prev = Integer.MIN_VALUE;
        String prevSenior = null;
        int undecodable = 0;
        for (MappingClass c : seq) {
            Integer v = decode(c.obf);
            if (v == null) {
                undecodable++;
                continue;
            }
            m.counterMin = Math.min(m.counterMin, v);
            m.counterMax = Math.max(m.counterMax, v);
            String step;
            if (prev == Integer.MIN_VALUE) {
                step = "start";
            } else if (v > prev) {
                step = "up";
                m.increasing++;
                m.comparableSteps++;
            } else if (v < prev) {
                step = "down";
                m.inversions++;
                m.comparableSteps++;
            } else {
                step = "same";
                m.comparableSteps++;
            }
            if (prevSenior != null && !c.obf.endsWith(prevSenior)) {
                m.seniorRuns++;
            }
            prev = v;
            prevSenior = c.obf.substring(c.obf.length() - 1);
            m.order.add(new OrderRow(c.orig, c.obf, v, step));
        }
        for (MappingClass c : m.renamed) {
            if (decode(c.obf) == null) {
                m.order.add(new OrderRow(c.orig, c.obf, null, "non-counter"));
            }
        }
        m.metrics.add(String.format(Locale.ROOT,
                "R2 clean by simple name: comparable steps %d; increasing %d (%.1f%%); "
                        + "inversions %d (%.1f%%); runs of the senior digit %d; "
                        + "counter range %d..%d; undecodable %d",
                m.comparableSteps, m.increasing, 100.0 * m.increasing / Math.max(1, m.comparableSteps),
                m.inversions, 100.0 * m.inversions / Math.max(1, m.comparableSteps),
                m.seniorRuns, m.counterMin == Integer.MAX_VALUE ? 0 : m.counterMin,
                m.counterMax == Integer.MIN_VALUE ? 0 : m.counterMax, undecodable));
        // the exp3-comparable fragmentation: the same runs along the full original name
        List<MappingClass> byFull = new ArrayList<>(m.clean);
        byFull.sort((a, b) -> a.orig.compareTo(b.orig));
        int fullRuns = 0;
        String fullSenior = null;
        for (MappingClass c : byFull) {
            if (decode(c.obf) == null) {
                continue;
            }
            String senior = c.obf.substring(c.obf.length() - 1);
            if (fullSenior != null && !senior.equals(fullSenior)) {
                fullRuns++;
            }
            fullSenior = senior;
        }
        m.metrics.add(String.format(Locale.ROOT,
                "R2 clean by full original name: runs of the senior digit %d of %d decodable",
                fullRuns, m.comparableSteps + 1));
        // the R1 simulation over the descriptor order of the visible renamed classes
        List<MappingClass> visible = new ArrayList<>(m.clean);
        visible.addAll(m.synthesized);
        visible.sort((a, b) -> descriptorKey(a).compareTo(descriptorKey(b)));
        Set<String> used = new TreeSet<>();
        for (MappingClass c : m.kept) {
            used.add(("L" + dot(c.orig) + ";").toLowerCase(Locale.ROOT));
        }
        int counter = 0;
        Integer prevExpected = null;
        boolean monotone = true;
        int mismatches = 0;
        for (MappingClass c : visible) {
            Integer actual = decode(c.obf);
            if (actual == null) {
                continue;
            }
            m.visible++;
            String name;
            do {
                counter++;
                name = encode(counter);
            } while (RESERVED.contains(name) || name.equals("R")
                    || used.contains(("L" + name + ";").toLowerCase(Locale.ROOT)));
            if (prevExpected != null && counter < prevExpected) {
                monotone = false;
            }
            prevExpected = counter;
            if (counter != actual && mismatches < 12) {
                m.descriptorMismatches.add(c.orig + " -> " + c.obf + ": expected " + counter
                        + " actual " + actual);
            }
            if (counter != actual) {
                mismatches++;
            } else {
                m.descriptorExact++;
            }
        }
        int burns = 0;
        int probe = 0;
        Set<String> burned = new TreeSet<>();
        while (probe < counter) {
            probe++;
            String name = encode(probe);
            if (RESERVED.contains(name) || name.equals("R")) {
                burns++;
                burned.add(name);
            }
        }
        m.reservedBurns = burns;
        m.descriptorMonotone = monotone;
        m.metrics.add(String.format(Locale.ROOT,
                "R1 simulation over the descriptor order (clean+synthesized %d): exact %d "
                        + "(%.1f%%); monotone %s; reserved burns %d %s; mismatches %d%s",
                m.visible, m.descriptorExact, 100.0 * m.descriptorExact / Math.max(1, m.visible),
                monotone, burns, burned, mismatches, ""));
        for (String mismatch : m.descriptorMismatches) {
            m.metrics.add("  R1 mismatch: " + mismatch);
        }
        // the R3 anchors and the oracle
        Map<String, String> anchors = new TreeMap<>();
        Map<String, String> undecided = new TreeMap<>();
        if (report != null) {
            readReport(report, anchors, undecided);
        }
        if (matcher) {
            if (known == null || knownApp == null) {
                throw new IllegalArgumentException("--matcher needs --known and --known-app");
            }
            // the exact anchors of the matcher replace the report anchors: the report
            // stays the source of the undecided classes and their truth only
            anchors.clear();
            runMatcher(jar, known, knownApp, anchors);
        }
        List<MappingClass> anchorClasses = new ArrayList<>();
        for (Map.Entry<String, String> e : anchors.entrySet()) {
            for (MappingClass c : m.renamed) {
                if (c.obf.equals(e.getKey()) && decode(c.obf) != null) {
                    anchorClasses.add(new MappingClass(dot(e.getValue()), c.obf));
                    break;
                }
            }
        }
        anchorClasses.sort((a, b) -> {
            int c = Integer.compare(decode(a.obf), decode(b.obf));
            return c != 0 ? c : a.simple().compareTo(b.simple());
        });
        List<Integer> cleanCounters = new ArrayList<>();
        List<String> cleanSimples = new ArrayList<>();
        for (MappingClass c : m.clean) {
            Integer v = decode(c.obf);
            if (v != null) {
                cleanCounters.add(v);
                cleanSimples.add(c.simple());
            }
        }
        int pairs = 0;
        int consistent = 0;
        int violating = 0;
        for (int i = 1; i < anchorClasses.size(); i++) {
            MappingClass a = anchorClasses.get(i - 1);
            MappingClass b = anchorClasses.get(i);
            int va = decode(a.obf);
            int vb = decode(b.obf);
            if (va >= vb) {
                continue;
            }
            List<MappingClass> between = new ArrayList<>();
            for (int j = 0; j < cleanCounters.size(); j++) {
                if (cleanCounters.get(j) > va && cleanCounters.get(j) < vb) {
                    between.add(new MappingClass(cleanSimples.get(j), ""));
                }
            }
            if (between.isEmpty()) {
                continue;
            }
            pairs++;
            boolean ok = true;
            for (MappingClass c : between) {
                if (!(a.simple().compareTo(c.simple()) < 0
                        && c.simple().compareTo(b.simple()) < 0)) {
                    ok = false;
                    violating++;
                }
            }
            if (ok) {
                consistent++;
            }
        }
        m.metrics.add(String.format(Locale.ROOT,
                "R3 anchors: matcher/report proven names on renamed classes %d "
                        + "(counter-valued %d); kept-name anchors %d",
                anchors.size(), anchorClasses.size(), m.kept.size()));
        m.metrics.add(String.format(Locale.ROOT,
                "R3 counter-adjacent pairs with clean classes between %d; fully consistent %d "
                        + "(%.1f%%); violating classes %d",
                pairs, consistent, 100.0 * consistent / Math.max(1, pairs), violating));
        if (known != null) {
            Map<String, Integer> base = baseDictionary(known, knownApp);
            int variants = 0;
            for (int n : base.values()) {
                variants += n;
            }
            oracle(m, anchorClasses, undecided, base, variants);
        }
        return m;
    }

    /** The oracle over the counter-adjacent anchors and the base dictionary. */
    private static void oracle(Measurements m, List<MappingClass> anchorClasses,
                               Map<String, String> undecided, Map<String, Integer> base,
                               int variants) {
        List<Integer> aVals = new ArrayList<>();
        List<String> aSims = new ArrayList<>();
        for (MappingClass a : anchorClasses) {
            aVals.add(decode(a.obf));
            aSims.add(a.simple());
        }
        int both = 0;
        int inWindow = 0;
        List<Integer> windows = new ArrayList<>();
        for (Map.Entry<String, String> e : undecided.entrySet()) {
            Integer v = decode(e.getKey());
            if (v == null) {
                continue;
            }
            int idx = upperBound(aVals, v);
            if (idx == 0 || idx >= aVals.size()) {
                continue;
            }
            String lo = aSims.get(idx - 1);
            String hi = aSims.get(idx);
            if (lo.compareTo(hi) >= 0) {
                continue;
            }
            both++;
            String truthSimple = slash(e.getValue());
            int window = 0;
            boolean found = false;
            for (Map.Entry<String, Integer> b : base.entrySet()) {
                if (lo.compareTo(b.getKey()) < 0 && b.getKey().compareTo(hi) < 0) {
                    window += b.getValue();
                    if (b.getKey().equals(truthSimple)) {
                        found = true;
                    }
                }
            }
            windows.add(window);
            if (found) {
                inWindow++;
            }
        }
        windows.sort(Integer::compareTo);
        double median = windows.isEmpty() ? -1
                : windows.size() % 2 == 1
                        ? windows.get(windows.size() / 2)
                        : (windows.get(windows.size() / 2 - 1) + windows.get(windows.size() / 2)) / 2.0;
        m.metrics.add(String.format(Locale.ROOT,
                "oracle undecided single-source with both-side anchors %d; true in window %d "
                        + "(%.1f%%); median window %.0f of %d variants of %d distinct simple "
                        + "names (narrowing x%.0f)",
                both, inWindow, 100.0 * inWindow / Math.max(1, both), median, variants, base.size(),
                variants / Math.max(1.0, median)));
    }

    /** The rightmost index of the sorted list that stays below the value. */
    private static int upperBound(List<Integer> values, int v) {
        int lo = 0;
        int hi = values.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (values.get(mid) < v) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    /** The parser of the R8 2.2 mapping: class lines with their synthesized markers. */
    private static final Pattern CLASS_LINE = Pattern.compile("^(\\S+) -> (\\S+):$");

    private static void parseMapping(Path mapping, Measurements m) throws IOException {
        MappingClass current = null;
        for (String line : Files.readAllLines(mapping, StandardCharsets.UTF_8)) {
            if (line.isBlank()) {
                continue;
            }
            char first = line.charAt(0);
            if (first == ' ' || first == '\t') {
                if (line.trim().startsWith("#") && line.contains("synthesized") && current != null) {
                    current.synthesized = true;
                }
                continue;
            }
            int comment = line.indexOf('#');
            String head = comment >= 0 ? line.substring(0, comment).trim() : line.trim();
            String tail = comment >= 0 ? line.substring(comment) : "";
            java.util.regex.Matcher matcher = CLASS_LINE.matcher(head);
            if (matcher.matches()) {
                current = new MappingClass(matcher.group(1), matcher.group(2));
                current.synthesized = tail.contains("synthesized");
                m.classes.add(current);
            }
        }
    }

    /** The obfuscated simple names present in the output jar (the flat entries). */
    private static Set<String> jarObfNames(Path jar) throws IOException {
        Set<String> out = new TreeSet<>();
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (ZipEntry entry : zip.stream().toArray(ZipEntry[]::new)) {
                String name = entry.getName();
                if (name.endsWith(".class")) {
                    out.add(name.substring(0, name.length() - 6));
                }
            }
        }
        return out;
    }

    /** The rows of the match report TSV: the proven names and the undecided classes. */
    private static final Pattern TRUTH_CELL = Pattern.compile("\\[(.*)\\]");

    private static void readReport(Path report, Map<String, String> anchors,
                                   Map<String, String> undecided) throws IOException {
        List<String> lines = Files.readAllLines(report, StandardCharsets.UTF_8);
        for (int i = 1; i < lines.size(); i++) {
            String[] cells = lines.get(i).split("\t", -1);
            if (cells.length < 8) {
                continue;
            }
            String obf = cells[0];
            String verdict = cells[1];
            String names = cells[3].trim();
            String truth = cells[7];
            if (!names.isEmpty() && !names.equals(obf)) {
                anchors.put(obf, names);
            }
            if (verdict.equals("UNKNOWN") || verdict.equals("LIKELY_LIBRARY")) {
                java.util.regex.Matcher matcher = TRUTH_CELL.matcher(truth);
                if (matcher.matches()) {
                    String[] sources = matcher.group(1).split(",\\s*");
                    if (sources.length == 1 && !sources[0].isBlank()) {
                        undecided.put(obf, sources[0]);
                    }
                }
            }
        }
    }

    /** The exact anchors of the matcher over the dataset: the full safe-default run. */
    private static void runMatcher(Path input, Path known, Path knownApp,
                                   Map<String, String> anchors) throws Exception {
        Fingerprinter fingerprinter = new Fingerprinter(Set.of());
        KnownIndex.Builder builder = new KnownIndex.Builder().fingerprinter(fingerprinter);
        try (var files = Files.list(known)) {
            List<Path> jars = new ArrayList<>();
            files.filter(p -> p.getFileName().toString().endsWith(".jar")).forEach(jars::add);
            jars.sort(Path::compareTo);
            jars.forEach(builder::addLibrary);
        }
        builder.addApplication(knownApp);
        KnownIndex base = builder.build();
        ClassSpace space = ClassSpace.load(input);
        Map<String, Fingerprint> fingerprints = new TreeMap<>();
        Map<String, ClassRelations> relations = new TreeMap<>();
        Map<String, ClassFile> models = new LinkedHashMap<>();
        for (ClassNode node : space.classes()) {
            if (node.isModule()) {
                continue;
            }
            ClassFileEntry entry = node.base().orElse(null);
            if (entry == null) {
                continue;
            }
            models.put(node.name(), entry.classFile());
        }
        for (Map.Entry<String, ClassFile> e : models.entrySet()) {
            fingerprints.put(e.getKey(), fingerprinter.fingerprint(e.getValue(), models.keySet()));
            relations.put(e.getKey(), fingerprinter.relations(e.getValue(), models.keySet()));
        }
        MatchResult result = new Matcher(base, MatchOptions.parse(""))
                .match(fingerprints, MatchIndexes.of(fingerprints, relations),
                        base.relationalIndexes(), Map.of());
        anchors.putAll(result.anchors());
    }

    /** The base dictionary: the variants of the known jars by their simple name. */
    private static Map<String, Integer> baseDictionary(Path known, Path knownApp)
            throws IOException {
        Map<String, Integer> out = new TreeMap<>();
        List<Path> jars = new ArrayList<>();
        try (var files = Files.list(known)) {
            files.filter(p -> p.getFileName().toString().endsWith(".jar")).forEach(jars::add);
        }
        jars.sort(Path::compareTo);
        if (knownApp != null) {
            jars.add(knownApp);
        }
        for (Path jar : jars) {
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                for (ZipEntry entry : zip.stream().toArray(ZipEntry[]::new)) {
                    String name = entry.getName();
                    if (name.endsWith(".class")) {
                        String simple = name.substring(0, name.length() - 6);
                        simple = simple.substring(simple.lastIndexOf('/') + 1);
                        out.merge(simple, 1, Integer::sum);
                    }
                }
            }
        }
        return out;
    }

    /** The descriptor key of the true iteration order: {@code L<simpleName>;}. */
    private static String descriptorKey(MappingClass c) {
        return "L" + c.simple() + ";";
    }

    /** The dots of a slash path, as the mapping spells the names. */
    private static String dot(String slash) {
        return slash.replace('/', '.');
    }

    /** The simple name of a slash path. */
    private static String slash(String path) {
        int i = path.lastIndexOf('/');
        return i < 0 ? path : path.substring(i + 1);
    }
}
