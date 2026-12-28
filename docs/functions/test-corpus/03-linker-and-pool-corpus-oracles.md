# Linker and Pool Corpus Oracles Function

## Description

The corpus tests of the reference linker and the pool editor, and the independent oracle they
rest on. `SiteOracle` lists every index into the constant pool of a class file structure by
structure; the linker must find exactly the same sites over every source of the corpus, resolve
every reference the way the resolution audit of the corpus counted it, answer the usage index
deterministically, serve concurrent lookups, and edit the pool of real jars without drift.

## Key Features

- **An independent walk of the index fields** (`SiteOracle.of(ClassFile)`). The oracle uses the
  typed accessors of the model and a chain of `instanceof` over every structure and instruction —
  nothing of the linker, no reflection, no table of kinds. For every owner it returns the indexes
  it holds as `<kind>:<unsigned value>` in the order of the file; `SiteKind.NOT_POOL` fields (a
  counter, a length, a flag, an offset, a slot) hold no index and are not listed.
- **The linker finds what the oracle finds** (`LinkerCorpusTest`). Every source of the corpus
  becomes a space through `LinkerSpaces.of(source)` and its linker is built over it; every index
  the oracle finds must be a site of the linker with the same owner, kind and value, and the
  linker must find nothing else. The run also asserts that every `SiteKind` other than
  `NOT_POOL` occurs in the corpus and that at least 2600 class files are walked.
- **The audit numbers of the artifact hold** (`LinkerCorpusTest`). A second test pins, per
  artifact, how many `Utf8` entries are at once the name of a member and a string constant in
  `snakeyaml-2.3`, `jackson-core-2.18.3` and `guava-r07`.
- **Resolution outcomes** (`ResolutionCorpusTest`). Over the base files of the three artifacts
  every member reference gets one of the four outcomes of the audit and nothing is unresolved
  without a reason; every physical file is resolved in every runtime view that selects it,
  version-only files included; and the field `x` of `BigSignificand` (an `int[]` in the base
  file, a `byte[]` in the file of version 11) resolves in the versions that declare it.
- **The usage index** (`UsageIndexCorpusTest`). The snapshot is built over every file, view and
  site of the three artifacts, is the same twice (`snapshot.equals(linker.snapshot())`), and
  agrees with what the linker answers one question at a time: every resolution is the state of
  the snapshot and its address ends in ` / constant_pool #<index>`.
- **Concurrent lookups** (`ResolverConcurrencyTest`). Four threads take one fresh `Linker` and
  ask it, released together by a barrier, for every file of `snakeyaml-2.3` in different orders
  (forward, reverse and two coprime strides); no exception and every answer equal to the
  sequential run, over several rounds.
- **The pool editor over real jars** (`PoolEditorCorpusTest`). For each of the 1 297 physical
  class files of snakeyaml-2.3, jackson-core-2.18.3 and guava-r07 every class entry is set to the
  name it spells and every `Utf8` entry read as a type to the text it decodes to: nothing changes
  and the file is written as the source. A `Utf8` entry read in another role too is refused for
  that change, and one descriptor is really changed in place, found again by an independent walk
  of the pool, and restored by `undo()`.

## Related Documentation

### Technical Details
- [Corpus Harness Design](../../design/test-corpus/01-corpus-harness-design.md) - why the shared spaces are read-only and the pool test builds its own
- [Corpus Fixtures and Spaces](./01-corpus-fixtures-and-spaces.md) - `LinkerSpaces`, the cache these tests read

### Source Files
- src/test/java/annotate4j/classfile/tests/corpus/SiteOracle.java - the independent typed walk of every index field
- src/test/java/annotate4j/classfile/tests/corpus/LinkerCorpusTest.java - the linker over every source against `SiteOracle`
- src/test/java/annotate4j/classfile/tests/corpus/ResolutionCorpusTest.java - resolution outcomes and multi-release members
- src/test/java/annotate4j/classfile/tests/corpus/UsageIndexCorpusTest.java - the deterministic usage index
- src/test/java/annotate4j/classfile/tests/corpus/ResolverConcurrencyTest.java - concurrent lookups of one linker
- src/test/java/annotate4j/classfile/tests/corpus/PoolEditorCorpusTest.java - the pool editor over 1 297 class files

### Related Functions
- [Link Manipulator](../link-manipulator.md) - the linker, resolver and usage index under test
- [Member and Family Renaming Corpus Tests](./05-member-and-family-renaming-corpus-tests.md) - the renaming that consumes the same linker

## Implementation Notes

`SiteOracle` is a package-private final class with a private constructor; its entry point is
`static IdentityHashMap<Object, List<String>> of(ClassFile file)`, keyed by the owning structure
by identity. An attribute or element value the oracle does not know makes it throw
`AssertionError`, so a new structure of the model forces the oracle to be extended. An
undecodable `code[]` (`getOperationList() == null`) yields no instruction sites, and the walk
value is masked as `index & 0xFFFF` for a `short` and `index & 0xFF` for the `ldc` byte operand.
`LinkerCorpusTest`, `ResolutionCorpusTest`, `UsageIndexCorpusTest` and `ResolverConcurrencyTest`
take their spaces from `LinkerSpaces` because the linker changes no model. `PoolEditorCorpusTest`
loads its own space per artifact with `ClassSpace.load(Corpus.artifacts().get(artifact))` — it
edits a descriptor in place while the other corpus classes read the shared spaces concurrently,
and an `undo()` under a `finally` cannot hide the intermediate text from a concurrent reader.
