# Test Suite Architecture Design

## Overview

The module holds the TestNG suites of the link manipulator and of the rename manipulator. Both
suites are built in five layers over the same fixture stack, so a test states one rule of the
manipulator and nothing about the environment it runs in: fixtures, deterministic external
declarations, model-level assertions, runtime verification of a written jar, and the independent
oracles of a result. Every test class is annotated `@Test(groups = "focused")`.

## Architecture / Components

### Fixture layer

**File:** src/test/java/annotate4j/classfile/manipulator/rename/RenameFixtures.java
**Purpose:** Turns Java sources into a `ClassSpace` for a test, and gives the small assertion helpers
the rename suites share. Package-private and static only.
**API / Interface:**

```java
static ClassSpace space(Map<String, String> sources, String... options) throws IOException
static Path jar(Map<String, String> sources, String... options) throws IOException
static byte[] compiled(String binaryName, String source, String... options) throws IOException
static ClassSpace spaceOf(List<JarFixtures.Entry> entries) throws IOException
static ClassSpace load(Path jar) throws IOException
static ClassFileEntry entry(ClassSpace space, String binaryName)
static byte[] bytes(ClassFileEntry entry)
static Map<String, byte[]> bytesOfEveryClass(ClassSpace space)
static List<String> codes(RenameReport report)
static List<RenameProblem> problems(RenameReport report, String code)
static String theMessage(RenameReport report, String code)
```

### Deterministic external declarations

**File:** src/test/java/annotate4j/classfile/manipulator/link/FixedExternals.java
**Purpose:** An `ExternalDeclarationProvider` that answers exactly the classes it was given, so a
resolution or access test does not depend on the class path or on the JDK of the machine.
**API / Interface:**

```java
public static FixedExternals of(ExternalClass... given)
@Override
public Optional<ExternalClass> externalClass(String binaryName)
```

### Synthetic platform

**File:** src/test/java/annotate4j/classfile/manipulator/link/AndroidFixtures.java
**Purpose:** A small stand-in of `android.jar` — android classes with every shape the projection and
the names set need, a `java/lang/invoke/MethodHandle` with signature-polymorphic methods — plus an
application jar whose one class extends the android `View` of the platform jar. No test touches a
real SDK.
**API / Interface:**

```java
public static Path platformJar()
public static Path widgetJar()
public static Path platformClasses() throws IOException
```

## Design Decisions

- **Compiled fixtures, never shared class files.** Each test compiles its own sources with
  `ClassFileFixtures.compileDirectory(sources, options)` (`"--release", "8"` for most, `"9"` where an
  interface needs a private method or where a module descriptor is compiled), jars them with
  `JarFixtures` and loads them through `ClassSpace.load(jar)` with the loader warnings silenced by
  `LoaderWarnings.silence()`. A test therefore depends on its own fixture only.
- **The model can be built, not only compiled.** Where the compiler refuses to produce a class the
  rule needs — two unrelated defaults in one class, an index the specification allows to be zero — the
  test builds the file with `ClassFileFixtures.ClassFileBuilder` or a shared pool from
  `SharedPoolFixtures`.
- **The outside world is a parameter.** Every linker or renamer test that needs classes outside the
  space passes a provider: `FixedExternals`, `ExternalDeclarationProvider.none()` or
  `ExternalDeclarationProvider.platform()`; the composite tests put a jar in front of the platform.
- **Nothing changed is asserted byte by byte.** `bytesOfEveryClass(space)` taken before a call is
  compared with the same map after it, and `bytes(entry)` writes the model of one file back through
  `EntrySizeDumpBuilder` as the jar writer would.
- **Problems are asserted by code.** `codes(report)`, `problems(report, code)` and
  `theMessage(report, code)` pin the code, the order and the single message, so a report is checked
  on its contract and not on the wording of every line.
- **The written jar is run.** Several suites write the space with `space.write(path)` and load the
  result in a `URLClassLoader` to call the renamed code; `MultiReleaseRenameTest` adds a
  `VersionedLoader` — a `ClassLoader` over the entries of a multi-release jar that defines, for a
  runtime `N`, the newest file not above `N`, the base file counting as version 0 — and checks that
  every runtime says the same before and after the renaming.
- **Oracles read the result, not the plan.** `RenameOracles` runs over a written jar and over a
  reloaded space, using a `RenameOracles.Baseline` captured before the renaming; the rehearsal
  compares a `LinkSnapshot` built from the plan with the snapshot a fresh linker builds.

## Source Files

- src/test/java/annotate4j/classfile/manipulator/rename/RenameFixtures.java - the class-space, jar and report fixture of the rename suites
- src/test/java/annotate4j/classfile/manipulator/link/FixedExternals.java - the deterministic external declaration provider
- src/test/java/annotate4j/classfile/manipulator/link/AndroidFixtures.java - the synthetic platform and application jars
- src/test/java/annotate4j/classfile/manipulator/rename/MultiReleaseRenameTest.java - the `VersionedLoader` over a multi-release jar
- src/test/java/annotate4j/classfile/manipulator/rename/RenameOraclesTest.java - the oracle suite over a written jar

## Related Documentation

- [test-rename-link Functions](../../functions/test-rename-link.md) - what the module does from the user's side
- [test-rename-link Design Index](../test-rename-link.md) - the design index of the module
