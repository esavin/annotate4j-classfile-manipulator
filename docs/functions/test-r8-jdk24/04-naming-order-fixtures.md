# Naming-Order Fixture Runner Function

## Description

Measures how the pinned R8 orders the names it assigns when it renames many classes. Rather
than reusing the fixed fixture application, the runner synthesizes a larger source set of
its own, obfuscates it in the renaming-only shape and reports the naming-order metrics of
the emitted mapping, both on stdout and as an immutable `Metrics` value the test asserts on.

## Key Features

- `NamingOrderR8Runner.run(Path work)` returns the `Metrics` of one pinned-version run;
  `Metrics.publish(PrintStream out)` prints the metrics table.
- The synthetic source set is built from `PROBES = 48` simple top-level classes plus the
  kept `Main`, with every `FAMILY_STEP = 8` probe carrying two inner classes; it is compiled
  with `--release 8`, jarred and given to the pinned R8 in the `RENAME_ONLY` shape.
- `Metrics` exposes `compilerVersion()`, `renamed()`, `undecodable()`, `seniorRuns()`,
  `visible()`, `descriptorOrderExact()`, `descriptorOrderMonotone()` and the printed
  `increasing`/`inversions` counts of the rename order.
- `NamingOrderFixtureTest` (group `bench`, `timeOut = 600_000`) pins the form of the
  measurement rather than a fixed number. The mapping must spell a non-blank compiler
  version header, and more classes must rename than the junior cycle the check names. Every
  renamed name must decode as a counter name (`undecodable() == 0`), the descriptor-order
  simulation must match for at least 95% of the visible classes, the simulated counter must
  be monotone, and the senior digit must change at least once over the simple-name order.
  The measured numbers are published on stdout, never pinned by a threshold.

## Related Documentation

### Technical Details
- [Variant Test Harness Design](../../design/test-r8-jdk24/01-variant-test-harness.md) - the profile gating and the pinned-version policy

### Source Files
- src/test/java-r8/annotate4j/classfile/manipulator/match/NamingOrderR8Runner.java - the synthetic source set, the R8 run and the metrics
- src/test/java-r8/annotate4j/classfile/manipulator/match/NamingOrderFixtureTest.java - the assertions over the metrics
- src/test/java/annotate4j/classfile/manipulator/match/NamingOrderSpike.java - the dataset spike whose R1/R2 metrics the runner spells

### Related Functions
- [R8 Fixture Generation](./01-r8-fixture-generation.md) - the shared fixture generator and the same pinned R8 profile

## Implementation Notes

The runner keeps its own sources so the fixed source list of `R8Fixtures.sources()` and the
fixture tests stay untouched. It resolves the same `com.android.tools.r8` API
(`R8Command`, `ClassFileConsumer`, `CompilationMode.RELEASE`,
`JdkClassFileProvider.fromSystemJdk()`) as `R8Fixtures`, and therefore also compiles only
under the `r8-fixtures` (or `dex2jar`) Maven profile. A second cell of the version matrix is
the same command line run with the `r8.version` Maven property set to another pinned
version; the compiler version header read from the mapping names which one ran.
