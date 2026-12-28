# Corpus and End-to-End Tests Design

The design of the corpus test harness of the manipulator: how the shared corpus is reached from
this repository, how its sources and artifacts become class spaces that the parallel test classes
can share, how the tests stay independent of the mechanism they check, and how the corpus tests
are ordered behind the focused ones.

## Documents

- [Corpus Harness Design](./test-corpus/01-corpus-harness-design.md) - the adapters, the read-only space cache, the independent oracles and the parallel, focused-group ordering of the corpus tests
