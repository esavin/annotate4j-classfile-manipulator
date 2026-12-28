# Matching Rules Tests

## Description

The tests of the decision rules themselves: the thresholds of `MatchOptions`, the local pass
and its fired rule codes, the relational passes that grow the anchor map, the contributor
analysis of merged classes, and the experimental wave. Each rule is exercised on a synthetic
base the test builds, so one test names one rule and the code the report spells for it.

## Key Features

- `MatchOptionsTest` — the safe defaults (`minEvidence` 5, `minR` 0.60, `minP` 0.00,
  `minRare` 2, `gap` 0.15, `beta` 0.50, `altR` 0.03, `maxAlt` 8, `usePreservedNames` true,
  `passes` 6) and the contributor defaults (`mixMinR` 0.35, `mixMinP` 0.20, `mixRare` 2,
  `mixGap` 0.15, `maxSources` 6, `libShare` 0.85) with `MatchOptions.DEFAULTS`,
  `MatchOptions.DEFAULT_PASSES` and `MatchOptions.DEFAULT_MAX_SOURCES`; the `with...` withers
  copy and never mutate; `serialize()` is byte-stable and spells every parameter, including the
  trailing `wave2` key; the wave is off by default (`DEFAULT_WAVE2`, `WAVE_MIN_R` 0.50,
  `WAVE_MIN_P` 0.08, `WAVE_MIN_RARE` 1); `MatchOptions.parse` composes overrides over the
  defaults and rejects unknown keys, missing values and ill-typed values with
  `IllegalArgumentException`.
- `MatcherTest` — one test per rule code: `M-WEAK-EVIDENCE`, `M-NO-CANDIDATE`, `M-STRUCTURE`,
  `M-RECALL`, `M-RARE`, `M-AMBIGUOUS`, `M-TWO-KINDS`, `M-NAME-AMBIGUOUS`, the precision rule
  `M-PRECISION` (off by default), plus the anchors of the pass 0, `usePreservedNames=false`,
  the twins before `M-TAKEN`, the uniqueness among the singletons and against an anchor, two
  versions of one name giving one result, and determinism over the orders of the sources and of
  the input.
- `MatcherRelationalTest` — the relational passes 2..K: a neighbour of an anchor takes the
  anchored `F`/`BC`/`SUB` tokens and gets its verdict only in the relational passes; the
  anchors grow after every pass and their names are protected; the run stops when a pass adds
  no new full verdict, `passes` being the ceiling; twins of a later pass keep no name and no
  `M-TAKEN`; `passes=1` repeats the local pass; `usePreservedNames=false` drops only the free
  anchors; the base carries the relational reads of its variants; the handler at passes one
  writes the pinned local report.
- `ContributorRulesTest` — a merged class is taken apart into its sources: two library donors
  give LIBRARY with no name and the sources in the stats cell, an application donor makes the
  verdict APP, a coverage of 60–84% stays MIXED with `M-PARTIAL`; a rival stops the search only
  when it explains the same tokens; `mixRare`/`mixMinP` cut a chance explanation; the structure
  filter of the passes does not apply to a donor; `maxSources` bounds the search; a contributor
  verdict becomes no anchor and lends no name; a class the passes decided keeps its row; the
  kind column carries the source count; `passes=1` agrees with the default run on local evidence.
- `MatcherWave2Test` — the experimental wave: only the `wave2` rule key turns it on, the classes
  the passes and the contributor analysis left without a verdict take `LIKELY_LIBRARY` under the
  wave thresholds, never LIBRARY; the wave row carries no name and no band, gives no anchor,
  leaves decided classes untouched and decides nothing its own rules did not decide.

## Related Documentation

### Technical Details
- [Test Suite Architecture](../../design/test-match/01-test-suite-architecture.md) - test taxonomy, fixtures and assertions

### Source Files
- src/test/java/annotate4j/classfile/manipulator/match/MatchOptionsTest.java - the parameters, the withers and the rule overrides
- src/test/java/annotate4j/classfile/manipulator/match/MatcherTest.java - the decision rules of the local pass
- src/test/java/annotate4j/classfile/manipulator/match/MatcherRelationalTest.java - the relational passes and the anchor growth
- src/test/java/annotate4j/classfile/manipulator/match/ContributorRulesTest.java - the contributor analysis of merged classes
- src/test/java/annotate4j/classfile/manipulator/match/MatcherWave2Test.java - the experimental wave

### Related Functions
- [Fingerprint, Index and Anchor Tests](./01-fingerprint-index-and-anchor-tests.md) - the fingerprints and the base the rules read
- [Report, Truth and Evaluation Tests](./03-report-truth-and-evaluation-tests.md) - the codes these rules fire as report rows

## Implementation Notes

The matcher tests build their bases as jars of compiled fixtures and run the matcher over a
`ClassSpace` of the input; the assertions read the verdict, the award name, the alternatives
and the fired codes of each class. Determinism is pinned by running the same base with the
input and the source orders permuted. `MatcherRelationalTest` also drives the
`annotate4j.classfile.manipulator.handler.KnownMatch` handler with a captured `PrintStream` to
pin the report the handler writes at `passes=1`.
