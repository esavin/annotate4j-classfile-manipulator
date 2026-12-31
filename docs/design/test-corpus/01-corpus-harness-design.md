# Corpus Harness Design

## Overview

The manipulator is proven on real class files: the corpus tests of
`annotate4j.classfile.tests` load whole artifacts and whole corpus sources into a `ClassSpace`
and compare what the manipulator does to them with an independent source of truth. This document
describes the harness that makes that possible — the dependency boundary that supplies the
corpus, the adapters that turn a corpus source into a space, the read-only cache the parallel
test classes share, the oracles the assertions rest on, and the ordering rules that keep the
suite both fast and meaningful.

## Architecture / Components

### The corpus dependency boundary
**File:** pom.xml
**Purpose:** declare the corpus and its fixtures without copying them and without a build cycle.
**API / Interface:** the test-scoped dependency and the seven pinned corpus jars:

```xml
<dependency>
    <groupId>io.github.esavin</groupId>
    <artifactId>annotate4j-classfile-testkit</artifactId>
    <version>1.0.0</version>
    <scope>test</scope>
</dependency>
```

`Corpus`, `Corpus.Source`, `Corpus.CorpusFile`, `ClassFileFixtures`, `JarFixtures`,
`JarComparison`, `SharedPoolFixtures` and `LoaderWarnings` come from
`annotate4j-classfile-testkit` and live in the packages `annotate4j.classfile` and
`annotate4j.classfile.tests.corpus`, the ones this module's test sources import. The seven corpus
jars (`lucene-core-2.9.4`, `guava-r07`, `jsr305-3.0.2`, `commons-lang3-3.4`,
`kotlin-stdlib-1.0.7`, `jackson-core-2.18.3`, `snakeyaml-2.3`) are declared here explicitly with
`<scope>test</scope>`; the comment in `pom.xml` pins those versions and forbids upgrading them.

### The corpus-to-space adapter
**File:** src/test/java/annotate4j/classfile/tests/corpus/CorpusSpaces.java
**Purpose:** bring a corpus source that has no public source root — a fixture directory of the
class path, a compiled temporary directory, a synthesized file — into a `ClassSpace` through the
public API of the space only.
**API / Interface:**

```java
static ClassSpace spaceOf(Source source) throws IOException, FieldReadException, ClassSpaceException
static ClassFileEntry entryOf(CorpusFile file) throws IOException, FieldReadException, ClassSpaceException
```

Both delegate to a private `spaceOf(List<CorpusFile> files)` that adds every file to a jar
written with `JarFixtures` into `Files.createTempDirectory("corpus-space")` and loads it with
`ClassSpace.load(Path)`. A file keeps its path and its bytes, and it becomes the entry of the
class it declares whatever its path is.

### The read-only space cache
**File:** src/test/java/annotate4j/classfile/tests/corpus/LinkerSpaces.java
**Purpose:** build the spaces of the read-only corpus tests once per JVM and share them across
concurrently running test classes.
**API / Interface:**

```java
static ClassSpace of(Source source)
static ClassSpace of(String artifact)
```

Both cache in a `static final Map<String, ClassSpace> SPACES = new ConcurrentHashMap<String,
ClassSpace>()` keyed by the source name or the artifact name, and build the value under
`LoaderWarnings.silence()`. `of(Source)` delegates to `CorpusSpaces.spaceOf(source)`; `of(String)`
reads `Corpus.artifacts().get(name)` and refuses an unknown name with
`IllegalArgumentException`. The read-only linker tests — `LinkerCorpusTest`,
`ResolutionCorpusTest`, `UsageIndexCorpusTest` and `ResolverConcurrencyTest` — take their spaces
from here; a test that changes a model loads a space of its own (`PoolEditorCorpusTest`,
`MemberRenameCorpusTest`, `FamilyRenameCorpusTest`, `ClassRenameCorpusTest`).

### The independent site oracle
**File:** src/test/java/annotate4j/classfile/tests/corpus/SiteOracle.java
**Purpose:** list every index into the constant pool of a class file without sharing anything with
the linker it checks.
**API / Interface:**

```java
static IdentityHashMap<Object, List<String>> of(ClassFile file)
```

The oracle walks structure by structure with the typed accessors of the model and a chain of
`instanceof` over every class — no reflection over the fields, no table of kinds, nothing of the
linker — and records, per owner, `<kind>:<unsigned value>` strings. `LinkerCorpusTest` compares
the sites of the linker with this list one by one; a structure the linker's generic walk skipped,
a list it did not descend into, a wrong kind or an invented site shows up as an entry left over
or missing. An attribute or element value the oracle does not know raises `AssertionError`, so a
new structure of the model forces the oracle to grow with it.

### The renaming oracles
**File:** src/main/java/annotate4j/classfile/manipulator/rename/RenameOracles.java
**Purpose:** the independent checks of a written jar that `ClassRenameCorpusTest`,
`MemberRenameCorpusTest` and `FamilyRenameCorpusTest` ask, shared with the `RenameSweep` tool.
**API / Interface:** the corpus tests call

```java
RenameOracles.Baseline baseline = RenameOracles.baseline(space);
Map<String, String> before = RenameOracles.initializationFailures(jar, order);
LinkSnapshot expected = RenameOracles.expectedState(space.linker().snapshot(), classes);
```

and, on the reloaded jar, `RenameOracles.newViolations(baseline, state(reloaded, oldByNew))`,
`redumpDifferences(reloaded)`, `staleTypes(reloaded, classes)`,
`referencesOutside(reloaded, classes)` and `postLinkDifferences(expected,
space.linker().snapshot())`. The oracles live in main code because the tool asks the same
questions; the corpus test only supplies the answers of the jar it wrote.

### Parallel test classes and the focused group
**File:** pom.xml, src/test/java/annotate4j/classfile/tests/corpus/ClassSpaceCorpusTest.java
**Purpose:** keep a corpus test fast to diagnose while letting the heavy classes run concurrently.

```xml
<parallel>classes</parallel>
<threadCount>4</threadCount>
```

Every corpus test method declares
`@Test(dependsOnGroups = "focused", ignoreMissingDependencies = true)`: it runs after the focused
tests, is skipped when one of them failed, and runs alone when its class is run alone. The
annotation sits on the *method*, not on the class, because TestNG honours
`ignoreMissingDependencies` on a method only; the dependency is on the group and never on a
single method of another class, which would refuse to run the class alone. `CorpusFixturesTest`
and `RenameProgramTest` are themselves `@Test(groups = "focused")`.

## Design Decisions

- **One shared corpus, no copy.** The tests consume the corpus from the testkit dependency and
  declare the same seven corpus jars here, so the manipulator and the model cannot drift to
  different corpus versions; `CorpusFixturesTest` pins the names of the seven artifacts.
- **Spaces are shared only when they are read-only.** `LinkerSpaces` amortizes loading the jars
  over the read-only linker tests. A test that edits a model in place loads its own space:
  `PoolEditorCorpusTest` changes a descriptor and its `finally { editor.undo(); }` cannot hide the
  intermediate text from a concurrent reader of the shared cache.
- **Every oracle has a source of truth outside the mechanism.** The jar round trip compares with
  the source jar, the linker with `SiteOracle`, the renaming with the validator baseline, the
  grammars, the JDK class loader and the expected state of the references. A green oracle that
  cannot see a mistake proves nothing.
- **Failures are collected, not thrown on the first one.** The corpus tests run the artifacts on
  a parallel stream, gather messages into a `Collections.synchronizedList`, sort them and assert
  one joined message, so a run reports every artifact that failed rather than the first.
- **The loader warnings of the model are silenced.** Loading the corpus logs one warning per
  load tree; every corpus helper wraps its loads in
  `try (LoaderWarnings ignored = LoaderWarnings.silence())`, which keeps a walk of thousands of
  class files readable and fast.
- **The test that changes nothing keeps the shared space; the test that changes something does
  not.** The split is by effect, not by test class, and it is what makes `parallel=classes` safe.

## Source Files

- pom.xml - the testkit dependency, the seven pinned corpus jars, surefire `parallel=classes` / `threadCount=4`
- src/test/java/annotate4j/classfile/tests/corpus/CorpusSpaces.java - the corpus-to-space adapter
- src/test/java/annotate4j/classfile/tests/corpus/LinkerSpaces.java - the per-JVM read-only space cache
- src/test/java/annotate4j/classfile/tests/corpus/SiteOracle.java - the independent walk of the index fields
- src/test/java/annotate4j/classfile/tests/corpus/CorpusFixturesTest.java - the fixtures of the corpus
- src/test/java/annotate4j/classfile/tests/corpus/ClassSpaceCorpusTest.java - the class space over real artifacts
- src/test/java/annotate4j/classfile/tests/corpus/JarWriterCorpusTest.java - the jar writer round trip
- src/test/java/annotate4j/classfile/tests/corpus/LinkerCorpusTest.java - the linker over every corpus source
- src/test/java/annotate4j/classfile/tests/corpus/ResolutionCorpusTest.java - the resolution outcomes over the corpus
- src/test/java/annotate4j/classfile/tests/corpus/UsageIndexCorpusTest.java - the usage index over the corpus
- src/test/java/annotate4j/classfile/tests/corpus/ResolverConcurrencyTest.java - concurrent lookups of one linker
- src/test/java/annotate4j/classfile/tests/corpus/PoolEditorCorpusTest.java - the pool editor in per-test spaces
- src/test/java/annotate4j/classfile/tests/corpus/ClassRenameCorpusTest.java - the class renaming over three artifacts
- src/test/java/annotate4j/classfile/tests/corpus/MemberRenameCorpusTest.java - the member renaming over three artifacts
- src/test/java/annotate4j/classfile/tests/corpus/FamilyRenameCorpusTest.java - the family renaming over three artifacts
- src/test/java/annotate4j/classfile/tests/corpus/PackageChangeCorpusTest.java - the package change over commons-lang3
- src/test/java/annotate4j/classfile/tests/corpus/ResourceWarningsCorpusTest.java - the resource and metadata warnings
- src/test/java/annotate4j/classfile/tests/corpus/RenameSweepCorpusTest.java - the acceptance run of `RenameSweep`
- src/test/java/annotate4j/classfile/tests/rename/RenameProgramTest.java - the renamed program under a class loader
- src/test/java/annotate4j/classfile/tests/AccessFlagPrintingTest.java - the version-aware printing of access flags
- src/test/java/annotate4j/classfile/tests/docs/DocumentationTest.java - the documentation test over `docs/`

## Related Documentation

- [test-corpus Functions](../../functions/test-corpus.md) - what the module does from the user's side
- [test-corpus Design Index](../test-corpus.md) - the design index of the module
