# Spike and Sanity Tests

## Description

The two report-only spikes of the module and the sanity check of method-body normalization.
A spike is a standalone `main` program living in the test tree: it reads jars and a match
report, writes its own tables into its own output directory and never touches the matcher. The
tests around them pin the form and the determinism of the runs, never the measured numbers.

## Key Features

- `NamingOrderSpike` — reads a mapping, the obfuscated output jar and a match report TSV and
  measures the R8 naming-order model: R1 simulates the generated counter of
  `SymbolGenerationUtils.numberToIdentifier` over the true iteration order, R2 reports the share
  of renamed classes that follow the original simple-name order with the inversions and the runs
  of the senior digit, R3 reports the anchors — the proven-name classes — pairwise adjacent by
  their counter values, and the oracle narrowing the base dictionary around an undecided class.
  Command line: `--mapping`, `--jar`, `--report`, `--known`, `--known-app`, `--out`; it writes
  `metrics.txt` and `order.tsv` (four cells: original, obfuscated, counter, step flag).
- `NamingOrderSpikeTest` — the bench test of the light run over the real dataset: needs
  `bench.dataset` and `bench.matchReport`, asserts the metrics spell the R1, R2 and R3 sections,
  every order row holds four cells with a decodable counter, and two runs of the same command
  line write byte-identical tables.
- `RegionProvenanceSpike` — the method-region provenance spike: the unit is one *input region ×
  donor segment* pair, with 64-bit normalized instruction events, segments cut at switches and
  exception-table boundaries, k-grams, an inverted index over the donor segments, a local
  alignment, and the report-only verdicts `DIRECT`, `INLINED`, `PARTIAL`, `AMBIGUOUS` and
  `NONE` plus a would-be class verdict (`APP`, `LIBRARY`, `MIXED`, `NONE`) that never enters
  `MatchResult`. Command line: `--input`, `--known`, `--classes`, `--out`; it writes
  `regions.tsv`, `classes.tsv` and `metrics.txt`. `--limit N` takes the first N classes of every
  pool.
- `RegionProvenanceSpikeTest` — the bench test of a limited run (`LIMIT = 40` classes per pool)
  over the dataset base, with the pools read from the report given by `bench.matchReport`: the
  three reports exist, the region rows spell the report-only verdicts, and two runs of one
  command line write byte-identical tables.
- `RegionSpikeBoundaryTest` — the report-only boundary, on a synthetic mini fixture: the
  `KnownMatch` pipeline runs before and after `RegionProvenanceSpike.main(...)` and the two
  match reports must be byte-identical, the spike report must hold the `DIRECT` region row, and
  the spike must have written only into its own output directory.
- `MethodHashSanityTest` — the fixture application `src/test/resources/match/fixture-app/` is
  compiled twice with `--release 8`; every method body of every non-module class is normalized
  to its opcode sequence through `InstructionWalker.walk(bytes)` and digested with SHA-256, in
  the buckets `|short` (at most eight opcodes), `|catch` and `|switch`. The test requires the
  same methods in the same order in both compilations and at least 85% of the short bodies
  identical (`SHORT_IDENTICAL_MIN`), and prints the shares.

## Related Documentation

### Technical Details
- [Test Suite Architecture](../../design/test-match/01-test-suite-architecture.md) - test taxonomy, fixtures and assertions

### Source Files
- src/test/java/annotate4j/classfile/manipulator/match/NamingOrderSpike.java - the R8 naming-order spike
- src/test/java/annotate4j/classfile/manipulator/match/NamingOrderSpikeTest.java - the form and determinism of the light run
- src/test/java/annotate4j/classfile/manipulator/match/RegionProvenanceSpike.java - the method-region provenance spike
- src/test/java/annotate4j/classfile/manipulator/match/RegionProvenanceSpikeTest.java - the form and determinism of the limited run
- src/test/java/annotate4j/classfile/manipulator/match/RegionSpikeBoundaryTest.java - the report-only boundary of the spike
- src/test/java/annotate4j/classfile/manipulator/match/MethodHashSanityTest.java - the normalization sanity of the method hashes
- src/test/resources/match/fixture-app/ - the fixture application compiled twice by the sanity test

### Related Functions
- [Bench Acceptance Tests](./04-bench-acceptance-tests.md) - the dataset acceptance runs the spikes read beside
- [Matching Rules Tests](./02-matching-rules-tests.md) - the matcher the spikes must leave untouched

## Implementation Notes

Both spikes take their protocol constants as fixed fields and sort everything with deterministic
tie-breaks, so two runs of one command line give byte-identical tables; the heavy full-pool runs
stay outside the tests because the base index of the dataset takes minutes. `MethodHashSanityTest`
is a `focused` test while the two spike tests are `bench` tests and skip with a `SkipException`
naming the missing property.
