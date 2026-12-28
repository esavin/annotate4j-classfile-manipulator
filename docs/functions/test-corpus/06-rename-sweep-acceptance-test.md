# Rename Sweep Acceptance Test Function

## Description

`RenameSweepCorpusTest` drives the `RenameSweep` tool the way the acceptance run does: the tool
is called with its own arguments and its own output stream, and the run must end with
`RESULT: OK` and with the counters the artifact implies.

## Key Features

- **The round trip over all seven artifacts.** `testRoundTripEndsWithTheResultOkOnEveryArtifact`
  runs `new RenameSweep().run(new String[]{"roundtrip", "--expect-jars", "1", <jar>}, <stream>)`
  for every artifact of the corpus in parallel, and asserts exit code 0, a summary that ends with
  `RESULT: OK\n`, and the line `class entries: <n> (base <b>, multi-release <v>)` for the
  declared counts.
- **The class renaming over three artifacts.**
  `testClassesEndsWithTheResultOkOnEveryArtifact` runs the mode `classes` with
  `--adapt-strings` and `--expect-jars 1` over `jsr305-3.0.2`, `snakeyaml-2.3` and
  `commons-lang3-3.4` — a multi-release jar with a module descriptor, `StackMapTable`s and
  annotation types among them. It asserts that the summary line
  `classes: <candidates> candidates, <renamed> renamed, <rejected> diagnosed rejected` has the
  declared number of ordinary classes as candidates, that `renamed + rejected == candidates` and
  that nothing is rejected, and that the summary counts every class file as
  `class files written and read again: <n>`.
- **The tool is exercised, not reimplemented.** The test never calls the renaming mechanism
  directly: it asserts on the exit code and on the text the tool prints, so the acceptance
  contract of the tool is what is pinned.

## Related Documentation

### Technical Details
- [Corpus Harness Design](../../design/test-corpus/01-corpus-harness-design.md) - the failure-collecting shape of the corpus tests
- [Class Renaming Corpus Test](./04-class-renaming-corpus-test.md) - the same renaming asked step by step with the oracles

### Source Files
- src/test/java/annotate4j/classfile/tests/corpus/RenameSweepCorpusTest.java - the acceptance run of `RenameSweep` over the corpus

### Related Functions
- [Worker Pipeline](../worker-pipeline.md) - `RenameSweep` and its modes
- [Rename Program End-to-End Test](./07-rename-program-end-to-end-test.md) - the other end-to-end renaming check

## Implementation Notes

The tests hold the expected counts in a `private record Artifact(String name, int classEntries,
int base, int versioned)` for all seven artifacts, and a `CLASS_ARTIFACTS` list selects the three
for the mode `classes`: each artifact gets a `RenameSweep` of its own and the artifacts run in
parallel. Output is captured in a `ByteArrayOutputStream` behind a `PrintStream` with UTF-8, and
the run happens inside `try (LoaderWarnings ignored = LoaderWarnings.silence())` as the main of
the tool does. The summary line of the class mode is matched with the pattern
`^classes: ([0-9]+) candidates, ([0-9]+) renamed, ([0-9]+) diagnosed rejected$`. Both methods
declare `@Test(dependsOnGroups = "focused", ignoreMissingDependencies = true)`.
