# Linker Sites and Roles Tests

## Description

The tests that pin the read-only discovery layer of the link manipulator: which field of the
class-file model is an index into the constant pool and of what kind, which occurrences of such an
index a loaded file really holds together with the structure and the address that hold it, and what
roles the entries of the pool have as seen from the fields that point at them. All three suites
climb the model by reflection and disagree loudly with a model that grows a field nobody classified.

## Key Features

- `SiteTableTest` — the expected table of the plan is written out field by field from the JVM
  specification as an independent second copy: every ordered field of the type `short`, `short[]`
  or `List<Short>` reachable from `ClassFile` has exactly one row in `SiteTable.rows()`, the
  self-check covers every such field reachable from the model, a table missing one row is refused
  naming the class and the field, lists whose name does not say "index" are classified too, and the
  zero indexes the specification allows (`ClassFile.superClassIndex`, `InnerClass.outerClassInfoIndex`,
  `InnerClass.innerNameIndex`, `EnclosingMethodAttribute.methodIndex`,
  `ModuleAttribute.moduleVersionIndex`, `Requires.requiresVersionIndex`, `ExceptionTable.catchType`,
  `Parameter.nameIndex`) are the ones the table marks as allowed to be zero. The site kinds know
  their roles.
- `ReferenceSiteTest` — a site names its file, its kind, its owner, its index and its address; the
  constant pool and the attributes are addressed through the structures that hold them; the operands
  of the instructions are sites of their kind; the instance walk keeps the context, so one field can
  have two kinds (a constant of an element of an annotation is a string value when the tag of the
  element is `'s'`). An index the specification allows to be zero is seen and is no reference; an
  index that may not be zero does not break the linker.
- `RolesTest` — for every `CONSTANT_Utf8_info` entry, the kinds of every field that points at it: a
  name of a class reads as a `CLASS_NAME`, a descriptor as a `DESCRIPTOR`, the name of a field a
  string constant spells is both `MEMBER_NAME` and `STRING`, a class literal of an annotation is a
  return descriptor, a string of an element of an annotation is an `ANNOTATION_STRING`. An entry
  with a role that is not a type role can not be edited in place. The consumers of a
  `NameAndTypeInfo` entry and the uses of a `StringInfo` entry are known even when a member
  reference and a call site share one `NameAndType` entry, and an opaque (`UnknownAttribute`) file
  hides its roles and makes the type entries prefer copies.

## Related Documentation

### Technical Details
- [Rename and Link Tests Design](../../design/test-rename-link/01-test-suite-architecture.md) - how the suites share fixtures and assertions

### Source Files
- src/test/java/annotate4j/classfile/manipulator/link/SiteTableTest.java - the independent copy of the site table
- src/test/java/annotate4j/classfile/manipulator/link/ReferenceSiteTest.java - the sites of one class file
- src/test/java/annotate4j/classfile/manipulator/link/RolesTest.java - the roles of the constant-pool entries

### Related Functions
- [Resolution and Runtime View Tests](./02-resolution-and-runtime-view-tests.md) - what the linker does with the sites it found
- [Usage Index and Snapshot Tests](./03-usage-index-and-snapshot-tests.md) - the indexes built on the same sites

## Implementation Notes

The suites read the linker through `new Linker(space, externals)` and check `linker.space()`,
`linker.versionStamp()` (equal to `space.versionStamp()`) and `linker.file(entry)` returning a
`FileSites` whose `sites()` and `roles(...)` the assertions walk. `ReferenceSiteTest` addresses the
model through `ClassFileFixtures.ClassFileBuilder` for files a compiler cannot produce and compares
the site addresses with the ones the `RuleBasedClassFileValidator` gives through a
`ValidationContext` (`Violation`). `SiteTableTest` also works on the model alone: it walks
`annotate4j.classfile.structure.` classes and `SiteTable.rows()` without loading a jar.
