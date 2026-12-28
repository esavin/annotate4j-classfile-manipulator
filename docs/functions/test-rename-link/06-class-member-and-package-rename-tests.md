# Class, Member and Package Rename Tests

## Description

The tests of the renames themselves, from the request to the class files that come out: a class
with its nested, local and anonymous members, a member with its references, the components of a
record and the elements of an annotation, and the classes of a renamed package. Several of them load
the written jar with a `URLClassLoader` and run the result, so a renamed class is checked by the
virtual machine and not only by the model.

## Key Features

- `ClassRenameTest` — the simple name of a renamed nested class, the `InnerClasses` rows of every file
  that names it, a local class that keeps its name without the number and an anonymous class that
  keeps zero, the descriptor of an array of a class, the class literals of an annotation with the
  void descriptor among them, and the suffix form of a signature rewritten in binary form for the
  full inner name and for the outer class alone. A string constant that spells the old name stays
  while the class entries name the new one; a file that names nothing renamed is written from its
  bytes and a content-only change keeps its path. A file with an attribute the specification does
  not define is warned about and changed by copies, one without such an attribute is not warned
  about, and a text of a type site the grammar does not read is reported only when the file is
  changed.
- `MemberRenameTest` — a private method and a field are renamed in their declaration and in their
  references; a request for an interface method renames the whole override family; the names a member
  may take, and what the mechanism refuses: a constructor, a constant of an enumeration, a family
  that overrides a method of the platform, a field the renaming would retarget (a safe shadowing is
  only a warning), a request that names a diverging member of a multi-release class without its
  file, and an ancestor the provider does not know (`W-EXTERNAL-UNKNOWN`, with `E-UNKNOWN-TARGET` when the request names nothing the space holds) is reported. A private
  method of a multi-release class is renamed by its file, and a candidate set a refusal can not keep
  is refused.
- `MemberApplicationTest` — the `NameAndType` entry a member reference is named by, changed in place
  when it is the only consumer and copied when another reference or a call site reads it; the method
  handles of the bootstrap methods; the SAM of `LambdaMetafactory`; a lambda of a renamed private
  method that runs; a reference through a subclass that follows the superclass method; and what finds
  a method by its name outside the class files (`main`, a native method, `writeObject` and
  `readObject`). The set of requests does not depend on their order, and a bootstrap the mechanism
  does not support is refused.
- `RecordAndAnnotationTest` — the element of an annotation is the method of its type and every
  annotation of that type names it; the nested annotation and its default are kept; the constant of
  an enumeration is not renamed and the string of the constant creation is never adapted. The
  component of a record is renamed as a whole — the backing field, the accessor, the row of the
  `RecordAttribute`, the parameter of the canonical constructor, the method handles of the
  `ObjectMethods` bootstrap and the list of names it reads — and the shared string of the components
  is copied for the bootstrap method. What the record component refuses, and a bootstrap of a record
  the mechanism does not read, are refused.
- `PackageRenameTest` — a package is renamed with every class of it and of the packages below it and
  the report lists every class; a package below is renamed on its own; a dotted name is no package;
  the default package is a package.
- `MultiReleaseRenameTest` — after every class is renamed, a class loader that reads, for a runtime
  `N`, the newest file of a class not above `N`, loads every class for the runtimes 8, 9, 11, 16, 17
  and 21 exactly as it did before: the same version of every class on every runtime.

## Related Documentation

### Technical Details
- [Rename and Link Tests Design](../../design/test-rename-link/01-test-suite-architecture.md) - the fixtures and the runtime-loading checks

### Source Files
- src/test/java/annotate4j/classfile/manipulator/rename/ClassRenameTest.java - classes, nested classes, literals and signatures
- src/test/java/annotate4j/classfile/manipulator/rename/MemberRenameTest.java - member requests, families and refusals
- src/test/java/annotate4j/classfile/manipulator/rename/MemberApplicationTest.java - the pool entries, handles and call sites of a member rename
- src/test/java/annotate4j/classfile/manipulator/rename/RecordAndAnnotationTest.java - annotation elements and record components
- src/test/java/annotate4j/classfile/manipulator/rename/PackageRenameTest.java - the package request
- src/test/java/annotate4j/classfile/manipulator/rename/MultiReleaseRenameTest.java - the multi-release layout loaded per runtime

### Related Functions
- [Renamer and Edit Plan Tests](./05-renamer-and-edit-plan-tests.md) - the request frame these renames go through
- [Name Rules, Warnings and Package Change Tests](./07-name-rules-warnings-and-package-change-tests.md) - what a renaming reports and refuses before it writes

## Implementation Notes

The spaces come from `RenameFixtures.space(sources, "--release", "8")`, which compiles the sources,
jars the class files and loads the jar as a `ClassSpace`; `RenameFixtures.compiled(binaryName,
source, options)` gives the bytes of one compiled class and `RenameFixtures.spaceOf(entries)` builds
a space from the entries of a jar in their order. `RenameFixtures.entry(space, binaryName)` gives the
base file (or the file of the lowest version) and `RenameFixtures.bytes(entry)` writes the model of
one file back as the jar writer would, through `EntrySizeDumpBuilder`. The pool-level assertions read
the model directly — `ClassFile`, `Field`, `Method`, `InnerClass`, `InnerClassesAttribute`,
`ClassInfo`, `StringInfo`, `Utf8Info`, `NameAndTypeInfo`, `BootstrapMethod`, `BootstrapMethodsAttribute`,
`RecordAttribute`, `RecordComponentInfo` — and several tests reload the written jar through a
`URLClassLoader` to run the result.
