# Handler and Pool Support

The handlers and pool utilities that drive the manipulator subsystems from the outside. On the
handler side the module carries the command-line entry points of the tooling: `KnownMatch`, the
known-class match command that builds the base, fingerprints the input, runs the matcher, prints the
report and, on request, applies the verdicts (`KnownMatchApply`) and splits the space into its
library and rest parts (`KnownMatchSplit`); and `RenameSweep`, the acceptance sweep that loads,
renames and re-verifies whole corpora of jars and classifies every failure it meets (with the shared
helpers `ProblemKinds` and `SweepSupport`). Beside them sit the older, thin wrappers `ClassHandler`,
`JarHandler` and `StubGenerator` that load a class file or a jar through a `Worker` chain and write it
back. On the pool side the module holds `PoolEditor`, the single place where a constant-pool entry of
one class file is changed or added and a model index is pointed at another entry, with a full undo log
and the role bookkeeping the renaming mechanism relies on.

## Documents

- [Known Match Command](./handler-pool-support/01-known-match-cli.md) — the `KnownMatch` command line: matching, evaluation, report, apply and split flags, exit codes
- [Known Match Apply Pipeline](./handler-pool-support/02-known-match-apply.md) — the requests, the deterministic discard of refused renames, the staged write and the post-check
- [Known Match Split](./handler-pool-support/03-known-match-split.md) — the `library.jar` / `rest.jar` split driven by the executable verdicts
- [Rename Sweep Acceptance Tool](./handler-pool-support/04-rename-sweep.md) — the `roundtrip`, `classes`, `members` and `families` modes, the failure kinds and the summaries
- [Constant Pool Editor](./handler-pool-support/05-pool-editor.md) — in-place text changes, entry copies and appends, site redirection, room checks and undo
- [Class and Jar Handlers](./handler-pool-support/06-class-and-jar-handlers.md) — `ClassHandler`, `JarHandler` and `StubGenerator`: the `Worker`-driven load/write wrappers

Design overview: [Handler and Pool Support Design](../design/handler-pool-support.md)
