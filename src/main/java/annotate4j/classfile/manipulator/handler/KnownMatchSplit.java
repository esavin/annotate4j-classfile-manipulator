package annotate4j.classfile.manipulator.handler;

import annotate4j.classfile.manipulator.match.MatchResult;
import annotate4j.classfile.manipulator.space.ClassFileEntry;
import annotate4j.classfile.manipulator.space.ClassSpace;
import annotate4j.classfile.manipulator.space.EntryJarWriter;
import annotate4j.classfile.manipulator.space.JarWriter;
import annotate4j.classfile.manipulator.space.StoredEntry;
import annotate4j.core.bin.dump.exceptions.FieldWriteException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The split of the known class match (stage 5, task 5.3; the plan 4.7, «Разделение»):
 * the two parts {@code library.jar} and {@code rest.jar} in the directory {@code
 * --split} named, written by the filtered writer ({@link EntryJarWriter}) over the
 * stored entries of the space — not over rebuilt spaces, which would lose the original
 * bytes, the paths and the resources.
 *
 * <p><b>The routing.</b> The classes go by the <b>executable</b> verdicts of the match
 * rows: a row with the verdict {@code LIBRARY} — its every class file, the
 * multi-release versions with their base — to {@code library.jar}; every other verdict
 * ({@code APP}, {@code MIXED}, {@code UNKNOWN}, {@code LIKELY_LIBRARY}) to {@code
 * rest.jar}. Every non-class entry — the resources, the manifest, the directory
 * entries — goes to {@code rest.jar}; the signature entries go to <b>neither</b> part,
 * unconditionally: the parts are incomplete jars, and a signature over an incomplete
 * jar is a lie. A class is never separated from its own versions: the family is
 * addressed by the binary name of the class, so the versioned files follow their base.
 *
 * <p><b>The addressing.</b> When the run renamed before the split, the class of an
 * entry answers to its <b>new</b> name, and the verdicts are keyed by the obfuscated
 * name of the input row — the caller hands the applied map «new → obf» in, and the
 * counters of the parts are the verdicts of the input rows while the bytes are the
 * renamed ones. Without a rename the parts are addressed by the input names directly.
 *
 * <p>The parts are written as they stand and are not self-contained: no rename oracle
 * is applied to them, and the run never merges them back. Both parts are written even
 * when empty — an empty jar. The publication of a part is the built-in move of the
 * writer: a temporary file next to the part, moved into place when complete (the
 * reading 9 of the stage file — the rename oracles are not applied to the parts, their
 * atomicity is the writer's own protection).
 *
 * @author Eugene Savin
 */
final class KnownMatchSplit {

    /** The name of the library part, fixed by the plan. */
    static final String LIBRARY_JAR = "library.jar";
    /** The name of the rest part, fixed by the plan. */
    static final String REST_JAR = "rest.jar";

    /** What one split produced: the summary lines and the failures of the writes. */
    record Outcome(List<String> summary, List<String> failures) {
    }

    private KnownMatchSplit() {
    }

    /**
     * Splits the space of the run into the two parts of the plan.
     *
     * @param space    the space of the run — the renamed one when a rename ran before
     * @param result   the outcome of the match: the verdicts by the obfuscated name
     * @param newToObf the applied map «new → obf»; empty without a rename
     * @param directory the directory of the parts, created when missing
     * @return the summary lines and the failures; a failed part write is a failure, the
     *     other part is still written
     */
    static Outcome split(ClassSpace space, MatchResult result, Map<String, String> newToObf,
                         Path directory) throws IOException {
        Map<String, MatchResult.Verdict> verdicts = new TreeMap<>();
        for (MatchResult.ClassMatch match : result.classes().values()) {
            verdicts.put(match.obf(), match.verdict());
        }
        List<StoredEntry> library = new ArrayList<>();
        List<StoredEntry> rest = new ArrayList<>();
        List<MatchResult.Verdict> libraryVerdicts = new ArrayList<>();
        List<MatchResult.Verdict> restVerdicts = new ArrayList<>();
        for (StoredEntry entry : space.entries()) {
            if (JarWriter.isSignatureFile(entry.outputPath())) {
                continue;   // the signature of an incomplete jar is carried into no part
            }
            if (!(entry instanceof ClassFileEntry file)) {
                rest.add(entry);    // the resources, the manifest, the directory entries
                continue;
            }
            String obf = newToObf.getOrDefault(file.binaryName(), file.binaryName());
            MatchResult.Verdict verdict = verdicts.get(obf);
            if (verdict == MatchResult.Verdict.LIBRARY) {
                library.add(entry);
                libraryVerdicts.add(verdict);
            } else {
                rest.add(entry);
                if (verdict != null) {
                    restVerdicts.add(verdict);
                }
            }
        }
        Files.createDirectories(directory);
        List<String> failures = new ArrayList<>();
        writePart(failures, directory.resolve(LIBRARY_JAR), library);
        writePart(failures, directory.resolve(REST_JAR), rest);
        List<String> summary = new ArrayList<>();
        summary.add("split: library " + library.size() + " entries / " + countClasses(library)
                + " classes, rest " + rest.size() + " entries / " + countClasses(rest) + " classes");
        summary.add(censusLine(libraryVerdicts, restVerdicts));
        return new Outcome(summary, failures);
    }

    /** Writes one part; a failure is recorded and the split goes on with the other part. */
    private static void writePart(List<String> failures, Path part, List<StoredEntry> entries) {
        try {
            new EntryJarWriter(entries).write(part);
        } catch (IOException | FieldWriteException | RuntimeException failure) {
            failures.add("the part " + part + " cannot be written: " + failure);
        }
    }

    /** The class file entries of a part — what the classes counter of the summary counts. */
    private static int countClasses(List<StoredEntry> entries) {
        int classes = 0;
        for (StoredEntry entry : entries) {
            if (entry.isClassFile()) {
                classes++;
            }
        }
        return classes;
    }

    /**
     * The census of the verdicts of the parts, on its own line under the counters: the
     * fixed order of the verdicts, only the non-zero counts. A class without a match
     * row (a module descriptor of the input) lands in the rest part and is counted
     * nowhere in the census.
     */
    private static String censusLine(List<MatchResult.Verdict> libraryVerdicts,
                                     List<MatchResult.Verdict> restVerdicts) {
        StringBuilder line = new StringBuilder("split verdicts: library");
        appendCensus(line, libraryVerdicts);
        line.append("; rest");
        appendCensus(line, restVerdicts);
        return line.toString();
    }

    private static void appendCensus(StringBuilder line, List<MatchResult.Verdict> verdicts) {
        for (MatchResult.Verdict verdict : List.of(MatchResult.Verdict.LIBRARY,
                MatchResult.Verdict.APP, MatchResult.Verdict.MIXED, MatchResult.Verdict.UNKNOWN,
                MatchResult.Verdict.LIKELY_LIBRARY)) {
            long count = verdicts.stream().filter(v -> v == verdict).count();
            if (count > 0) {
                line.append(' ').append(verdict).append(' ').append(count);
            }
        }
    }
}
