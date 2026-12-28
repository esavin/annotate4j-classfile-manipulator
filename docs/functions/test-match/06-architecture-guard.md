# Architecture Guard

## Description

A single focused test that enforces the architectural rule of the match package: no source of
`src/main/java/annotate4j/classfile/manipulator/match` may import the operation model
`annotate4j.classfile.structure.operation`. Fingerprints and match decisions must stay
comparable with a plain walk of the same bytes, so the package reads the operands of the
instructions out of `code[]` at the offsets `InstructionWalker.walk(byte[])` gives and reads the
constant pool through the model itself.

## Key Features

- Walks every `.java` file under `src/main/java/annotate4j/classfile/manipulator/match` (the
  directory resolved from the `basedir` system property, defaulting to `.`) and fails on the
  first line matching the forbidden import pattern.
- Guards both the plain and the static import form of the operation model.
- Fails with the offending `path:line` and the reason when the rule is broken, and fails when
  the match package holds no sources at all (so the guard cannot pass vacuously).

## Related Documentation

### Technical Details
- [Test Suite Architecture](../../design/test-match/01-test-suite-architecture.md) - test taxonomy, fixtures and assertions

### Source Files
- src/test/java/annotate4j/classfile/manipulator/match/MatchArchitectureTest.java - the architecture guard of the match package

### Related Functions
- [Fingerprint, Index and Anchor Tests](./01-fingerprint-index-and-anchor-tests.md) - the fingerprint tokens the rule keeps walkable

## Implementation Notes

The guard is the `focused` test `theMatchPackageDoesNotImportTheOperationModel` in
`MatchArchitectureTest`. Its regex constant `FORBIDDEN` matches an optional `static` followed by
the fully qualified operation-model package, and the source root is
`basedir().resolve(Path.of("src", "main", "java", "annotate4j", "classfile", "manipulator",
"match"))`. It reads source files as text and never compiles them.
