# Corpus Fixtures and Spaces Function

## Description

The harness that brings the shared corpus into the manipulator's `ClassSpace`: a corpus
source or artifact is turned into a class space through the public API of the space only, and
the spaces of the read-only corpus tests are built once per JVM and shared. `CorpusFixturesTest`
pins the shape of the corpus itself — the seven artifacts it names and the one-entry-per-file
correspondence between a source and its space.

## Key Features

- **One space per source, through a jar.** `CorpusSpaces.spaceOf(Source)` packs the files of a
  corpus source into a jar with `JarFixtures` and loads it with `ClassSpace.load(Path)`;
  `CorpusSpaces.entryOf(CorpusFile)` does the same for a single class file and returns its
  `ClassFileEntry`. Bytes and paths are kept as they were, and a file becomes the entry of the
  class it declares whatever its path is.
- **A read-only per-JVM cache.** `LinkerSpaces.of(Source)` and `LinkerSpaces.of(String artifact)`
  cache one `ClassSpace` per source or per artifact name in a `ConcurrentHashMap`, built under
  `LoaderWarnings.silence()`. The read-only linker tests share these spaces; a test that changes
  a model builds a space of its own.
- **The corpus names seven artifacts.** `CorpusFixturesTest.testTheCorpusNamesItsSevenArtifacts`
  asserts that `Corpus.artifacts()` returns exactly `lucene-core-2.9.4`, `guava-r07`,
  `jsr305-3.0.2`, `commons-lang3-3.4`, `kotlin-stdlib-1.0.7`, `jackson-core-2.18.3` and
  `snakeyaml-2.3`, in that order, each an existing `.jar` file.
- **Every source without a source root becomes a space.** Every `Source` of `Corpus.sources()`
  whose name does not start with `artifact ` becomes a `ClassSpace` whose entries are class files
  only, one per file of the source, with the original bytes and the original path.
- **One file of the corpus becomes one entry.** `CorpusSpaces.entryOf(CorpusFile)` is asked of
  every file: `originalBytes()` and `originalPath()` equal the file's, `binaryName()` is the name
  `this_class` spells in the constant pool, a module descriptor becomes a module entry, and a
  path under `META-INF/versions/` would have to report `version()` -1, and the assertion says
  the corpus has no such layout ("the corpus has no multi-release layout").

## Related Documentation

### Technical Details
- [Corpus Harness Design](../../design/test-corpus/01-corpus-harness-design.md) - how the corpus is adapted, cached and parallelized
- [Class Space and Jar Writer Corpus Tests](./02-class-space-and-jar-writer-corpus-tests.md) - the consumers of the artifacts through `Corpus.artifacts()`

### Source Files
- src/test/java/annotate4j/classfile/tests/corpus/CorpusSpaces.java - the corpus-to-`ClassSpace` adapter
- src/test/java/annotate4j/classfile/tests/corpus/LinkerSpaces.java - the per-JVM read-only space cache
- src/test/java/annotate4j/classfile/tests/corpus/CorpusFixturesTest.java - the TestNG test of the corpus fixtures

### Related Functions
- [Linker and Pool Corpus Oracles](./03-linker-and-pool-corpus-oracles.md) - the read-only tests that share `LinkerSpaces`

## Implementation Notes

`CorpusSpaces` and `LinkerSpaces` are package-private final helpers of
`annotate4j.classfile.tests.corpus` with private constructors. `Corpus`, `Corpus.Source`,
`Corpus.CorpusFile` and `LoaderWarnings` are supplied by the `annotate4j-classfile-testkit`
dependency and live in the same package name. `CorpusFixturesTest` is annotated
`@Test(groups = "focused")`, and it silences the loader warnings with
`try (LoaderWarnings ignored = LoaderWarnings.silence())` around the corpus walk. The API:

```java
static ClassSpace spaceOf(Source source) throws IOException, FieldReadException, ClassSpaceException
static ClassFileEntry entryOf(CorpusFile file) throws IOException, FieldReadException, ClassSpaceException
static ClassSpace of(Source source)
static ClassSpace of(String artifact)
```
