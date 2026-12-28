# Oracle and Rehearsal Tests

## Description

The tests of the two independent checks that stand around a renaming: the rehearsal, which links the
planned final state before the first model of the space is touched, and the oracles, which read the
written jar and nothing of the plan. Both are meant to be wrong about nothing after a sound renaming
and to name the place when something is left behind.

## Key Features

- `RehearsalTest` — the plan is applied to copies of the files it changes, the copies are linked with
  the other files, and the state of every reference in that final state is compared with the state
  the renaming expects: an untouched reference resolves to the same declaration, a changed one to the
  renamed one, and a virtual invocation selects the same method for every run-time class. The
  rehearsal changes no model of the space and not the stamp of the space, and what the plan expects
  through `expectedState()` is what a new linker finds after the application — the same resolutions,
  selections and usages after sorting. A difference is `E-RESOLUTION-CHANGED`,
  `E-AMBIGUOUS-RESOLUTION` or `E-SELECTION-CHANGED` at the place: a reference that resolved to one
  declaration and resolves to another, a candidate set that loses a candidate, and a virtual
  invocation that selects another method on a run-time class each get their own code.
- `RenameOraclesTest` — after a sound renaming every oracle finds nothing: the validator finds what
  it found before (`newViolations` against a `RenameOracles.Baseline`), no old name is read as a type
  (`staleTypes`), every reference inside the jar resolves inside it (`referencesOutside`), every file
  is written again as it was read (`redumpDifferences`), every class initializes
  (`initializationFailures`), and the state after the application is the expected one
  (`postLinkDifferences`). A violation on an entry the renaming added to a pool is a failure whatever
  the baseline says, a violation that disappears is a difference too, and a file that is there in one
  state and not in the other is a difference. A renaming that leaves a reference behind turns the
  stale-type oracle, the reference oracle and the virtual machine red — the class that makes the
  reference does not load — and the state of the unrenamed space is not the expected one.
- `RenameOraclesBoundaryTest` — the boundaries of the name in the back-normalization of the oracle
  state: `back` writes the new names of the applied renames back to the old ones so that the state
  of the validator over the written jar compares with the baseline, and the replacement happens only
  on the boundary of a name. A new name that is a prefix of another class's name never replaces
  inside it, the `$` of a nested name is an identifier character and holds the replacement off, and
  the `L` and the separators (`;`, `/`, `.`, `@`) stand on the boundary and let it through. The
  forward rewriting of a descriptor reads the names whole and has no such collision.

## Related Documentation

### Technical Details
- [Rename and Link Tests Design](../../design/test-rename-link/01-test-suite-architecture.md) - the fixture and assertion layers

### Source Files
- src/test/java/annotate4j/classfile/manipulator/rename/RehearsalTest.java - the rehearsed final state and the difference kinds
- src/test/java/annotate4j/classfile/manipulator/rename/RenameOraclesTest.java - the oracles over a written jar
- src/test/java/annotate4j/classfile/manipulator/rename/RenameOraclesBoundaryTest.java - the name boundaries of the back-normalization

### Related Functions
- [Renamer and Edit Plan Tests](./05-renamer-and-edit-plan-tests.md) - the plan whose `expectedState()` the rehearsal and the oracles compare
- [Class, Member and Package Rename Tests](./06-class-member-and-package-rename-tests.md) - the renamings the oracles are run over

## Implementation Notes

`EditPlan.rehearse()` returns the problems of the rehearsed state and `EditPlan.expectedState()` the
`LinkSnapshot` the plan expects; `Rehearsal.differences(linker, expected, actual)` compares two
snapshots and returns `List<RenameProblem>` whose codes are the constants
`RenameProblem.RESOLUTION_CHANGED`, `RenameProblem.AMBIGUOUS_RESOLUTION` and
`RenameProblem.SELECTION_CHANGED`, with `location()` equal to `linker.address(site)`. A `LinkSnapshot`
is built from the version stamp and the lists of `ResolutionState`, `SelectionState` and
`UsageState`. `RenameOracles` is driven with a space, a written jar or two snapshots:
`RenameOracles.baseline(space)`, `RenameOracles.state(reloaded, inverse)`,
`RenameOracles.newViolations(baseline, state)`, `RenameOracles.staleTypes(space, classes)`,
`RenameOracles.referencesOutside(space, classes)`, `RenameOracles.redumpDifferences(space)`,
`RenameOracles.initializationFailures(jar, order)` and
`RenameOracles.postLinkDifferences(expected, found)`; `RenameOracles.Baseline` holds the violations
and the pool sizes by file. `RenameOraclesBoundaryTest` drives the back-normalization through a
`UnaryOperator<String>` over the name strings.
