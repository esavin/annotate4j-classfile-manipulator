# Truth Model and Evaluation Function
## Description
Supplies the ground truth a match report is scored against and counts the metrics. `MappingFile` reads
the R8 mapping 2.x format, `MatchTruth` turns the mapping plus the provenance of the base into a
per-class truth (primary original, sources, contributors, completeness, kind), and `MatchEvaluation`
evaluates a report TSV against that truth, optionally against a baseline report.

## Key Features
- `MappingFile.parse(Path file)` reads the mapping and answers per obfuscated class:
  `classes()`, `originals(String obf)` (the originals of the class lines), `owners(String obf)` (the
  owners the member lines name), `isSynthesized(String obf)`, `isRemovedClass(String obf)`,
  `category(String obf)` (`Category` KEPT, PURE, MERGED, SYNTHESIZED in that order of precedence) and
  `markers()` (each `Marker` with `obf()`, `id()` and `raw()`). A marker the reader does not know is
  preserved, not an error; names stay in the slash form everywhere and an abbreviated owner is kept
  verbatim.
- `MatchTruth.builder()` takes `mapping(MappingFile mapping)`, `appClasses(Collection<String>
  appClasses)`, `vendoredPrefixes(Collection<String> prefixes)` and `build()`; `of(String obf)` gives
  the `ClassTruth` of a class and `kindOf(String name)` the provenance kind of a name.
- `MatchTruth.ClassTruth` exposes `primaryOriginal()`, `classSources()`, `contributors()`,
  `synthesized()`, `completeness()`, `kind()` and `primaryKind()`; `MatchTruth.Kind` is LIBRARY, APP,
  VENDORED and `MatchTruth.Completeness` is COMPLETE, PARTIAL, UNKNOWN.
- `MatchEvaluation.evaluate(Path report, MatchTruth truth, Path baseline)` scores a report TSV (the
  columns of `MatchReport.HEADER`) against the truth, with an optional baseline report for the wave
  additions.
- The counts: `inputClasses()`, `credible()`, `libraryTruth()`, `appTruth()`, `vendoredTruth()`,
  `vendoredLibraryVerdicts()`, `libraryRecallCurrent()`, `libraryRecallExcludingWave2()`,
  `falseLibraryOnApp()`, `falseLibraryFromWave2()`, `wave2Additions()`, `wave2OnLibraryTruth()`,
  `wave2OnAppTruth()`, `wave2RecallBuckets()`, `confusion()`, `fullRows()`, `top1ExactPrimary()`,
  `primaryInAlternatives()`, `wrongSameKind()`, `wrongOtherKind()`, `wrongOtherKindExamples()`,
  `sourceRows()`, `sourceAnyContained()`, `sourceExactSet()`, `sourceMicroRecallPerMille()`,
  `sourceMicroPrecisionPerMille()`, `libraryRecallPerMille()`, `falseLibraryPerMille()`,
  `top1ExactPerMille()`, and the text rendering `render(String label, Path report)`.

## Related Documentation
### Technical Details
- [Match Pipeline Design](../../design/match-manipulator/01-match-pipeline.md) - the evaluation as the scoring stage over the report
### Source Files
- src/main/java/annotate4j/classfile/manipulator/match/MappingFile.java - the R8 mapping reader and the four truth categories
- src/main/java/annotate4j/classfile/manipulator/match/MatchTruth.java - the per-class truth, its kinds and completeness levels
- src/main/java/annotate4j/classfile/manipulator/match/MatchEvaluation.java - the metrics over a report TSV
### Related Functions
- [Match Report and Problems](./06-match-report.md) - the report the evaluation reads and the truth columns it writes
- [Contributor Analysis](./05-contributor-analysis.md) - the source predictions the source metrics compare

## Implementation Notes
The kind answers the provenance question, not the nature question, with one exception: sources an
application vendors from an upstream project under a vendored prefix are their own kind
`MatchTruth.Kind.VENDORED`, so a correct LIBRARY verdict on them does not count against the safety
gates. An application contributor anywhere in the truth makes the kind `APP`. A class the mapping does
not speak about is `Completeness.UNKNOWN` and leaves every denominator instead of silently becoming
LIBRARY. A `LIKELY_LIBRARY` verdict of the experimental wave is counted as a wave addition against a
baseline report, never as executable recall and never as a false LIBRARY.
