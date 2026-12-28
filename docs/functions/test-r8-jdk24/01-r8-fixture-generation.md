# R8 Fixture Generation Function

## Description

Builds the obfuscated test inputs the known-class match acceptance work runs on. The small
Java fixture application kept under `src/test/resources/match/fixture-app` is compiled,
jarred and handed to a pinned R8 inside the test JVM, and the run yields three artifacts:
the obfuscated jar (or the DEX container), the ProGuard mapping R8 emitted, and the
diagnostics R8 reported. No external R8 installation is needed — the artifact becomes a
test-scoped dependency only when the `r8-fixtures` profile is active.

## Key Features

- Three rules profiles, exposed as the enum `R8Fixtures.Profile`:
  - `RENAME_ONLY("-dontshrink", "-dontoptimize")` — renaming only, nothing removed, nothing optimized.
  - `SHRINK_ONLY("-dontoptimize")` — unused classes and members removed.
  - `OPTIMIZE()` — the default: shrinking, optimization, inlining and merging.
- `public static Result obfuscate(Profile profile, Path workDir)` — classfile output
  (`--classfile` shape, written as `obfuscated.jar`), no DEX converter needed.
- `public static Result obfuscateDex(Profile profile, Path workDir)` — DEX output through
  `com.android.tools.r8.DexIndexedConsumer.ArchiveConsumer`, written as
  `obfuscated-dex.zip`, run with the extra argument `--min-api 1` so lambdas desugar the
  way the bench pipeline desugars them.
- The run result, `R8Fixtures.Result`, carries `jar()`, `mapping()` and `warnings()`.
- Keep rules always protect the entry point `com.example.fixture.Main` and the interface
  `com.example.fixture.Greeter`; the fixture sources compile with `--release 8`.
- `R8FixturesTest` asserts the preconditions of each profile before any matcher runs:
  the renaming profile keeps every input class and renames the unkept ones, the shrinking
  profile removes the `Unused` class and the uncalled `unusedHelper` method, the optimizing
  profile shows inlining in the mapping, and two runs of the same profile give the same
  jar entries and the same mapping.
- The DEX pipeline is exercised by `R8Dex2JarTest`: R8 writes DEX, an installed dex
  converter (`d2j-dex2jar.sh`) turns the container back into a jar, and the jar is loaded
  through `ClassSpace.load`. The converter location comes from the system property
  `-Ddex2jar.home=/path/to/dex-tools`; without it the test throws a
  `org.testng.SkipException` naming the missing property, and without a usable script it
  skips with the directory it looked at.

## Related Documentation

### Technical Details
- [Variant Test Harness Design](../../design/test-r8-jdk24/01-variant-test-harness.md) - how the R8 and JDK 24 profiles gate these sources

### Source Files
- src/test/java-r8/annotate4j/classfile/manipulator/match/R8Fixtures.java - the fixture generator
- src/test/java-r8/annotate4j/classfile/manipulator/match/R8FixturesTest.java - preconditions of the three profiles
- src/test/java-r8/annotate4j/classfile/manipulator/match/R8Dex2JarTest.java - the bench-like DEX to jar pipeline
- src/test/resources/match/fixture-app/com/example/fixture/ - the fixture application sources
- pom.xml - the `r8-fixtures` and `dex2jar` profiles that add `src/test/java-r8` and the R8 test dependency

### Related Functions
- [Known-Match Acceptance Runs](./02-known-match-acceptance.md) - the consumers of the generated jars
- [Fingerprint Survival Measurement](./03-fingerprint-survival.md) - measures the fingerprints of source/output pairs

## Implementation Notes

`R8Fixtures.run` does the shared work: compile the ten fixture sources with
`ClassFileFixtures.compileDirectory(sources(), "--release", RELEASE)` where `RELEASE` is
`"8"`, pack them with `JarFixtures`, then drive `R8Command.builder(handler)` (or
`R8Command.parse(...)` when extra arguments such as `--min-api 1` are supplied) with
`CompilationMode.RELEASE`, `JdkClassFileProvider.fromSystemJdk()` as library provider and
`StringConsumer.FileConsumer(mapping)` for the map. A custom `DiagnosticsHandler` keeps
informational diagnostics silent and collects warnings and errors, errors prefixed with
`ERROR `.

The Maven profile `r8-fixtures` sets the `r8.version` property to `9.6.0-alpha09` by default and
resolves `com.android.tools:r8` from `https://maven.google.com`; the `r8.version` Maven
property switches the pinned version. `dex2jar` carries the same profile body. Both add `src/test/java-r8` as a
test source root through `build-helper-maven-plugin`, so an ordinary build neither compiles
nor runs these classes.
