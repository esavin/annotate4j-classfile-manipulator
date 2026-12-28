# Documentation Verification Function

## Description

`DocumentationTest` turns the machine-checkable part of the documentation rules into a build
failure: it runs with `mvn test` and asserts the layout of the docs root, the naming of the
documents, that every relative link and every cited `src/...` path exists, that the hub keeps its
navigation sections and links every document, and that the Java examples of the hub and of
`docs/functions/` compile and run against the current API.

## Key Features

- **`testTheDocsRootHoldsExactlyTheDeclaredEntries`** — the docs root must hold exactly
  `README.md`, `update-documents.md`, `project-conventions.md`, `functions` and `design`
  (`DOCS_ROOT_ENTRIES`); `functions/` and `design/` hold regular files only, each named
  `<number>-<name>.md` (`DOC_NAME`) with a number used once per directory.
- **`testEveryRelativeLinkResolves`** — every non-absolute markdown link of the root `README.md` and
  of every file under `docs/` resolves to an existing path (the anchor of a `#fragment` is
  stripped); links inside fenced code blocks are ignored as templates and snippets; every inspected
  document must link to at least one document of the repository.
- **`testEveryCitedSourcePathExists`** — every token matching `src/[A-Za-z0-9/._-]+` in those
  documents exists in the tree, so a citation of a deleted or renamed file fails the build.
- **`testEveryDocumentIsLinkedFromTheHub`** — `docs/README.md` exists, keeps the headings
  `## Function Documentation` and `## Technical Design Documents`, and links every file of
  `docs/functions/` and `docs/design/` by file name.
- **`testJavaExamplesCompileAndRunAgainstTheCurrentApi`** — every fenced `java` block in the root
  `README.md` and in `docs/functions/` that contains `public class` is written to a temporary
  directory, compiled with `javax.tools.JavaCompiler` against the test classpath, and — when it
  declares `public static void main(String[]` — its `main` is invoked through a `URLClassLoader`;
  the suite requires at least two such examples.

## Related Documentation

### Technical Details
- [Documentation System Design](../../design/docs/01-documentation-system.md) - the rules and how this test enforces them

### Source Files
- src/test/java/annotate4j/classfile/tests/docs/DocumentationTest.java - the documentation test itself
- docs/update-documents.md - the quality checklist the test walks
- docs/README.md - the hub whose navigation the test asserts

### Related Functions
- [Documentation Maintenance Rules and Conventions](./02-maintenance-rules-and-conventions.md) - the rules the test asserts
- [Documentation Hub and Map](./01-documentation-hub-and-map.md) - the hub checked for its two navigation sections

## Implementation Notes

The test resolves the repository root from the surefire system property
`basedir` (`System.getProperty("basedir", ".")`); the inspected documents are the root `README.md`
plus every file found by walking `docs/`. Fenced code blocks are removed before links are matched,
so a template link inside a code fence is not treated as a navigation link.

While an example's `main` runs, the logger `annotate4j.core` is raised to `Level.SEVERE` and
restored afterwards, because core logs a WARNING per load tree for a structure without a
`setConstantPoolList` setter — expected for a class file. The validator rule-table check of
`annotate4j-classfile` is not repeated here, because the validator lives in the model repository.
