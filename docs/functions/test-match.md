# Match Manipulator Tests

The TestNG suite of the match manipulator, living in
`src/test/java/annotate4j/classfile/manipulator/match`. It is split into two groups: the
`focused` tests build synthetic fixtures with `ClassFileFixtures`/`JarFixtures` and pin one rule,
one token type or one metric each, while the `bench` tests measure the implementation end to end
over the aligned dataset directory named by the `bench.dataset` system property (and, for the
spikes, the match report named by `bench.matchReport`) and skip with an explicit reason when the
property is absent. Two report-only spikes — the R8 naming-order spike and the method-region
provenance spike — live beside the tests as `main` programs with their own determinism and
boundary tests, and one architecture guard keeps the match package off the operation model.

## Documents

- [Fingerprint, Index and Anchor Tests](./test-match/01-fingerprint-index-and-anchor-tests.md) — the local fingerprint tokens and the renaming invariant, the typed known base, the relational indexes, the anchored tokens and the platform names
- [Matching Rules Tests](./test-match/02-matching-rules-tests.md) — `MatchOptions`, the decision rules of the local pass, the relational passes, the contributor analysis and the experimental wave
- [Report, Truth and Evaluation Tests](./test-match/03-report-truth-and-evaluation-tests.md) — the report TSV and problems, the mapping reader, the truth model and the evaluation metrics
- [Bench Acceptance Tests](./test-match/04-bench-acceptance-tests.md) — the dataset runs of the handler, the extended base, the base index, the truth and the stored reports
- [Spike and Sanity Tests](./test-match/05-spike-and-sanity-tests.md) — the naming-order and region-provenance spikes with their determinism and boundary tests, and the method-hash normalization sanity
- [Architecture Guard](./test-match/06-architecture-guard.md) — the rule that the match package never imports the operation model

Design overview: [Match Manipulator Tests Design](../design/test-match.md)
