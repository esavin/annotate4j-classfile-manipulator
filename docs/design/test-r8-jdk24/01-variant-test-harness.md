# Variant Test Harness Design

## Overview

Two optional Maven profiles compile extra test source roots that the ordinary build never
sees. `src/test/java-r8` holds the tests that need the R8 obfuscator as a dependency
(resolved only inside the profiles, from the Google Maven repository), and
`src/test/java-jdk24` holds the test that needs an API newer than the release level of the
project (`java.lang.classfile`, final since JDK 24). Both roots stay out of the default
build, so an offline build neither downloads nor compiles nor runs them.

## Architecture / Components

### R8 test source root

**File:** src/test/java-r8/annotate4j/classfile/manipulator/match/R8Fixtures.java
**Purpose:** generates the obfuscated fixtures the match acceptance work consumes.
**API / Interface:**

```java
public static Result obfuscate(Profile profile, Path workDir)
        throws IOException, CompilationFailedException
```

```java
public static Result obfuscateDex(Profile profile, Path workDir)
        throws IOException, CompilationFailedException
```

The fixture application is the ten-source application of
`src/test/resources/match/fixture-app`, compiled with `--release 8`, jarred through the
testkit (`ClassFileFixtures`, `JarFixtures`) and obfuscated in memory; the emitted mapping
is captured with `StringConsumer.FileConsumer`. Three profiles (`RENAME_ONLY`,
`SHRINK_ONLY`, `OPTIMIZE`) are enum constants whose constructor carries the R8 rules
(`"-dontshrink"`, `"-dontoptimize"`).

### Profile gating

**File:** pom.xml
**Purpose:** adds the extra test source roots and the R8 dependency only when asked.
**API / Interface:**

- profile `r8-fixtures` (activated by the `r8-fixtures` property) adds `src/test/java-r8`
  through `build-helper-maven-plugin` (`add-test-source`, execution id `r8-test-source`)
  and declares `com.android.tools:r8` in test scope with the `r8.version` property defaulting
  to `9.6.0-alpha09`.
- profile `dex2jar` (activated by the `dex2jar` property) repeats the same body under
  execution id `dex2jar-test-source`; the dex converter is located through the system
  property `dex2jar.home` and the tests skip with an explicit reason when it is absent.
- profile `jdk24-differential` (activated by the `jdk24-differential` property) adds
  `src/test/java-jdk24` (execution id `jdk24-test-source`) and sets
  the `testRelease` compiler setting of 24 on `maven-compiler-plugin`.

### JDK 24 differential source root

**File:** src/test/java-jdk24/annotate4j/classfile/tests/corpus/JdkClassFileDifferentialTest.java
**Purpose:** compares the project's reading of the renamed corpus with the JDK's own.
**API / Interface:**

```java
ClassFile ours = ClassFileFixtures.load(file.bytes());
ClassModel jdk = java.lang.classfile.ClassFile.of().parse(file.bytes());
```

`RenamedCorpus` writes the corpus through the real `Renamer` (class renames behind
`renamed/`, member renames, member-plus-family renames) and reads the class files back out
of the written jar, so the compared bytes are what the renamer actually produced.

## Design Decisions

- **Separate source roots instead of conditional code.** The variant tests are whole
  directories, not `if (r8Available)` branches, so the ordinary build has no reference to
  the R8 API at all and the profile list is the single place that decides what compiles.
- **Pinned obfuscator version.** The mapping R8 emits is the truth the match tests are
  evaluated against, so a version change must be an explicit act. The two pinned versions
  are selected by the `r8.version` Maven property, and the mapping's compiler version header
  is asserted, not assumed.
- **Pins over thresholds.** The acceptance and survival tests first publish their measured
  tables on stdout and only then pin them (`PINNED`, `PINNED_RENAME_ONLY`,
  `PINNED_DIRECTION`), with a per-count slack of one class or a tolerance of five
  percentage points. Where the code needs a direction rather than a number — the optimized
  profile deciding fewer classes, the survival shares falling — only the direction is
  asserted.
- **Generator regressions must not look like matcher regressions.** `R8FixturesTest`
  asserts the observable preconditions of each profile separately (nothing shrunk under
  renaming, the unused class gone under shrinking, inlining visible under optimization,
  reproducible jar entries and mapping), so a fixture generator that drifts fails loudly on
  its own.
- **Differential reading, not byte comparison.** The JDK 24 test compares the two readings
  field by field (pool tags, attribute name sequences, instruction boundaries) rather than
  comparing bytes, because a wrong field split writes back exactly the same bytes.

## Source Files

- src/test/java-r8/annotate4j/classfile/manipulator/match/R8Fixtures.java - the R8 fixture generator
- src/test/java-r8/annotate4j/classfile/manipulator/match/R8FixturesTest.java - profile preconditions
- src/test/java-r8/annotate4j/classfile/manipulator/match/R8Dex2JarTest.java - the DEX to jar pipeline test
- src/test/java-r8/annotate4j/classfile/manipulator/match/KnownMatchAcceptanceTest.java - report evaluation on the fixtures
- src/test/java-r8/annotate4j/classfile/manipulator/match/KnownMatchApplyAcceptanceTest.java - apply run with `--rename`
- src/test/java-r8/annotate4j/classfile/manipulator/match/KnownMatchSplitAcceptanceTest.java - `--mapping-out` and `--split` run
- src/test/java-r8/annotate4j/classfile/manipulator/match/FingerprintSurvivalTest.java - fingerprint survival shares
- src/test/java-r8/annotate4j/classfile/manipulator/match/NamingOrderR8Runner.java - the synthetic naming-order source set and metrics
- src/test/java-r8/annotate4j/classfile/manipulator/match/NamingOrderFixtureTest.java - assertions over the naming-order metrics
- src/test/java-jdk24/annotate4j/classfile/tests/corpus/JdkClassFileDifferentialTest.java - the differential reading
- src/test/java-jdk24/annotate4j/classfile/tests/corpus/RenamedCorpus.java - the renamed corpus files
- pom.xml - the `r8-fixtures`, `dex2jar` and `jdk24-differential` profiles

## Related Documentation

- [test-r8-jdk24 Functions](../../functions/test-r8-jdk24.md) - what the module does from the user's side
- [test-r8-jdk24 Design Index](../test-r8-jdk24.md) - the design index of the module
