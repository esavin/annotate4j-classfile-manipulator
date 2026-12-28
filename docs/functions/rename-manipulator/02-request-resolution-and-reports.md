# Request Resolution and Reports Function

## Description

This cluster turns the requests of a set into the final binary names of the classes, validates the names a
request asks for, and expresses everything the set does or refuses as data: a `RenameReport` of
`RenameProblem`s and `RenameChange`s, under the two options of `RenameOptions`. The class names it produces
(`ClassRenames`) are the one map every other part of the plan works with — the texts, the sites, the output
paths and the expected state of the references.

## Key Features

- `Request` is a sealed interface permitting `ClassRequest`, `PackageRequest`, `MethodRequest`, `FieldRequest`
  and `RecordComponentRequest`; each record answers `described()` (for the messages of the report, for
  example `renameClass(com/x/Foo → a)`) and `target()` (the location a problem of the request names).
- `PackageRequest.covers(String binaryName)` matches a class of the package or of a package below it, and
  `PackageRequest.renamed(String binaryName)` gives the name with the new package; the empty package is the
  package of the classes without a `/` in their binary name.
- `Requests.resolve(ClassSpace space, List<Request> requests, List<RenameProblem> problems)` reads every
  name against the space as it is when the requests are resolved:
  - a request `old == new` is ignored and the same request twice is one request;
  - a new name that is not a binary name a class file can spell is `E-NAME-INVALID`;
  - a class or a package the space does not hold is `E-UNKNOWN-TARGET`, and a module descriptor is
    `E-RESERVED-NAME`;
  - two requests that give one class two names are `E-REQUEST-CONFLICT`, and the report follows the first;
  - a new name that is the name of a class of the space is `E-NAME-TAKEN`, whether or not that class is
    renamed too; two classes that would end under one name are `E-NAME-TAKEN` as well.
- The names come out in the order of the nodes of the space, whatever the order of the requests.
- `BinaryNames.problem(String name)` / `isValid(String name)` / `packageProblem(String name)` state what a
  class file can spell: identifiers separated by `/`, no `.`, `;`, `[`, `<`, `>` or `:`; no name under
  `java/`; no name under `META-INF/versions/`; at most 65 535 bytes in modified UTF-8.
- `RenameReport` exposes `problems()`, `problems(String code)`, `renames()`, `hasErrors()` and
  `hasWarnings()`. An `ERROR` blocks the application of the whole set; a `WARNING` does not.
- `RenameChange` is a record `RenameChange(String kind, String oldKey, String newKey)` with the kinds
  `CLASS`, `METHOD`, `FIELD`, `RECORD_COMPONENT` and `STRING`. A member is keyed by `owner#name:descriptor`,
  a physical declaration of a multi-release class adds `@base` or `@N` to its owner, an adapted string
  constant is keyed by its text.
- `RenameOptions` is immutable: `RenameOptions.defaults()`, `adaptClassStrings(boolean)` and
  `strictExternal(boolean)` return a copy with the option set; the readers are `adaptClassStrings()` and
  `strictExternal()`.

## Related Documentation

### Technical Details

- [Rename Pipeline Design](../../design/rename-manipulator/01-rename-pipeline.md) - where `Requests.resolve` sits in the plan

### Source Files

- src/main/java/annotate4j/classfile/manipulator/rename/Request.java - the sealed request interface and its five records
- src/main/java/annotate4j/classfile/manipulator/rename/Requests.java - resolving the class and package requests
- src/main/java/annotate4j/classfile/manipulator/rename/ClassRenames.java - the final class names
- src/main/java/annotate4j/classfile/manipulator/rename/BinaryNames.java - what a name must be
- src/main/java/annotate4j/classfile/manipulator/rename/InnerNames.java - the inner name of a renamed class
- src/main/java/annotate4j/classfile/manipulator/rename/RenameReport.java - the report of a set
- src/main/java/annotate4j/classfile/manipulator/rename/RenameProblem.java - a problem and its code
- src/main/java/annotate4j/classfile/manipulator/rename/RenameChange.java - one renaming of the report
- src/main/java/annotate4j/classfile/manipulator/rename/RenameOptions.java - the options of a set

### Related Functions

- [Renamer API](./01-renamer-api.md) - the requests and the report a caller sees
- [Member Renaming and Families](./03-member-renaming-and-families.md) - the member requests these records carry

## Implementation Notes

`ClassRenames` is an unmodifiable, ordered map of old to final binary names, built by `ClassRenames.of`; its
accessors are `olds()`, `renames(String)`, `of(String)`, `after(String)`, `before(String)` and
`function()`, an `UnaryOperator<String>` that leaves a name it does not know alone.

`RenameProblem` is a record `RenameProblem(String code, Severity severity, String message, String location)`
whose `Severity` is `ERROR` or `WARNING`, with `isError()` and a `toString()` of the form
`code location: message`. Its codes are public constants: `OPAQUE_ATTRIBUTE`, `MR_DIVERGES`,
`BOOTSTRAP_UNSUPPORTED`, `UNPARSABLE_CODE`, `NAME_TAKEN_IN_HIERARCHY`, `EXTERNAL_OVERRIDE`,
`RECORD_COMPONENT_FAMILY`, `SAME_NAME_LEFT`, `SHADOWED_FIELD`, `UNKNOWN_TARGET`, `REQUEST_CONFLICT`,
`NAME_TAKEN`, `NAME_INVALID`, `POOL_OVERFLOW`, `UTF8_TOO_LONG`, `UNPARSABLE_TEXT`, `RESERVED_NAME`,
`LOOKED_UP_BY_NAME`, `ACCESS_BROKEN`, `OVERRIDE_CHANGED`, `EXTERNAL_UNKNOWN`, `RESOLUTION_CHANGED`,
`AMBIGUOUS_RESOLUTION`, `SELECTION_CHANGED`, `STRING_OLD_NAME`, `SERVICE_FILE`, `MANIFEST_MAIN_CLASS`,
`MANIFEST_REFERENCE`, `RESOURCE_OLD_NAME`, `MODULE_DESCRIPTOR`, `MR_MANIFEST` and `UNPARSABLE_RESOURCE`.

`InnerNames.simpleName(String oldBinaryName, String oldInnerName, String newBinaryName)` gives the row of the
`InnerClasses` attribute its new inner name: the last segment of the new binary name after `/`, then the
suffix after its last `$`; when the own part of the name did not change, the row keeps what it said. The
overload `BinaryNames.packageProblem` is the package form, where an empty name is the default package.
