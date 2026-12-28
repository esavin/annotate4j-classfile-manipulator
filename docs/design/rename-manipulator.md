# Rename Manipulator Design

The design of the rename manipulation subsystem: how a set of rename requests against a `ClassSpace` becomes
a checked, all-or-nothing rewriting of the constant pools of the class files the requests touch.

## Documents

- [Rename Pipeline](./rename-manipulator/01-rename-pipeline.md) — the `Renamer` facade, `EditPlan.build`, `FilePlan` and `PoolEditor`, the virtual pool, the rehearsal and the undo log
