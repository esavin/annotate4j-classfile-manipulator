# Test Corpus Design

## Overview

The tests of the manipulator are proven on the same shared corpus of real class files
as the model of [annotate4j-classfile](https://github.com/esavin/annotate4j-classfile):
2600+ files of the versions 48.0 through 69.0 and of the preview class files of these
releases (minor version 65535), built once per JVM by `Corpus` of
`annotate4j-classfile-testkit` (the seven Maven Central jars, the committed `classfile`
fixtures, sources compiled at run time and synthesized files — see [Test Corpus of the
model](https://github.com/esavin/annotate4j-classfile/blob/master/docs/design/02-test-corpus.md)).
This repository adds the oracles of manipulation over that corpus: the class space and
jar writer over real artifacts, the reference linker against an independent site walk,
the pool editor, and the class, member and family renaming oracles — backed by focused
unit tests, a renaming program executed in a class loader, multi-release runtime views
and the `RenameSweep` acceptance run in CI.

## Architecture / Components

### The corpus in the manipulator tests
**File:** src/test/java/annotate4j/classfile/tests/corpus/CorpusSpaces.java, src/test/java/annotate4j/classfile/tests/corpus/LinkerSpaces.java
**Purpose:** bring the sources of `Corpus` (which live in `annotate4j-classfile-testkit`)
into the class space of the manipulator, without copying the corpus or adding a
dependency of `testkit` on the manipulator.
**Features:**
- **Explicit corpus dependencies.** `pom.xml` declares `annotate4j-classfile-testkit:1.0`
  and all seven corpus jars (`lucene-core 2.9.4`, `guava r07`, `jsr305 3.0.2`,
  `commons-lang3 3.4`, `kotlin-stdlib 1.0.7`, `jackson-core 2.18.3`, `snakeyaml 2.3`)
  with `<scope>test</scope>`. `testkit` marks its own corpus dependencies `optional`, so
  the classpath of a consumer holds exactly the seven jars it declares. **These seven
  versions are pinned and must not be upgraded** (neither by hand nor by Dependabot /
  Renovate): the renaming oracles and `RenameSweep --expect-jars 7` depend on the exact
  artifacts of the model's corpus, every jar is read as zip bytes only with its classes
  never loaded, and the coordinates are excluded from updates in `.github/dependabot.yml`.
- **`CorpusSpaces.spaceOf(Source)` and `CorpusSpaces.entryOf(CorpusFile)`** adapt a
  source of the corpus that has no public source root (a fixture directory of the class
  path, a compiled temporary directory, a synthesized file) by packing its files into a
  temporary jar with `JarFixtures` and loading that jar through the public
  `ClassSpace.load(Path)` API.
- **`LinkerSpaces` is a read-only cache.** `LinkerSpaces.of(Source)` and
  `LinkerSpaces.of(String artifact)` cache one `ClassSpace` per source or artifact in a
  `ConcurrentHashMap`, built once per JVM under `LoaderWarnings.silence()`. They are
  shared by the read-only linker tests — `LinkerCorpusTest`, `ResolutionCorpusTest`,
  `UsageIndexCorpusTest` and `ResolverConcurrencyTest` — because the linker changes no
  model.
- **A test that mutates models builds its own space.** `PoolEditorCorpusTest` loads each
  of its three artifacts (`snakeyaml-2.3`, `jackson-core-2.18.3`, `guava-r07`) into a
  fresh `ClassSpace` with `ClassSpace.load(Corpus.artifacts().get(artifact))` instead of
  taking the shared `LinkerSpaces` cache: it edits a descriptor in place while other
  test classes read the shared spaces concurrently (`parallel=classes`), and even its
  `finally { editor.undo(); }` could not hide the intermediate text from a concurrent
  reader. The renaming tests likewise build their own spaces (`RenameFixtures` or
  `ClassSpace.load` over a jar).

**API / Interface** (package-private helpers of `annotate4j.classfile.tests.corpus`):
```java
static ClassSpace spaceOf(Source source) throws IOException, FieldReadException, ClassSpaceException
static ClassFileEntry entryOf(CorpusFile file) throws IOException, FieldReadException, ClassSpaceException
static ClassSpace of(Source source)
static ClassSpace of(String artifact)
```

**The corpus tests depend on the focused tests.** A test over an artifact loads hundreds
of class files and takes half a minute or more; a focused test shows the same defect in
seconds. Every test method over the corpus declares
`@Test(dependsOnGroups = "focused", ignoreMissingDependencies = true)`: it runs after the
focused tests, it is skipped when one of them failed, and it runs alone when the class is
run alone. The annotation is on the methods, not on the class — TestNG 7.9 honours
`ignoreMissingDependencies` on a method only. A dependency on one test of another class
by its name (`dependsOnMethods`) would refuse to run the class alone — TestNG reports a
method the run does not include — so the corpus tests depend on the group and never on a
single method.

### The oracles of a class renaming
**File:** src/main/java/annotate4j/classfile/manipulator/rename/RenameOracles.java, src/test/java/annotate4j/classfile/tests/corpus/ClassRenameCorpusTest.java, src/test/java/annotate4j/classfile/tests/rename/RenameProgramTest.java, src/test/java/annotate4j/classfile/manipulator/rename/MultiReleaseRenameTest.java, src/test/java/annotate4j/classfile/tests/corpus/RenameSweepCorpusTest.java
**Purpose:** independent checks of the jar a renaming wrote. `RenameOracles` is main code
of the manipulator because `RenameSweep classes` asks the same questions as the corpus
tests; none of the oracles trusts a number the plan computes for itself.
**Features:**
- **The six oracles of a class renaming** (`RenameOracles`), asked of the written jar:
  - *the validator*: the violations of every file before the renaming (the rules of
    [Validator of the model](https://github.com/esavin/annotate4j-classfile/blob/master/docs/functions/03-validator.md))
    are the baseline, compared per file by `(rule, severity, address, message)` with the
    new names written back to the old ones; a violation the baseline has not — on an
    entry the renaming added to the pool as much as on one the pool held — is a failure,
    and one that disappears is a difference;
  - *the stale types*: no class entry, descriptor or signature that the grammars read
    names a class by its old name (`Linker.mentions`);
  - *the references inside the jar*: a class reference that names a class of the jar by
    its old name is stale; one that names it by its new name must resolve to a class of
    the jar;
  - *the bytes*: every class file of the written jar is read again and written again,
    byte for byte;
  - *the virtual machine*: every class is loaded, verified and initialized in a loader
    over the jar with the platform as its parent — the test class path, where the
    original jars lie, never answers — and the classes that fail are compared with the
    classes that failed before the renaming, in the order of the original names; the
    oracle sees a reference when the code that makes it runs, so a reference left in a
    method body is seen by the stale-type oracle and by the program test, not here;
  - *the state of the references*: the snapshot of the linker built after the
    application is the snapshot the renaming expects (`LinkSnapshot.renamed`), compared
    as sets: the positions of a file do not move when its pool grows, but the order of
    the lists may.
- **The class renaming over the corpus** (`ClassRenameCorpusTest`): every ordinary class
  of snakeyaml, jackson-core and guava is renamed behind the package prefix `renamed/`
  with `adaptClassStrings(true)` — 235, 211 and 838 classes, 1297 physical class files
  among them 13 multi-release — and every oracle of a class renaming is asked of the jar
  the renaming wrote. The packages keep their relation to each other, so the renaming is
  never refused. The state the last oracle expects is built from the snapshot before the
  application (`RenameOracles.expectedState`): every class under the name it gets, every
  member under its new owner and its descriptor with the renamed classes written into
  it — an owner that is an array type among them. The classes the virtual machine can not
  initialize are compared in both directions, in the order of the old names. The three
  artifacts run in parallel, and the method depends on the focused tests.
- **The program of the renaming** (`RenameProgramTest`, with the sources of
  `src/test/resources/rename`): a program that spells everything the class file format
  has — inheritance and a call through the superclass, an interface with a default
  method, a static nested class, an inner class of a generic outer class, a local and an
  anonymous class, generics with a generic method and a wildcard, an anonymous
  implementation, a lambda and a method reference, an annotation read at run time with
  the class literals of a class, of an array and of `void`, an enumeration, an
  exception, array constants, a class looked up by its name from a string constant, a
  string constant that shares its entry of the constant pool with the name of a class
  and, from release 17, records looked up by name — is compiled when the test runs for
  the releases 8, 11, 17 and 21. After every class of the program is renamed into
  another package, `App.run()` in a `URLClassLoader` over the written jar with the
  platform as its parent returns the string it returned before; without
  `adaptClassStrings(true)` the lookups by name fail and the shared entry keeps its
  text: the lookups by name are what the option is for.
- **The multi-release files under a loader** (`MultiReleaseRenameTest`): one
  `URLClassLoader` reads the files of its own runtime only, so the oracle of the virtual
  machine covers one version of every class. The test loads the entries of the jar for
  the runtimes 8, 9, 11, 16, 17 and 21 with a loader of its own that takes, for a runtime
  `N`, the newest file of a class not above `N` — the base file counting as the version
  0 — before and after every class is renamed: a base caller with a versioned callee, the
  file of version 9 of one class with the file of version 17 of another, and a class
  that inherits the same method from one superclass up to 16 and from another from 17.
- **The sweep of the class renaming** (`RenameSweep classes` in `RenameSweepCorpusTest`,
  see [Rename Sweep](../functions/05-rename-sweep.md)): the tool renames every ordinary class
  of every one of the seven artifacts and asks the oracles of the jar it wrote; the run
  ends with `RESULT: OK`, every class of the base entries is a candidate and is
  renamed, every class file is written and read again, and the counters add up:
  candidates = renamed + diagnosed rejected.
- **The oracles are checked with mutations.** A mutation is a change of the mechanism or
  of the tool made on an export of the sources, never in the repository, and the tests
  must turn red:
  - the plan forgets one `CONSTANT_Class_info` entry — a class entry that no member
    reference, `this_class` or `super_class` uses: the stale-type oracle is red
    (`RenameOraclesTest`: no old name is read as a type), and where that class takes
    part in a selection the rehearsal is red before any oracle is asked
    (`E-SELECTION-CHANGED`, `E-AMBIGUOUS-RESOLUTION`);
  - the plan and the pool editor change an entry that a string constant shares with the
    name of a class in place: the tests of the string constants are red ("the string
    constant keeps its text"), and the program says at run time that the constant
    followed the class (`RenameProgramTest`, four releases); with the guard of the pool
    editor intact the editor refuses the change, and eleven tests are red with its
    `IllegalStateException`;
  - the plan leaves the descriptor of a member reference as it was: the rehearsal is
    red with `E-RESOLUTION-CHANGED`, and the corpus test says that the renaming is
    refused;
  - the pool editor leaves the count of the pool one behind what it adds: the reader of
    the JDK and the model still agree on every original file and no longer on the
    renamed ones — the dumper refuses the container before its first byte;
  - the tool does not ask the oracle of the state of the references: the test of that
    oracle through the hook of the tool is red.

  The pinning tests of the mechanism, green when they arrived, are seen red under
  mutations too: the undo log not played back, the virtual pool not told of a change in
  place, a row of `InnerClasses` not redirected, a validator refusing the dollar, a
  warning for every class, the name of a constant of an enumeration adapted, the names
  of the components of a record adapted, a package request covering its own classes
  only.

### The oracles of a member renaming
**File:** src/test/java/annotate4j/classfile/tests/corpus/MemberRenameCorpusTest.java, src/test/java/annotate4j/classfile/tests/corpus/FamilyRenameCorpusTest.java
**Purpose:** check the member and family modes of `Renamer` over the corpus with the same
six oracles as a class renaming, plus the two rules specific to members.

The corpus tests of the members and of the families
(`MemberRenameCorpusTest`, `FamilyRenameCorpusTest`) ask the same oracles of a member
renaming that the class renaming does, with two differences:

- **The state of the references is what the `Renamer` expects** (`Renamer.expectedState()`):
  the snapshot before the application with the classes, the descriptors and the names of
  the members mapped through the final names — a declaration by its family, a reference by
  the place it stands at and the view that resolved it, for the views of a physically
  renamed member take different names. A use of a member that the final state has not, or
  has where the renaming does not expect it, is `E-RESOLUTION-CHANGED` at the place.
- **The set that is applied is the set the class files alone keep.** The members that
  a stream or the launcher finds by their names — `main`, a native method, the methods of
  serialization, the implementation method of a lambda, a field of a `Serializable` class —
  are left as they are, so that the oracle of the virtual machine compares the classes it
  could not initialize before and after the renaming without the lookups the mechanism
  does not rewrite. What the mechanism refuses outright — a constructor, a constant of an
  enumeration, a member the files of its class declare differently — is refused in the
  report of the refused ones, each with the code the plan refuses it with.

The members are renamed with one name per logical member, and the families with one name
per family: the reference of another file resolves the member in the view of its own, and
the views of a multi-release jar must agree on the name.

`MemberRenameCorpusTest` and `FamilyRenameCorpusTest` both run in `mvn test` over three
artifacts. (`FamilyRenameCorpusTest` was out of the default run while the suite executed
its test classes one after another — the budget of the plan, section 5.1, did not hold
with it — and came back when the classes started to run concurrently;
`-Dtest=FamilyRenameCorpusTest` still runs it on its own.)

### The linker and pool oracles over the corpus
**File:** src/test/java/annotate4j/classfile/tests/corpus/SiteOracle.java, src/test/java/annotate4j/classfile/tests/corpus/LinkerCorpusTest.java, src/test/java/annotate4j/classfile/tests/corpus/ResolutionCorpusTest.java, src/test/java/annotate4j/classfile/tests/corpus/UsageIndexCorpusTest.java, src/test/java/annotate4j/classfile/tests/corpus/ResolverConcurrencyTest.java, src/test/java/annotate4j/classfile/tests/corpus/PoolEditorCorpusTest.java
**Purpose:** prove the reference linker and the pool editor on real jars independently of
their own tables and indexes.
**Features:**
- **The independent site walk** (`SiteOracle`): lists the index fields of a class file
  structure by structure with the typed accessors of the model and a chain of
  `instanceof` over every class; `LinkerCorpusTest` pairs the two lists over every class
  file of the corpus, and also pins the number of member names that are strings in
  snakeyaml, jackson-core and guava (62, 136, 72).
- **Resolution and usage** (`ResolutionCorpusTest`, `UsageIndexCorpusTest`): reproduce
  the four origin counts of the audit over the base files, resolve every file in every
  runtime view that selects it, and check that the usage index is deterministic and
  agrees with the linker.
- **Concurrent lookups** (`ResolverConcurrencyTest`): four threads ask one fresh linker
  for every file of a space in different orders, without exceptions and with the answers
  of a sequential run.
- **The pool editor** (`PoolEditorCorpusTest`): sets every class entry and every type
  text of the 1 297 physical files of snakeyaml, jackson-core and guava to what it
  already says, checks that every other text is refused, really changes one descriptor
  in place and finds every re-keyed `NameAndType` pair again as an independent walk of
  the pool does, and restores the source bytes with `undo()` — in its own per-artifact
  spaces, never in `LinkerSpaces`.
- **The renamed corpus against the JDK reader** (`JdkClassFileDifferentialTest` with
  `RenamedCorpus`, optional profile `jdk24-differential`): renames every source of the
  corpus in the three modes `classes`, `members` and `families` and compares every
  written file with `java.lang.classfile` — the constant pool, the attribute names, the
  code lengths and the instruction boundaries. It compiles with `<testRelease>24</testRelease>`
  from `src/test/java-jdk24` on a JDK 24 or newer:
  `mvn test -Djdk24-differential -Dtest=JdkClassFileDifferentialTest`.

### The fixtures
**File:** src/test/java/annotate4j/classfile/manipulator/rename/RenameFixtures.java, src/test/java/annotate4j/classfile/manipulator/pool/FullPool.java, src/test/java/annotate4j/classfile/manipulator/link/FixedExternals.java, src/test/java/annotate4j/classfile/tests/corpus/CorpusFixturesTest.java
**Purpose:** class files, jars, spaces and external declarations in the shape a test of
the manipulator needs.
**Features:**
- From `annotate4j-classfile-testkit` (sibling `annotate4j-classfile` repository):
  `ClassFileFixtures` (compile sources at run time, replace versions, build class files
  entry by entry, load and validate bytes), `JarFixtures` (entry order, directories,
  compression, timestamps, manifests, multi-release layouts compiled per release,
  signing with `keytool`/`jarsigner`), `JarComparison.differences(Path, Path)` (the level
  the jar writer promises, checked with `ZipFile` alone), `SharedPoolFixtures` (four
  class files in which one pool entry serves two roles — class name and string,
  descriptor and string, member `NameAndType` and call site, `ldc` string and bootstrap
  argument), and `LoaderWarnings.silence()`.
- `RenameFixtures` builds class spaces for the tests of the renaming; `FullPool` builds
  byte by byte a class file whose pool holds all 65 534 entries, with `ldc` operands at
  128 and 255 and pool indexes at 32 768 and 65 534; `FixedExternals` is a deterministic
  `ExternalDeclarationProvider` for linker and renaming tests.
- `CorpusFixturesTest` checks that the corpus names its seven artifacts and loads them
  into a `ClassSpace` through `CorpusSpaces`.

### Continuous integration
**File:** .github/workflows/build.yml
**Purpose:** run the manipulator suite against the sibling model on the JDK matrix, run
the acceptance sweep of the renaming over the whole corpus as a separate job that does
not extend the time of a normal build, and run the R8 fixtures of the known-class match
as a third job on every push and pull request.
**Features:**
- The job `verify` runs `mvn -B verify` on JDK 21 and on JDK 25; JDK 17 is installed
  next to the matrix JDK for the 51.0 sources, and its home is given in `JDK17_HOME`.
  It checks out `annotate4j-core` and `annotate4j-classfile` as sibling directories and
  installs them in order (`mvn -B install` in `annotate4j-core` →
  `mvn -B compile jar:jar install:install` in `annotate4j-classfile` →
  `mvn -f testkit/pom.xml -B install` in `annotate4j-classfile`) before
  `mvn -B verify` here.
- The job `rename-sweep` (plan task 7.3) is the acceptance run of the renaming plan over
  the whole corpus, on JDK 25 (with JDK 17 and `JDK17_HOME` for the 51.0 corpus sources
  of the differential test) and `timeout-minutes: 120`:
  - after the same bootstrap of `annotate4j-core`, `annotate4j-classfile` and
    `annotate4j-classfile-testkit`, the manipulator is packaged with
    `mvn -B -q -DskipTests package` and the step `The main code imports no
    java.lang.classfile` keeps the tool, which is built with release 21, free of the
    JDK 24+ API;
  - the seven test-scoped artifacts are collected into `corpus-jars` with
    `dependency:copy-dependencies` (`-DincludeScope=test -DexcludeTransitive=true
    -DincludeArtifactIds=lucene-core,guava,jsr305,commons-lang3,kotlin-stdlib,jackson-core,snakeyaml`
    — the explicit include-list of the seven pinned names, no group filter), and the
    step asks `ls corpus-jars` to equal the seven expected files (`lucene-core-2.9.4.jar`,
    `guava-r07.jar`, `jsr305-3.0.2.jar`, `commons-lang3-3.4.jar`,
    `kotlin-stdlib-1.0.7.jar`, `jackson-core-2.18.3.jar`, `snakeyaml-2.3.jar`) — it falls
    on any other composition, so the source operand names exactly the seven jars, and
    `--expect-jars 7` makes the tool itself refuse any other number. The chain of the
    guarantees closes end to end: the pins of `pom.xml` declare the seven versions,
    `Corpus.artifacts()` of the testkit names the same seven,
    `CorpusFixturesTest.testTheCorpusNamesItsSevenArtifacts` pins the equality, the CI
    step collects by the explicit include-list and checks the listing;
  - the three modes run one after another over that directory:
    `RenameSweep classes --adapt-strings`, `RenameSweep members --adapt-strings` and
    `RenameSweep families --adapt-strings`, each with `-Xss16m -Xmx4g`, with
    `target/classes`, `annotate4j-core-1.0.jar` and `annotate4j-classfile-1.0.jar` on the
    class path (the model classes no longer live in `target/classes`), and with
    `--save-failures` naming a directory of the run;
  - the same job runs the profile `jdk24-differential`
    (`mvn -B test -Djdk24-differential -Dtest=JdkClassFileDifferentialTest`), whose
    renamed-output providers rename every source of the corpus the way the three modes
    do and compare every file of every output with the reading of
    `java.lang.classfile`;
  - on failure the job uploads the three sweep logs, the summaries and the written jars
    of the failing runs; the measured green run of the job fixes the limits.
- The job `known-match-r8` (the stage 7 of the known-class-match plan) runs
  `mvn -B verify -Pr8-fixtures` on one JDK 25 (with JDK 17 and `JDK17_HOME` for the 51.0
  corpus sources of the ordinary suite; `timeout-minutes: 120`, as `rename-sweep`). The
  profile adds `src/test/java-r8` and the pinned R8
  `com.android.tools:r8:9.6.0-alpha09`, resolved from `https://maven.google.com` (a
  network step of CI; the prefetch for offline runs is described in the comment of
  `pom.xml`), so the acceptance and survival fixtures of the known-class match
  (`FingerprintSurvivalTest`, `KnownMatchAcceptanceTest`,
  `KnownMatchApplyAcceptanceTest`, `KnownMatchSplitAcceptanceTest`, `R8FixturesTest`
  and the self-sufficient `NamingOrderFixtureTest`) run beside the ordinary suite —
  no `-Dtest` list, the profile itself brings the suite in. Two guard steps keep the
  package boundaries before the run: the tool stays free of the JDK 24+ API
  (`The main code imports no java.lang.classfile`), and the match package imports no
  operation model (`The match package imports no
  annotate4j.classfile.structure.operation` — the mirror of the `FORBIDDEN` pattern of
  `MatchArchitectureTest`, limited to the match package because `FileSites` imports the
  operation model lawfully). Without `-Dbench.dataset` the bench tests of the dataset
  skip themselves and without `-Ddex2jar.home` `R8Dex2JarTest` skips — both with an
  explicit reason, the normal shape of a CI run; on failure the job uploads the
  surefire reports.

## Design Decisions

- **One shared corpus, no copy.** The manipulator consumes `Corpus` and the fixtures from
  `annotate4j-classfile-testkit` and declares the same seven corpus jars explicitly in
  test scope, so the model and the manipulator never drift to different corpus versions.
- **Shared spaces are read-only.** `LinkerSpaces` amortizes loading the jars across the
  read-only linker tests; any test that changes a model builds its own `ClassSpace`.
- **Every oracle has an independent source of truth.** The jar round trip compares with
  the source jar, the linker with `SiteOracle` and the audit numbers, the renaming with
  the validator baseline, the grammars, the JDK class loader and `java.lang.classfile`.
  A green oracle that could not see an error is worth nothing; a new oracle is checked
  with a mutation that must turn it red.
- **One corpus per JVM, built on first use.** The compilation of the sources and the
  reading of the artifacts happen once in `Corpus` and every test shares the result; the
  lazy build is synchronized for the concurrent test classes.
- **The suite stays within its time budget.** The test classes run concurrently — surefire
  `parallel=classes` with 4 threads (`threadCount=4` in `pom.xml`) — while the full
  three-mode `RenameSweep` acceptance run belongs to the separate CI job `rename-sweep`,
  not to the suite.

## Source Files

### The corpus helpers and oracles of this repository
- src/test/java/annotate4j/classfile/tests/corpus/CorpusSpaces.java - the adapter from `Corpus.Source` / `CorpusFile` to `ClassSpace` through a jar built with `JarFixtures`
- src/test/java/annotate4j/classfile/tests/corpus/LinkerSpaces.java - the per-JVM read-only cache of corpus class spaces
- src/test/java/annotate4j/classfile/tests/corpus/CorpusFixturesTest.java - TestNG test: the seven artifacts of the corpus loaded as spaces
- src/test/java/annotate4j/classfile/tests/corpus/ClassSpaceCorpusTest.java - TestNG test: jackson-core, snakeyaml and lucene-core in a class space
- src/test/java/annotate4j/classfile/tests/corpus/JarWriterCorpusTest.java - TestNG test: every artifact written back equal to itself
- src/test/java/annotate4j/classfile/tests/corpus/SiteOracle.java - the independent typed walk of every index field of a class file
- src/test/java/annotate4j/classfile/tests/corpus/LinkerCorpusTest.java - TestNG test: the linker over the corpus against `SiteOracle`
- src/test/java/annotate4j/classfile/tests/corpus/ResolutionCorpusTest.java - TestNG test: the four outcomes of resolution and the multi-release members
- src/test/java/annotate4j/classfile/tests/corpus/UsageIndexCorpusTest.java - TestNG test: the usage index over three artifacts
- src/test/java/annotate4j/classfile/tests/corpus/ResolverConcurrencyTest.java - TestNG test: concurrent lookups of one linker
- src/test/java/annotate4j/classfile/tests/corpus/PoolEditorCorpusTest.java - TestNG test: the pool editor over 1 297 files in per-test spaces
- src/test/java/annotate4j/classfile/tests/corpus/ClassRenameCorpusTest.java - TestNG test: every class of three artifacts renamed, all six oracles green
- src/test/java/annotate4j/classfile/tests/corpus/MemberRenameCorpusTest.java - TestNG test: member renaming over three artifacts
- src/test/java/annotate4j/classfile/tests/corpus/FamilyRenameCorpusTest.java - TestNG test: family renaming over three artifacts
- src/test/java/annotate4j/classfile/tests/corpus/PackageChangeCorpusTest.java - TestNG test: package moves and access checks over commons-lang3
- src/test/java/annotate4j/classfile/tests/corpus/ResourceWarningsCorpusTest.java - TestNG test: resources of jackson-core and kotlin-stdlib reported and not rewritten
- src/test/java/annotate4j/classfile/tests/corpus/RenameSweepCorpusTest.java - TestNG test: `RenameSweep` `RESULT: OK` over the corpus artifacts
- src/test/java/annotate4j/classfile/manipulator/rename/RenameOraclesTest.java - TestNG test: the oracles over a written jar
- src/test/java/annotate4j/classfile/manipulator/rename/MultiReleaseRenameTest.java - TestNG test: every runtime view of a multi-release jar before and after renaming
- src/test/java/annotate4j/classfile/tests/rename/RenameProgramTest.java - TestNG test: the program compiled for releases 8, 11, 17 and 21 behaves the same after renaming
- src/test/resources/rename/base/rename/App.java - the sources of the renaming program
- src/test/resources/rename/records/rename/records/Records.java - the records of the program, compiled from release 17
- src/test/java-jdk24/annotate4j/classfile/tests/corpus/JdkClassFileDifferentialTest.java - the differential reading of the renamed outputs against `java.lang.classfile`
- src/test/java-jdk24/annotate4j/classfile/tests/corpus/RenamedCorpus.java - the corpus renamed in the three modes for the differential test

### The shared fixtures (in `annotate4j-classfile` / `testkit`)
- `Corpus`, `ClassFileFixtures`, `JarFixtures`, `JarComparison`, `SharedPoolFixtures`, `LoaderWarnings` — `annotate4j-classfile-testkit` ([testkit of annotate4j-classfile](https://github.com/esavin/annotate4j-classfile/tree/master/testkit))

### The build
- pom.xml - the test-scoped `annotate4j-classfile-testkit` dependency, the seven explicit corpus jars, surefire `parallel=classes` / `threadCount=4` and the `jdk24-differential` profile
- .github/workflows/build.yml - the CI jobs `verify`, `rename-sweep` and `known-match-r8`

---
*Last updated: 2026-12-14*
*Areas: annotate4j-classfile-manipulator*
