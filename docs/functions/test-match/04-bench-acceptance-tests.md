# Bench Acceptance Tests

## Description

The `bench` group of the module: the match implementation measured end to end over the aligned
dataset directory named by the `bench.dataset` system property (`mapping.txt`,
`obf-release.jar`, `app-classes.jar`, `known/lib`, `reports/`). The tests publish their measured
numbers on stdout and pin them as constants; without the property they declare the reason and
skip, so an ordinary offline build stays green.

## Key Features

- `KnownMatchBenchTest` — the real `KnownMatch` acceptance run: `--known known/lib`,
  `--known-app app-classes.jar`, `--mapping mapping.txt`, `--expect-mapping`, `--report ...`
  over the safe defaults, with the hard gates asserted as they stand (false `LIBRARY` on the
  application truth at most 1%, never a wrong-kind name), the recall and the primary names
  pinned with a slack, the contributor verdicts pinned beside them. A second run of the same
  command line must write a byte-identical report; a run without the application base
  (`libonly`) shows the false verdicts growing; the experimental run adds `--rule wave2=true`
  and its additions are evaluated against the baseline report of the safe default.
- `KnownMatchExtendedBaseBenchTest` — the extended-base check: the same command line plus six
  more `--known` sources taken from the test class path (artifacts the dataset base never holds
  and other versions of coordinates it does hold); the false `LIBRARY` rate must stay within one
  percentage point of the baseline and no wrong-kind name may stand.
- `KnownIndexBenchTest` — the dataset base built with
  `new KnownIndex.Builder().addLibrary(known/lib).addApplication(app-classes.jar).build()`:
  one variant per class, no kind conflict, no diagnostics, and the posting policy of the widest
  token (`documentFrequency("C:java/lang/Object")` above `KnownIndex.DF_MAX`, so `postings`
  stays empty).
- `MappingFileBenchTest` — the mapping of the dataset gives the expected category counts.
- `MatchTruthBenchTest` — the truth model over the dataset gives the expected counts of the
  input classes, of the credible truth, of the LIBRARY, APP and VENDORED kinds and of the
  unique primaries beside the synthesized and multi-source classes.
- `MatchEvaluationBenchTest` — the stored reports of the dataset (`MatchBench.report("safe-r60")`,
  `"best5"`, `"best5-nw"`, `"best5-libonly"`) re-evaluated: the safe default keeps every gate,
  the `minR` floor costs false verdicts, the wave adds recall without new false verdicts, and
  without the application base the safety drops.

## Related Documentation

### Technical Details
- [Test Suite Architecture](../../design/test-match/01-test-suite-architecture.md) - test taxonomy, fixtures and assertions

### Source Files
- src/test/java/annotate4j/classfile/manipulator/match/MatchBench.java - the shared access to the dataset behind `bench.dataset`
- src/test/java/annotate4j/classfile/manipulator/match/KnownMatchBenchTest.java - the end-to-end acceptance run of the handler
- src/test/java/annotate4j/classfile/manipulator/match/KnownMatchExtendedBaseBenchTest.java - the extended-base safety check
- src/test/java/annotate4j/classfile/manipulator/match/KnownIndexBenchTest.java - the base at dataset scale
- src/test/java/annotate4j/classfile/manipulator/match/MappingFileBenchTest.java - the mapping of the dataset
- src/test/java/annotate4j/classfile/manipulator/match/MatchTruthBenchTest.java - the truth of the dataset
- src/test/java/annotate4j/classfile/manipulator/match/MatchEvaluationBenchTest.java - the stored reports re-evaluated

### Related Functions
- [Report, Truth and Evaluation Tests](./03-report-truth-and-evaluation-tests.md) - the same evaluator on hand-counted fixtures
- [Spike and Sanity Tests](./05-spike-and-sanity-tests.md) - the spikes that also read the dataset

## Implementation Notes

`MatchBench` is the single door to the dataset: `available()` answers whether the property is
set, `mapping()`, `inputJar()`, `inputClasses()`, `appClasses()`, `truth()` and `report(name)`
resolve the dataset files, and an absent property raises `MatchBench.Skip` with the reason.
`MatchBench.VENDORED_PREFIXES` is the vendored prefix set the truth is built with. The
handler runs go through `new KnownMatch().run(args, stream)` inside `LoaderWarnings.silence()`
and the exit code plus the captured summary are asserted; the summary ends with `RESULT: OK`.
`KnownMatchBenchTest` keeps its measured numbers behind the `PINS_TAKEN` flag and publishes
them with `System.out.println` before asserting them.
