# Known-Match Acceptance Runs Function

## Description

Runs the known-class match executable end to end on the R8 fixtures, with no bench dataset
required. For each profile the obfuscated jar is the input, the jar of the original fixture
classes stands in as the application base, and the run is evaluated against the mapping of
the same R8 run. Three test classes cover three stages of the same pipeline: evaluation
only, evaluation plus applying the verdicts, and applying plus splitting the jar.

## Key Features

- `KnownMatchAcceptanceTest` (group `r8-fixtures`) evaluates its own report:
  `--known-app` (original fixture jar), `--mapping` with `--expect-mapping`, `--report`.
  Per profile it asserts exit code 0, the `RESULT: OK` summary, no false `LIBRARY` verdict
  on application truth, no wrong-kind name in any report row, and — for the profiles
  without optimization — the 97% exact-primary gate (`EXACT_PRIMARY_GATE`). The optimized
  profile publishes its lower decided share and the test asserts only the measured
  direction (`optimized.decided() < renaming.decided()`), never a threshold.
- The measured numbers are pinned after the first run: `PINNED` maps a profile name to
  `{decided, fullRows, exactPrimary}` and `SLACK` allows one class per count. `PINS_TAKEN`
  gates whether the pins are enforced; while unset, the tests fail with an explicit message
  that the numbers are not taken yet.
- `twoRunsOfOneProfileWriteTheSameReport` asserts byte-identical reports for a repeated
  command line.
- `KnownMatchApplyAcceptanceTest` adds `--rename <jar>`: the verdicts are applied through
  the `Renamer`, the jar is written and re-read for a post-check, and an apply report
  (`match-report-apply.tsv`) is produced. It asserts the green end-to-end run, the
  `publish:` line of the summary, that the destination exists and that the staging file
  `.staging.jar` is gone after the move.
- `KnownMatchSplitAcceptanceTest` adds `--mapping-out <file>` and `--split <dir>`: the
  mapping of the applied class renames is written and read back through
  `MappingFile.parse`, and the jar is split into `library.jar` and `rest.jar` by the
  verdicts of the same run (LIBRARY rows under their renamed paths in the library part,
  the rest in the other part).
- Every run goes through `new KnownMatch().run(args, out)` with
  `LoaderWarnings.silence()` around it, so loader noise stays out of the test output.

## Related Documentation

### Technical Details
- [Variant Test Harness Design](../../design/test-r8-jdk24/01-variant-test-harness.md) - profile gating and the measured/pinned protocol

### Source Files
- src/test/java-r8/annotate4j/classfile/manipulator/match/KnownMatchAcceptanceTest.java - report evaluation against the mapping of the same run
- src/test/java-r8/annotate4j/classfile/manipulator/match/KnownMatchApplyAcceptanceTest.java - end-to-end apply run with `--rename`
- src/test/java-r8/annotate4j/classfile/manipulator/match/KnownMatchSplitAcceptanceTest.java - `--mapping-out` and `--split` run
- src/main/java/annotate4j/classfile/manipulator/handler/KnownMatch.java - the executable these tests drive

### Related Functions
- [R8 Fixture Generation](./01-r8-fixture-generation.md) - produces the obfuscated inputs and the mapping
- [Fingerprint Survival Measurement](./03-fingerprint-survival.md) - measures the preconditions of the same fixtures

## Implementation Notes

The evaluation side reads the report with `MatchEvaluation.evaluate(report, truth, null)`
over a `MatchTruth` built from `MappingFile.parse(...)` and the class names of the base jar.
The counters the tests assert on are `credible()`, `confusion()`, `falseLibraryOnApp()`,
`wrongOtherKind()`, `fullRows()` and `top1ExactPrimary()`.

The fixture application sources are read from the class path resource prefix
`/match/fixture-app/`; the annotate half of the three tests duplicates the ten source names
so the classes can be compiled in-process with `ClassFileFixtures.compileDirectory(...,
"--release", "8")`. The apply and split tests deliberately read their counts from the run's
own report instead of pinning them, leaving the fixture acceptance pins to a separate stage
of the work.
