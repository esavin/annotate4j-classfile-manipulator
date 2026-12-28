# Renamer API Function

## Description

`Renamer` is the entry point of the renaming subsystem. One renamer holds a set of requests made against one
state of a `ClassSpace`: `renameClass` and `renamePackage` for classes, `renameMethod`, `renameField` and
`renameRecordComponent` for members of those classes. `check()` reports what the set would do and what it
finds wrong without changing anything; `apply()` performs the whole set or nothing at all. The renamer also
exposes the member families of the space and the state of the references the renaming expects.

## Key Features

- Construction: `new Renamer(space, options)` reads classes outside the space from the platform of the
  running virtual machine; `new Renamer(space, options, externals)` reads them through a given
  `ExternalDeclarationProvider`.
- Requests, all returning the renamer for chaining:

  ```java
  public Renamer renameClass(String oldName, String newName)
  public Renamer renamePackage(String oldPackage, String newPackage)
  public Renamer renameMethod(String owner, String name, String descriptor, String newName)
  public Renamer renameMethod(annotate4j.classfile.manipulator.space.ClassFileEntry entry, String name,
                              String descriptor, String newName)
  public Renamer renameField(String owner, String name, String descriptor, String newName)
  public Renamer renameField(annotate4j.classfile.manipulator.space.ClassFileEntry entry, String name,
                             String descriptor, String newName)
  public Renamer renameRecordComponent(String owner, String name, String descriptor, String newName)
  ```

- A request whose new name equals the old one is not recorded. The `ClassFileEntry` overloads address one
  declaration of a multi-release class — the base file (`version() == 0`) or the file of one version — and
  are documented as the form for a static or a private method and for a field.
- `renameMethod(owner, ...)` and `renameField(owner, ...)` record a `MemberKey.LOGICAL` request: the whole
  family of a non-private instance method is renamed with one name, a static or a private method alone.
- `renamePackage` covers every class of the package and of every package below it; the empty package is the
  package of the classes without one.
- `check()` and `apply()` both return a `RenameReport`; `apply()` returns the report of a set with errors and
  changes nothing then. The plan is built once per version stamp of the space and reused by `check()`,
  `apply()` and `expectedState()`.
- `families()` returns `List<List<MemberKey>>`: for every non-private instance method the space declares and
  no listed family holds already, the closure of the override and the selection of the specification. A
  field, a static and a private method are a family of their own.
- `expectedState()` returns the `LinkSnapshot` the renaming expects and throws `IllegalStateException` when
  the requests have errors or there are none.
- Staleness: every request, `check()`, `apply()`, `families()` and `expectedState()` refuse with
  `IllegalStateException` when `space.versionStamp()` moved away from the stamp of the first request.
- All or nothing: `apply()` performs the checked plan file by file through a `PoolEditor`; a failure undoes
  the editors from the last file to the first and is rethrown, and the changed flags of the entries and the
  rename of the nodes are only set when every file was changed.
- A successful `apply()` consumes the requests: the next ones are made against the new state.

## Related Documentation

### Technical Details

- [Rename Pipeline Design](../../design/rename-manipulator/01-rename-pipeline.md) - the facade, the plan and the undo log
- [Request Resolution and Reports](./02-request-resolution-and-reports.md) - `RenameReport`, `RenameProblem`, `RenameOptions`

### Source Files

- src/main/java/annotate4j/classfile/manipulator/rename/Renamer.java - the facade, the plan cache and the application
- src/main/java/annotate4j/classfile/manipulator/rename/RenameOptions.java - the two options of a set
- src/main/java/annotate4j/classfile/manipulator/rename/Request.java - the request records

### Related Functions

- [Member Renaming and Families](./03-member-renaming-and-families.md) - what a member request expands to
- [Edit Plan and Constant Pool Rewriting](./04-edit-plan-and-pool-rewriting.md) - what `apply()` performs
- [Final State Oracles](./07-final-state-oracles.md) - the checks of the state `apply()` leaves

## Implementation Notes

- Usage, as the class comment of `Renamer` spells it:

  ```java
  Renamer renamer = new Renamer(space, RenameOptions.defaults());
  renamer.renameClass("com/x/Foo", "a");
  renamer.renamePackage("com/x", "p");
  RenameReport report = renamer.check();
  if (!report.hasErrors()) {
      report = renamer.apply();
  }
  ```

- Requests are resolved against the state of the space at the version stamp of the first request of the
  set: transformations do not cascade, and a name that is taken in that state stays taken for every request.
- When the renamer is given an `ExternalDeclarationProvider`, it keeps its own `Linker` and rebuilds it when
  the stamp of the space moves; otherwise it uses `space.linker()`.
- The package-private `Hook` interface (`afterFile(ClassFileEntry)`) is the seam the tests use to inject a
  failure after one file was planned onto its editor. `plansBuilt()` counts the plans the renamer built, so a
  test can see that a plan is not rebuilt at an unchanged stamp.
