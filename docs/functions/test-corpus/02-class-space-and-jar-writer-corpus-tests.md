# Class Space and Jar Writer Corpus Tests Function

## Description

The two corpus tests of the class space and the jar writer: each artifact of the corpus is
loaded as a `ClassSpace` and the nodes, entries, versions and declared class files of the space
are compared with what the artifact holds; then every artifact is written back and compared with
the original jar. Both tests run the artifacts in parallel — one space per artifact.

## Key Features

- **The artifacts load with their nodes, entries and versions** (`ClassSpaceCorpusTest`). The
  two multi-release jars give one node per class and one node per module descriptor — named by
  the module, with an empty base file — and `lucene-core-2.9.4`, a plain jar, gives exactly one
  node per class file. The test walks the declarations of a class across its files: in
  jackson-core `FastIntegerMath` has a file for the versions 11, 17, 21 and 22 next to its base
  file, and the field `x` of `BigSignificand` is an `int[]` in the base file and a `byte[]` in
  the file of the version 11.
- **Expected shapes are declared as data.** The test holds a `private record Artifact(String
  name, int classes, String module, int classFiles, int entries)` and a list of the three
  artifacts it checks (`jackson-core-2.18.3`, `snakeyaml-2.3`, `lucene-core-2.9.4`); the loads
  run through `ClassSpace.load(Corpus.artifacts().get(artifact.name()))` on a parallel stream
  and failures are collected, sorted and asserted together.
- **Every artifact is written back equal to itself** (`JarWriterCorpusTest`). All seven
  artifacts are loaded and written to a temporary directory; the written jar is compared with
  the source at the level the writer promises — the names of the entries and their order, the
  content of every entry, the time and the comment. The multi-release entries and the module
  descriptors are all in place.
- **Versioned class files are counted per artifact.** `JarWriterCorpusTest` declares a
  `private record Artifact(String name, int classFiles, int versioned, int entries)` for the
  seven artifacts and asserts that the written jar keeps the versioned entries
  (`jackson-core-2.18.3` and `snakeyaml-2.3` are multi-release; the other five are not).

## Related Documentation

### Technical Details
- [Corpus Harness Design](../../design/test-corpus/01-corpus-harness-design.md) - the parallel, failure-collecting shape of the corpus tests
- [Corpus Fixtures and Spaces](./01-corpus-fixtures-and-spaces.md) - where the artifact jars are named

### Source Files
- src/test/java/annotate4j/classfile/tests/corpus/ClassSpaceCorpusTest.java - the class space over three artifacts
- src/test/java/annotate4j/classfile/tests/corpus/JarWriterCorpusTest.java - the jar writer round trip over all seven artifacts
- src/test/java/annotate4j/classfile/tests/corpus/CorpusSpaces.java - the corpus-to-`ClassSpace` adapter used by the sources without a source root

### Related Functions
- [Linker and Pool Corpus Oracles](./03-linker-and-pool-corpus-oracles.md) - the linker over the same artifacts
- [Class Space Tests](../test-space-handler-pool.md) - the focused tests of the same mechanism

## Implementation Notes

Both tests declare `@Test(dependsOnGroups = "focused", ignoreMissingDependencies = true)` on
their methods: a defect of the mechanism shows in the focused tests first, and the corpus test
still runs alone when the class is run on its own. Failures are gathered into a
`Collections.synchronizedList`, sorted and joined into the assertion message; both tests print a
`[corpus]` summary line. The jar writer test compares through
`annotate4j.classfile.JarComparison` and writes into `Files.createTempDirectory("jarwriter-corpus")`.
The expected counts are data of the artifact, so they are asserted as the record fields of the
test rather than derived from the space.
