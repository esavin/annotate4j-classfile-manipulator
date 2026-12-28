# Match Manipulator Tests Design

The test suite of the match manipulator is built out of compiled fixtures, an opt-in dataset and
byte-level determinism assertions: `focused` tests pin one rule, token type or metric on classes
the testkit compiles, `bench` tests measure the implementation over the aligned dataset named by
`bench.dataset` and pin the published numbers, and two report-only spikes measure research
questions without entering the matcher.

## Documents

- [Test Suite Architecture](./test-match/01-test-suite-architecture.md) — the test groups, the dataset harness, the publish-then-pin practice, the report-only spikes and the architecture guard

See also the module index: [Match Manipulator Tests](../functions/test-match.md)
