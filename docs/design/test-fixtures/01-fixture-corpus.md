# Fixture Corpus Design Design

## Overview

The corpus under `src/test/resources` is used by the test suites as the fixed, human-auditable
input of the match and rename manipulators. Three resource groups exist, each with a different
kind of consumer:

| Resource root | Kind | Consumer |
| --- | --- | --- |
| `src/test/resources/match/fixture-app` | Java sources, compiled at test time | match tests and the R8 fixture generator |
| `src/test/resources/match/mapping-sample.txt` | R8 2.x mapping text | mapping-file parsing tests |
| `src/test/resources/rename/base` and `src/test/resources/rename/records` | Java sources, compiled at test time | the end-to-end rename program test |

The two source groups are compiled in memory (`ClassFileFixtures.compileDirectory`) and jarred
(`JarFixtures`) rather than committed as bytecode, so the fixtures stay readable as Java and follow
the compiler of the running JDK.

## Architecture / Components

### Sample application (`com.example.fixture`)

**File:** `src/test/resources/match/fixture-app/com/example/fixture/Main.java`

**Purpose:** the single wiring point of the sample application; `main` instantiates every shape and
touches every other class except `Unused`, which fixes the reachability graph the R8 profiles act on.

**API / Interface:**
```java
public static void main(String[] args) {
    Shape c = new Circle(3);
    Shape r = new Rect(4);
    int n = Lambdas.compute(args.length);
    Strings s = new Strings();
    Branches b = new Branches();
```

**File:** `src/test/resources/match/fixture-app/com/example/fixture/Circle.java` and
`src/test/resources/match/fixture-app/com/example/fixture/Rect.java`

**Purpose:** two subclasses of the abstract `Shape` with the same member shape, deliberately a
candidate of class merging for the optimising profile.

**File:** `src/test/resources/match/fixture-app/com/example/fixture/Unused.java` and
`src/test/resources/match/fixture-app/com/example/fixture/Strings.java`

**Purpose:** the shrinking targets - a class `Main` never references, and a static method
`unusedHelper()` no code calls.

**File:** `src/test/resources/match/fixture-app/com/example/fixture/Branches.java`

**Purpose:** the control flow the sanity test buckets separately, one `switch` in `grade(int score)`
and one `try`/`catch (ArithmeticException e)` in `safe(int dividend, int divisor)`.

**File:** `src/test/resources/match/fixture-app/com/example/fixture/Lambdas.java`

**Purpose:** lambdas (`IntSupplier`, `Supplier<String>`, `Runnable`) and one anonymous
`Comparator<String>`, the shapes the optimising profiles reshape or merge.

### Obfuscation profiles

**File:** `src/test/java-r8/annotate4j/classfile/manipulator/match/R8Fixtures.java`

**Purpose:** compiles the sample application (release `"8"`) and feeds it to the pinned R8 in three
profiles, capturing the emitted mapping for the truth tests.

**API / Interface:**
```java
public enum Profile {
    /** (a) renaming only: nothing is removed and nothing is optimized. */
    RENAME_ONLY("-dontshrink", "-dontoptimize"),
    /** (b) shrinking without optimization: unused classes and members are removed. */
    SHRINK_ONLY("-dontoptimize"),
    /** (c) the default optimization: shrinking, optimization, inlining and merging. */
    OPTIMIZE();
```

`KEPT = List.of("Main", "Greeter")` keeps the entry point and the interface; `Greeters` stays alive
through its `public static final Greeters INSTANCE` field.

### Rename program

**File:** `src/test/resources/rename/base/rename/App.java`

**Purpose:** one program whose `run()` output covers inheritance, interfaces with default methods,
nested/inner/local/anonymous classes, generics, lambdas and method references, runtime-retained
annotations with class literals, enums, exceptions, array constants, a class looked up by a string
constant and a string constant sharing a constant-pool entry with a type name.

**File:** `src/test/resources/rename/base/rename/Marker.java`

**Purpose:** the `@Retention(RetentionPolicy.RUNTIME)` annotation the program reads back from the
class, a field, a method and a parameter.

**File:** `src/test/resources/rename/records/rename/records/Records.java`

**Purpose:** the record declarations, compiled only for the releases that support them and reached
reflectively through `Class.forName("rename.records.Records")`.

### Committed mapping sample

**File:** `src/test/resources/match/mapping-sample.txt`

**Purpose:** a real R8 2.x mapping (header marker version `2.2`) with synthesized and
residual-signature markers, `R8$$REMOVED$$CLASS$$` entries, `sourceFile` metadata and repeated class
blocks for the same obfuscated name - the parser is exercised on text it did not generate.

## Design Decisions

- **Sources, not bytecode.** Both programs are committed as `.java` and compiled in the test run, so
  the fixture can be reviewed as ordinary code and matches the JDK that runs the suite. The
  record-bearing sources are kept in a separate root so the releases without records can compile the
  base program alone.
- **One program per scenario family.** The sample application is tiny and each class has exactly
  one role (kept, merged, shrunk, bucketed control flow); the rename program is the opposite - one
  large method whose string output covers the whole class-file format at once, because a rename
  regression in any construct changes that string.
- **Names, not binary names, in the rename program's output.** The rename program prints simple
  names only, so the output can be compared verbatim before and after the package rename; binary
  names appear only where the test intentionally probes name lookup and constant-pool sharing
  (`OWN_NAME`, `MARKER_AS_BINARY_NAME`).
- **A committed mapping alongside the generated one.** Generated mappings depend on the R8 artifact
  and only exist under the `-Pr8-fixtures` profile; the committed sample keeps the parsing tests
  runnable in an ordinary offline build.
- **Explicit resource lists.** The tests name each fixture file explicitly and fail with a message
  when one is missing from the class path, so a renamed or deleted fixture is reported at the
  consumer rather than silently skipped.

## Source Files

- src/test/resources/match/fixture-app/com/example/fixture/Main.java - wiring point of the sample application
- src/test/resources/match/fixture-app/com/example/fixture/Greeter.java - kept interface
- src/test/resources/match/fixture-app/com/example/fixture/Greeters.java - kept singleton implementation
- src/test/resources/match/fixture-app/com/example/fixture/Shape.java - abstract base of the shapes
- src/test/resources/match/fixture-app/com/example/fixture/Circle.java - merge candidate
- src/test/resources/match/fixture-app/com/example/fixture/Rect.java - merge candidate
- src/test/resources/match/fixture-app/com/example/fixture/Lambdas.java - lambdas and anonymous class
- src/test/resources/match/fixture-app/com/example/fixture/Strings.java - unused method for shrinking
- src/test/resources/match/fixture-app/com/example/fixture/Branches.java - switch and catch control flow
- src/test/resources/match/fixture-app/com/example/fixture/Unused.java - class removed by shrinking profiles
- src/test/resources/match/mapping-sample.txt - committed R8 2.x mapping sample
- src/test/resources/rename/base/rename/App.java - the renamed program and its output string
- src/test/resources/rename/base/rename/Marker.java - runtime-retained annotation
- src/test/resources/rename/records/rename/records/Records.java - record declarations for capable releases
- src/test/java-r8/annotate4j/classfile/manipulator/match/R8Fixtures.java - compiles and obfuscates the sample application

## Related Documentation

- [test-fixtures Functions](../../functions/test-fixtures.md) - what the module does from the user's side
- [test-fixtures Design Index](../test-fixtures.md) - the design index of the module
