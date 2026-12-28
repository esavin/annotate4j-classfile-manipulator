# Access Flag and Documentation Guards Function

## Description

Two module-level guard tests that back statements the module makes about itself: the printing of
a method's access flags respects the major version of the class file, and the repository's own
documentation under `docs/` is checked mechanically instead of only written down.

## Key Features

- **`strictfp` depends on the major version** (`AccessFlagPrintingTest`). The value `0x0800` of
  the `access_flags` of a method is the `strictfp` flag only in a class file whose major version
  is 46 through 60: `strictfpIsPrintedOnlyForMajorVersions46Through60` compiles one source with
  `--release 8`, rewrites the class file to the versions 45.3, 46.0, 52.0, 60.0, 61.0 and 69.0
  with `ClassFileFixtures.withVersion`, loads it with `ClassFileFixtures.load` and reads
  `method.getMethodAccessProperties()`.
- **A method that does not know its version keeps the existing printing.** A bare `new Method()`
  with `accessFlags` 0x0801 still prints `strictfp` and `public`: without the version of the
  class file the printing of `0x0800` does not change.
- **The class flag worker names the unknown class flags.** `ClassAccessFlagWorker.doWork(loaded)`
  returns the flags of a class: `ACC_PUBLIC | ACC_SUPER` stays `public class`, and
  `ACC_SYNTHETIC` (0x1000), `ACC_ANNOTATION` (0x2000, with `interface`), `ACC_ENUM` (0x4000) and
  `ACC_MODULE` (0x8000) are named rather than silently dropped.
- **The documentation test** (`DocumentationTest`) checks the rules of the documentation on the
  repository's `docs/` directory, located from the `basedir` system property:
  - the docs root holds exactly `README.md`, `update-documents.md`, `project-conventions.md`,
    `functions` and `design`, and the documents of `functions/` and `design/` are named
    `<number>-<name>.md` with lower-case words and unique numbers and no subfolder;
  - every relative link of the root `README.md` and of every document under `docs/` resolves
    (links inside fenced code blocks are templates, not navigation, and are ignored);
  - every cited repository path of the form `src/...` exists in the tree;
  - every document of `functions/` and `design/` is linked from `docs/README.md`, and the hub
    keeps its `## Function Documentation` and `## Technical Design Documents` sections;
  - every fenced `java` block that declares a `public class`, in the root `README.md` and in
    `docs/functions/`, compiles against the current API and runs its `main`.

## Related Documentation

### Technical Details
- [Corpus Harness Design](../../design/test-corpus/01-corpus-harness-design.md) - the shared fixtures the access flag test compiles with
- [Documentation System](../docs.md) - the documentation layout the documentation test enforces

### Source Files
- src/test/java/annotate4j/classfile/tests/AccessFlagPrintingTest.java - the version-aware printing of access flags
- src/test/java/annotate4j/classfile/tests/docs/DocumentationTest.java - the documentation test over the repository docs

### Related Functions
- [Worker Pipeline](../worker-pipeline.md) - `ClassAccessFlagWorker` under test
- [Corpus Fixtures and Spaces](./01-corpus-fixtures-and-spaces.md) - `ClassFileFixtures` compilation of the small sources

## Implementation Notes

`AccessFlagPrintingTest` compiles its one source as
`ClassFileFixtures.compile("Sample", STRICTFP_SOURCE, "--release", "8")` and looks the method up
by `method.getMethodName()` in `loaded.getMethodList()`. `DocumentationTest` reads every document
as UTF-8, strips fenced blocks before matching links with the pattern
`(?!!)\[[^]]*]\(\s*([^)\s]+)\s*(?:"[^"]*")?\s*\)`, compiles an example with
`ToolProvider.getSystemJavaCompiler()` against `System.getProperty("java.class.path")`, and runs
its `main` in a `URLClassLoader` whose parent is its own class loader while the `annotate4j.core`
logger is set to `Level.SEVERE` (core logs one warning per load tree for a class file). It fails
when fewer than two runnable examples are found. The rule table check of the model is not
repeated here because the validator lives in annotate4j-classfile.
