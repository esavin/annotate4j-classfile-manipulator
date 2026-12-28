# Report, Truth and Evaluation Tests

## Description

The tests that fix how a match outcome becomes documentation and how it is scored: the TSV of
`MatchReport` and the `MatchProblem` records behind it, the R8 mapping reader `MappingFile`,
the truth model `MatchTruth`, and the metric arithmetic of `MatchEvaluation`. All four are
tested on text fixtures written to temporary files, so every expected number is a hand count.

## Key Features

- `MatchReportTest` — the eight TSV columns `obf`, `verdict`, `kind`, `names`, `category`,
  `truth_verdict`, `stats`, `truth`; an anchor carries its name and no numbers; the names cell
  holds the alternatives when no name is awarded; the codes without a winner stand alone in the
  stats cell; the verdicts line counts `MIXED` among the kinds and counts the likely library
  separately; the contributor row carries the sources in the stats cell and no name; the
  partial problem warns only for the `MIXED` verdict; the truth columns stay empty without a
  truth and fill from it; every fired code gives a `MatchProblem` with the rule and the class;
  the summary counts the verdicts and the reasons; the TSV is the header plus the sorted rows;
  the anchors line spells the counts by pass; the wave2 line spells the state and the count.
- `MappingFileTest` — `MappingFile.parse(Path)` gives the categories `KEPT`, `PURE`,
  `SYNTHESIZED` and `MERGED` for a mapping carrying every R8 2.x marker, the class lines give
  the originals, the member lines name their owners (an ownerless line belongs to the class line
  it follows), markers are facts and never errors, an unknown marker is preserved, and
  `isRemovedClass` recognizes the `com/android/tools/r8/R8$$REMOVED$$CLASS$$1`-style slots. The
  committed sample `src/test/resources/match/mapping-sample.txt` parses.
- `MatchTruthTest` — `MatchTruth.builder().mapping(...).appClasses(...).vendoredPrefixes(...).build()`
  gives per class a completeness (`COMPLETE` / `UNKNOWN`), a kind (`APP`, `LIBRARY`,
  `VENDORED`), a primary original, the class sources and the contributors: a vendored prefix
  turns an application-owned source into `VENDORED`, an application contributor or an
  application member owner makes the merged block `APP`, two class-line originals leave no
  single primary, and a class outside the mapping is `UNKNOWN` with no kind. `kindOf` answers
  for an arbitrary original name.
- `MatchEvaluationTest` — `MatchEvaluation.evaluate(report, truth, baseline)` on a report whose
  every metric is computed by hand: the denominators skip the classes without credible truth,
  the vendored kind stands beside the application kind, the synthesized classes stay outside the
  name metrics, a `LIKELY_LIBRARY` verdict is read as a wave2 addition against the baseline and
  never as executable recall, and a `MIXED` verdict counts into neither the recall nor the false
  `LIBRARY`.

## Related Documentation

### Technical Details
- [Test Suite Architecture](../../design/test-match/01-test-suite-architecture.md) - test taxonomy, fixtures and assertions

### Source Files
- src/test/java/annotate4j/classfile/manipulator/match/MatchReportTest.java - the report TSV, the problems and the counters
- src/test/java/annotate4j/classfile/manipulator/match/MappingFileTest.java - the mapping reader on a synthetic mapping
- src/test/java/annotate4j/classfile/manipulator/match/MatchTruthTest.java - the truth model of the bench
- src/test/java/annotate4j/classfile/manipulator/match/MatchEvaluationTest.java - the metric arithmetic of the evaluator
- src/test/resources/match/mapping-sample.txt - the committed sample of the bench mapping

### Related Functions
- [Matching Rules Tests](./02-matching-rules-tests.md) - the rules whose codes the report spells
- [Bench Acceptance Tests](./04-bench-acceptance-tests.md) - the same report, truth and evaluator at dataset scale

## Implementation Notes

The metrics asserted by `MatchEvaluationTest` are `inputClasses()`, `credible()`,
`libraryTruth()`, `appTruth()`, `vendoredTruth()`, `vendoredLibraryVerdicts()`,
`libraryRecallCurrent()`, `libraryRecallExcludingWave2()`, `libraryRecallPerMille()`,
`falseLibraryOnApp()`, `falseLibraryPerMille()`, `fullRows()`, `top1ExactPrimary()`,
`wrongOtherKind()`, `wrongSameKind()`, `top1ExactPerMille()`, `sourceRows()`,
`sourceAnyContained()`, `sourceExactSet()`, `sourceMicroRecallPerMille()`,
`wave2Additions()`, `wave2OnLibraryTruth()`, `wave2OnAppTruth()`, `falseLibraryFromWave2()`,
`wave2RecallBuckets()` and the nested map of `confusion()`. The per-mille getters are compared
as integer division results (for example `2000 / 3`).
