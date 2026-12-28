# Corpus and End-to-End Tests

The `annotate4j.classfile.tests` test root exercises the manipulator end to end against the
shared corpus of real class files instead of synthetic fixtures: `Corpus` and its fixtures come
from the test-scoped `annotate4j-classfile-testkit` dependency and from the seven pinned corpus
jars declared in `pom.xml` (`lucene-core-2.9.4`, `guava-r07`, `jsr305-3.0.2`,
`commons-lang3-3.4`, `kotlin-stdlib-1.0.7`, `jackson-core-2.18.3`, `snakeyaml-2.3`). The module
holds the adapters that turn a corpus source or artifact into a `ClassSpace`
(`CorpusSpaces`, `LinkerSpaces`), the independent oracles the tests compare against
(`SiteOracle` and the `RenameOracles` checks asked of a written jar), the corpus tests of the
class space and jar writer, of the reference linker and pool editor, and of the class, member,
family and package renaming, the acceptance runs of the `RenameSweep` tool and of a renamed
program under a class loader, plus two module-level guards: the printing of access flags by
class file version and the documentation test over the repository's own `docs/` hub. The
corpus tests declare `dependsOnGroups = "focused", ignoreMissingDependencies = true` on their
methods so they run only after the focused fixtures pass, and surefire runs the test classes
concurrently.

## Documents

- [Corpus Fixtures and Spaces](./test-corpus/01-corpus-fixtures-and-spaces.md) - the adapter from corpus sources and artifacts to `ClassSpace` and the per-JVM read-only space cache
- [Class Space and Jar Writer Corpus Tests](./test-corpus/02-class-space-and-jar-writer-corpus-tests.md) - real artifacts loaded into a class space and written back equal to themselves
- [Linker and Pool Corpus Oracles](./test-corpus/03-linker-and-pool-corpus-oracles.md) - the independent site walk, resolution, usage index, concurrency and the pool editor over the corpus
- [Class Renaming Corpus Test](./test-corpus/04-class-renaming-corpus-test.md) - every ordinary class of three artifacts renamed behind a prefix with all six oracles green
- [Member and Family Renaming Corpus Tests](./test-corpus/05-member-and-family-renaming-corpus-tests.md) - member, family, package-change and resource-warning behavior over the corpus
- [Rename Sweep Acceptance Test](./test-corpus/06-rename-sweep-acceptance-test.md) - the `RenameSweep` tool driven in its `roundtrip` and `classes` modes over the corpus artifacts
- [Rename Program End-to-End Test](./test-corpus/07-rename-program-end-to-end-test.md) - a program compiled for releases 8, 11, 17 and 21 behaves the same after renaming
- [Access Flag and Documentation Guards](./test-corpus/08-access-flag-and-documentation-guards.md) - version-aware access flag printing and the documentation test over `docs/`
- [Corpus Harness Design](../design/test-corpus/01-corpus-harness-design.md) - how the corpus is adapted, cached, guarded and parallelized
