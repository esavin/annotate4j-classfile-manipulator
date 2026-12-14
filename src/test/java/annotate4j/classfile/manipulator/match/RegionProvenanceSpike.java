package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.loader.EntrySizeSupportLoader;
import annotate4j.classfile.structure.ClassFile;
import annotate4j.classfile.tests.corpus.LoaderWarnings;
import annotate4j.classfile.structure.Method;
import annotate4j.classfile.structure.attribute.Attribute;
import annotate4j.classfile.structure.attribute.CodeAttribute;
import annotate4j.classfile.structure.ExceptionTable;
import annotate4j.classfile.structure.constantpool.ClassInfo;
import annotate4j.classfile.structure.constantpool.CommonRefInfo;
import annotate4j.classfile.structure.constantpool.ConstantPoolItem;
import annotate4j.classfile.structure.constantpool.DoubleInfo;
import annotate4j.classfile.structure.constantpool.FloatInfo;
import annotate4j.classfile.structure.constantpool.IntegerInfo;
import annotate4j.classfile.structure.constantpool.InvokeDynamicInfo;
import annotate4j.classfile.structure.constantpool.LongInfo;
import annotate4j.classfile.structure.constantpool.NameAndTypeInfo;
import annotate4j.classfile.structure.constantpool.StringInfo;
import annotate4j.classfile.structure.constantpool.Utf8Info;
import annotate4j.classfile.utils.Descriptors;
import annotate4j.classfile.utils.InstructionWalker;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * The method-region provenance spike (stage 6, task 6.4a): the provenance of the code of
 * the unresolved classes — merged and inlined ones — explained region by region, not
 * method by method. The unit of the spike is one <em>input region × donor segment</em>
 * pair, never "a method maps to one donor". The spike is report-only: it writes its own
 * three files into its own output directory and touches nothing of the matcher — the
 * boundary is pinned by {@code RegionSpikeBoundaryTest}.
 *
 * <p><strong>The protocol</strong> (the constants below were fixed before the first
 * measured run; the numbers of the run are taken, not assigned):
 *
 * <ul>
 * <li><strong>Events.</strong> One normalized 64-bit event per instruction — the
 *     normalization of the prototype {@code MatchSpikeC} in its dex2jar-tolerant form:
 *     the {@code ldc} forms merged, the branches by the opcode alone (no relative
 *     offsets), {@code goto_w}/{@code jsr_w} merged with {@code goto}/{@code jsr}, the
 *     slots dropped, the internal owners as {@code self}/{@code other}, the external
 *     owners and their member names and descriptors kept, the constants kept. The
 *     universe of the normalization is shared between the sides: a class is {@code
 *     other} when it is known to either side, so an input reference to a library class
 *     spelled by name and a donor reference to the same class spelled internally
 *     normalize alike. A switch contributes no event: it is a boundary.</li>
 * <li><strong>Segments (dispatcher-aware, catch-filtered).</strong> A method body is cut
 *     into segments at the switch instructions (the dispatch layout is the converter's
 *     choice; the research measured 92% divergence of switch methods through dex2jar)
 *     and at the exception-table boundaries (try start/end, handler start; 83% of catch
 *     methods diverge). A segment touching a try range or a handler is a <em>catchy</em>
 *     segment; catchy segments and segments of undecodable bodies stay out of the
 *     primary channel on both sides and are counted, so the cost of the filter is
 *     measured. Segments below {@link #MIN_SEG_EVENTS} events stay out too (too small
 *     to be distinctive).</li>
 * <li><strong>k-grams.</strong> {@link #K}=3 consecutive events inside one segment;
 *     grams never cross a segment boundary.</li>
 * <li><strong>The index.</strong> An inverted index over the donor segments: gram →
 *     postings; grams seen in more than {@link #MAX_DF} segments are not indexed. An
 *     indexed gram weighs {@code ln(Nseg/df)}. Postings are packed 43-bit gram prefix +
 *     21-bit segment id — a documented truncation whose collision space over tens of
 *     millions of grams is a handful of pairs the alignment then rejects.</li>
 * <li><strong>Candidates.</strong> Per input region: the grams with df ≤ {@link
 *     #GRAM_ACC_DF} accumulate weight per donor segment; per class the donor classes
 *     rank by the summed weight (the candidate list of recall@K); per region the top
 *     {@link #TOP_SEGMENTS} segments by weight go into the alignment.</li>
 * <li><strong>The local alignment.</strong> For a candidate pair, the matching k-grams
 *     give the anchors; the longest chain of anchors with increasing positions on both
 *     sides (skips admitted — the converter and the inliner insert and drop events) is
 *     selected by the patience line; the chain covers region and segment positions, so
 *     a pair carries {@code fwd} (the share of the region events the chain covers) and
 *     {@code rev} (the share of the segment events). A pair is evidence when
 *     {@code rev ≥ REV_KEEP} and {@code fwd ≥ INL_MIN_F}.</li>
 * <li><strong>Verdicts (report-only).</strong> Per region: {@code AMBIGUOUS} when a
 *     donor class of another name stands within {@link #RIVAL_GAP} of the best pair
 *     (both at least {@link #RIVAL_MIN}); else {@code DIRECT} when the single best pair
 *     reaches the double-high gate (fwd and rev at {@link #DIRECT_F}); else {@code
 *     INLINED} when the union of the accepted pairs covers at least {@link #EXPLAIN} of
 *     the region; else {@code PARTIAL} when some evidence stands; else {@code NONE}.</li>
 * <li><strong>The global non-overlapping coverage.</strong> Per class, over all regions:
 *     the evidence pairs sort by covered segment events (descending, deterministic
 *     tie-breaks); a pair is accepted when neither the region nor the donor method (the
 *     method key across the variants) nor the donor segment is used yet — one donor
 *     method explains at most one region, and the contributions of a class never
 *     double-book a region. The class coverage is the share of the strict-channel
 *     region events the accepted pairs cover.</li>
 * <li><strong>The would-be verdict (report-only).</strong> The executable rule of the
 *     plan line 396 over the assigned pairs: {@code APP} when an application donor
 *     stands among them; else {@code LIBRARY} when the library donors cover at least
 *     {@link #CLASS_LIB_SHARE} of the class region events; else {@code MIXED} when the
 *     coverage reaches {@link #CLASS_MIXED_MIN}; else {@code NONE}. The verdict never
 *     enters {@code MatchResult}: no anchor, no name, no rename, no split.</li>
 * </ul>
 *
 * <p><strong>The metrics</strong> stand against the truth v2 ({@link MatchTruth} over
 * the mapping of the dataset): the candidate recall@K (K=1,3,5 — a donor class of the
 * top-K of the class among the contributors of the truth; the strict form over the
 * class-line sources published beside), the precision of the assigned region→donor
 * pairs (the truth names owners of inlined members at the class granularity, so the
 * check stands at the original-name granularity — the published boundary), the
 * non-overlapping coverage, and the executable contribution: the would-be verdicts of
 * every pool against the truth kinds, the would-be LIBRARY on an application truth
 * counted separately as the flips the hard gates forbid.
 *
 * <p><strong>The runs.</strong> {@code --limit N} takes the first N classes of every
 * pool (the bench form runs); the full-pool runs go through the CLI of the verification
 * directory, not through a test. Everything is sorted with deterministic tie-breaks, so
 * two runs of one command line write byte-identical tables.
 *
 * @author Eugene Savin
 */
public final class RegionProvenanceSpike {

    // ------------------------------------------------------- protocol constants (fixed)

    /** The length of a gram in events. */
    static final int K = 3;
    /** The smallest segment that enters the channel, on both sides. */
    static final int MIN_SEG_EVENTS = 10;
    /** The postings cap: grams in more segments than this are not indexed. */
    static final int MAX_DF = 1024;
    /** The accumulation cap: grams broader than this give no candidate weight. */
    static final int GRAM_ACC_DF = 256;
    /** The candidate segments of one region that go into the alignment. */
    static final int TOP_SEGMENTS = 40;
    /** The candidate donor classes of one class (K of recall@K). */
    static final int TOP_CLASSES = 5;
    /** The reverse share a pair needs to stand as evidence of origin. */
    static final double REV_KEEP = 0.60;
    /** The forward share an evidence pair needs at the least. */
    static final double INL_MIN_F = 0.30;
    /** The double-high gate of a DIRECT region. */
    static final double DIRECT_F = 0.85;
    /** The reverse half of the double-high gate. */
    static final double DIRECT_R = 0.85;
    /** The region share the accepted pairs must cover for an INLINED verdict. */
    static final double EXPLAIN = 0.85;
    /** The rival gap: a donor class of another name this close makes the region AMBIGUOUS. */
    static final double RIVAL_GAP = 0.15;
    /** The similarity a rival pair needs at the least. */
    static final double RIVAL_MIN = 0.60;
    /** The library share of the class events a would-be LIBRARY verdict demands. */
    static final double CLASS_LIB_SHARE = 0.85;
    /** The coverage a would-be MIXED verdict demands at the least. */
    static final double CLASS_MIXED_MIN = 0.20;
    /** The anchors one pair alignment may take at the most (repetitive bodies). */
    static final int MAX_ANCHORS = 4096;
    /** The id field of a packed posting: 64 - 43 = 21 bits of segment id. */
    private static final int SEG_BITS = 21;
    private static final long SEED = 0x6A09E667F3BCC909L;
    private static final int ACC_MASK = (1 << SEG_BITS) - 1;

    // ---------------------------------------------------------------------- the report

    private final List<String> regionRows = new ArrayList<>();
    private final List<String> classRows = new ArrayList<>();
    private final List<String> metrics = new ArrayList<>();

    private long donorMethods;
    private long donorSegments;
    private long donorCatchy;
    private long donorSmall;
    private long donorEvents;
    private long donorGrams;
    private long postingsKept;
    private long postingsDropped;
    private long inputCatchy;
    private long inputSmall;
    private long inputRegions;
    private long inputRegionEvents;
    private long baseReadMillis;
    private long indexMillis;
    private long matchMillis;

    /** The entry of the CLI runs and of the in-process runs of the tests. */
    public static void main(String[] args) throws Exception {
        try (LoaderWarnings ignored = LoaderWarnings.silence()) {
            new RegionProvenanceSpike().run(Options.parse(args));
        }
    }

    // ------------------------------------------------------------------------- options

    /** The parsed command line of one run. */
    private static final class Options {
        Path input;
        final List<Path> known = new ArrayList<>();
        Path knownApp;
        Path mapping;
        Path matchReport;
        Path classes;
        Set<String> pools = new LinkedHashSet<>(List.of("MIXED", "M-STRUCTURE", "M-RECALL"));
        Path out;
        int limit = -1;
        String vendored = "com/k2fsa/";

        static Options parse(String[] args) {
            Options o = new Options();
            for (int i = 0; i < args.length; i++) {
                String a = args[i];
                switch (a) {
                    case "--input" -> o.input = Path.of(args[++i]);
                    case "--known" -> o.known.add(Path.of(args[++i]));
                    case "--known-app" -> o.knownApp = Path.of(args[++i]);
                    case "--mapping" -> o.mapping = Path.of(args[++i]);
                    case "--match-report" -> o.matchReport = Path.of(args[++i]);
                    case "--classes" -> o.classes = Path.of(args[++i]);
                    case "--vendored-prefix" -> o.vendored = args[++i];
                    case "--limit" -> o.limit = Integer.parseInt(args[++i]);
                    case "--out" -> o.out = Path.of(args[++i]);
                    default -> {
                        if (a.startsWith("--pools=")) {
                            o.pools = new LinkedHashSet<>();
                            for (String p : a.substring("--pools=".length()).split(",")) {
                                if (!p.isBlank()) {
                                    o.pools.add(p);
                                }
                            }
                        } else {
                            throw new IllegalArgumentException("unknown option " + a);
                        }
                    }
                }
            }
            if (o.input == null || o.known.isEmpty() || o.out == null) {
                throw new IllegalArgumentException("--input, --known and --out are required");
            }
            if (o.matchReport == null && o.classes == null) {
                throw new IllegalArgumentException("one of --match-report or --classes is"
                        + " required: the spike explains the classes of a pool, never the"
                        + " whole input");
            }
            if (o.mapping == null && o.matchReport != null) {
                throw new IllegalArgumentException("--mapping is required with"
                        + " --match-report: the metrics stand against the truth v2");
            }
            return o;
        }
    }

    // ----------------------------------------------------------------------- the model

    /** A donor method: the original name, the descriptor, the artifact and its app flag. */
    private record DonorMethod(String clazz, String name, String desc, String artifact,
                               boolean app) {
        /** The key that makes the variants of one original method one donor. */
        String methodKey() {
            return clazz + "|" + name + "|" + desc;
        }
    }

    /** One segment of the channel: a slice of the shared event array. */
    private record Seg(int method, int start, int len, String owner, String label,
                       String artifact) {
    }

    /** The events and the flags of one segment of a body, before the channel takes it. */
    private record BodyPart(long[] events, boolean catchy) {
    }

    /** A growable store of events: the donor segments and the input regions share it. */
    private static final class EventStore {
        private long[] data = new long[1 << 16];
        private int size;

        int add(long[] events) {
            grow(size + events.length);
            System.arraycopy(events, 0, data, size, events.length);
            int at = size;
            size += events.length;
            return at;
        }

        private void grow(int need) {
            if (need <= data.length) {
                return;
            }
            long[] next = new long[Math.max(need, data.length * 2)];
            System.arraycopy(data, 0, next, 0, size);
            data = next;
        }

        long[] slice(int start, int len) {
            return Arrays.copyOfRange(data, start, start + len);
        }
    }

    /** A linear-probing accumulator of weights by integer key, reused between regions. */
    private static final class Accum {
        private int[] keys = new int[1024];
        private double[] vals = new double[1024];
        private boolean[] used = new boolean[1024];
        private int mask = 1023;
        private int size;

        void clear() {
            if (size > 0) {
                Arrays.fill(used, false);
                size = 0;
            }
        }

        boolean isEmpty() {
            return size == 0;
        }

        int size() {
            return size;
        }

        void add(int key, double w) {
            if ((size + 1) * 4 >= keys.length * 3) {
                rehash(keys.length * 2);
            }
            int at = slot(key);
            while (used[at]) {
                if (keys[at] == key) {
                    vals[at] += w;
                    return;
                }
                at = (at + 1) & mask;
            }
            used[at] = true;
            keys[at] = key;
            vals[at] = w;
            size++;
        }

        double get(int key) {
            int at = slot(key);
            while (used[at]) {
                if (keys[at] == key) {
                    return vals[at];
                }
                at = (at + 1) & mask;
            }
            return 0.0;
        }

        private int slot(int key) {
            long x = key * 0x9E3779B97F4A7C15L;
            return (int) (x ^ (x >>> 32)) & mask;
        }

        private void rehash(int n) {
            int[] ok = keys;
            double[] ov = vals;
            boolean[] ou = used;
            keys = new int[n];
            vals = new double[n];
            used = new boolean[n];
            mask = n - 1;
            size = 0;
            for (int i = 0; i < ok.length; i++) {
                if (ou[i]) {
                    add(ok[i], ov[i]);
                }
            }
        }

        /** The distinct keys, sorted; the buffer grows when needed. */
        int[] sortedKeys(int[] reuse) {
            int[] out = reuse;
            if (out.length < size) {
                out = new int[Math.max(size, reuse.length * 2)];
            }
            int w = 0;
            for (int i = 0; i < used.length && w < size; i++) {
                if (used[i]) {
                    out[w++] = keys[i];
                }
            }
            Arrays.sort(out, 0, w);
            return out;
        }
    }

    // ----------------------------------------------------------------------- the run

    private void run(Options o) throws Exception {
        Map<String, String> pool = poolOf(o);
        if (pool.isEmpty()) {
            throw new IllegalStateException("the pool is empty: nothing to explain");
        }
        long wall = System.nanoTime();
        MatchTruth truth = null;
        if (o.mapping != null) {
            Set<String> appNames = o.knownApp == null ? Set.of()
                    : readClassNames(List.of(o.knownApp));
            truth = MatchTruth.builder()
                    .mapping(MappingFile.parse(o.mapping))
                    .appClasses(appNames)
                    .vendoredPrefixes(List.of(o.vendored))
                    .build();
        }
        // the shared universe of the normalization: the names of both sides
        Set<String> universe = new HashSet<>(readClassNames(o.known));
        universe.addAll(readClassNames(List.of(o.input)));

        long t1 = System.nanoTime();
        EventStore store = new EventStore();
        List<DonorMethod> methods = new ArrayList<>();
        List<Seg> segments = new ArrayList<>();
        readDonors(o, universe, store, methods, segments);
        baseReadMillis = (System.nanoTime() - t1) / 1_000_000;
        long t2 = System.nanoTime();
        long[] postings = index(segments, store);
        indexMillis = (System.nanoTime() - t2) / 1_000_000;
        long t3 = System.nanoTime();
        analyze(o, pool, truth, universe, store, methods, segments, postings);
        matchMillis = (System.nanoTime() - t3) / 1_000_000;
        write(o);
        // the timing of the run goes to the stdout of the run only: the report files stay
        // byte-stable, two runs of one command line write identical tables
        System.out.printf(Locale.ROOT,
                "timing: base read %d ms, index %d ms, match %d ms, wall %d ms%n",
                baseReadMillis, indexMillis, matchMillis, (System.nanoTime() - wall) / 1_000_000);
    }

    /** The pool of the run: the obfuscated name → its pool tag, in the sorted order. */
    private static Map<String, String> poolOf(Options o) throws IOException {
        Map<String, String> pool = new TreeMap<>();
        if (o.matchReport != null) {
            for (String line : Files.readAllLines(o.matchReport, StandardCharsets.UTF_8)) {
                String[] cells = line.split("\t", -1);
                if (cells.length < 8 || cells[0].equals("obf")) {
                    continue;
                }
                String tag = poolTag(cells[1], cells[6]);
                if (tag != null && o.pools.contains(tag)) {
                    pool.putIfAbsent(cells[0], tag);
                }
            }
        }
        if (o.classes != null) {
            for (String line : Files.readAllLines(o.classes, StandardCharsets.UTF_8)) {
                if (!line.isBlank()) {
                    pool.putIfAbsent(line.trim(), "LISTED");
                }
            }
        }
        if (o.limit > 0) {
            Map<String, String> limited = new TreeMap<>();
            Map<String, Integer> taken = new TreeMap<>();
            for (Map.Entry<String, String> e : pool.entrySet()) {
                int n = taken.merge(e.getValue(), 1, Integer::sum);
                if (n <= o.limit) {
                    limited.put(e.getKey(), e.getValue());
                }
            }
            return limited;
        }
        return pool;
    }

    /** The pool tag of one report row: the verdict MIXED, else the blocker code of the stats. */
    private static String poolTag(String verdict, String stats) {
        if ("MIXED".equals(verdict)) {
            return "MIXED";
        }
        for (String code : new String[] {"M-STRUCTURE", "M-RECALL", "M-WEAK-EVIDENCE"}) {
            if (stats.contains(code)) {
                return code;
            }
        }
        return null;
    }

    // --------------------------------------------------------- the reads of the jars

    /** The class names a list of jars or directories holds, slash form. */
    private static Set<String> readClassNames(List<Path> sources) throws java.io.IOException {
        Set<String> out = new HashSet<>();
        for (Path src : sources) {
            if (Files.isDirectory(src)) {
                try (var walk = Files.walk(src)) {
                    walk.filter(p -> p.toString().endsWith(".class")).forEach(p -> {
                        String n = src.relativize(p).toString();
                        out.add(n.substring(0, n.length() - ".class".length()));
                    });
                }
                continue;
            }
            try (JarFile jar = new JarFile(src.toFile())) {
                for (Enumeration<JarEntry> e = jar.entries(); e.hasMoreElements(); ) {
                    String n = e.nextElement().getName();
                    if (!n.endsWith(".class") || n.startsWith("META-INF/versions/")) {
                        continue;
                    }
                    out.add(entryClass(n));
                }
            }
        }
        return out;
    }

    /** The class name of one entry path: the app-intermediates marker stripped. */
    private static String entryClass(String entry) {
        String n = entry;
        int marker = n.indexOf("/classes/");
        if (marker >= 0) {
            n = n.substring(marker + "/classes/".length());
        }
        return n.substring(0, n.length() - ".class".length());
    }

    /** The receiver of the models of one source. */
    private interface ModelSink {
        void model(String name, String artifact, ClassFile cf);
    }

    /** The models of the classes of one jar or directory, in the sorted order of entries. */
    private static void readModels(Path src, ModelSink sink) throws Exception {
        List<Path> jars = new ArrayList<>();
        if (Files.isDirectory(src)) {
            try (var walk = Files.walk(src)) {
                walk.filter(p -> p.toString().endsWith(".jar")).sorted().forEach(jars::add);
            }
        } else {
            jars.add(src);
        }
        for (Path jarPath : jars) {
            String artifact = jarPath.getFileName().toString();
            try (JarFile jar = new JarFile(jarPath.toFile())) {
                List<JarEntry> entries = Collections.list(jar.entries());
                entries.sort((a, b) -> a.getName().compareTo(b.getName()));
                for (JarEntry entry : entries) {
                    String n = entry.getName();
                    if (!n.endsWith(".class") || n.startsWith("META-INF/versions/")) {
                        continue;
                    }
                    byte[] bytes;
                    try (InputStream in = jar.getInputStream(entry)) {
                        bytes = in.readAllBytes();
                    }
                    ClassFile cf;
                    try {
                        cf = (ClassFile) new EntrySizeSupportLoader(
                                new ByteArrayInputStream(bytes)).load();
                    } catch (Exception e) {
                        continue;
                    }
                    if (cf == null) {
                        continue;
                    }
                    // the real name stands in the constant pool; the entry name is the fallback
                    String name = className(cf.getConstantPoolList(), cf.getThisClassIndex());
                    if (name == null) {
                        name = entryClass(n);
                    }
                    if ((cf.getAccessFlag() & 0x8000) != 0) {
                        continue;                    // a module or another flag-16 artifact
                    }
                    sink.model(name, artifact, cf);
                }
            }
        }
    }

    // ------------------------------------------------------------------ the donor side

    private void readDonors(Options o, Set<String> universe, EventStore store,
                            List<DonorMethod> methods, List<Seg> segments) throws Exception {
        List<Path> sources = new ArrayList<>(o.known);
        if (o.knownApp != null) {
            sources.add(o.knownApp);
        }
        for (Path src : sources) {
            boolean app = o.knownApp != null && src.equals(o.knownApp);
            readModels(src, (name, artifact, cf) ->
                    readDonorClass(cf, name, artifact, app, universe, store, methods, segments));
        }
        donorMethods = methods.size();
        donorSegments = segments.size();
    }

    /** The segments of the methods of one donor class, into the channel. */
    private void readDonorClass(ClassFile cf, String name, String artifact, boolean app,
                                Set<String> universe, EventStore store,
                                List<DonorMethod> methods, List<Seg> segments) {
        List<ConstantPoolItem> cp = cf.getConstantPoolList();
        for (Method m : cf.getMethodList()) {
            String mname = utf8(cp, m.getNameIndex());
            String mdesc = utf8(cp, m.getDescriptorIndex());
            if (mname == null || mdesc == null) {
                continue;
            }
            for (Attribute a : m.getAttributeList()) {
                if (!(a instanceof CodeAttribute code)) {
                    continue;
                }
                byte[] bytes = code.getCode();
                List<BodyPart> parts = bodyParts(bytes, cp, name, universe, code);
                int mid = methods.size();
                methods.add(new DonorMethod(name, mname, mdesc, artifact, app));
                for (BodyPart part : parts) {
                    if (part.catchy()) {
                        donorCatchy++;
                        continue;
                    }
                    if (part.events().length < MIN_SEG_EVENTS) {
                        donorSmall++;
                        continue;
                    }
                    int at = store.add(part.events());
                    segments.add(new Seg(mid, at, part.events().length, name,
                            mname + ":" + mdesc, artifact));
                }
            }
        }
    }

    // -------------------------------------------------------- the events and segments

    /** The 64-bit mixing step of the prototype. */
    private static long sm64(long x) {
        x += 0x9E3779B97F4A7C15L;
        x = (x ^ (x >>> 30)) * 0xBF58476D1CE4E5B9L;
        x = (x ^ (x >>> 27)) * 0x94D049BB133111EBL;
        return x ^ (x >>> 31);
    }

    private static long mix(long h, long v) {
        return h * 0x100000001B3L + sm64(v);
    }

    private static long hash64(String s) {
        long h = SEED;
        if (s != null) {
            for (int i = 0; i < s.length(); i++) {
                h = h * 0x100000001B3L + s.charAt(i);
            }
        }
        return sm64(h);
    }

    /** A class reference: self, other (known to either side), or the named external one. */
    private static long classNorm(String name, String self, Set<String> universe) {
        if (name == null) {
            return sm64(70);
        }
        if (name.equals(self)) {
            return sm64(71);
        }
        if (universe.contains(name)) {
            return sm64(72);
        }
        return mix(73, hash64(name));
    }

    /** The shape of a descriptor: every class type collapses to L*;. */
    private static String shape(String descriptor) {
        return Descriptors.rewrite(descriptor, name -> "*").orElse(descriptor);
    }

    /** A field or method reference: self/other by the descriptor shape, external by the name. */
    private static long memberNorm(int op, List<ConstantPoolItem> cp, int idx,
                                   String self, Set<String> universe) {
        long h = sm64(op);
        int i = idx & 0xFFFF;
        if (i == 0 || i > cp.size() || !(cp.get(i - 1) instanceof CommonRefInfo ref)) {
            return mix(h, sm64(99));
        }
        String owner = className(cp, ref.getClassIndex());
        int nat = ref.getNameAndTypeIndex() & 0xFFFF;
        if (owner == null || nat == 0 || nat > cp.size()
                || !(cp.get(nat - 1) instanceof NameAndTypeInfo nt)) {
            return mix(h, sm64(99));
        }
        String name = utf8(cp, nt.getNameIndex());
        String desc = utf8(cp, nt.getDescriptorIndex());
        if (owner.equals(self)) {
            return mix(mix(h, sm64(71)), hash64(shape(desc)));
        }
        if (universe.contains(owner)) {
            return mix(mix(h, sm64(72)), hash64(shape(desc)));
        }
        return mix(mix(mix(h, classNorm(owner, self, universe)), hash64(name)), hash64(desc));
    }

    /** A constant loaded by ldc: the value, or the kind of the constant. */
    private static long ldcNorm(List<ConstantPoolItem> cp, int idx,
                                String self, Set<String> universe) {
        long h = sm64(0x12);
        int i = idx & 0xFFFF;
        if (i == 0 || i > cp.size()) {
            return mix(h, sm64(99));
        }
        ConstantPoolItem it = cp.get(i - 1);
        if (it instanceof StringInfo si) {
            return mix(h, mix(10, hash64(utf8(cp, si.getStringIndex()))));
        }
        if (it instanceof IntegerInfo ii) {
            return mix(h, mix(11, ii.getBytes()));
        }
        if (it instanceof FloatInfo fi) {
            return mix(h, mix(12, fi.getBytes()));
        }
        if (it instanceof LongInfo li) {
            return mix(h, mix(13, (long) li.getHighBytes() << 32 | (li.getLowBytes() & 0xFFFFFFFFL)));
        }
        if (it instanceof DoubleInfo di) {
            return mix(h, mix(14, (long) di.getHighBytes() << 32 | (di.getLowBytes() & 0xFFFFFFFFL)));
        }
        if (it instanceof ClassInfo ci) {
            return mix(h, classNorm(className(cp, i), self, universe));
        }
        return mix(h, mix(15, 0));
    }

    /** The one event of an instruction, in the dex2jar-tolerant form of the prototype. */
    private static long event(int op, byte[] code, int p, List<ConstantPoolItem> cp,
                              String self, Set<String> universe) {
        switch (op) {
            case 0x10:                                       // bipush: the value, not the slot
                return mix(sm64(op), code[p + 1]);
            case 0x11:                                       // sipush
                return mix(sm64(op), (short) u2(code, p + 1));
            case 0x12: case 0x13: case 0x14:                 // the ldc forms merged
                return ldcNorm(cp, op == 0x12 ? code[p + 1] & 0xFF : u2(code, p + 1),
                        self, universe);
            case 0x84:                                       // iinc: the constant, not the slot
                return mix(sm64(op), (byte) code[p + 2]);
            case 0xc4:                                       // wide: the instruction it modifies
                return code[p + 1] == 0x84
                        ? mix(sm64(0x84), (short) u2(code, p + 4))
                        : sm64(code[p + 1] & 0xFF);
            case 0xaa: case 0xab:                            // a switch: a boundary, not an event
                return 0L;
            case 0xbb: case 0xbd: case 0xc0: case 0xc1:
                return mix(sm64(op), classNorm(className(cp, u2(code, p + 1)), self, universe));
            case 0xc5:                                       // multianewarray: the class, the depth
                return mix(mix(sm64(op), classNorm(className(cp, u2(code, p + 1)), self, universe)),
                        code[p + 3] & 0xFF);
            case 0xbc:                                       // newarray: the atype
                return mix(sm64(op), code[p + 1] & 0xFF);
            case 0x99: case 0x9a: case 0x9b: case 0x9c: case 0x9d: case 0x9e: case 0x9f:
            case 0xa0: case 0xa1: case 0xa2: case 0xa3: case 0xa4: case 0xa5: case 0xa6:
            case 0xa7: case 0xa8: case 0xc6: case 0xc7:      // the branches: the opcode alone
                return sm64(op);
            case 0xc8: case 0xc9:                            // goto_w/jsr_w merged with goto/jsr
                return sm64(op == 0xc8 ? 0xa7 : 0xa8);
            case 0xb2: case 0xb3: case 0xb4: case 0xb5:
            case 0xb6: case 0xb7: case 0xb8: case 0xb9:
                return memberNorm(op, cp, u2(code, p + 1), self, universe);
            case 0xba: {                                     // invokedynamic: the call-site shape
                long h = sm64(op);
                int i = u2(code, p + 1) & 0xFFFF;
                if (i > 0 && i <= cp.size() && cp.get(i - 1) instanceof InvokeDynamicInfo idy) {
                    int nat = idy.getNameAndTypeIndex() & 0xFFFF;
                    if (nat > 0 && nat <= cp.size()
                            && cp.get(nat - 1) instanceof NameAndTypeInfo nt) {
                        h = mix(h, hash64(shape(utf8(cp, nt.getDescriptorIndex()))));
                    }
                }
                return h;
            }
            default:                                         // loads, stores, arithmetic: the opcode
                return sm64(op);
        }
    }

    /**
     * The segments of one body: cut at the switch instructions and at the exception-table
     * boundaries; a segment touching a try range or a handler is catchy, an undecodable
     * body makes every segment catchy.
     */
    private static List<BodyPart> bodyParts(byte[] code, List<ConstantPoolItem> cp,
                                            String self, Set<String> universe,
                                            CodeAttribute holder) {
        InstructionWalker.Walk walk = InstructionWalker.walk(code);
        int[] offsets = walk.getOffsets();
        List<BodyPart> out = new ArrayList<>();
        if (offsets.length == 0) {
            return out;
        }
        boolean undecodable = !walk.isDecodable();
        TreeSet<Integer> cuts = new TreeSet<>();
        for (int p : offsets) {
            int op = code[p] & 0xFF;
            if (op == 0xAA || op == 0xAB) {
                cuts.add(p);
            }
        }
        TreeSet<Integer> ranges = new TreeSet<>();
        List<ExceptionTable> table = holder.getExceptionTableList();
        if (table != null) {
            for (ExceptionTable t : table) {
                for (int p = t.getStartPc() & 0xFFFF; p < (t.getEndPc() & 0xFFFF); p++) {
                    ranges.add(p);
                }
                ranges.add(t.getHandlerPc() & 0xFFFF);
                cuts.add(t.getStartPc() & 0xFFFF);
                cuts.add(t.getEndPc() & 0xFFFF);
                cuts.add(t.getHandlerPc() & 0xFFFF);
            }
        }
        int from = 0;
        while (from < offsets.length) {
            int end = offsets.length;
            for (int i = from; i < offsets.length; i++) {
                if (cuts.contains(offsets[i])) {
                    end = i;
                    break;
                }
            }
            if (end == from) {                   // a cut on the first instruction: the switch
                from++;                          // starts a new segment without events
                continue;
            }
            long[] events = new long[end - from];
            boolean catchy = undecodable;
            for (int i = from; i < end; i++) {
                int p = offsets[i];
                events[i - from] = event(code[p] & 0xFF, code, p, cp, self, universe);
                if (ranges.contains(p)) {
                    catchy = true;
                }
            }
            out.add(new BodyPart(events, catchy));
            from = end;
        }
        return out;
    }

    // -------------------------------------------------------------------- the index

    /** The inverted index over the donor segments: the sorted packed postings. */
    private long[] index(List<Seg> segments, EventStore store) {
        List<long[]> chunks = new ArrayList<>();
        int total = 0;
        for (int s = 0; s < segments.size(); s++) {
            Seg seg = segments.get(s);
            if (seg.len() < K) {
                continue;
            }
            long[] events = store.slice(seg.start(), seg.len());
            int grams = events.length - K + 1;
            long[] packed = new long[grams];
            for (int i = 0; i < grams; i++) {
                packed[i] = ((gramAt(events, i) >>> SEG_BITS) << SEG_BITS) | s;
            }
            chunks.add(packed);
            total += grams;
            donorEvents += events.length;
            donorGrams += grams;
        }
        long[] all = new long[total];
        int w = 0;
        for (long[] chunk : chunks) {
            System.arraycopy(chunk, 0, all, w, chunk.length);
            w += chunk.length;
        }
        chunks.clear();
        Arrays.sort(all);
        int kept = 0;
        int i = 0;
        while (i < all.length) {
            int j = i;
            long prefix = all[i] >>> SEG_BITS;
            while (j < all.length && (all[j] >>> SEG_BITS) == prefix) {
                j++;
            }
            int df = j - i;
            if (df <= MAX_DF) {
                if (kept < i) {
                    System.arraycopy(all, i, all, kept, df);
                }
                kept += df;
            } else {
                postingsDropped += df;
            }
            i = j;
        }
        postingsKept = kept;
        return Arrays.copyOf(all, kept);
    }

    /** The gram hash of the k events at the position. */
    private static long gramAt(long[] events, int at) {
        long h = SEED;
        for (int j = 0; j < K; j++) {
            h = h * 0x100000001B3L + sm64(events[at + j]);
        }
        return sm64(h);
    }

    /** The prefix of a packed posting: the 43 bits of the gram that the index keeps. */
    private static long prefix(long packed) {
        return packed >>> SEG_BITS;
    }

    /** The range of the postings of one gram, or null when the gram is not indexed. */
    private static int[] lookup(long[] postings, long gram) {
        long p = gram >>> SEG_BITS;
        int lo = 0;
        int hi = postings.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (prefix(postings[mid]) < p) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        int from = lo;
        hi = postings.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (prefix(postings[mid]) <= p) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        if (from == lo) {
            return null;
        }
        return new int[] {from, lo};
    }

    // ------------------------------------------------------------------ the input side

    /** One input region: a strict-channel segment of a pool class. */
    private record Region(String obf, String pool, String label, int index, int start, int len) {
    }

    /** One aligned pair of a region and a donor segment, with the coverage intervals. */
    private static final class Pair {
        final Region region;
        final int seg;
        final double fwd;
        final double rev;
        final long coveredSeg;        // the donor-side covered events: the greedy order
        final long coveredRegion;     // the region-side covered events: the coverage share
        final long[] intervals;      // the region positions the chain covers, from/to pairs

        Pair(Region region, int seg, double fwd, double rev, long coveredSeg,
             long coveredRegion, long[] intervals) {
            this.region = region;
            this.seg = seg;
            this.fwd = fwd;
            this.rev = rev;
            this.coveredSeg = coveredSeg;
            this.coveredRegion = coveredRegion;
            this.intervals = intervals;
        }

        double sim() {
            return Math.min(fwd, rev);
        }
    }

    private void analyze(Options o, Map<String, String> pool, MatchTruth truth,
                         Set<String> universe, EventStore store, List<DonorMethod> methods,
                         List<Seg> segments, long[] postings) throws Exception {
        int nseg = segments.size();
        // the donor classes, in the sorted order: the dense ids of the class candidates
        TreeSet<String> donorNames = new TreeSet<>();
        for (Seg seg : segments) {
            donorNames.add(seg.owner());
        }
        List<String> donorClasses = new ArrayList<>(donorNames);
        Map<String, Integer> donorId = new HashMap<>();
        for (int i = 0; i < donorClasses.size(); i++) {
            donorId.put(donorClasses.get(i), i);
        }
        int[] segClass = new int[nseg];
        for (int s = 0; s < nseg; s++) {
            segClass[s] = donorId.get(segments.get(s).owner());
        }
        double[] classWeight = new double[donorClasses.size()];

        // the input regions, class by class in the sorted order of the names
        Map<String, List<Region>> regionsOf = new TreeMap<>();
        readModels(o.input, (name, artifact, cf) -> {
            String tag = pool.get(name);
            if (tag == null) {
                return;
            }
            readInputClass(cf, name, tag, universe, store, regionsOf);
        });

        Accum acc = new Accum();
        int[] segsBuf = new int[4096];

        // the per-class pass: the regions, the candidates, the verdicts, the coverage
        Map<String, long[]> wouldByPool = new TreeMap<>();
        Map<String, long[]> regionVerdictsByPool = new TreeMap<>();
        Map<String, long[]> recallByPool = new TreeMap<>();
        Map<String, double[]> covByPool = new TreeMap<>();
        long pairTotal = 0;
        long pairCorrect = 0;
        for (Map.Entry<String, List<Region>> e : regionsOf.entrySet()) {
            String obf = e.getKey();
            List<Region> regions = e.getValue();
            String tag = pool.get(obf);
            MatchTruth.ClassTruth t = truth == null ? null : truth.of(obf);

            // the regions, the candidate weights and the pairs, region by region
            Arrays.fill(classWeight, 0.0);
            List<List<Pair>> pairsList = new ArrayList<>();
            for (Region region : regions) {
                accumulate(region, store, segments, postings, acc, segClass, classWeight);
                pairsList.add(align(region, store, segments, acc, segsBuf));
            }

            // the candidate classes by weight
            Integer[] order = new Integer[donorClasses.size()];
            for (int i = 0; i < order.length; i++) {
                order[i] = i;
            }
            final double[] weights = classWeight;
            Arrays.sort(order, (a, b) -> {
                int c = Double.compare(weights[b], weights[a]);
                return c != 0 ? c : Integer.compare(a, b);
            });
            String[] topClasses = new String[TOP_CLASSES];
            for (int i = 0; i < TOP_CLASSES; i++) {
                topClasses[i] = i < order.length ? donorClasses.get(order[i]) : "-";
            }

            // the verdicts of the regions and the greedy non-overlapping assignment
            String[] verdicts = new String[regions.size()];
            List<Pair> assigned = new ArrayList<>();
            double coverage = coverageOf(regions, pairsList, methods, segments,
                    verdicts, assigned, obf, tag);

            long regionEvents = 0;
            for (Region region : regions) {
                regionEvents += region.len();
            }
            inputRegions += regions.size();
            inputRegionEvents += regionEvents;
            for (String verdict : verdicts) {
                regionVerdictsByPool.computeIfAbsent(tag, z -> new long[5])[verdictSlot(verdict)]++;
            }

            // the would-be verdict over the assigned pairs
            String would = wouldVerdict(regions, assigned, methods, segments, regionEvents);
            String kind = t == null ? "?" : t.kind().map(Enum::name).orElse("?");
            String completeness = t == null ? "?" : t.completeness().name();
            long[] woulds = wouldByPool.computeIfAbsent(tag, z -> new long[8]);
            woulds[wouldSlot(would)]++;
            woulds[4 + truthSlot(kind)]++;
            double[] covs = covByPool.computeIfAbsent(tag, z -> new double[2]);
            covs[0] += coverage;
            covs[1] += 1;

            // the recall flags of the candidates against the truth: the metrics over
            // k of {1,3,5}, the audit column over all five
            long[] recalls = recallByPool.computeIfAbsent(tag, z -> new long[9]);
            StringBuilder flags = new StringBuilder();
            for (int k = 1; k <= TOP_CLASSES; k++) {
                int f = recallFlag(topClasses, k, t);
                if (k == 1 || k == 3 || k == 5) {
                    int slot = k == 1 ? 0 : k == 3 ? 1 : 2;
                    if (f < 0) {
                        recalls[slot * 3 + 2]++;
                    } else {
                        recalls[slot * 3 + (f == 1 ? 1 : 0)]++;
                    }
                }
                flags.append(f).append(k < TOP_CLASSES ? "|" : "");
            }
            StringBuilder candidates = new StringBuilder();
            for (int i = 0; i < TOP_CLASSES; i++) {
                candidates.append(i == 0 ? "" : "|").append(topClasses[i]);
            }

            // the class row
            classRows.add(tag + "\t" + obf + "\t" + kind + "\t" + completeness + "\t"
                    + regions.size() + "\t" + regionEvents + "\t"
                    + String.format(Locale.ROOT, "%.3f", coverage) + "\t" + would + "\t"
                    + candidates + "\t" + flags);

            // the pair precision over the assigned pairs
            for (Pair p : assigned) {
                pairTotal++;
                if (t != null && t.completeness() != MatchTruth.Completeness.UNKNOWN
                        && t.contributors().contains(segments.get(p.seg).owner())) {
                    pairCorrect++;
                }
            }
        }

        // the metrics
        metrics.add("region-provenance spike: the protocol constants");
        metrics.add("k=" + K + " minSegEvents=" + MIN_SEG_EVENTS + " maxDf=" + MAX_DF
                + " gramAccDf=" + GRAM_ACC_DF + " topSegments=" + TOP_SEGMENTS
                + " topClasses=" + TOP_CLASSES + " revKeep=" + REV_KEEP
                + " direct=" + DIRECT_F + "/" + DIRECT_R + " explain=" + EXPLAIN
                + " rivalGap=" + RIVAL_GAP + "/" + RIVAL_MIN
                + " classLibShare=" + CLASS_LIB_SHARE + " classMixedMin=" + CLASS_MIXED_MIN);
        metrics.add("donor methods with code: " + donorMethods);
        metrics.add("donor segments indexed: " + donorSegments + " (catchy left out "
                + donorCatchy + ", small left out " + donorSmall + "), events " + donorEvents
                + ", grams " + donorGrams);
        metrics.add("postings: kept " + postingsKept + ", dropped as common " + postingsDropped);
        metrics.add("input regions: " + inputRegions + ", events " + inputRegionEvents
                + "; catchy left out " + inputCatchy + ", small left out " + inputSmall);
        for (Map.Entry<String, long[]> e : regionVerdictsByPool.entrySet()) {
            long[] v = e.getValue();
            metrics.add("regions of pool " + e.getKey() + ": DIRECT " + v[0] + ", INLINED "
                    + v[1] + ", AMBIGUOUS " + v[2] + ", PARTIAL " + v[3] + ", NONE " + v[4]);
        }
        for (Map.Entry<String, long[]> e : wouldByPool.entrySet()) {
            long[] w = e.getValue();
            metrics.add("pool " + e.getKey() + " classes: would-be APP " + w[0]
                    + ", LIBRARY " + w[1] + ", MIXED " + w[2] + ", NONE " + w[3]
                    + " | truth APP " + w[4] + ", LIBRARY " + w[5]
                    + ", VENDORED " + w[6] + ", UNKNOWN " + w[7]);
        }
        // the would-be verdicts against the truth, the safety table
        for (Map.Entry<String, long[]> e : wouldByPool.entrySet()) {
            Map<String, long[]> matrix = new TreeMap<>();
            // recomputed from the class rows: would × truth
            for (String row : classRows) {
                String[] c = row.split("\t", -1);
                if (!c[0].equals(e.getKey())) {
                    continue;
                }
                matrix.computeIfAbsent(c[7], z -> new long[4])[truthSlot(c[2])]++;
            }
            long[] m = matrix.getOrDefault("LIBRARY", new long[4]);
            metrics.add("pool " + e.getKey() + " would-be LIBRARY by truth: APP " + m[0]
                    + " (the flips), LIBRARY " + m[1] + " (the gain), VENDORED " + m[2]
                    + ", UNKNOWN " + m[3]);
            long[] a = matrix.getOrDefault("APP", new long[4]);
            metrics.add("pool " + e.getKey() + " would-be APP by truth: APP " + a[0]
                    + " (the safe additions), LIBRARY " + a[1] + ", VENDORED " + a[2]
                    + ", UNKNOWN " + a[3]);
        }
        for (Map.Entry<String, long[]> e : recallByPool.entrySet()) {
            long[] r = e.getValue();
            for (int i = 0; i < 3; i++) {
                int k = i == 0 ? 1 : i == 1 ? 3 : 5;
                long known = r[i * 3] + r[i * 3 + 1];
                metrics.add(String.format(Locale.ROOT,
                        "pool %s recall@%d: %d of %d (%.1f%%) unknown %d",
                        e.getKey(), k, r[i * 3 + 1], known,
                        known == 0 ? 0.0 : 100.0 * r[i * 3 + 1] / known, r[i * 3 + 2]));
            }
        }
        for (Map.Entry<String, double[]> e : covByPool.entrySet()) {
            double[] c = e.getValue();
            metrics.add(String.format(Locale.ROOT,
                    "pool %s: mean class coverage %.3f of %d classes",
                    e.getKey(), c[1] == 0 ? 0.0 : c[0] / c[1], (long) c[1]));
        }
        metrics.add("assigned region-donor pairs: " + pairTotal + ", correct by truth "
                + pairCorrect + String.format(Locale.ROOT, " (%.1f%%)",
                pairTotal == 0 ? 0.0 : 100.0 * pairCorrect / pairTotal));
    }

    private static int verdictSlot(String verdict) {
        return switch (verdict) {
            case "DIRECT" -> 0;
            case "INLINED" -> 1;
            case "AMBIGUOUS" -> 2;
            case "PARTIAL" -> 3;
            default -> 4;
        };
    }

    /** The slot of a would-be verdict in the counters: the four executable shapes. */
    private static int wouldSlot(String verdict) {
        return switch (verdict) {
            case "APP" -> 0;
            case "LIBRARY" -> 1;
            case "MIXED" -> 2;
            default -> 3;
        };
    }

    private static int truthSlot(String kind) {
        return switch (kind) {
            case "APP" -> 0;
            case "LIBRARY" -> 1;
            case "VENDORED" -> 2;
            default -> 3;
        };
    }

    /** The regions of one pool class, into the shared maps of the run. */
    private void readInputClass(ClassFile cf, String name, String tag, Set<String> universe,
                                EventStore store, Map<String, List<Region>> regionsOf) {
        List<ConstantPoolItem> cp = cf.getConstantPoolList();
        List<Region> regions = new ArrayList<>();
        for (Method m : cf.getMethodList()) {
            String mname = utf8(cp, m.getNameIndex());
            String mdesc = utf8(cp, m.getDescriptorIndex());
            if (mname == null || mdesc == null) {
                continue;
            }
            for (Attribute a : m.getAttributeList()) {
                if (!(a instanceof CodeAttribute code)) {
                    continue;
                }
                byte[] bytes = code.getCode();
                List<BodyPart> parts = bodyParts(bytes, cp, name, universe, code);
                for (BodyPart part : parts) {
                    if (part.catchy()) {
                        inputCatchy++;
                        continue;
                    }
                    if (part.events().length < MIN_SEG_EVENTS) {
                        inputSmall++;
                        continue;
                    }
                    int at = store.add(part.events());
                    regions.add(new Region(name, tag, mname + ":" + mdesc,
                            regions.size(), at, part.events().length));
                }
            }
        }
        regionsOf.put(name, regions);
    }

    /** The candidate weights of one region: per donor segment, and summed per donor class. */
    private void accumulate(Region region, EventStore store, List<Seg> segments,
                            long[] postings, Accum acc, int[] segClass, double[] classWeight) {
        long[] events = store.slice(region.start(), region.len());
        int grams = events.length - K + 1;
        acc.clear();
        for (int i = 0; i < grams; i++) {
            int[] rng = lookup(postings, gramAt(events, i));
            if (rng == null || rng[1] - rng[0] > GRAM_ACC_DF) {
                continue;
            }
            double w = Math.log((double) segments.size() / (rng[1] - rng[0]));
            for (int p = rng[0]; p < rng[1]; p++) {
                int seg = (int) (postings[p] & ACC_MASK);
                acc.add(seg, w);
                classWeight[segClass[seg]] += w;
            }
        }
    }

    /** The pairs of one region over the accumulated candidate weights. */
    private static List<Pair> align(Region region, EventStore store, List<Seg> segments,
                                    Accum acc, int[] segsBuf) {
        if (acc.isEmpty()) {
            return List.of();
        }
        int[] keys = acc.sortedKeys(segsBuf);
        int cnt = acc.size();
        Integer[] order = new Integer[cnt];
        for (int i = 0; i < cnt; i++) {
            order[i] = keys[i];
        }
        final Accum weights = acc;
        Arrays.sort(order, (a, b) -> {
            int c = Double.compare(weights.get(b), weights.get(a));
            return c != 0 ? c : Integer.compare(a, b);
        });
        int top = Math.min(TOP_SEGMENTS, order.length);
        long[] events = store.slice(region.start(), region.len());
        List<Pair> pairs = new ArrayList<>();
        for (int i = 0; i < top; i++) {
            int s = order[i];
            Seg seg = segments.get(s);
            long[] donorEvents = store.slice(seg.start(), seg.len());
            double[] shares = alignShares(events, donorEvents);
            if (shares == null) {
                continue;
            }
            double fwd = shares[0];
            double rev = shares[1];
            if (rev >= REV_KEEP && fwd >= INL_MIN_F) {
                pairs.add(new Pair(region, s, fwd, rev, Math.round(rev * seg.len()),
                        Math.round(fwd * region.len()), intervals(shares)));
            }
        }
        pairs.sort((a, b) -> {
            int c = Double.compare(b.sim(), a.sim());
            if (c != 0) {
                return c;
            }
            c = Double.compare(b.rev, a.rev);
            if (c != 0) {
                return c;
            }
            Seg sa = segments.get(a.seg);
            Seg sb = segments.get(b.seg);
            c = sa.owner().compareTo(sb.owner());
            if (c != 0) {
                return c;
            }
            c = sa.label().compareTo(sb.label());
            return c != 0 ? c : Integer.compare(a.seg, b.seg);
        });
        return pairs;
    }

    /**
     * The anchor-chain alignment of two event sequences: the matching k-grams give the
     * anchors, the patience line selects the longest chain with increasing positions on
     * both sides, the merged coverage of the chain answers with the shares. Returns
     * {fwd, rev, intervals...} — the shares and the flattened from/to pairs of the
     * region positions the chain covers; null when either side is too small.
     */
    private static double[] alignShares(long[] a, long[] b) {
        int ka = a.length - K + 1;
        int kb = b.length - K + 1;
        if (ka <= 0 || kb <= 0) {
            return null;
        }
        Map<Long, List<Integer>> posA = new HashMap<>();
        for (int i = 0; i < ka; i++) {
            posA.computeIfAbsent(gramAt(a, i), z -> new ArrayList<>()).add(i);
        }
        List<long[]> anchors = new ArrayList<>();
        for (int j = 0; j < kb; j++) {
            List<Integer> list = posA.get(gramAt(b, j));
            if (list == null) {
                continue;
            }
            for (int i : list) {
                anchors.add(new long[] {i, j});
            }
        }
        if (anchors.isEmpty()) {
            return new double[] {0.0, 0.0};
        }
        anchors.sort((x, y) -> x[0] != y[0] ? Long.compare(x[0], y[0]) : Long.compare(x[1], y[1]));
        if (anchors.size() > MAX_ANCHORS) {
            anchors = anchors.subList(0, MAX_ANCHORS);
        }
        // the patience line: strictly increasing j over the anchors sorted by i
        int n = anchors.size();
        int[] prev = new int[n];
        int[] tailIdx = new int[n + 1];
        int len = 0;
        for (int i = 0; i < n; i++) {
            long j = anchors.get(i)[1];
            int lo = 1;
            int hi = len;
            while (lo <= hi) {
                int mid = (lo + hi) >>> 1;
                if (anchors.get(tailIdx[mid])[1] < j) {
                    lo = mid + 1;
                } else {
                    hi = mid - 1;
                }
            }
            prev[i] = lo > 1 ? tailIdx[lo - 1] : -1;
            tailIdx[lo] = i;
            if (lo > len) {
                len = lo;
            }
        }
        List<long[]> chain = new ArrayList<>();
        int at = tailIdx[len];
        while (at >= 0) {
            chain.add(anchors.get(at));
            at = prev[at];
        }
        Collections.reverse(chain);
        // the merged coverage on both sides, in the chain order
        double fwd = coveredShare(chain, 0, a.length);
        double rev = coveredShare(chain, 1, b.length);
        double[] out = new double[2 + chain.size() * 2];
        out[0] = fwd;
        out[1] = rev;
        int w = 2;
        for (long[] anchor : chain) {
            out[w++] = Math.max(0, anchor[0]);
            out[w++] = Math.min(a.length, anchor[0] + K);
        }
        return out;
    }

    /** The share of the merged anchor intervals of one side in the length of the side. */
    private static double coveredShare(List<long[]> chain, int side, int length) {
        long covered = 0;
        long from = -1;
        long to = -1;
        for (long[] anchor : chain) {
            long s = Math.max(0, anchor[side]);
            long e = Math.min(length, anchor[side] + K);
            if (from < 0) {
                from = s;
                to = e;
            } else if (s <= to) {
                to = Math.max(to, e);
            } else {
                covered += to - from;
                from = s;
                to = e;
            }
        }
        if (from >= 0) {
            covered += to - from;
        }
        return (double) covered / length;
    }

    /** The flattened region intervals a pair's alignment output carries. */
    private static long[] intervals(double[] shares) {
        long[] out = new long[shares.length - 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (long) shares[2 + i];
        }
        return out;
    }

    /** The union of the region intervals of several pairs, as the share of the region. */
    private static long unionCovered(List<Pair> pairs) {
        List<long[]> all = new ArrayList<>();
        for (Pair p : pairs) {
            for (int i = 0; i + 1 < p.intervals.length; i += 2) {
                all.add(new long[] {p.intervals[i], p.intervals[i + 1]});
            }
        }
        if (all.isEmpty()) {
            return 0;
        }
        all.sort((x, y) -> x[0] != y[0] ? Long.compare(x[0], y[0]) : Long.compare(x[1], y[1]));
        long covered = 0;
        long from = -1;
        long to = -1;
        for (long[] in : all) {
            if (from < 0) {
                from = in[0];
                to = in[1];
            } else if (in[0] <= to) {
                to = Math.max(to, in[1]);
            } else {
                covered += to - from;
                from = in[0];
                to = in[1];
            }
        }
        covered += to - from;
        return covered;
    }

    // ----------------------------------------------------- the verdicts and the coverage

    /**
     * The verdicts of the regions of one class and the global non-overlapping coverage:
     * the evidence pairs of all regions sort by covered segment events, the greedy
     * accepts a pair when the region, the donor method and the donor segment are all
     * unused. Returns the class coverage share; the accepted pairs go into {@code out}.
     */
    private double coverageOf(List<Region> regions, List<List<Pair>> pairsList,
                              List<DonorMethod> methods, List<Seg> segments,
                              String[] verdicts, List<Pair> out, String obf, String tag) {
        for (int r = 0; r < regions.size(); r++) {
            verdicts[r] = verdictOf(regions.get(r), pairsList.get(r), segments, methods);
        }
        List<Pair> all = new ArrayList<>();
        for (List<Pair> list : pairsList) {
            all.addAll(list);
        }
        all.sort((a, b) -> {
            int c = Long.compare(b.coveredSeg, a.coveredSeg);
            if (c != 0) {
                return c;
            }
            Seg sa = segments.get(a.seg);
            Seg sb = segments.get(b.seg);
            c = sa.owner().compareTo(sb.owner());
            if (c != 0) {
                return c;
            }
            c = sa.label().compareTo(sb.label());
            if (c != 0) {
                return c;
            }
            return Integer.compare(a.region.index(), b.region.index());
        });
        boolean[] regionUsed = new boolean[regions.size()];
        Set<String> methodUsed = new HashSet<>();
        Set<Integer> segUsed = new HashSet<>();
        long assignedEvents = 0;
        for (Pair p : all) {
            int r = p.region.index();
            if (regionUsed[r]) {
                continue;
            }
            DonorMethod dm = methods.get(segments.get(p.seg).method());
            if (!methodUsed.add(dm.methodKey())) {
                continue;
            }
            if (!segUsed.add(p.seg)) {
                continue;
            }
            regionUsed[r] = true;
            out.add(p);
            assignedEvents += p.coveredRegion;
        }
        long totalEvents = 0;
        for (Region region : regions) {
            totalEvents += region.len();
        }
        // the region rows, with the assigned donor marked
        Map<Integer, Pair> assigned = new HashMap<>();
        for (Pair p : out) {
            assigned.put(p.region.index(), p);
        }
        for (int r = 0; r < regions.size(); r++) {
            Region region = regions.get(r);
            StringBuilder sb = new StringBuilder();
            sb.append(tag).append('\t').append(obf).append('\t').append(region.label())
                    .append('\t').append(region.index()).append('\t').append(region.len())
                    .append('\t').append(verdicts[r]);
            Pair p = assigned.get(r);
            if (p != null) {
                Seg seg = segments.get(p.seg);
                DonorMethod dm = methods.get(seg.method());
                sb.append('\t').append(seg.owner()).append('\t').append(seg.label())
                        .append('\t').append(dm.artifact()).append('\t')
                        .append(dm.app() ? "app" : "lib")
                        .append('\t').append(String.format(Locale.ROOT, "%.2f", p.fwd))
                        .append('\t').append(String.format(Locale.ROOT, "%.2f", p.rev));
            } else {
                sb.append("\t\t\t\t\t");
            }
            // the rivals of the region, up to three, with their similarities
            List<Pair> list = pairsList.get(r);
            if (!list.isEmpty()) {
                Pair best = list.get(0);
                String bestOwner = segments.get(best.seg).owner();
                int rivals = 0;
                for (int i = 1; i < list.size() && rivals < 3; i++) {
                    Pair p2 = list.get(i);
                    String owner = segments.get(p2.seg).owner();
                    if (owner.equals(bestOwner)) {
                        continue;
                    }
                    if (p2.sim() >= best.sim() - RIVAL_GAP && p2.sim() >= RIVAL_MIN) {
                        sb.append('\t').append(owner).append('@')
                                .append(String.format(Locale.ROOT, "%.2f", p2.sim()));
                        rivals++;
                    }
                }
            }
            regionRows.add(sb.toString());
        }
        return totalEvents == 0 ? 0 : (double) assignedEvents / totalEvents;
    }

    /** The report-only verdict of one region over its evidence pairs. */
    private static String verdictOf(Region region, List<Pair> pairs, List<Seg> segments,
                                    List<DonorMethod> methods) {
        if (pairs.isEmpty()) {
            return "NONE";
        }
        Pair best = pairs.get(0);
        String bestOwner = segments.get(best.seg).owner();
        for (int i = 1; i < pairs.size(); i++) {
            Pair p = pairs.get(i);
            String owner = segments.get(p.seg).owner();
            if (owner.equals(bestOwner)) {
                continue;
            }
            if (p.sim() >= best.sim() - RIVAL_GAP && p.sim() >= RIVAL_MIN) {
                return "AMBIGUOUS";
            }
        }
        if (best.fwd >= DIRECT_F && best.rev >= DIRECT_R) {
            return "DIRECT";
        }
        // the union coverage of the accepted pairs: the donor methods distinct, the region once
        List<Pair> accepted = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (Pair p : pairs) {
            DonorMethod dm = methods.get(segments.get(p.seg).method());
            if (!used.add(dm.methodKey())) {
                continue;
            }
            accepted.add(p);
        }
        double share = (double) unionCovered(accepted) / region.len();
        if (share >= EXPLAIN) {
            return "INLINED";
        }
        return "PARTIAL";
    }

    /** The would-be executable verdict of one class over its assigned pairs. */
    private static String wouldVerdict(List<Region> regions, List<Pair> assigned,
                                       List<DonorMethod> methods, List<Seg> segments,
                                       long totalEvents) {
        if (assigned.isEmpty()) {
            return "NONE";
        }
        long appEvents = 0;
        long libEvents = 0;
        for (Pair p : assigned) {
            DonorMethod dm = methods.get(segments.get(p.seg).method());
            if (dm.app()) {
                appEvents += p.coveredRegion;
            } else {
                libEvents += p.coveredRegion;
            }
        }
        if (appEvents > 0) {
            return "APP";
        }
        if (totalEvents > 0 && libEvents >= CLASS_LIB_SHARE * totalEvents) {
            return "LIBRARY";
        }
        if (totalEvents > 0 && (appEvents + libEvents) >= CLASS_MIXED_MIN * totalEvents) {
            return "MIXED";
        }
        return "NONE";
    }

    /** Whether one of the top-k candidate names stands among the truth contributors. */
    private static int recallFlag(String[] topClasses, int k, MatchTruth.ClassTruth t) {
        if (t == null || t.completeness() == MatchTruth.Completeness.UNKNOWN) {
            return -1;
        }
        Set<String> contributors = t.contributors();
        for (int i = 0; i < k; i++) {
            if (contributors.contains(topClasses[i])) {
                return 1;
            }
        }
        return 0;
    }

    // ------------------------------------------------------------------- the reports

    private void write(Options o) throws java.io.IOException {
        Files.createDirectories(o.out);
        StringBuilder m = new StringBuilder();
        for (String line : metrics) {
            m.append(line).append('\n');
        }
        Files.writeString(o.out.resolve("metrics.txt"), m.toString(), StandardCharsets.UTF_8);
        StringBuilder r = new StringBuilder("pool\tobf\tmethod\tregion\tevents\tverdict\t"
                + "donor\tdonorMethod\tdonorArtifact\tdonorKind\tfwd\trev\trivals\n");
        for (String row : regionRows) {
            r.append(row).append('\n');
        }
        Files.writeString(o.out.resolve("regions.tsv"), r.toString(), StandardCharsets.UTF_8);
        StringBuilder c = new StringBuilder("pool\tobf\ttruthKind\tcompleteness\tregions\tevents\t"
                + "coverage\twouldVerdict\tcandidates\trecallFlags\n");
        for (String row : classRows) {
            c.append(row).append('\n');
        }
        Files.writeString(o.out.resolve("classes.tsv"), c.toString(), StandardCharsets.UTF_8);
        System.out.print(m);
    }

    // ------------------------------------------------------------- the reads of the pool

    private static String utf8(List<ConstantPoolItem> cp, int idx) {
        int i = idx & 0xFFFF;
        if (i == 0 || i > cp.size()) {
            return null;
        }
        ConstantPoolItem it = cp.get(i - 1);
        return it instanceof Utf8Info u ? u.getBytesStr() : null;
    }

    private static String className(List<ConstantPoolItem> cp, int idx) {
        int i = idx & 0xFFFF;
        if (i == 0 || i > cp.size() || !(cp.get(i - 1) instanceof ClassInfo ci)) {
            return null;
        }
        return utf8(cp, ci.getNameIndex());
    }

    private static int u2(byte[] code, int offset) {
        return ((code[offset] & 0xFF) << 8) | (code[offset + 1] & 0xFF);
    }
}
