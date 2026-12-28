# Space, Handler and Pool Tests

The TestNG suite of the class space, the jar writers, the handler commands and the constant-pool
editor. It lives in three packages — `src/test/java/annotate4j/classfile/manipulator/space`,
`.../manipulator/handler` and `.../manipulator/pool` — and every class in them is a `focused`
group test that builds its own synthetic fixtures by compiling Java sources in the test
(`ClassFileFixtures`), packing them into jars (`JarFixtures`) and comparing jars back
(`JarComparison`) through the shared fixture API of the `annotate4j-classfile-testkit`
dependency. The space tests pin how a jar or directory becomes a `ClassSpace` and how the space
is written back; the writer tests pin the promises of `JarWriter` and `EntryJarWriter`; the
handler tests drive the `KnownMatch` and `RenameSweep` command lines end to end; the pool tests
pin the operations, the limits and the undo log of `PoolEditor`.

## Documents

- [Class Space Tests](./test-space-handler-pool/01-class-space-tests.md) — loading jars, directories and hand-made models into a `ClassSpace`, multi-release layouts, module descriptors and refusals
- [Jar Writer Tests](./test-space-handler-pool/02-jar-writer-tests.md) — the round-trip, change, fault, preflight and signature promises of `JarWriter`
- [Filtered Entry Writer Tests](./test-space-handler-pool/03-entry-jar-writer-tests.md) — `EntryJarWriter` and its subset of stored entries
- [Known Match Handler Tests](./test-space-handler-pool/04-known-match-handler-tests.md) — the `KnownMatch` command line: matching run, report, rule overrides, truth and evaluation gates
- [Known Match Apply Tests](./test-space-handler-pool/05-known-match-apply-tests.md) — the `--rename` apply pipeline: requests, discard, post-check, gates and signatures
- [Split and Mapping Output Tests](./test-space-handler-pool/06-split-and-mapping-output-tests.md) — the `--split` parts and the `--mapping-out` mapping of the apply pipeline
- [Rename Sweep Tests](./test-space-handler-pool/07-rename-sweep-tests.md) — the acceptance modes of `RenameSweep`: roundtrip, classes, members and families
- [Pool Editor Tests](./test-space-handler-pool/08-pool-editor-tests.md) — the operations of `PoolEditor`: texts, name-and-type pairs, copies, class names, redirects and in-place roles
- [Pool Editor Limit Tests](./test-space-handler-pool/09-pool-editor-limit-tests.md) — the full-pool limit, the atomic refusal of a chain, index-based lookups and indexes above a signed short
- [Pool Editor Undo Tests](./test-space-handler-pool/10-pool-editor-undo-tests.md) — the undo log, the inverse order and the rollback of a failed operation
- [Test Suite Architecture Design](../design/test-space-handler-pool.md) — the design index of the suite: layout, compiled fixtures and hook seams
