package annotate4j.classfile.manipulator.handler;

import annotate4j.classfile.dump.EntrySizeDumpBuilder;
import annotate4j.classfile.manipulator.link.ExternalDeclarationProvider;
import annotate4j.classfile.manipulator.link.LinkSnapshot;
import annotate4j.classfile.manipulator.link.Linker;
import annotate4j.classfile.manipulator.match.MatchResult;
import annotate4j.classfile.manipulator.rename.RenameOptions;
import annotate4j.classfile.manipulator.rename.RenameOracles;
import annotate4j.classfile.manipulator.rename.RenameProblem;
import annotate4j.classfile.manipulator.rename.RenameReport;
import annotate4j.classfile.manipulator.rename.Renamer;
import annotate4j.classfile.manipulator.space.ClassFileEntry;
import annotate4j.classfile.manipulator.space.ClassSpace;
import annotate4j.classfile.manipulator.space.JarWriteReport;
import annotate4j.classfile.manipulator.space.StoredEntry;
import annotate4j.core.bin.dump.exceptions.FieldWriteException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The apply pipeline of the known-class match (stage 5, task 5.1): the requests the
 * verdicts of the matcher turn into, the deterministic discard of what the
 * {@link Renamer} refuses, the write of the jar into a staging file next to the
 * destination and the post-check over the jar read again — the destination is
 * published only when every oracle stays green. The pipeline reads the outcome of the
 * {@link Matcher} through {@link MatchResult} and works through the classes of the
 * model and the mechanism of the {@code rename} package; it never touches bytes by
 * hand.
 *
 * <p><b>The requests.</b> Only the rows with a proven primary and a name ask for a
 * rename: the first element of {@code names()} is the new name (a row that already
 * carries its own name — a pass 0 anchor of an unrenamed class — is reported as
 * already named). The twins of the decision D7 join in the task 5.2. Everything goes
 * through <b>one</b> {@link Renamer} at the end — the one whose {@code check()} is
 * green, whose {@code expectedState()} is taken before {@code apply()}.
 *
 * <p><b>The discard.</b> A {@link Renamer} cannot drop requests and clears its state
 * after {@code apply()}, so every subset is checked by a new {@link Renamer}: the
 * whole set first; when the check has errors, the suspects are addressed by the
 * heuristics over the locations of the problems — the location that is a new name of a
 * request addresses that request, the location that names a file addresses the request
 * for that file — and every suspect is checked alone; the ones that fail alone are
 * refused with their own codes. When the suspects pass alone, every remaining request
 * is checked alone; when still nothing can be blamed, the set is divided
 * deterministically in halves by the sorted binary names and the halves are settled
 * the same way. The budget of the discard is {@code 8 × |requests| + 64} substantive
 * checks; when it runs out, the unsuccessful remainder is refused as a whole with the
 * codes of the last report. No minimality is promised. Two sets that are green alone
 * and red together are refused as a whole: a cross-interaction the isolation cannot
 * blame on one request is not something v1 promises to minimize.
 *
 * <p><b>The write and the post-check.</b> The baseline of the validator is taken
 * before the application; the expected state of the references comes from the same
 * {@link Renamer} that applied, before it applied. The jar is written to a sibling
 * {@code .<name>.staging} file, read again, and asked the oracles of a renaming:
 * every entry of the input is present in the output (the renamed class under its new
 * path), the unchanged entries byte for byte by unpacked content, no new validator
 * violations (the strict criterion — the state must equal the baseline with the names
 * written back), no stale types, no references that leave the jar, the class files
 * written again as they were read, and the state of the references the renaming
 * expects. The provider of the external declarations is the same composite the
 * renaming used, never the platform of the running machine alone. The input is not
 * required to be executable, so no initialization check runs. Green — the staging is
 * moved onto the destination; red — the staging is deleted, the destination is not
 * created or replaced.
 *
 * <p>The seam of the tests: {@link Hook} is called after the application and before
 * the write, so a test can break a model and see the post-check refuse the
 * destination. When the run was given {@code --mapping-out}, the applied class
 * renames are written as the mapping file of the standard direction right after the
 * destination is published — the mapping matches the written jar, a refused
 * publication writes no mapping.
 *
 * @author Eugene Savin
 */
final class KnownMatchApply {

    /** The seam of the tests: what happens after the renaming was applied, before the write. */
    interface Hook {

        /** Called after the renaming of the kept requests was applied, before the jar is written. */
        default void afterApply(ClassSpace space, Map<String, String> applied) {
        }
    }

    /** The rename requests of one run: what to rename, and what is already named. */
    record Requests(Map<String, String> renames, List<String> unchanged) {
    }

    /**
     * The requests of the stage 5 from the outcome of the matcher: only the rows with a
     * proven primary and a name ask for a rename, the new name being the first element
     * of {@code names()} — without a filter by verdict, so an APP verdict with a name
     * from the application base asks as well as a LIBRARY one. A row whose awarded name
     * is its own name (a pass 0 anchor of a class that was never obfuscated) is already
     * named. Contributor rows, merged rows and verdicts without a name give no request.
     * The twins of the decision D7 (the task 5.2) are renamed although their primary
     * decision is UNKNOWN — the decision D7 says «всегда» — and get the honest name:
     * the common prefix of the alternatives of the group and the suffix {@code
     * $$twin<N>}, the true name never handed out, not even when the number of the
     * classes equals the number of the alternatives.
     *
     * @param result the outcome of the matcher
     * @return the requests, the renames sorted by the binary name
     */
    static Requests requests(MatchResult result) {
        Map<String, String> renames = new TreeMap<>();
        List<String> unchanged = new ArrayList<>();
        Map<Integer, List<MatchResult.ClassMatch>> twins = new TreeMap<>();
        for (MatchResult.ClassMatch match : result.classes().values()) {
            if (match.twinGroup() > 0) {
                twins.computeIfAbsent(match.twinGroup(), group -> new ArrayList<>()).add(match);
                continue;
            }
            if (match.names().isEmpty()
                    || match.primaryDecision() != MatchResult.PrimaryDecision.PRIMARY) {
                continue;
            }
            named(renames, unchanged, match.obf(), match.names().get(0));
        }
        for (List<MatchResult.ClassMatch> group : twins.values()) {
            // N follows the sorted order of the obf names of the group, from 1: the
            // classes of the result are iterated in that order already, the sort pins it
            List<String> members = new ArrayList<>();
            for (MatchResult.ClassMatch match : group) {
                members.add(match.obf());
            }
            java.util.Collections.sort(members);
            for (int i = 0; i < members.size(); i++) {
                named(renames, unchanged, members.get(i), twinName(group.get(0).alternatives(), i + 1));
            }
        }
        return new Requests(java.util.Collections.unmodifiableMap(renames),
                List.copyOf(unchanged));
    }

    /** Notes one request: a name that changes nothing is an already-named class. */
    private static void named(Map<String, String> renames, List<String> unchanged, String obf, String name) {
        if (name.equals(obf)) {
            unchanged.add(obf);
        } else {
            renames.put(obf, name);
        }
    }

    /**
     * The honest name of a twin (the decision D7, the task 5.2): the character-wise
     * longest common prefix of the alternatives of the group and the suffix {@code
     * $$twin<N>}. A true candidate is never handed out as the name, not even when the
     * number of the classes equals the number of the alternatives — the prefix stays a
     * prefix and the suffix marks the guess. An empty prefix — the alternatives of
     * different top packages — falls back to the prefix {@code twin} (the reading 4 of
     * the stage file), so the name is {@code twin$$twin<N>}.
     *
     * @param alternatives the alternatives of the band of the group
     * @param n            the number of the member in the sorted order of the group, from 1
     * @return the new binary name
     */
    static String twinName(List<String> alternatives, int n) {
        String prefix = commonPrefix(alternatives);
        return (prefix.isEmpty() ? "twin" : prefix) + "$$twin" + n;
    }

    /** The character-wise longest common prefix of the strings; empty for no strings. */
    private static String commonPrefix(List<String> strings) {
        if (strings.isEmpty()) {
            return "";
        }
        String prefix = strings.get(0);
        for (String string : strings) {
            while (!string.startsWith(prefix)) {
                prefix = prefix.substring(0, prefix.length() - 1);
                if (prefix.isEmpty()) {
                    return "";
                }
            }
        }
        return prefix;
    }

    /** What one run of the pipeline produced: the summary lines and the post-check failures. */
    static final class Outcome {

        private final List<String> summary;
        private final List<String> failures;
        private final boolean published;
        private final Map<String, String> applied;

        Outcome(List<String> summary, List<String> failures, boolean published) {
            this(summary, failures, published, Map.of());
        }

        Outcome(List<String> summary, List<String> failures, boolean published,
                Map<String, String> applied) {
            this.summary = List.copyOf(summary);
            this.failures = List.copyOf(failures);
            this.published = published;
            this.applied = java.util.Collections.unmodifiableMap(new TreeMap<>(applied));
        }

        /** The lines of the summary, without the {@code RESULT:} line. */
        List<String> summary() {
            return summary;
        }

        /** Every line the post-check (or the write) found; empty when the run is green. */
        List<String> failures() {
            return failures;
        }

        /** Whether the destination holds the written jar. */
        boolean published() {
            return published;
        }

        /**
         * The applied class renames of the run — the obfuscated name to the new one —
         * what the mapping out of the task 5.3 spells and what the split addresses the
         * classes by; empty when nothing was renamed.
         */
        Map<String, String> applied() {
            return applied;
        }
    }

    private final ClassSpace space;
    private final Map<String, String> renames;
    private final List<String> unchanged;
    private final Path destination;
    private final Path applyReport;
    /** The mapping out of the task 5.3; {@code null} when the run writes none. */
    private final Path mappingOut;
    /** The composite provider of the run; {@code null} for the platform of the machine. */
    private final ExternalDeclarationProvider externals;
    private Hook hook = new Hook() {
    };

    KnownMatchApply(ClassSpace space, Map<String, String> renames, List<String> unchanged,
                    Path destination, Path applyReport, ExternalDeclarationProvider externals) {
        this(space, renames, unchanged, destination, applyReport, null, externals);
    }

    KnownMatchApply(ClassSpace space, Map<String, String> renames, List<String> unchanged,
                    Path destination, Path applyReport, Path mappingOut,
                    ExternalDeclarationProvider externals) {
        this.space = space;
        this.renames = renames;
        this.unchanged = unchanged;
        this.destination = destination;
        this.applyReport = applyReport;
        this.mappingOut = mappingOut;
        this.externals = externals;
    }

    /** Gives the pipeline its hook; the tests inject their failures with it. */
    KnownMatchApply hook(Hook hook) {
        this.hook = java.util.Objects.requireNonNull(hook, "hook");
        return this;
    }

    /** Runs the pipeline: the discard, the application, the write and the post-check. */
    Outcome run() throws IOException {
        Map<String, String> kept = new TreeMap<>();
        Map<String, List<String>> refused = new TreeMap<>();
        new Settler(kept, refused).settle(new TreeMap<>(renames));

        writeApplyReport(kept, refused);

        List<String> summary = new ArrayList<>();
        summary.add("rename: requested " + (renames.size() + unchanged.size())
                + ", applied " + kept.size() + ", refused " + refused.size());
        if (!unchanged.isEmpty()) {
            summary.add("rename: unchanged " + unchanged.size() + " already named");
        }
        if (!refused.isEmpty()) {
            summary.add("rename refused: " + census(refused));
        }
        List<String> failures = new ArrayList<>();
        boolean published = false;
        if (!kept.isEmpty()) {
            published = write(staged(), kept, failures, summary);
        }
        return new Outcome(summary, failures, published, kept);
    }

    /** The sibling staging file of the destination: {@code .<name>.staging.jar} next to it. */
    private Path staged() {
        // the suffix .jar keeps the staging file a shape the loader reads again for the
        // post-check; the name is still a sibling file the destination never sees
        return destination.resolveSibling("." + destination.getFileName() + ".staging.jar");
    }

    /**
     * Applies the kept requests, writes the staging jar, reads it again and asks the
     * oracles; publishes the destination only when everything stays green.
     */
    private boolean write(Path staging, Map<String, String> kept, List<String> failures,
                          List<String> summary) throws IOException {
        RenameOracles.Baseline baseline = RenameOracles.baseline(space);
        Renamer applying = new Renamer(space, RenameOptions.defaults(), externals);
        for (Map.Entry<String, String> request : kept.entrySet()) {
            applying.renameClass(request.getKey(), request.getValue());
        }
        RenameReport check = applying.check();
        if (check.hasErrors()) {
            // the settler never leaves an erroring set behind; this line is the guard of the invariant
            failures.add("the renaming of the kept requests does not pass the check: " + check);
            return false;
        }
        LinkSnapshot expected = applying.expectedState();
        RenameReport applied = applying.apply();
        hook.afterApply(space, kept);
        for (RenameProblem problem : applied.problems()) {
            if (problem.isError()) {
                failures.add("the application reports an error: " + problem);
            }
        }
        int signatures = 0;
        List<String> removedSignatures = List.of();
        try {
            JarWriteReport written = space.write(staging);
            signatures = written.removedSignatures().size();
            removedSignatures = written.removedSignatures();
        } catch (FieldWriteException | IOException | RuntimeException failure) {
            failures.add("the jar cannot be written: " + failure);
            summary.add("publish: not published (the write failed)");
            return false;
        }
        summary.add("write: " + destination
                + (signatures > 0 ? " (W-SIGNATURES-REMOVED " + signatures + ")" : ""));
        ClassSpace reloaded;
        try {
            reloaded = ClassSpace.load(staging);
        } catch (annotate4j.core.bin.exceptions.FieldReadException | RuntimeException failure) {
            failures.add("the written jar cannot be read again: " + failure);
            Files.deleteIfExists(staging);
            summary.add("publish: not published (post-check failures 1)");
            return false;
        }
        List<String> differences = postCheck(baseline, expected, reloaded, kept,
                removedSignatures, staging);
        if (differences.isEmpty()) {
            moveIntoPlace(staging, destination);
            summary.add("publish: " + destination);
            writeMappingOut(kept);
            return true;
        }
        failures.addAll(differences);
        Files.deleteIfExists(staging);
        summary.add("publish: not published (post-check failures " + differences.size() + ")");
        return false;
    }

    /**
     * The mapping out of the task 5.3: the applied class renames in the R8/ProGuard
     * format of the standard direction {@code restored -> obfuscated:} — the names
     * dotted, the lines sorted by the restored name, UTF-8, no header and no date, no
     * members. Written only after the destination is published, so the mapping always
     * matches the written jar; a run that publishes nothing (the post-check refused the
     * destination, or nothing was applied) writes no mapping.
     */
    private void writeMappingOut(Map<String, String> kept) throws IOException {
        if (mappingOut == null) {
            return;
        }
        List<Map.Entry<String, String>> applied = new ArrayList<>(kept.entrySet());
        applied.sort(Map.Entry.comparingByValue());
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, String> change : applied) {
            text.append(change.getValue().replace('/', '.'))
                    .append(" -> ")
                    .append(change.getKey().replace('/', '.'))
                    .append(":\n");
        }
        Files.writeString(mappingOut, text.toString(), StandardCharsets.UTF_8);
    }

    /** The oracles of a renaming over the jar read again; every found line is a failure. */
    private List<String> postCheck(RenameOracles.Baseline baseline, LinkSnapshot expected,
                                   ClassSpace reloaded, Map<String, String> kept,
                                   List<String> removedSignatures, Path staging) throws IOException {
        List<String> found = new ArrayList<>();
        found.addAll(entryDifferences(staging, removedSignatures));
        Map<String, String> newToOld = new LinkedHashMap<>();
        for (Map.Entry<String, String> request : kept.entrySet()) {
            newToOld.put(request.getValue(), request.getKey());
        }
        // the strict criterion: the state of the validator must equal the baseline with
        // the names written back — new violations and disappeared ones are differences
        // (the back-normalization replaces on the boundaries of a name: design 06, the
        // precedent of the prefix collision of the dataset of 2026-12-13)
        found.addAll(RenameOracles.newViolations(baseline, RenameOracles.state(reloaded, newToOld)));
        found.addAll(RenameOracles.redumpDifferences(reloaded));
        found.addAll(RenameOracles.staleTypes(reloaded, kept));
        found.addAll(RenameOracles.referencesOutside(reloaded, kept));
        Linker linker = externals == null ? new Linker(reloaded) : new Linker(reloaded, externals);
        found.addAll(RenameOracles.postLinkDifferences(expected, linker.snapshot()));
        return found;
    }

    /**
     * The round trip the writer promises: every entry of the input is present in the
     * written jar — the renamed class under its new path, the signatures the writer
     * removed as the only gap — and the unpacked content of every entry is what the
     * space held. The comparison reads the staging jar as a zip file and the space
     * entry by entry, never the compressed bytes.
     */
    private List<String> entryDifferences(Path staging, List<String> removedSignatures) throws IOException {
        Set<String> removed = new HashSet<>(removedSignatures);
        Map<String, byte[]> actual = new TreeMap<>();
        try (ZipFile zip = new ZipFile(staging.toFile())) {
            for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements(); ) {
                ZipEntry entry = entries.nextElement();
                try (var in = zip.getInputStream(entry)) {
                    actual.put(entry.getName(), in.readAllBytes());
                }
            }
        }
        List<String> differences = new ArrayList<>();
        for (StoredEntry entry : space.entries()) {
            if (removed.contains(entry.outputPath())) {
                continue;
            }
            byte[] expectedBytes = content(entry);
            byte[] actualBytes = actual.remove(entry.outputPath());
            if (actualBytes == null) {
                differences.add("the entry " + entry.outputPath() + " is not in the written jar");
                continue;
            }
            if (!Arrays.equals(expectedBytes, actualBytes)) {
                differences.add(entry.outputPath() + ": the unpacked content of the entry differs, "
                        + actualBytes.length + " bytes written instead of " + expectedBytes.length);
            }
        }
        if (!actual.isEmpty()) {
            differences.add("the written jar holds entries the space does not: "
                    + new TreeSet<>(actual.keySet()));
        }
        return differences;
    }

    /** The bytes an entry is written with: the original bytes, or the dump of a changed model. */
    private static byte[] content(StoredEntry entry) {
        byte[] original = entry.originalBytes();
        if (!(entry instanceof ClassFileEntry file) || (original != null && !file.isChanged())) {
            return original == null ? new byte[0] : original;
        }
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(original.length + 1024);
        try {
            new EntrySizeDumpBuilder(buffer).dump(file.classFile());
        } catch (FieldWriteException e) {
            throw new IllegalStateException("the model of " + entry.outputPath() + " cannot be written", e);
        }
        return buffer.toByteArray();
    }

    /** Moves the staging file onto the destination: atomically when the file system can. */
    private static void moveIntoPlace(Path staging, Path destination) throws IOException {
        try {
            Files.move(staging, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException noAtomicMove) {
            Files.move(staging, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** The apply report: one row per request, sorted by the binary name, UTF-8. */
    private void writeApplyReport(Map<String, String> kept, Map<String, List<String>> refused) throws IOException {
        Set<String> all = new TreeSet<>(kept.keySet());
        all.addAll(refused.keySet());
        all.addAll(unchanged);
        StringBuilder tsv = new StringBuilder("obf\taction\tnew\tcode\n");
        for (String obf : all) {
            if (kept.containsKey(obf)) {
                tsv.append(obf).append("\tRENAMED\t").append(kept.get(obf)).append("\t\n");
            } else if (refused.containsKey(obf)) {
                tsv.append(obf).append("\tKEPT\t\t").append(String.join(";", refused.get(obf))).append('\n');
            } else {
                tsv.append(obf).append("\tKEPT\t").append(obf).append("\t\n");
            }
        }
        Files.writeString(applyReport, tsv.toString(), StandardCharsets.UTF_8);
    }

    /** The census of the refusal codes, sorted, one {@code code count} per code. */
    private static String census(Map<String, List<String>> refused) {
        Map<String, Integer> counts = new TreeMap<>();
        for (List<String> codes : refused.values()) {
            for (String code : codes) {
                counts.merge(code, 1, Integer::sum);
            }
        }
        StringBuilder line = new StringBuilder();
        for (Map.Entry<String, Integer> count : counts.entrySet()) {
            if (line.length() > 0) {
                line.append(", ");
            }
            line.append(count.getKey()).append(' ').append(count.getValue());
        }
        return line.toString();
    }

    /**
     * The discard: settles a subset of the requests into the ones that are kept and the
     * ones that are refused with their codes. Every subset is checked by a new
     * {@link Renamer}; the budget of substantive checks is {@code 8 × |requests| + 64};
     * when it runs out, the unsuccessful remainder is refused as a whole with the codes
     * of the last report.
     */
    private final class Settler {

        private final Map<String, String> kept;
        private final Map<String, List<String>> refused;
        private int budget;

        Settler(Map<String, String> kept, Map<String, List<String>> refused) {
            this.kept = kept;
            this.refused = refused;
            this.budget = 8 * renames.size() + 64;
        }

        void settle(Map<String, String> subset) {
            if (subset.isEmpty()) {
                return;
            }
            RenameReport report = check(subset);
            if (!report.hasErrors()) {
                kept.putAll(subset);
                return;
            }
            List<String> errors = errorCodes(report);
            if (budget <= 0 || subset.size() == 1) {
                refuseAll(subset, errors);
                return;
            }
            List<String> suspects = suspects(report, subset);
            Map<String, List<String>> dropped = suspects.isEmpty()
                    ? Map.of() : isolate(subset, suspects);
            if (dropped.isEmpty() && suspects.size() < subset.size()) {
                // the suspects pass alone: the error is caused by another request, and
                // every request of the subset is checked alone now
                dropped = isolate(subset, subset.keySet());
            }
            if (!dropped.isEmpty()) {
                for (Map.Entry<String, List<String>> drop : dropped.entrySet()) {
                    refused.put(drop.getKey(), drop.getValue());
                    subset.remove(drop.getKey());
                }
                settle(subset);
                return;
            }
            // nothing can be blamed on one request: the set is divided deterministically
            int half = (subset.size() + 1) / 2;
            List<String> names = new ArrayList<>(subset.keySet());
            Map<String, String> left = new TreeMap<>();
            Map<String, String> right = new TreeMap<>();
            for (int i = 0; i < names.size(); i++) {
                (i < half ? left : right).put(names.get(i), subset.get(names.get(i)));
            }
            settle(left);
            settle(right);
        }

        /** The report of a check of a subset by a new {@link Renamer}: one substantive check. */
        private RenameReport check(Map<String, String> subset) {
            budget--;
            return renamer(subset).check();
        }

        /**
         * The suspects that fail alone: one that fails alone cannot be renamed in this
         * space whatever the others do, and is refused with its own codes.
         */
        private Map<String, List<String>> isolate(Map<String, String> subset, Collection<String> candidates) {
            Map<String, List<String>> dropped = new TreeMap<>();
            for (String name : candidates) {
                if (budget <= 0) {
                    break;
                }
                budget--;
                List<String> errors = errorCodes(renamer(Map.of(name, subset.get(name))).check());
                if (!errors.isEmpty()) {
                    dropped.put(name, errors);
                }
            }
            return dropped;
        }

        private void refuseAll(Map<String, String> subset, List<String> codes) {
            for (String name : subset.keySet()) {
                refused.put(name, codes);
            }
        }

        private Renamer renamer(Map<String, String> subset) {
            Renamer renamer = new Renamer(space, RenameOptions.defaults(), externals);
            for (Map.Entry<String, String> request : subset.entrySet()) {
                renamer.renameClass(request.getKey(), request.getValue());
            }
            return renamer;
        }
    }

    /**
     * The requests the errors of a report make suspect, in the sorted order: the
     * location that is the new name of a request addresses that request (the heuristic
     * of {@code E-NAME-INVALID}); the location that names a file addresses the request
     * for that file (the heuristics of {@code E-NAME-TAKEN} — the holder of the taken
     * name — and of the access errors — the referring file). What no heuristic
     * addresses the isolation of every request settles.
     */
    private static List<String> suspects(RenameReport report, Map<String, String> remaining) {
        Set<String> out = new TreeSet<>();
        for (RenameProblem problem : report.problems()) {
            if (!problem.isError()) {
                continue;
            }
            String location = problem.location();
            for (Map.Entry<String, String> request : remaining.entrySet()) {
                if (request.getValue().equals(location)) {
                    out.add(request.getKey());
                    break;
                }
            }
            int at = location.indexOf('@');
            String file = at > 0 ? location.substring(0, at) : location;
            if (remaining.containsKey(file)) {
                out.add(file);
            }
        }
        return new ArrayList<>(out);
    }

    /** The codes of the errors of a report, in the order of the report, without repeats. */
    private static List<String> errorCodes(RenameReport report) {
        List<String> codes = new ArrayList<>();
        for (RenameProblem problem : report.problems()) {
            if (problem.isError() && !codes.contains(problem.code())) {
                codes.add(problem.code());
            }
        }
        return codes;
    }
}
