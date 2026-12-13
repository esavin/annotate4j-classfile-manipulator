package annotate4j.classfile.manipulator.match;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The evaluation of a match report against the truth model (stage 1, task 1.3): the
 * metrics of the plan section 6, counted over every class with credible truth — kept
 * classes included — with the vendored kind beside the application kind, the primary
 * names where a single class-line original exists outside the synthesized classes, the
 * source sets against the class-line originals, and the wave2 additions against a
 * baseline report. The text rendering mirrors the fresh checks of 2026-12-12, so the
 * numbers of the prototype and of the implementation read the same way.
 *
 * @author Eugene Savin
 */
public final class MatchEvaluation {

    private long inputClasses;
    private long credible;
    private long libraryTruth;
    private long appTruth;
    private long vendoredTruth;
    private long vendoredLibraryVerdicts;
    private long libraryRecallCurrent;
    private long libraryRecallExcludingWave2;
    private long falseLibraryOnApp;
    private long falseLibraryFromWave2;
    private long wave2Additions;
    private long wave2OnLibraryTruth;
    private long wave2OnAppTruth;
    private final Map<String, Long> wave2RecallBuckets = new LinkedHashMap<>();
    private final Map<String, Map<String, Long>> confusion = new LinkedHashMap<>();
    private long fullRows;
    private long top1ExactPrimary;
    private long primaryInAlternatives;
    private long wrongSameKind;
    private long wrongOtherKind;
    private final List<String> wrongOtherKindExamples = new ArrayList<>();
    private long sourceRows;
    private long sourceAnyContained;
    private long sourceExactSet;
    private long sourceTruthNames;
    private long sourcePredictedNames;
    private long sourceContainedNames;

    private MatchEvaluation() {
    }

    /**
     * Evaluates the report TSV against the truth, optionally against a baseline report
     * for the wave2 additions.
     *
     * @param report   the match report TSV (the columns of the plan section 4.6)
     * @param truth    the truth model of the same dataset
     * @param baseline the report of the run without the wave, or {@code null} for none
     * @return the evaluation
     * @throws IOException when a report cannot be read
     */
    public static MatchEvaluation evaluate(Path report, MatchTruth truth, Path baseline)
            throws IOException {
        Map<String, Map<String, String>> rows = readReport(report);
        Map<String, Map<String, String>> baselineRows = baseline == null
                ? Map.of() : readReport(baseline);
        MatchEvaluation e = new MatchEvaluation();
        e.inputClasses = rows.size();
        for (Map.Entry<String, Map<String, String>> entry : rows.entrySet()) {
            String obf = entry.getKey();
            Map<String, String> row = entry.getValue();
            MatchTruth.ClassTruth t = truth.of(obf);
            if (t.completeness() == MatchTruth.Completeness.UNKNOWN) {
                continue;
            }
            e.credible++;
            String verdict = row.getOrDefault("verdict", "UNKNOWN");
            MatchTruth.Kind kind = t.kind().orElseThrow();
            switch (kind) {
                case LIBRARY -> e.libraryTruth++;
                case APP -> e.appTruth++;
                case VENDORED -> e.vendoredTruth++;
            }
            e.confusion.computeIfAbsent(kind.name(), k -> new LinkedHashMap<>())
                    .merge(verdict, 1L, Long::sum);
            if (MatchTruth.Kind.VENDORED == kind && "LIBRARY".equals(verdict)) {
                e.vendoredLibraryVerdicts++;
            }
            boolean wave2 = false;
            if ("LIKELY_LIBRARY".equals(verdict)) {
                // the experimental verdict of the wave (the stage 4, task 4.4): the
                // additions against a baseline, never the executable recall — a
                // LIKELY_LIBRARY verdict explains no LIBRARY and falsifies none
                wave2 = !baselineRows.isEmpty()
                        && "UNKNOWN".equals(baselineRows.getOrDefault(obf, Map.of())
                        .getOrDefault("verdict", "UNKNOWN"));
                if ("LIBRARY".equals(kind.name())) {
                    e.wave2OnLibraryTruth++;
                } else if ("APP".equals(kind.name())) {
                    e.wave2OnAppTruth++;
                }
                if (wave2) {
                    e.wave2Additions++;
                }
            }
            if ("LIBRARY".equals(verdict)) {
                if (kind == MatchTruth.Kind.APP) {
                    e.falseLibraryOnApp++;
                } else if (kind == MatchTruth.Kind.LIBRARY) {
                    e.libraryRecallCurrent++;
                    e.libraryRecallExcludingWave2++;
                }
            }
            if (wave2) {
                e.wave2RecallBuckets.merge(recallBucket(row.getOrDefault("stats", "")), 1L, Long::sum);
            }
            // the primary names: one class-line original outside the synthesized classes
            String primary = t.primaryOriginal();
            if (primary != null && !t.synthesized() && "full".equals(row.getOrDefault("kind", ""))) {
                e.fullRows++;
                List<String> names = names(row.getOrDefault("names", ""));
                if (names.isEmpty()) {
                    continue;
                }
                MatchTruth.Kind primaryKind = t.primaryKind().orElse(MatchTruth.Kind.LIBRARY);
                boolean exact = names.get(0).equals(primary);
                boolean inAlternatives = !exact && names.contains(primary);
                List<String> bad = names.stream()
                        .filter(n -> !n.equals(primary) && truth.kindOf(n).orElse(MatchTruth.Kind.LIBRARY) != primaryKind)
                        .toList();
                if (exact) {
                    e.top1ExactPrimary++;
                } else if (inAlternatives) {
                    e.primaryInAlternatives++;
                }
                if (!bad.isEmpty()) {
                    e.wrongOtherKind++;
                    if (e.wrongOtherKindExamples.size() < 10) {
                        e.wrongOtherKindExamples.add(obf + " -> " + names + " (primary " + primary + ")");
                    }
                } else if (!exact && !inAlternatives) {
                    e.wrongSameKind++;
                }
            }
            // the source sets: the prediction against the class-line originals
            Set<String> predicted = Set.copyOf(names(row.getOrDefault("names", "")));
            Set<String> sources = t.classSources();
            if (!sources.isEmpty() && !predicted.isEmpty()) {
                e.sourceRows++;
                List<String> contained = predicted.stream().filter(sources::contains).toList();
                if (!contained.isEmpty()) {
                    e.sourceAnyContained++;
                }
                e.sourceTruthNames += sources.size();
                e.sourcePredictedNames += predicted.size();
                e.sourceContainedNames += contained.size();
                if (predicted.equals(sources)) {
                    e.sourceExactSet++;
                }
            }
        }
        return e;
    }

    /** The input classes of the report. */
    public long inputClasses() {
        return inputClasses;
    }

    /** The classes with credible truth. */
    public long credible() {
        return credible;
    }

    /** The classes with credible truth of the library kind. */
    public long libraryTruth() {
        return libraryTruth;
    }

    /** The classes with credible truth of the application kind. */
    public long appTruth() {
        return appTruth;
    }

    /** The classes with credible truth of the vendored kind. */
    public long vendoredTruth() {
        return vendoredTruth;
    }

    /** The vendored classes the report called LIBRARY. */
    public long vendoredLibraryVerdicts() {
        return vendoredLibraryVerdicts;
    }

    /** The LIBRARY verdicts on library truth. */
    public long libraryRecallCurrent() {
        return libraryRecallCurrent;
    }

    /**
     * The LIBRARY verdicts on library truth outside the wave2 additions: the executable
     * recall of the plan section 6. Under the LIKELY_LIBRARY verdict of the stage 4 the
     * wave joins no recall, so the count equals the current one — the accessor keeps the
     * split the stage 1 shape spells.
     */
    public long libraryRecallExcludingWave2() {
        return libraryRecallExcludingWave2;
    }

    /** The false LIBRARY verdicts on application truth: the hard gate. */
    public long falseLibraryOnApp() {
        return falseLibraryOnApp;
    }

    /**
     * The false LIBRARY verdicts the wave2 additions brought: none under the
     * LIKELY_LIBRARY verdict of the stage 4 — the experimental verdict is no executable
     * LIBRARY, so the hard gate never moves because of the wave; the wave's own risk
     * line is {@link #wave2OnAppTruth()}.
     */
    public long falseLibraryFromWave2() {
        return falseLibraryFromWave2;
    }

    /** The wave2 additions against the baseline: the LIKELY_LIBRARY verdicts. */
    public long wave2Additions() {
        return wave2Additions;
    }

    /** The LIKELY_LIBRARY verdicts of the wave on the classes of library truth. */
    public long wave2OnLibraryTruth() {
        return wave2OnLibraryTruth;
    }

    /** The LIKELY_LIBRARY verdicts of the wave on the classes of application truth. */
    public long wave2OnAppTruth() {
        return wave2OnAppTruth;
    }

    /** The recall distribution of the wave2 additions: bucket to count. */
    public Map<String, Long> wave2RecallBuckets() {
        return Map.copyOf(wave2RecallBuckets);
    }

    /** The confusion matrix: truth kind to the verdicts it received. */
    public Map<String, Map<String, Long>> confusion() {
        return confusion;
    }

    /** The full matches with a unique primary original outside the synthesized classes. */
    public long fullRows() {
        return fullRows;
    }

    /** The full matches whose first name is the primary original. */
    public long top1ExactPrimary() {
        return top1ExactPrimary;
    }

    /** The full matches whose alternatives hold the primary original. */
    public long primaryInAlternatives() {
        return primaryInAlternatives;
    }

    /** The full matches whose first name is wrong but of the same kind. */
    public long wrongSameKind() {
        return wrongSameKind;
    }

    /** The full matches with a name of another kind: the hard gate of zero. */
    public long wrongOtherKind() {
        return wrongOtherKind;
    }

    /** The examples of the wrong-kind names, at most ten. */
    public List<String> wrongOtherKindExamples() {
        return List.copyOf(wrongOtherKindExamples);
    }

    /** The rows a prediction and class-line truth exist for. */
    public long sourceRows() {
        return sourceRows;
    }

    /** The source rows whose prediction touches the truth. */
    public long sourceAnyContained() {
        return sourceAnyContained;
    }

    /** The source rows whose prediction equals the truth exactly. */
    public long sourceExactSet() {
        return sourceExactSet;
    }

    /** The micro recall of the source names, in thousandths. */
    public long sourceMicroRecallPerMille() {
        return sourceTruthNames == 0 ? 0 : 1000 * sourceContainedNames / sourceTruthNames;
    }

    /** The micro precision of the source names, in thousandths. */
    public long sourceMicroPrecisionPerMille() {
        return sourcePredictedNames == 0 ? 0 : 1000 * sourceContainedNames / sourcePredictedNames;
    }

    /** The per-mille share of the executable recall without the wave2 additions. */
    public long libraryRecallPerMille() {
        return libraryTruth == 0 ? 0 : 1000 * libraryRecallExcludingWave2 / libraryTruth;
    }

    /** The per-mille share of the false LIBRARY verdicts on application truth. */
    public long falseLibraryPerMille() {
        return appTruth == 0 ? 0 : 1000 * falseLibraryOnApp / appTruth;
    }

    /** The per-mille share of the exact primary names. */
    public long top1ExactPerMille() {
        return fullRows == 0 ? 0 : 1000 * top1ExactPrimary / fullRows;
    }

    /** The text rendering, in the shape of the fresh checks of 2026-12-12. */
    public String render(String label, Path report) {
        StringBuilder out = new StringBuilder();
        out.append("== ").append(label).append(": ").append(report).append('\n');
        out.append("input classes ").append(inputClasses).append("; credible truth ").append(credible)
                .append("; no credible truth ").append(inputClasses - credible).append('\n');
        out.append("truth kinds: LIBRARY ").append(libraryTruth).append(", APP ").append(appTruth)
                .append(", VENDORED ").append(vendoredTruth).append('\n');
        out.append("vendored (app-owned upstream sources) with LIBRARY verdict: ")
                .append(vendoredLibraryVerdicts).append(" of ").append(vendoredTruth).append('\n');
        out.append("confusion truth -> predicted:\n");
        for (String kind : List.of("LIBRARY", "APP", "VENDORED")) {
            out.append("  ").append(String.format("%-7s", kind)).append(" -> ");
            Map<String, Long> row = confusion.getOrDefault(kind, Map.of());
            out.append(row.entrySet().stream()
                    .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                    .map(v -> v.getValue() + " " + v.getKey())
                    .reduce((a, b) -> a + ", " + b).orElse(""));
            out.append('\n');
        }
        out.append("split/current:\n");
        out.append("  LIBRARY verdicts on library truth: current ").append(libraryRecallCurrent)
                .append(", excluding wave2 ").append(libraryRecallExcludingWave2)
                .append(" (").append(libraryRecallPerMille() / 10.0).append("%) of ")
                .append(libraryTruth).append('\n');
        out.append("  false LIBRARY on APP truth: ").append(falseLibraryOnApp)
                .append(" (").append(falseLibraryPerMille() / 10.0).append("%) of ")
                .append(appTruth).append("; from wave2 ").append(falseLibraryFromWave2).append('\n');
        if (wave2Additions > 0) {
            out.append("wave2 additions detected: ").append(wave2Additions)
                    .append("; R distribution ").append(wave2RecallBuckets()).append('\n');
        }
        out.append("names where one primary original exists:\n");
        out.append("  full ").append(fullRows).append("; top1 exact primary ").append(top1ExactPrimary)
                .append(" (").append(top1ExactPerMille() / 10.0).append("%); primary in alternatives ")
                .append(primaryInAlternatives).append("; wrong same-kind ").append(wrongSameKind)
                .append("; wrong other-kind ").append(wrongOtherKind).append('\n');
        if (!wrongOtherKindExamples.isEmpty()) {
            out.append("  wrong-kind examples:\n");
            wrongOtherKindExamples.forEach(x -> out.append("    ").append(x).append('\n'));
        }
        out.append("sources: rows with prediction and class truth ").append(sourceRows)
                .append("; any contained ").append(sourceAnyContained)
                .append("; exact set ").append(sourceExactSet)
                .append("; micro recall ").append(sourceMicroRecallPerMille() / 10.0)
                .append("%; micro precision ").append(sourceMicroPrecisionPerMille() / 10.0).append("%\n");
        return out.toString();
    }

    // ---------------------------------------------------------------- helpers

    /** A report TSV: the first line is the header, the rows follow. */
    private static Map<String, Map<String, String>> readReport(Path report) throws IOException {
        List<String> lines = Files.readAllLines(report, StandardCharsets.UTF_8);
        if (lines.isEmpty()) {
            throw new IOException("the report " + report + " is empty");
        }
        String[] header = lines.get(0).split("\t", -1);
        Map<String, Integer> column = new LinkedHashMap<>();
        for (int i = 0; i < header.length; i++) {
            column.put(header[i], i);
        }
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        for (int i = 1; i < lines.size(); i++) {
            String[] cells = lines.get(i).split("\t", -1);
            Map<String, String> row = new LinkedHashMap<>();
            for (Map.Entry<String, Integer> c : column.entrySet()) {
                row.put(c.getKey(), c.getValue() < cells.length ? cells[c.getValue()] : "");
            }
            String obf = row.get("obf");
            if (obf != null && !obf.isBlank()) {
                out.put(obf, row);
            }
        }
        return out;
    }

    /** The predicted names of the report row: the pipeline-separated list. */
    private static List<String> names(String field) {
        List<String> out = new ArrayList<>();
        for (String name : field.split("\\|")) {
            if (!name.isBlank()) {
                out.add(name);
            }
        }
        return out;
    }

    /** The recall bucket of a stats cell: {@code R/P/rare/alts} with decimal commas. */
    private static String recallBucket(String stats) {
        try {
            String first = stats.split("/")[0].replace(',', '.');
            double r = Double.parseDouble(first);
            if (r < 0.45) {
                return "<0.45";
            }
            if (r < 0.50) {
                return "0.45-0.50";
            }
            if (r < 0.60) {
                return "0.50-0.60";
            }
            if (r < 0.70) {
                return "0.60-0.70";
            }
            if (r < 0.81) {
                return "0.70-0.81";
            }
            return ">=0.81";
        } catch (RuntimeException e) {
            return "?";
        }
    }
}
