# Rename and Link Tests Design

The design of the test suites of the link manipulator and the rename manipulator: how a test builds
its class space from compiled sources, how the classes outside the space are kept deterministic, and
how a result is verified — through the model, through a class loader that runs the written jar, and
through the independent oracles that stand around a renaming.

## Documents

- [Test Suite Architecture](./test-rename-link/01-test-suite-architecture.md) — the fixture, provider, assertion and verification layers of the suites
