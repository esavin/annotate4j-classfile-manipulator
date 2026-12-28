# Documentation Hub and Map Function

## Description

`docs/README.md` is the navigation hub of the project documentation. It introduces the library,
maps the repository (build, dependencies, CI jobs, tests and the `annotate4j.classfile.manipulator`
packages) and links every capability document of `docs/functions/` and every technical design
document of `docs/design/`. A reader starts here to find the source that implements a capability.

## Key Features

- **Project identity and build facts** — the default branch `master`, the artifact
  `io.github.esavin:annotate4j-classfile-manipulator:1.0`, the Maven build with Java release `21`,
  TestNG `7.9.0` and `maven-surefire-plugin` `3.2.5`, the compile dependency
  `io.github.esavin:annotate4j-classfile:1.0` and the test-scoped corpus jars.
- **CI jobs** — `verify` on the JDK matrix, `known-match-r8` with the `r8-fixtures` profile, and the
  `rename-sweep` acceptance run; the two package-boundary guards (`src/main/java` imports no
  `java.lang.classfile`; the match package imports no
  `annotate4j.classfile.structure.operation`) are described against the workflow
  `.github/workflows/build.yml`.
- **Test layout** — where the corpus tests, the renaming program test, the match tests, the
  `jdk24-differential` sources and the `r8-fixtures` / `dex2jar` sources live.
- **Java package map** — one bullet per package under `annotate4j.classfile.manipulator`
  (`space`, `link`, `pool`, `rename`, `handler`, `worker`, `match`) naming its central classes and
  the directory of its source files.
- **Model boundary** — the classes taken from `annotate4j-classfile` (`ClassFileDescriptor`,
  `ClassFile`, `EntrySizeSupportLoader`, `EntrySizeDumpBuilder`, `OperationList`,
  `ValidationContext`, `RuleBasedClassFileValidator`, `ModifiedUtf8`, `Descriptors`, `Signatures`)
  are named as dependency, not re-documented; the two main jars share no package.
- **Entry points** — `annotate4j.classfile.manipulator.space.ClassSpace.load(Path)` / `add(Path)` /
  `write(Path)`, `ClassSpace.linker()`, `annotate4j.classfile.manipulator.rename.Renamer`,
  `annotate4j.classfile.manipulator.handler.RenameSweep` and
  `annotate4j.classfile.manipulator.handler.StubGenerator`.
- **Two fixed navigation sections** — `## Function Documentation` and `## Technical Design Documents`.
  Every document of `docs/functions/` and `docs/design/` must be linked from one of them, and the
  section headings must not be deleted or renamed.
- **Maintenance section** — `## Maintaining This Documentation` points at
  `update-documents.md` and `project-conventions.md` and summarizes the update rules.
- **Footers** — the hub ends with `*Last updated: ...*` and `*Areas: annotate4j-classfile-manipulator*`.

## Related Documentation

### Technical Details
- [Documentation System Design](../../design/docs/01-documentation-system.md) - the three-level layout and its enforcement

### Source Files
- docs/README.md - the navigation hub itself

### Related Functions
- [Documentation Maintenance Rules and Conventions](./02-maintenance-rules-and-conventions.md) - the rule files the hub's maintenance section points at
- [Documented Capabilities and Designs](./04-documented-capabilities-and-designs.md) - the documents the hub links
- [Documentation Verification](./03-documentation-verification.md) - the test that asserts the hub's navigation is complete

## Implementation Notes

The hub is plain markdown at the docs root; `DocumentationTest.testEveryDocumentIsLinkedFromTheHub`
asserts that it contains both navigation headings and links every file of `docs/functions/` and
`docs/design/` by its file name. Links to sibling repositories use absolute GitHub URLs, never
`../` paths. A new capability or design document is only complete once its link is added here.
