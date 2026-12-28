# Test Suite Architecture Design

## Overview

The module is the TestNG suite of the match manipulator package plus two report-only spikes. It
is organised around three ideas: `focused` tests that compile tiny fixtures and pin one rule,
`bench` tests that measure the implementation over an aligned real dataset and pin the measured
numbers, and spikes that measure a research question without entering the matcher at all.

## Architecture / Components

### Focused rule tests

**File:** src/test/java/annotate4j/classfile/manipulator/match/MatcherTest.java
**Purpose:** one test per decision rule and its fired code, plus anchors, twins, uniqueness and
determinism.
**API / Interface:**

```java
@Test(groups = "focused")
public class MatcherTest {
```

The same shape carries `MatchOptionsTest`, `MatchReportTest`, `MatchTruthTest`,
`MatchEvaluationTest`, `MappingFileTest`, `FingerprinterTest`, `FingerprintRenamerTest`,
`AnchorResolverTest`, `MatchIndexesTest`, `KnownIndexTest`, `PlatformNamesTest`,
`PlatformRenamerTest`, `ContributorRulesTest`, `MatcherRelationalTest`, `MatcherWave2Test`,
`MethodHashSanityTest`, `RegionSpikeBoundaryTest` and `MatchArchitectureTest`.

### Bench tests and the dataset harness

**File:** src/test/java/annotate4j/classfile/manipulator/match/MatchBench.java
**Purpose:** the single door to the aligned dataset, so every bench test skips with the same
explicit reason when the property is absent.
**API / Interface:**

```java
    public static boolean available() {
        String dataset = System.getProperty("bench.dataset", "");
        return !dataset.isBlank() && Files.isDirectory(Path.of(dataset));
    }
```

```java
    public static final class Skip extends RuntimeException {
        Skip(String message) {
            super(message);
        }
    }
```

The bench classes are `KnownMatchBenchTest`, `KnownMatchExtendedBaseBenchTest`,
`KnownIndexBenchTest`, `MappingFileBenchTest`, `MatchTruthBenchTest`, `MatchEvaluationBenchTest`,
`NamingOrderSpikeTest` and `RegionProvenanceSpikeTest`.

### Report-only spikes

**File:** src/test/java/annotate4j/classfile/manipulator/match/RegionProvenanceSpike.java
**Purpose:** measures a research question over the dataset and writes its own tables; the
boundary is pinned by a focused test.
**API / Interface:**

```java
    public static void main(String[] args) throws Exception;
```

`NamingOrderSpike` has the same shape. `RegionSpikeBoundaryTest` runs the `KnownMatch` pipeline
before and after the spike and requires the two match reports byte-identical.

## Design Decisions

- **Fixtures are compiled, never committed as class files.** `ClassFileFixtures.compileDirectory`
  and `JarFixtures` produce the jars of every focused test; `ClassFileFixtures.ClassFileBuilder`
  builds the class files a compiler cannot emit. Model reading is done through
  `ClassSpace.load(jar)` with `LoaderWarnings.silence()`.
- **The dataset is opt-in.** Every bench test reads `bench.dataset` (and the spike tests also
  `bench.matchReport`) and throws `SkipException` or `MatchBench.Skip` naming the missing
  property, so the offline build stays green.
- **Numbers are published, then pinned.** Bench tests print their measurements on stdout and
  keep them as constants behind a `PINS_TAKEN` flag; the safety numbers pin exactly, the recall
  and the name shares carry a small slack.
- **Determinism is an assertion, not an assumption.** Repeated runs of one command line must
  write byte-identical reports and tables, and the matcher tests permute the orders of the input
  and of the base sources.
- **The spikes never touch the matcher.** They live in the test tree, take their protocol
  constants as fixed fields, and one focused test pins the boundary.
- **Architecture is pinned by a test.** `MatchArchitectureTest` fails if any source of the match
  package imports `annotate4j.classfile.structure.operation`.

## Source Files

- src/test/java/annotate4j/classfile/manipulator/match/MatchBench.java - the shared dataset access and the skip protocol
- src/test/java/annotate4j/classfile/manipulator/match/KnownMatchBenchTest.java - the end-to-end dataset acceptance run
- src/test/java/annotate4j/classfile/manipulator/match/RegionSpikeBoundaryTest.java - the report-only boundary of the region spike
- src/test/java/annotate4j/classfile/manipulator/match/MatchArchitectureTest.java - the architecture guard of the match package
- src/test/resources/match/fixture-app/ - the fixture application of the method-hash sanity test
- src/test/resources/match/mapping-sample.txt - the committed sample of the bench mapping

## Related Documentation

- [test-match Functions](../../functions/test-match.md) - what the module does from the user's side
- [test-match Design Index](../test-match.md) - the design index of the module
