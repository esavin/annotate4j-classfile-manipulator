# Rename Sweep Acceptance Tool Function

## Description
`RenameSweep` is the acceptance run of the renaming mechanism over whole corpora of jars. It sweeps
every jar of a source one after another — the sweep is single threaded — and counts and classifies
every failure instead of stopping at the first one. Four modes exist: `roundtrip` checks that the
chain "load, write, compare" keeps a jar intact, while `classes`, `members` and `families` rename the
classes or the members of every jar, write it back and ask the oracles of a renaming of the result.

## Key Features
- `RenameSweep roundtrip [--save-failures <dir>] [--expect-jars <n>] <source>` — loads every jar into
  a `ClassSpace`, writes it back with its jar writer and compares the entries.
- `RenameSweep classes [--adapt-strings] [--save-failures <dir>] [--expect-jars <n>] <source>` —
  renames every ordinary class of every jar behind the package prefix `renamed/`, writes the jar and
  asks the oracles of the renaming of it.
- `RenameSweep members [...]` — renames every field and every private or static method of every jar,
  one name per member, writes the jar and asks the oracles of the renaming of it.
- `RenameSweep families [...]` — what the mode `members` renames, plus every internal override and
  selection family of the non-private instance methods, one name per family.
- `--adapt-strings` makes a string constant that spells the old name of a renamed class follow it;
  it is a bad command line in the mode `roundtrip`.
- `--save-failures <dir>` writes the summary to `summary.txt` in that directory and keeps the written
  jar of every failing run in it.
- `--expect-jars <n>` states the number of jars the run must find; a different count is a failure.
- Failure kinds of the round trip: sources, unreadable jars, load errors, write errors, entries with
  differences, jars without class entries. The rename modes add one kind per oracle: new validator
  violations, class files not written again as read, stale types, references outside the jar, state
  of the references, virtual machine.
- The summary on stdout ends with `RESULT: OK` or `RESULT: FAILURES=<n>`; the exit code is `0` when
  everything is fine, `1` when there are failures and `2` for a bad command line.
- A class the renaming refuses is no failure of the run: it is left as it is and diagnosed in the
  summary.

## Related Documentation
### Source Files
- src/main/java/annotate4j/classfile/manipulator/handler/RenameSweep.java - the four modes, the jar discovery, the summaries and the run context
- src/main/java/annotate4j/classfile/manipulator/handler/ProblemKinds.java - counting problems by kind with a few examples per kind
- src/main/java/annotate4j/classfile/manipulator/handler/SweepSupport.java - the failure classification and byte comparison helpers
### Related Functions
- [Constant Pool Editor](./05-pool-editor.md) - the pool changes a renaming performs

## Implementation Notes
What the round trip compares is what the writer promises: the names and the order of the entries, the
unpacked content, the time to the second, the comment and the directory flag — never the compressed
bytes. `compare(Path expected, Path actual)` returns the list of difference lines. Counting
goes through `ProblemKinds`, which keeps at most `MAX_EXAMPLES` examples per kind, prints at
most `MAX_PRINTED_KINDS` kinds and sums the rest up in one line. `SweepSupport.kindOf(Throwable)`
derives the kind of a failure from the classes of its cause chain and its root message with the
numbers taken out, and `SweepSupport.firstDifference(byte[], byte[])` locates the first differing
byte. The test seam is `hook(Hook)`: the `afterRenaming(ClassSpace space, Map<String, String> classes)`
callback runs after a jar was renamed and before it is written, so a test can break a model and watch
an oracle fail.
