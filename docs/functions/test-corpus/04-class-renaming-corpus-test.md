# Class Renaming Corpus Test Function

## Description

`ClassRenameCorpusTest` renames every ordinary class of three artifacts of the corpus behind the
package prefix `renamed/` with the string constants adapted, writes the jar and asks every oracle
of a class renaming of it. The packages keep their relation to each other, so no access and no
override relation changes and the renaming is never refused.

## Key Features

- **Every ordinary class renamed.** For each artifact the test builds the map of every non-module
  `ClassNode` name to the same name behind `PREFIX = "renamed/"`, calls
  `renamer.renameClass(old, new)` for each of them with
  `RenameOptions.defaults().adaptClassStrings(true)`, runs `renamer.check()` first and
  `renamer.apply()` afterwards, and asserts that the number of renames of kind
  `RenameChange.CLASS` equals the declared class count of the artifact.
- **The artifacts and their shapes are data.** A
  `private record Artifact(String name, int classes, int entries)` lists `snakeyaml-2.3`,
  `jackson-core-2.18.3` and `guava-r07`; the record counts the classes of the base entries and
  the physical class entries, multi-release files included. The three artifacts run in parallel.
- **The jar written is checked structure by structure.** Every class is found under its new
  name and under no other, before and after reloading the written jar; every class entry of the
  written jar names a class behind the prefix or is a module descriptor; the number of written
  class entries equals the declared count.
- **The six oracles of a class renaming** are asked of the written jar through `RenameOracles`:
  `baseline(space)` before the renaming and `newViolations(baseline, state(reloaded, oldByNew))`
  after it (the validator sees what it saw before, with the new names mapped back to the old
  ones), `redumpDifferences(reloaded)` (every file is written again as it was read),
  `staleTypes(reloaded, classes)` (no parsed text names a class by its old name where it is read
  as a type), `referencesOutside(reloaded, classes)` (every class reference inside the jar
  resolves inside it), `postLinkDifferences(expected, space.linker().snapshot())` with
  `expected = RenameOracles.expectedState(space.linker().snapshot(), classes)` (the state of the
  references is the expected one in every runtime view).
- **The virtual machine agrees before and after.** `RenameOracles.initializationFailures(jar,
  order)` records the classes the loader over the jar could not initialize, in the order of the
  old names; after the renaming the same set is computed from the written jar and compared in
  both directions.

## Related Documentation

### Technical Details
- [Corpus Harness Design](../../design/test-corpus/01-corpus-harness-design.md) - the failure-collecting, parallel shape of the corpus tests
- [Member and Family Renaming Corpus Tests](./05-member-and-family-renaming-corpus-tests.md) - the same oracles for the member and family modes

### Source Files
- src/test/java/annotate4j/classfile/tests/corpus/ClassRenameCorpusTest.java - the class renaming over three artifacts

### Related Functions
- [Rename Manipulator](../rename-manipulator.md) - `Renamer`, `RenameOptions`, `RenameReport` and `RenameOracles` under test
- [Rename Sweep Acceptance Test](./06-rename-sweep-acceptance-test.md) - the same renaming driven through the tool

## Implementation Notes

The method declares `@Test(dependsOnGroups = "focused", ignoreMissingDependencies = true)`. The
renaming is rehearsed with `renamer.check()` before `renamer.apply()`: a report that has errors
is recorded as a failure and the artifact is skipped as `"refused"`. The expected state of the
references is built from the snapshot taken *before* the application. The test prints one
`[corpus] class renaming <artifact>: ...` line with the counts (classes renamed, string constants
adapted, class files written and read again, runtime views, classes the virtual machine could
not initialize) and the seconds spent in the load, the check, the apply, the write, the oracles
and the loader. Multi-release jars are covered: every physical file of every version is renamed,
and the loader of the virtual machine reads the version of its runtime.
