# Final State Oracles Function

## Description

This cluster answers the question the plan's own computations can not be trusted to answer alone: after the
renaming, does every reference still mean what the renaming means it to mean? `Rehearsal` performs a dry run
before the first mutation — the plan is applied to copies of the class files it changes, the copies are put
in a space of their own and that final state is linked and compared with the expected state. `RenameOracles`
holds the independent checks of a result that has already been written, shared by the corpus tests and by
the `classes` sweep of the command line.

## Key Features

- `Rehearsal.of(Linker linker, ClassRenames names, MemberRenames members, List<FilePlan> files)` returns the
  differences between the rehearsed final state and the expected one, in the order of the places:
  `E-RESOLUTION-CHANGED` when a reference resolves to another declaration or to none,
  `E-AMBIGUOUS-RESOLUTION` when a set of candidates a virtual machine chooses from changes, and
  `E-SELECTION-CHANGED` when a virtual invocation selects another method on a run-time class of the space.
- The rehearsal changes no model of the space: the copies are loaded from the bytes the files have now, and
  the models of the files the plan does not change are only read. It runs inside `EditPlan.build`, before
  anything is mutated, and only when the plan has no errors.
- `Rehearsal.differences(Linker linker, ClassRenames names, LinkSnapshot expected, LinkSnapshot actual)`
  compares two states of the references and names every difference by its kind; it is the comparison the
  rehearsal and the tests share.
- `RenameOracles`, over the jar a renaming wrote and a linker built anew after the application:
  - `baseline(ClassSpace)` and `state(ClassSpace space, Map<String, String> newToOld)` — the violations and
    pool sizes of every class file, before the renaming and after it with the new names normalized back;
    `newViolations(Baseline baseline, Baseline state)` compares the two by `(rule, severity, address,
    message)`;
  - `staleTypes(ClassSpace space, Map<String, String> classes)` — no parsed text read as a type still names
    a class by its old name;
  - `referencesOutside(ClassSpace space, Map<String, String> classes)` — every class reference that names a
    class of the jar by its old name, or by its new name without the class being in the space;
  - `redumpDifferences(ClassSpace space)` — every class file of the written jar is read again and written
    again, byte for byte;
  - `initializationFailures(Path jar, List<String> classes)` — every class of the jar is loaded, verified and
    initialized in a loader of its own over the platform; the classes that fail are compared with the classes
    that failed before the renaming;
  - `expectedState(LinkSnapshot before, Map<String, String> classes)` and `postLinkDifferences(LinkSnapshot
    expected, LinkSnapshot found)` — the state of the references the renaming expects, and the differences
    between it and the state a linker finds after the application.
- Every oracle returns what it found; an empty list is a green oracle.

## Related Documentation

### Technical Details

- [Rename Pipeline Design](../../design/rename-manipulator/01-rename-pipeline.md) - the rehearsal as the last stage of the plan

### Source Files

- src/main/java/annotate4j/classfile/manipulator/rename/Rehearsal.java - the rehearsal of the final state and the comparison of two states
- src/main/java/annotate4j/classfile/manipulator/rename/RenameOracles.java - the independent checks of a written result

### Related Functions

- [Renamer API](./01-renamer-api.md) - `Renamer.expectedState()` gives the state the oracles compare with
- [Member Renaming and Families](./03-member-renaming-and-families.md) - the selection relations the rehearsal checks

## Implementation Notes

`Rehearsal.of` builds a staging `ClassSpace`: a `ClassFileEntry` the plan changes contributes a copy loaded
from the bytes the file has, every other entry contributes its model. The staging space links through a new
`Linker`, and its snapshot — mapped through the final class names, with the owners of array types rewritten
through `Descriptors.rewrite` — is the actual state; the expected state is the snapshot of the space before
the renaming mapped through the same names, with the members keeping their names.

`RenameOracles.Baseline` is a record `Baseline(Map<String, List<String>> violations, Map<String, Integer>
poolSizes)`, keyed by `binaryName@version` as the helper of the class renders it (`base` for the base file).
A violation on an entry the renaming added to the pool is a failure as every violation the baseline has not;
one that disappears is a difference too. The normalization of the new names back to the old ones replaces
only at the boundary of a name, so a replacement inside a longer name does not mangle the key of an untouched
class.
