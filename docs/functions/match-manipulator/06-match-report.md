# Match Report and Problems Function
## Description
Turns a `MatchResult` into the two output forms of a run — the detailed TSV with one row per class of
the input and the counters of the textual summary — and records the rule that decided each outcome as
a `MatchProblem`.

## Key Features
- `MatchReport(MatchResult result, MatchTruth truth)` (the truth may be `null` when no mapping was
  given); `result()` returns the wrapped outcome.
- `tsv()` writes the header `MatchReport.HEADER` — `obf`, `verdict`, `kind`, `names`, `category`,
  `truth_verdict`, `stats`, `truth` — then one row per class in the sorted order of the names, one
  newline at the end, byte-stable over equal runs. `row(MatchResult.ClassMatch match)` renders one
  row.
- `MatchReport.kind(MatchResult.ClassMatch match)` gives the kind cell: `full` when the verdict
  carries awarded names, `contributor` / `merged` for a contributor outcome by its source count,
  `none` for an unexplained class, `verdict` for a verdict without a name.
- The `names` cell holds the awarded names, and, when no name was awarded, the alternatives of the
  band (pipeline-separated) — except for a `LIKELY_LIBRARY` row, which publishes no band.
- The `stats` cell carries `R/P/rare/alts` with a decimal comma; an anchor carries none; a rule that
  stops before a winner (`M-WEAK-EVIDENCE`, `M-NO-CANDIDATE`, `M-STRUCTURE`) spells the code alone;
  a rule that fired after a winner spells the code and the numbers together.
- The truth columns (`category` 1–4, `truth_verdict`, `truth`) stay empty unless a truth is given.
- Counter lines: `verdictsLine()` (`verdicts: LIBRARY …, APP …, MIXED …, UNKNOWN …, LIKELY_LIBRARY …`),
  `problemsLine()` (the fired codes with counts, descending, `problems: none` when none),
  `anchorsLine()` (the total and the per-pass sizes), `twinsLine()`, `wave2Line()` (`wave2: off` or
  the `LIKELY_LIBRARY` count), `rulesLine()` (the serialized options) and the static
  `resultLine(int failures)` (`RESULT: OK` / `RESULT: FAILURES=<n>`).
- `problems()` and `problems(ClassMatch)` return the `MatchProblem` of a class or of the whole run.
- `MatchProblem` is a record `MatchProblem(String code, Severity severity, String message, String
  location)` with the constants `WEAK_EVIDENCE`, `NO_CANDIDATE`, `STRUCTURE`, `RECALL`, `PRECISION`,
  `RARE`, `AMBIGUOUS`, `TWO_KINDS`, `NAME_AMBIGUOUS`, `TAKEN`, `PARTIAL` and the factories
  `weakEvidence`, `noCandidate`, `structure`, `recall`, `precision`, `rare`, `ambiguous`, `twoKinds`,
  `nameAmbiguous`, `taken`, `partial`; `MatchProblem.of(ClassMatch match, MatchOptions options)`
  derives the record of a row (or `null` when no rule fired), and `isWarning()`/`Severity` classify it.

## Related Documentation
### Technical Details
- [Match Pipeline Design](../../design/match-manipulator/01-match-pipeline.md) - the report as the last stage of the run
### Source Files
- src/main/java/annotate4j/classfile/manipulator/match/MatchReport.java - the TSV rows, the truth columns and the summary counters
- src/main/java/annotate4j/classfile/manipulator/match/MatchProblem.java - the fired-rule record and its factory methods
- src/main/java/annotate4j/classfile/manipulator/match/MatchResult.java - the `stats()`, `primaryDecision()` and verdict accessors the report reads
### Related Functions
- [Matching Passes and Verdicts](./04-matching-passes.md) - the outcome the report renders
- [Contributor Analysis](./05-contributor-analysis.md) - the contributor rows and `M-PARTIAL`
- [Truth Model and Evaluation](./07-truth-and-evaluation.md) - the truth the optional columns come from

## Implementation Notes
The report columns carry the primary claim by construction: `MatchReport.kind` labels the outcome and
`MatchResult.ClassMatch.primaryDecision()` derives the same claim from the shape (PRIMARY when names
are awarded, CONTRIBUTOR_ONLY for a contributor outcome, UNKNOWN otherwise). The statistics use
`java.util.Locale.ROOT` with two decimals and a decimal comma, matching the shape the evaluation of the
truth model reads; the options line uses a decimal point and the serialization of `MatchOptions`.
