# Edit Plan and Constant Pool Rewriting Function

## Description

This cluster decides, for every class file the requests touch, exactly what changes in its constant pool and
interning those changes before a single model is mutated. `EditPlan` is the plan of the whole set, `FilePlan`
is the plan of one class file, `Texts` computes the text a type site is to say, `VirtualPool` is the pool as
the plan leaves it, and `StringConstants` decides which string constants that spell an old class name are
adapted and which are only reported.

## Key Features

- `EditPlan.build(Linker linker, RenameOptions options, List<Request> requests)` plans the files only when
  the requests themselves are free of errors: a set at fault is reported and nothing of it is applied.
- **Not one index moves.** A text that is read as a type and as nothing else is changed in place; every
  other text is left as it is and the sites that read it as a type are pointed at the entry of the new text
  with `PoolEditor.setClassName` or `PoolEditor.redirect`. No byte of a `code[]` array and no
  `attribute_length` changes.
- `FilePlan` names a site by its position among the sites of the file, never by an object of the model, so
  one and the same plan is applied to the model of the space and to a copy of it. Its `How` enum says how a
  site is written: `REDIRECT`, `CLASS_NAME`, `STRING`, `STRING_COPY` and `NAME_AND_TYPE_COPY`.
- `Texts.wish(ReferenceSite site, int position, String text, ClassRenames names, List<RenameProblem>
  problems)` handles the three type roles of `SiteKind`: a class name (including the descriptor of an array
  a class entry is named by), a descriptor and a signature, each rewritten by the grammar of its kind. A
  site whose text names no renamed class keeps its text; a text a grammar does not read yields a `Wish`
  with a `null` text and becomes `E-UNPARSABLE-TEXT` when the file is changed.
- `VirtualPool` holds the final text of every `Utf8` entry — the text it has, or the one the plan changes it
  to — and the entries the plan adds. It answers which entry a site wanting a text is pointed at and counts
  the additions, so a pool that can not hold them is refused with `E-POOL-OVERFLOW` before the first byte
  changes. Its `retext`, `need` and `needCopy` mirror the order in which the pool editor adds entries, so the
  planned indexes are the ones the editor gives.
- `EditPlan.checkOutputPaths(ClassSpace space, ClassRenames names, List<RenameProblem> problems)` refuses a
  renaming whose output paths collide.
- `StringConstants.plan(...)` handles the string constants that spell the old name of a renamed class, in
  the binary form `com/x/Foo` or in the form `Class.getName()` spells, `com.x.Foo`: by default such a
  constant is left and reported as `W-STRING-OLD-NAME`, with `RenameOptions.adaptClassStrings(true)` it is
  adapted by pointing its `CONSTANT_String_info` entry at the entry of the new text. The name an enumeration
  gives its constants, the list of component names of `java/lang/runtime/ObjectMethods` and a string value of
  an annotation are never adapted; an adapted constant is reported as a `RenameChange` of kind `STRING`.
- An attribute the specification does not define and a text the grammar does not read are reported for a
  file the plan actually changes: `W-OPAQUE-ATTRIBUTE` and `E-UNPARSABLE-TEXT`.

## Related Documentation

### Technical Details

- [Rename Pipeline Design](../../design/rename-manipulator/01-rename-pipeline.md) - the stages of `EditPlan.build` and how the plan is applied

### Source Files

- src/main/java/annotate4j/classfile/manipulator/rename/EditPlan.java - the plan of a set and its build stages
- src/main/java/annotate4j/classfile/manipulator/rename/FilePlan.java - the edits of one class file
- src/main/java/annotate4j/classfile/manipulator/rename/Texts.java - the text a type site is to say
- src/main/java/annotate4j/classfile/manipulator/rename/VirtualPool.java - the pool as the plan leaves it
- src/main/java/annotate4j/classfile/manipulator/rename/StringConstants.java - adapt or report a string constant naming an old name
- src/main/java/annotate4j/classfile/manipulator/rename/InnerNames.java - the new inner name of a renamed class

### Related Functions

- [Member Renaming and Families](./03-member-renaming-and-families.md) - the member names the sites want
- [Renamer API](./01-renamer-api.md) - `apply()` performs the plan through a `PoolEditor` per file

## Implementation Notes

The plan is not one pass. First every type site says what text it wants; then every entry is decided — in
place when all its type sites want one text it can hold and nothing else reads it
(`sites.editableInPlace(utf8Index)` and `sites.roleSites(utf8Index).size() == wants.size()`), by copies
otherwise; then the copies are interned into the final state of the pool; and last the room of the pool and
the paths of the output are checked. The order of everything is the order of the entries of the space and of
the sites of a file, so that the plan, the indexes of the new entries and the report do not depend on the
order in which the requests were made.

The consumers of one `CONSTANT_NameAndType_info` entry that name another member than the rest are pointed at
a copy of the entry with the final name and the final descriptor (`NAME_AND_TYPE_COPY`). A row of the
`InnerClasses` attribute is pointed at the entry of the new simple name given by `InnerNames.simpleName`; the
entry of the old one stays for the rows of other classes and for whatever else reads it. A literal that
shares an entry with the component-name list of the record bootstrap is adapted, and the bootstrap arguments
are pointed at a copy that keeps the old text (`STRING_COPY`).
