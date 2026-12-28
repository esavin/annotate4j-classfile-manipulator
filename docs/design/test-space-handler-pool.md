# Space, Handler and Pool Tests Design

The test module of the class space, the jar writers, the handler command lines and the constant
pool editor is built on two practices: every class file, jar or model a test needs is compiled or
laid out byte by byte inside the test through the shared fixture API of the testkit, and every
fault path is driven from outside through the `hook(...)` seams of `JarWriter`,
`EntryJarWriter`, `KnownMatchApply` and `RenameSweep`. The design note below describes that
suite layout, the fixture practice and the hook seams the tests use.

## Documents

- [Test Suite Architecture Design](./test-space-handler-pool/01-test-suite-architecture.md) — the package layout, the compiled and byte-built fixtures and the hook seams for injecting failures
