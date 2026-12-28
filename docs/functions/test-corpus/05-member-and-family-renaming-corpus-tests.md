# Member and Family Renaming Corpus Tests Function

## Description

The corpus tests of the other three renaming capabilities: the member renaming (every field and
every private or static method of three artifacts), the family renaming (each family to a name of
its own), the package change over one artifact, and the resource warnings a renaming reports for
the artifacts whose resources name classes.

## Key Features

- **Member renaming** (`MemberRenameCorpusTest`). Every field and every private or static method
  of `snakeyaml-2.3`, `jackson-core-2.18.3` and `guava-r07` is renamed to a name of its own behind
  the prefix `PREFIX = "zzrnm"`, with one name per logical member. The same oracles as a class
  renaming are asked of the written jar (validator baseline, bytes, expected state of the
  references in every runtime view, the classes the virtual machine can not initialize), plus the
  two rules specific to members: the applied set has no error and holds no
  `RenameProblem.LOOKED_UP_BY_NAME`, and the members the mechanism does not give — a constructor,
  a constant of an enumeration, a member the files of its class declare differently — are
  refused with the code the plan gives them, one request per logical member, in a separate
  rehearsal whose report must name every one of them.
- **Family renaming** (`FamilyRenameCorpusTest`). Every family of the space — the fields, the
  private and the static methods, and the internal override and selection families of the
  non-private instance methods — is renamed, each to a name of its own behind
  `FAMILY_PREFIX = "zzfam"`, with the member requests using `MEMBER_PREFIX = "zzrnm"`. A family
  the mechanism refuses is diagnosed with the code it refuses it with; the refused members are
  taken out of the set round by round (`renamer.check()` per round, the named and warned members
  collected) until the request is accepted, and the applied set must hold no
  `RenameProblem.LOOKED_UP_BY_NAME` problem. Every oracle is asked of the jar written.
- **A package change over commons-lang3** (`PackageChangeCorpusTest`). The space holds the 224
  classes of the base files of `commons-lang3-3.4`. One class alone —
  `renameClass("org/apache/commons/lang3/StringEscapeUtils", "moved/StringEscapeUtils")` — can not
  move away: its problems are all `RenameProblem.ACCESS_BROKEN`, located in that class, and one
  of them names `CsvEscaper`; `check()` changes nothing, so the node is still there. The whole
  package with its subpackages — `renamePackage("org/apache/commons/lang3", "p")` — rehearses
  without errors and renames every one of the 224 classes behind `p/`.
- **Resource warnings are reported and nothing is rewritten**
  (`ResourceWarningsCorpusTest`). Over `jackson-core-2.18.3` the service file
  `META-INF/services/com.fasterxml.jackson.core.JsonFactory` is reported twice as a
  `RenameProblem.SERVICE_FILE` (the name of the file and the provider it spells) and the package
  directives of the multi-release module descriptor are reported as
  `RenameProblem.MODULE_DESCRIPTOR`; the manifest produces no `MANIFEST_MAIN_CLASS`,
  `MANIFEST_REFERENCE`, `RESOURCE_OLD_NAME` or `MR_MANIFEST` problem, while the classes the
  descriptor uses and provides follow their classes. Over `kotlin-stdlib-1.0.7` the module file
  `META-INF/kotlin-stdlib.kotlin_module` is reported once as a `RenameProblem.RESOURCE_OLD_NAME`,
  and the strings of `@kotlin.Metadata` that name classes are reported as
  `RenameProblem.STRING_OLD_NAME` and are never adapted: no rename of kind
  `RenameChange.STRING` appears in the report.

## Related Documentation

### Technical Details
- [Corpus Harness Design](../../design/test-corpus/01-corpus-harness-design.md) - the shared oracles and the space ownership of these tests
- [Class Renaming Corpus Test](./04-class-renaming-corpus-test.md) - the oracles these tests repeat for the other renaming modes

### Source Files
- src/test/java/annotate4j/classfile/tests/corpus/MemberRenameCorpusTest.java - the member renaming over three artifacts
- src/test/java/annotate4j/classfile/tests/corpus/FamilyRenameCorpusTest.java - the family renaming over three artifacts
- src/test/java/annotate4j/classfile/tests/corpus/PackageChangeCorpusTest.java - the package change over commons-lang3-3.4
- src/test/java/annotate4j/classfile/tests/corpus/ResourceWarningsCorpusTest.java - the resource and metadata warnings of jackson-core and kotlin-stdlib

### Related Functions
- [Rename Manipulator](../rename-manipulator.md) - the `Renamer`, its problems and the oracles under test
- [Rename Sweep Acceptance Test](./06-rename-sweep-acceptance-test.md) - the same modes driven through the tool

## Implementation Notes

All four classes declare `@Test(dependsOnGroups = "focused", ignoreMissingDependencies = true)`
on their methods. `MemberRenameCorpusTest` and `FamilyRenameCorpusTest` build their own space per
artifact with `ClassSpace.load(jar)` — they change models, so they never take the shared
`LinkerSpaces` cache — and run the three artifacts on a parallel stream, collecting failures and
printing a `[corpus] ...` counter line per artifact. `PackageChangeCorpusTest` and
`ResourceWarningsCorpusTest` load one artifact each under
`try (LoaderWarnings ignored = LoaderWarnings.silence())`. `FamilyRenameCorpusTest` requests
members by `renameField(file.binaryName(), name, descriptor, newName)` and
`renameMethod(file.binaryName(), name, descriptor, newName)` and reads the warnings of a round
with `report.problems(RenameProblem.LOOKED_UP_BY_NAME)`.
