package annotate4j.classfile.manipulator.match;

import annotate4j.classfile.loader.EntrySizeSupportLoader;
import annotate4j.classfile.structure.ClassFile;
import annotate4j.classfile.structure.constantpool.ClassInfo;
import annotate4j.classfile.structure.constantpool.ConstantPoolItem;
import annotate4j.classfile.structure.constantpool.Utf8Info;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.stream.Stream;

/**
 * The typed base of the match bench (stage 3, task 3.1): the known classes of the
 * libraries and of the application, read straight through the model of the class files —
 * never through a {@code ClassSpace}, which forbids two classes with one binary name
 * ({@code ClassSpaceException}), while a repeat of a name between the versions of the
 * base is the norm, not the error. One binary name holds a <em>list</em> of variants —
 * one variant per physical class file per artifact — because one library often stands in
 * the base in several versions and each explains a class of the input in its own way.
 *
 * <p><strong>The sources.</strong> {@link Builder#addLibrary(Path)} adds a LIBRARY source
 * (the CLI reads it from {@code --known}), {@link Builder#addApplication(Path)} an APP
 * one ({@code --known-app}). A source is a jar or a zip, a directory of jars (loose
 * {@code .class} files of the walk are read too), an {@code .aar} — read through its
 * {@code classes.jar}, which is extracted into a temporary file and deleted after the
 * read — or a single {@code .class} file. Every artifact is read once, with its own walk:
 * {@code JarFile} for the archives, {@code Files.walk} for a directory. The name of a
 * class comes out of {@code this_class} of the model, never out of the path the entry
 * sits under — the application jar of the bench keeps its classes under
 * {@code .../classes/} prefixes a name read from the path would carry into the base.
 * A module descriptor is no class of the base and is skipped.
 *
 * <p><strong>The variants and the conflicts.</strong> The variants of one name are kept
 * in the order they were read; a {@code META-INF/versions/N} file is a variant of its
 * own with the version recorded. A class repeated inside one artifact — the artifact was
 * handed over twice, or carries foreign classes — is a
 * {@link #DUPLICATE_CLASS} diagnostic, both reads stay. A name that stands in both a
 * LIBRARY and an APP source is a {@link #KIND_CONFLICT} diagnostic counted in
 * {@link #kindConflicts()} and listed in {@link #kindConflictNames()} — the index never
 * throws over it. An {@code .aar} without {@code classes.jar} and a class file that
 * cannot be parsed are diagnostics too; the class outside the base is simply absent, and
 * a match for it stays {@code UNKNOWN} — the base does not have to be complete.
 *
 * <p><strong>The document frequencies and the weights.</strong> {@code df} of a token is
 * the number of the variants whose fingerprint holds it; {@code N} is the number of the
 * variants of the whole base ({@link #variantCount()}). The weight of a token is
 * {@code ln(N / df)} — with the explicit {@code df = 0} policy: a token the base never
 * holds is weighed with {@code df} as one ({@code ln(N / max(1, df))}), never with a
 * silent {@code Infinity}. The multiplicity of a token in one class counts into the
 * evidence weight of the variant capped at {@link #CAP} 3. The postings
 * ({@link #postings(String)}) exist for the tokens with {@code df} at most
 * {@link #DF_MAX} 3000 — a wider token names no candidates — and a token with
 * {@code df} at most {@link #RARE_DF} 20 is rare ({@link #rare(String)}). The index file
 * is not built: the base is assembled at every run (the plan decision D10 is a P2), and
 * the build is deterministic — the sources in the order they were added, the walk of a
 * directory sorted, the postings sorted.
 *
 * <p><strong>The relational reads (the stage 4).</strong> In the same pass that reads
 * the fingerprint of a variant the builder reads its {@code ClassRelations} over the
 * whole set of the names of the base, merges them per binary name into the name-level
 * {@link MatchIndexes} ({@link #relationalIndexes()}), and spells the relational tokens
 * {@code F}/{@code B}/{@code BC}/{@code SUB} of every variant through the
 * {@code AnchorResolver} with the identity map of the base — the name of every base
 * class stands for itself. The tokens join the same document frequencies, the same
 * postings and the same weight rule as the local ones (they never collide with them),
 * so their {@code df} is their own; the local weights stay where the stage 3 put them,
 * and {@link KnownVariant#fullWeight()} adds the relational weight to the local one for
 * the candidate side of the relational passes.
 *
 * @author Eugene Savin
 */
public final class KnownIndex {

    /** The widest document frequency a posting exists for (the plan, appendix B). */
    public static final int DF_MAX = 3000;
    /** The widest document frequency a token stays rare at. */
    public static final int RARE_DF = 20;
    /** The multiplicity a token counts with in one class (the plan, section 4.3). */
    public static final int CAP = 3;
    /** One binary name stands in both the LIBRARY and the APP sources. */
    public static final String KIND_CONFLICT = "W-KNOWN-KIND-CONFLICT";
    /** One artifact holds the same binary name twice. */
    public static final String DUPLICATE_CLASS = "W-KNOWN-DUPLICATE-CLASS";
    /** An {@code .aar} whose {@code classes.jar} is missing. */
    public static final String AAR_WITHOUT_CLASSES = "W-KNOWN-AAR-NO-CLASSES";
    /** A class file of the base that cannot be read. */
    public static final String UNREADABLE_ENTRY = "W-KNOWN-UNREADABLE-ENTRY";

    /** The flag of a module descriptor: no class of the base, the JVM specification, section 4.1. */
    private static final int ACC_MODULE = 0x8000;
    /** The prefix of a multi-release entry, the version follows in the next path segment. */
    private static final String VERSIONS_PREFIX = "META-INF/versions/";

    /** The kind of the source a variant came from: {@code --known} or {@code --known-app}. */
    public enum SourceKind {
        /** A library of the base: the {@code --known} sources. */
        LIBRARY,
        /** The application itself: the {@code --known-app} sources. */
        APP
    }

    /** One physical class of the base: one version of one name out of one artifact. */
    public static final class KnownVariant implements Comparable<KnownVariant> {

        private final String name;
        private final SourceKind kind;
        private final Path artifact;
        private final String origin;
        private final int version;
        private final Fingerprint fingerprint;
        private final double weight;
        private final int sequence;
        private final ClassRelations relations;
        private final List<String> relationalTokens;
        private final double relationalWeight;

        KnownVariant(String name, SourceKind kind, Path artifact, String origin, int version,
                     Fingerprint fingerprint, double weight, int sequence) {
            this(name, kind, artifact, origin, version, fingerprint, weight, sequence,
                    null, List.of(), 0.0);
        }

        KnownVariant(String name, SourceKind kind, Path artifact, String origin, int version,
                     Fingerprint fingerprint, double weight, int sequence,
                     ClassRelations relations, List<String> relationalTokens,
                     double relationalWeight) {
            this.name = name;
            this.kind = kind;
            this.artifact = artifact;
            this.origin = origin;
            this.version = version;
            this.fingerprint = fingerprint;
            this.weight = weight;
            this.sequence = sequence;
            this.relations = relations;
            this.relationalTokens = relationalTokens;
            this.relationalWeight = relationalWeight;
        }

        /**
         * The relational read of the variant (the stage 4): the internal supertypes, the
         * creating/casting class references and the member references with the owners of
         * the base — the facts the local tokens never spell, read in the same pass as the
         * fingerprint, over the whole set of the names of the base.
         */
        public ClassRelations relations() {
            return relations;
        }

        /**
         * The relational tokens of the variant (the stage 4): the {@code F}/{@code B}/
         * {@code BC}/{@code SUB} tokens the {@code AnchorResolver} spells with the
         * identity map of the base — the name of every base class stands for itself —
         * sorted, a repeated one repeated. The multiplicity counts into
         * {@link #relationalWeight()} capped at {@link #CAP}, like the local tokens do.
         */
        public List<String> relationalTokens() {
            return relationalTokens;
        }

        /**
         * The weight of the relational tokens of the variant: every distinct token
         * counted with its multiplicity capped at {@link #CAP} and weighed by
         * {@link #weight(String)} — the same rule the local weight follows.
         */
        public double relationalWeight() {
            return relationalWeight;
        }

        /**
         * The whole weight of the variant: the local weight plus the relational one —
         * the denominator of the precision once the relational tokens join the
         * candidate side (the pass 2 and on).
         */
        public double fullWeight() {
            return weight + relationalWeight;
        }

        /** The binary name, slash form, as {@code this_class} spells it. */
        public String name() {
            return name;
        }

        /** The kind of the source: LIBRARY or APP. */
        public SourceKind kind() {
            return kind;
        }

        /** The artifact the variant was read from. */
        public Path artifact() {
            return artifact;
        }

        /** The file name of the artifact, as the report spells the origin. */
        public String origin() {
            return origin;
        }

        /** The multi-release version: 0 for a base file, {@code N} for {@code META-INF/versions/N}. */
        public int version() {
            return version;
        }

        /** The fingerprint of the variant. */
        public Fingerprint fingerprint() {
            return fingerprint;
        }

        /**
         * The evidence weight of the variant: every distinct token counted with its
         * multiplicity capped at {@link #CAP} and weighed by {@link #weight(String)}.
         */
        public double weight() {
            return weight;
        }

        /** The deterministic order of the postings and of the reports: name, origin, version, read order. */
        @Override
        public int compareTo(KnownVariant other) {
            int by = name.compareTo(other.name);
            if (by != 0) {
                return by;
            }
            by = origin.compareTo(other.origin);
            if (by != 0) {
                return by;
            }
            by = Integer.compare(version, other.version);
            if (by != 0) {
                return by;
            }
            return Integer.compare(sequence, other.sequence);
        }

        @Override
        public String toString() {
            return name + " (" + origin + (version == 0 ? "" : " v" + version) + ", " + kind + ")";
        }
    }

    /** One diagnostic of the base: a code and a message, never an exception. */
    public static final class Diagnostic {

        private final String code;
        private final String message;

        Diagnostic(String code, String message) {
            this.code = code;
            this.message = message;
        }

        /** The code, for example {@code W-KNOWN-KIND-CONFLICT}. */
        public String code() {
            return code;
        }

        /** What the base read and what it made of it. */
        public String message() {
            return message;
        }

        @Override
        public String toString() {
            return code + ": " + message;
        }
    }

    /** The builder of the index: the typed sources go in, the built base comes out. */
    public static final class Builder {

        private final List<Source> sources = new ArrayList<>();
        private Fingerprinter fingerprinter = new Fingerprinter();

        /** A builder without sources: the base comes out empty. */
        public Builder() {
        }

        /**
         * Adds a LIBRARY source: a jar, a zip, a directory, an {@code .aar} or a
         * {@code .class} file. The sources are read in the order they were added.
         *
         * @param source the path of the source
         * @return this builder
         */
        public Builder addLibrary(Path source) {
            sources.add(new Source(source, SourceKind.LIBRARY));
            return this;
        }

        /** Adds an APP source: the same shapes as {@link #addLibrary(Path)}. */
        public Builder addApplication(Path source) {
            sources.add(new Source(source, SourceKind.APP));
            return this;
        }

        /**
         * Sets the fingerprinter the base is read with — the platform names parameter
         * included, so the {@code D} tokens of the base keep the same method names the
         * fingerprints of the input keep. The default is a fingerprinter without
         * platform names.
         *
         * @param fingerprinter the fingerprinter of every class of the base
         * @return this builder
         */
        public Builder fingerprinter(Fingerprinter fingerprinter) {
            this.fingerprinter = Objects.requireNonNull(fingerprinter, "fingerprinter");
            return this;
        }

        /**
         * Reads every source once — one walk per artifact — and builds the base: the
         * fingerprints over the whole set of the names of the base, the document
         * frequencies, the weights and the postings.
         *
         * @return the immutable index
         * @throws IOException when a source does not exist or an archive cannot be opened
         */
        public KnownIndex build() throws IOException {
            Read read = new Read();
            for (Source source : sources) {
                readSource(source, read);
            }
            return freeze(read, fingerprinter);
        }
    }

    /** One added source: the path and the kind it carries. */
    private record Source(Path path, SourceKind kind) {
    }

    /** One raw class read: its facts and the model, dropped as soon as the fingerprint stands. */
    private static final class Raw {
        final String name;
        final SourceKind kind;
        final Path artifact;
        final String origin;
        final int version;
        final int sequence;
        ClassFile model;

        Raw(String name, SourceKind kind, Path artifact, String origin, int version, int sequence,
            ClassFile model) {
            this.name = name;
            this.kind = kind;
            this.artifact = artifact;
            this.origin = origin;
            this.version = version;
            this.sequence = sequence;
            this.model = model;
        }
    }

    /** Everything one build collects before the index is frozen. */
    private static final class Read {
        final List<Raw> raws = new ArrayList<>();
        final Set<String> universe = new TreeSet<>();
        final List<Diagnostic> diagnostics = new ArrayList<>();
    }

    private final Map<String, List<KnownVariant>> byName;
    private final List<KnownVariant> variants;
    private final Map<String, Integer> df;
    private final Map<String, List<KnownVariant>> postings;
    private final List<String> kindConflictNames;
    private final List<Diagnostic> diagnostics;
    private final Fingerprinter fingerprinter;
    private final MatchIndexes relationalIndexes;

    private KnownIndex(Map<String, List<KnownVariant>> byName, List<KnownVariant> variants,
                       Map<String, Integer> df, Map<String, List<KnownVariant>> postings,
                       List<String> kindConflictNames, List<Diagnostic> diagnostics,
                       Fingerprinter fingerprinter, MatchIndexes relationalIndexes) {
        this.byName = byName;
        this.variants = variants;
        this.df = df;
        this.postings = postings;
        this.kindConflictNames = kindConflictNames;
        this.diagnostics = diagnostics;
        this.fingerprinter = fingerprinter;
        this.relationalIndexes = relationalIndexes;
    }

    /** Every binary name of the base, sorted. */
    public Set<String> names() {
        return Collections.unmodifiableSet(byName.keySet());
    }

    /** The variants of one name, in the order they were read; empty outside the base. */
    public List<KnownVariant> variants(String name) {
        List<KnownVariant> found = byName.get(name);
        return found == null ? List.of() : found;
    }

    /** The number of the binary names of the base. */
    public int classCount() {
        return byName.size();
    }

    /** N: the number of the variants of the base, the denominator of every weight. */
    public int variantCount() {
        return variants.size();
    }

    /**
     * The document frequency of the token: in how many variants of the base it stands.
     * Zero for a token the base does not hold at all.
     *
     * @param token the token, with its type prefix
     * @return the number of the variants holding the token
     */
    public int documentFrequency(String token) {
        return df.getOrDefault(token, 0);
    }

    /**
     * The weight of the token: {@code ln(N / df)} with the explicit {@code df = 0}
     * policy — a token the base never holds is weighed with {@code df} as one, so the
     * weight of the rarest evidence is {@code ln(N)} and never a silent
     * {@code Infinity}. An empty base weighs every token zero.
     *
     * @param token the token, with its type prefix
     * @return the natural-log weight
     */
    public double weight(String token) {
        return weightOf(token, df, variants.size());
    }

    /** Whether the token is rare: its document frequency is at most {@link #RARE_DF}. */
    public boolean rare(String token) {
        return documentFrequency(token) <= RARE_DF;
    }

    /**
     * The variants the postings name for the token: every variant whose fingerprint
     * holds it, sorted by name, origin, version and read order. Empty for a token whose
     * {@code df} exceeds {@link #DF_MAX} — a token too common in the base names no
     * candidates — and for a token outside the base.
     *
     * @param token the token, with its type prefix
     * @return the unmodifiable list of the variants
     */
    public List<KnownVariant> postings(String token) {
        List<KnownVariant> found = postings.get(token);
        return found == null ? List.of() : found;
    }

    /** How many names stand in both kinds: the count of the kind conflicts. */
    public int kindConflicts() {
        return kindConflictNames.size();
    }

    /** The names that stand in both kinds, sorted. */
    public List<String> kindConflictNames() {
        return kindConflictNames;
    }

    /** Every diagnostic the build collected, in the order it was collected. */
    public List<Diagnostic> diagnostics() {
        return diagnostics;
    }

    /**
     * The fingerprinter the base was read with: the platform names it holds shape the
     * {@code D} tokens of the base and the member names of the relational tokens — the
     * resolver of the anchors over the input must keep the same set, which is why the
     * matcher reads it here.
     */
    public Fingerprinter fingerprinter() {
        return fingerprinter;
    }

    /**
     * The relational indexes of the base (the stage 4): the owner → referencers, class →
     * creators/casters and supertype → subtypes indexes over the whole set of the names
     * of the base, built in the same run that reads the base. The relational tokens of
     * the variants stand on the variants themselves; these indexes answer the name-level
     * questions of the contributor analysis.
     */
    public MatchIndexes relationalIndexes() {
        return relationalIndexes;
    }

    // ------------------------------------------------------------------ the reading

    private static void readSource(Source source, Read read) throws IOException {
        Path path = source.path();
        if (!Files.exists(path)) {
            throw new IOException("the " + source.kind() + " source " + path + " does not exist");
        }
        if (Files.isDirectory(path)) {
            readDirectory(path, source.kind(), read);
            return;
        }
        readArtifact(path, source.kind(), read);
    }

    /** One walk of a directory: every jar, zip, .aar and loose .class file, sorted. */
    private static void readDirectory(Path directory, SourceKind kind, Read read) throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(directory)) {
            files = walk.filter(Files::isRegularFile).sorted().toList();
        }
        for (Path file : files) {
            String lower = file.getFileName().toString().toLowerCase();
            if (lower.endsWith(".jar") || lower.endsWith(".zip") || lower.endsWith(".aar")
                    || lower.endsWith(".class")) {
                readArtifact(file, kind, read);
            }
        }
    }

    /** One artifact of any shape: the extension decides how it is read. */
    private static void readArtifact(Path file, SourceKind kind, Read read) throws IOException {
        String lower = file.getFileName().toString().toLowerCase();
        if (lower.endsWith(".aar")) {
            readAar(file, kind, read);
        } else if (lower.endsWith(".class")) {
            readSingleClass(file, kind, read);
        } else {
            readJar(file, file, kind, read);
        }
    }

    /** One jar or zip: every {@code .class} entry read once, in the order the archive holds it. */
    private static void readJar(Path artifact, Path archive, SourceKind kind, Read read) throws IOException {
        try (JarFile jar = new JarFile(archive.toFile())) {
            Set<String> seen = new HashSet<>();
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (entry.isDirectory() || !entry.getName().endsWith(".class")) {
                    continue;
                }
                byte[] bytes;
                try (InputStream in = jar.getInputStream(entry)) {
                    bytes = in.readAllBytes();
                } catch (IOException e) {
                    read.diagnostics.add(new Diagnostic(UNREADABLE_ENTRY,
                            archive + " entry " + entry.getName() + " cannot be read: " + e.getMessage()));
                    continue;
                }
                addClass(bytes, artifact, archive.getFileName().toString(),
                        versionOf(entry.getName()), kind, seen, read);
            }
        } catch (IOException e) {
            throw new IOException("the jar " + archive + " cannot be read: " + e.getMessage(), e);
        }
    }

    /** One {@code .aar}: the {@code classes.jar} extracted, read, and deleted again. */
    private static void readAar(Path aar, SourceKind kind, Read read) throws IOException {
        try (ZipFile zip = new ZipFile(aar.toFile())) {
            ZipEntry classes = zip.getEntry("classes.jar");
            if (classes == null) {
                read.diagnostics.add(new Diagnostic(AAR_WITHOUT_CLASSES,
                        aar + " holds no classes.jar: the base reads nothing from it"));
                return;
            }
            Path temp = Files.createTempDirectory("known-index").resolve("classes.jar");
            try {
                try (InputStream in = zip.getInputStream(classes)) {
                    Files.copy(in, temp);
                }
                readJar(aar, temp, kind, read);
            } finally {
                Files.deleteIfExists(temp);
                Files.deleteIfExists(temp.getParent());
            }
        } catch (IOException e) {
            throw new IOException("the .aar " + aar + " cannot be read: " + e.getMessage(), e);
        }
    }

    /** One loose {@code .class} file: its own artifact of one class. */
    private static void readSingleClass(Path file, SourceKind kind, Read read) throws IOException {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (IOException e) {
            throw new IOException("the class file " + file + " cannot be read: " + e.getMessage(), e);
        }
        addClass(bytes, file, file.getFileName().toString(), 0, kind, new HashSet<>(), read);
    }

    /**
     * Parses one class file and adds it to the read: the name out of {@code this_class},
     * the multi-release version from the entry path, the repeats of one name inside one
     * artifact diagnosed. A file the model cannot parse and a file that names no class
     * are diagnostics, not failures.
     */
    private static void addClass(byte[] bytes, Path artifact, String origin, int version,
                                 SourceKind kind, Set<String> seen, Read read) {
        ClassFile model;
        try {
            model = (ClassFile) new EntrySizeSupportLoader(new ByteArrayInputStream(bytes)).load();
        } catch (Exception e) {
            read.diagnostics.add(new Diagnostic(UNREADABLE_ENTRY,
                    origin + ": a class file cannot be read: " + e.getMessage()));
            return;
        }
        if ((model.getAccessFlag() & 0xFFFF & ACC_MODULE) != 0) {
            return;                                    // module-info: no class of the base
        }
        String name = thisClassName(model);
        if (name == null) {
            read.diagnostics.add(new Diagnostic(UNREADABLE_ENTRY,
                    origin + ": a class file names no class in this_class"));
            return;
        }
        if (!seen.add(name)) {
            read.diagnostics.add(new Diagnostic(DUPLICATE_CLASS,
                    origin + " holds the class " + name + " again: the artifact was handed"
                            + " over twice or carries foreign classes"));
        }
        read.universe.add(name);
        read.raws.add(new Raw(name, kind, artifact, origin, version, read.raws.size(), model));
    }

    /** The multi-release version an entry path carries: {@code N} or 0 for a base file. */
    private static int versionOf(String entryName) {
        if (!entryName.startsWith(VERSIONS_PREFIX)) {
            return 0;
        }
        String rest = entryName.substring(VERSIONS_PREFIX.length());
        int slash = rest.indexOf('/');
        if (slash <= 0) {
            return 0;
        }
        try {
            return Integer.parseInt(rest.substring(0, slash));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The binary name, slash form, the {@code this_class} of the model spells, or {@code null}. */
    private static String thisClassName(ClassFile file) {
        List<ConstantPoolItem> pool = file.getConstantPoolList();
        int index = file.getThisClassIndex() & 0xFFFF;
        if (pool == null || index < 1 || index > pool.size()) {
            return null;
        }
        ConstantPoolItem item = pool.get(index - 1);
        if (!(item instanceof ClassInfo info)) {
            return null;
        }
        int nameIndex = info.getNameIndex() & 0xFFFF;
        if (nameIndex < 1 || nameIndex > pool.size()) {
            return null;
        }
        ConstantPoolItem text = pool.get(nameIndex - 1);
        return text instanceof Utf8Info utf8 ? utf8.getBytesStr() : null;
    }

    // ------------------------------------------------------------------ the freezing

    /**
     * Reads every class of the base three times over: the fingerprints <em>and</em> the
     * relational reads over the whole set of the names of the base (the models dropped
     * as soon as both stand), then the relational tokens of every variant through the
     * {@code AnchorResolver} with the identity map of the base, then the weights and the
     * postings over the local and the relational tokens together. The relational tokens
     * join the same document frequencies and the same postings as the local ones — a
     * relational token never collides with a local one ({@code BC}/{@code SUB}/{@code B}
     * spell no local shape, and an anchored {@code F} carries the descriptor shape
     * {@code L*;} a real descriptor never is) — so their {@code df} is their own and the
     * weights of the local tokens stay where the stage 3 put them.
     */
    private static KnownIndex freeze(Read read, Fingerprinter fingerprinter) {
        // pass one: the fingerprints and the relational reads in one walk over the whole
        // universe, the models dropped, the df of the local tokens
        List<KnownVariant> variants = new ArrayList<>(read.raws.size());
        Map<String, Integer> df = new HashMap<>();
        Map<String, List<ClassRelations>> relationsByName = new TreeMap<>();
        for (Raw raw : read.raws) {
            Fingerprinter.Read facts = fingerprinter.read(raw.model, read.universe);
            Fingerprint fingerprint = facts.fingerprint();
            ClassRelations relations = facts.relations();
            raw.model = null;
            variants.add(new KnownVariant(raw.name, raw.kind, raw.artifact, raw.origin,
                    raw.version, fingerprint, 0.0, raw.sequence, relations, List.of(), 0.0));
            relationsByName.computeIfAbsent(raw.name, key -> new ArrayList<>()).add(relations);
            for (String token : new TreeSet<>(fingerprint.tokens())) {
                df.merge(token, 1, Integer::sum);
            }
        }
        // the relational tokens: the resolver with the identity map of the base — the
        // name of every base class stands for itself; the back links are the name-level
        // facts of the indexes, the own references the read of the variant
        MatchIndexes baseIndexes = MatchIndexes.ofRelations(mergedRelations(relationsByName));
        AnchorResolver resolver = new AnchorResolver(fingerprinter.platformNames());
        Map<String, String> identity = new TreeMap<>();
        for (String name : read.universe) {
            identity.put(name, name);
        }
        Map<String, String> pool = new HashMap<>();
        List<List<String>> relationalByVariant = new ArrayList<>(variants.size());
        for (KnownVariant variant : variants) {
            List<String> tokens = new ArrayList<>(resolver.tokens(variant.name(),
                    variant.relations(), identity, baseIndexes));
            List<String> canonical = new ArrayList<>(tokens.size());
            for (String token : tokens) {
                String pooled = pool.putIfAbsent(token, token);
                canonical.add(pooled == null ? token : pooled);
            }
            for (String token : new TreeSet<>(canonical)) {
                df.merge(token, 1, Integer::sum);
            }
            relationalByVariant.add(List.copyOf(canonical));
        }
        // pass two: the weights, which need the df of the whole base, local and relational
        List<KnownVariant> weighted = new ArrayList<>(variants.size());
        Map<String, List<KnownVariant>> byName = new TreeMap<>();
        for (int i = 0; i < variants.size(); i++) {
            KnownVariant variant = variants.get(i);
            List<String> relational = relationalByVariant.get(i);
            double weight = 0.0;
            Fingerprint fingerprint = variant.fingerprint();
            for (String token : new TreeSet<>(fingerprint.tokens())) {
                weight += Math.min(fingerprint.count(token), CAP) * weightOf(token, df, variants.size());
            }
            double relationalWeight = 0.0;
            for (Map.Entry<String, Integer> token : counts(relational).entrySet()) {
                relationalWeight += Math.min(token.getValue(), CAP)
                        * weightOf(token.getKey(), df, variants.size());
            }
            KnownVariant done = new KnownVariant(variant.name(), variant.kind(), variant.artifact(),
                    variant.origin(), variant.version(), fingerprint, weight, variant.sequence,
                    variant.relations(), relational, relationalWeight);
            weighted.add(done);
            byName.computeIfAbsent(done.name(), key -> new ArrayList<>()).add(done);
        }
        // the postings: token → the variants holding it, the common tokens left out; the
        // local and the relational tokens share one index
        Map<String, List<KnownVariant>> postings = new HashMap<>();
        for (KnownVariant variant : weighted) {
            Set<String> held = new TreeSet<>(variant.fingerprint().tokens());
            held.addAll(variant.relationalTokens());
            for (String token : held) {
                if (df.get(token) <= DF_MAX) {
                    postings.computeIfAbsent(token, key -> new ArrayList<>()).add(variant);
                }
            }
        }
        for (Map.Entry<String, List<KnownVariant>> entry : postings.entrySet()) {
            entry.getValue().sort(KnownVariant::compareTo);
            entry.setValue(Collections.unmodifiableList(entry.getValue()));
        }
        // the kind conflicts: one name in both the LIBRARY and the APP sources
        List<String> conflicts = new ArrayList<>();
        for (Map.Entry<String, List<KnownVariant>> entry : byName.entrySet()) {
            boolean library = false;
            boolean application = false;
            for (KnownVariant variant : entry.getValue()) {
                library |= variant.kind() == SourceKind.LIBRARY;
                application |= variant.kind() == SourceKind.APP;
            }
            if (library && application) {
                conflicts.add(entry.getKey());
                read.diagnostics.add(new Diagnostic(KIND_CONFLICT,
                        "the class " + entry.getKey() + " stands in both the LIBRARY and the"
                                + " APP sources: " + origins(entry.getValue())));
            }
        }
        Map<String, List<KnownVariant>> frozenNames = new TreeMap<>();
        byName.forEach((name, list) -> frozenNames.put(name, Collections.unmodifiableList(list)));
        return new KnownIndex(Collections.unmodifiableMap(frozenNames),
                Collections.unmodifiableList(weighted),
                Collections.unmodifiableMap(df),
                Collections.unmodifiableMap(postings),
                Collections.unmodifiableList(conflicts),
                Collections.unmodifiableList(read.diagnostics),
                fingerprinter, baseIndexes);
    }

    /** The relations of one name merged over its variants, in the order they were read. */
    private static Map<String, ClassRelations> mergedRelations(
            Map<String, List<ClassRelations>> relationsByName) {
        Map<String, ClassRelations> out = new TreeMap<>();
        for (Map.Entry<String, List<ClassRelations>> entry : relationsByName.entrySet()) {
            List<String> supertypes = new ArrayList<>();
            List<ClassRelations.ClassRef> classRefs = new ArrayList<>();
            List<ClassRelations.MemberRef> memberRefs = new ArrayList<>();
            for (ClassRelations read : entry.getValue()) {
                supertypes.addAll(read.internalSupertypes());
                classRefs.addAll(read.classRefs());
                memberRefs.addAll(read.memberRefs());
            }
            out.put(entry.getKey(), new ClassRelations(supertypes, classRefs, memberRefs));
        }
        return out;
    }

    /** The counted form of a token list: every distinct token with its multiplicity. */
    private static Map<String, Integer> counts(List<String> tokens) {
        Map<String, Integer> counts = new TreeMap<>();
        for (String token : tokens) {
            counts.merge(token, 1, Integer::sum);
        }
        return counts;
    }

    /** The weight of a token over the counted df: ln(N / max(1, df)) — the df=0 policy. */
    private static double weightOf(String token, Map<String, Integer> df, int n) {
        if (n == 0) {
            return 0.0;
        }
        return Math.log((double) n / Math.max(1, df.getOrDefault(token, 0)));
    }

    /** The origins of the variants of one name, as the conflict diagnostics spell them. */
    private static String origins(List<KnownVariant> variants) {
        StringBuilder out = new StringBuilder();
        for (KnownVariant variant : variants) {
            if (out.length() > 0) {
                out.append(", ");
            }
            out.append(variant.origin());
        }
        return out.toString();
    }
}
