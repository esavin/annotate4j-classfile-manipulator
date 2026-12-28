# Rename Sweep Tests Function

## Description

`RenameSweepTest` drives the acceptance run `RenameSweep` through its command line on jars the
test builds: the jar sweep that must keep the whole chain "load, write, compare" intact, and the
modes that rename the classes of a jar and ask the oracles of the renaming of the result. Each
run is invoked as the CI job invokes it — arguments in, exit code and summary out.

## Key Features

- The mode `roundtrip`: a sound jar is loaded, written and equal to itself and the run ends with
  `RESULT: OK`; a multi-release jar reports its versioned entries; a jar built from a model with a
  changed field, or one whose entry holds bytes the model does not write back, is one failure that
  names the entry; the comparison names every entry that differs.
- What is not a sound run is a failure and never a false `RESULT: OK`: a missing source, an empty
  directory, a jar without class entries, a jar that is no zip file, and a number of jars other
  than the expected one.
- A directory is searched for jars and `--expect-jars <n>` pins the expected number; a bad command
  line is rejected with its own exit code.
- The mode `classes` renames every ordinary class of a jar and the oracles stay green; a
  directory of jars is renamed and the counters are summed; the mode and its options reject a bad
  command line.
- The modes `members` and `families` rename every private member and every family of a jar; they
  reject a bad command line too.
- A class the renaming cannot be applied for is diagnosed and rejected — no failure of the run; a
  class name the renaming does not change, a new violation of the validator, a reference resolving
  to another declaration and a file that can be written only with an error are each a failure.
- The summary holds the timings, the counts and the peak heap; the pool entries the renaming adds
  are counted; `--save-failures <dir>` writes `summary.txt` and keeps the jar of a failing run,
  while a sound run keeps the report and no jar; `--save-failures` is given a directory.

## Related Documentation

### Source Files
- src/test/java/annotate4j/classfile/manipulator/handler/RenameSweepTest.java - the modes, the failure classes, the counters and the failure report
- src/main/java/annotate4j/classfile/manipulator/handler/RenameSweep.java - the sweep under test and its command line

### Related Functions
- [Jar Writer Tests](./02-jar-writer-tests.md) - the promises of the writer the round trip compares against
- [Known Match Apply Tests](./05-known-match-apply-tests.md) - the other end-to-end use of the renaming mechanism

## Implementation Notes

The sweep is invoked as `tool.run(args, new PrintStream(out, true, StandardCharsets.UTF_8))` and
the test wraps the exit code and the summary in a private `record Run(int exitCode, String
summary)`. The command line is the `USAGE` text of `RenameSweep`:
`RenameSweep roundtrip [--save-failures <dir>] [--expect-jars <n>] <source>` for the round trip and
`RenameSweep classes|members|families [--adapt-strings] [--save-failures <dir>] [--expect-jars <n>]
<source>` for the renaming modes; the summary ends with `RESULT: OK` or `RESULT: FAILURES=<n>` and
the exit code is 0, 1 or 2. The failure cases are provoked with a jar the test builds from a model
(`EntrySizeDumpBuilder`), with `PoolEditor` and with the fixtures of the rename package
(`annotate4j.classfile.manipulator.rename.EditPlanTest.FullPoolClass`), and the sweep is single
threaded: the jars of a source are swept one after another.
