# Renamer and Edit Plan Tests

## Description

The tests of the frame of the renaming mechanism and of the plan it builds before anything changes.
`RenamerTest` pins how requests are resolved into final names and when a request is refused;
`EditPlanTest` pins what the plan does to the texts of the class files, when it may change an entry
in place and when it must copy, and the all-or-nothing semantics of the application.

## Key Features

- `RenamerTest` — a `Renamer` without requests reports nothing and changes nothing; a class renamed
  through the mechanism is found under its new name and under no other; a request that changes
  nothing is ignored and the same request twice is one request; two requests that disagree about one
  class, or that end under one name, are a conflict; a name taken in the original space stays taken
  even when its owner is renamed too; a class request refines a package request only when they agree
  and two package requests that disagree about one class are a conflict; a request does not cascade
  into the result of another; a package request that matches no class is an unknown target. Every
  request is made against the space as it was when it was made: a change of the space between the
  request and the apply, or between two requests, is refused, and so is a source added in between.
  The plan built by `check()` is used again by `apply()` at the same version stamp.
- `EditPlanTest` — a class is renamed inside every descriptor of the files that name it; a text is
  changed in place when it is read as a type and as nothing else, and copied otherwise, so a
  descriptor a string constant shares is copied for the type and left for the string. The decision
  in place or by copy and the interning of the entries follow the final state of the pool and not
  the order of the requests, and a site that wants a text is pointed at an entry whose final text is
  that text. A pool that can not hold the entries the plan adds is `E-POOL-OVERFLOW` before anything
  changes; a text that needs more than 65 535 bytes is `E-UTF8-TOO-LONG`, never an
  `IllegalArgumentException`; a new name whose canonical path is taken by an unchanged entry is a
  name taken, and a new name under `META-INF/versions` is `E-NAME-INVALID`. A failure in the middle
  of the application takes every change back: the models, their bytes, the keys of the nodes, the
  flags of the entries and the stamp of the space.

## Related Documentation

### Technical Details
- [Rename and Link Tests Design](../../design/test-rename-link/01-test-suite-architecture.md) - fixtures and assertion helpers of the suites

### Source Files
- src/test/java/annotate4j/classfile/manipulator/rename/RenamerTest.java - the request frame and the version stamp
- src/test/java/annotate4j/classfile/manipulator/rename/EditPlanTest.java - the plan, the pool changes and the rollback
- src/test/java/annotate4j/classfile/manipulator/rename/RenameFixtures.java - the shared class-space, jar and report helpers

### Related Functions
- [Class, Member and Package Rename Tests](./06-class-member-and-package-rename-tests.md) - the renames this frame carries
- [Oracle and Rehearsal Tests](./08-oracle-and-rehearsal-tests.md) - the expected state the plan exposes

## Implementation Notes

The suites call `new Renamer(space, RenameOptions.defaults())`, request renames with
`renameClass(old, new)` or `renameMethod(owner, name, descriptor, newName)`, then read
`renamer.check()` or `renamer.apply()` returning a `RenameReport` with `hasErrors()`, `problems()`
and `renames()` (a `RenameChange` with `kind()`, `oldKey()` and `newKey()`; `RenameChange.METHOD` is
one of the kinds) and `renamer.plan()` returning the `EditPlan` with `hasErrors()`, `problems()`,
`files()` and `expectedState()`. Nothing changed is asserted with
`RenameFixtures.bytesOfEveryClass(space)` compared against a copy taken before the call; problem
codes and messages are read with `RenameFixtures.codes(report)`,
`RenameFixtures.problems(report, code)` and `RenameFixtures.theMessage(report, code)`. The rollback
fixture is driven through a hook that throws after the second file:
`renamer.hook(new Renamer.Hook() { @Override public void afterFile(ClassFileEntry entry) { ... } })`,
after which the models, the pool list, the nodes and the version stamp of the space are asserted
unchanged and the same requests still go through on a fresh `Renamer`.
