# Class Metadata Rendering Function
## Description
The class-level renderers turn the header of a loaded `ClassFile` into short texts: the access flags
and the kind of the class, the this class name, the super class name, the interfaces, the
runtime-visible annotations, and the decoded string of a single `Utf8Info` entry. Like the member
renderers they implement `IdentityMapWorker<ClassFile>` and return an
`IdentityHashMap<Object, String>`, keyed by the model object or constant-pool index the text belongs to.

## Key Features
- `ClassAccessFlagWorker` renders the class `accessFlag` into one text: `public` (`0x1`), `final`
  (`0x10`), `abstract` (`0x400`, suppressed when the class is an interface), the named markers
  `ACC_SYNTHETIC` (`0x1000`), `ACC_ANNOTATION` (`0x2000`), `ACC_ENUM` (`0x4000`) and `ACC_MODULE`
  (`0x8000`), and ends with `interface` when the `0x200` flag is set and `class` otherwise. The single
  entry is keyed by the flag value.
- `ClassIndexWorker` is the abstract base for name lookups through a class index: `doWork` resolves the
  index returned by the abstract `getClassIndex(ClassFile classFile)` to a `ClassInfo` and its
  `Utf8Info`, and puts the name with `/` replaced by `.` under the index as key.
- `ThisClassIndexWorker extends ClassIndexWorker` returns `classFile.getThisClassIndex()`.
- `SuperClassIndexWorker extends ClassIndexWorker` returns `classFile.getSuperClassIndex()`.
- `InterfaceIndexWorker` walks `classFile.getInterfaceIndexList()`, puts every interface name (dots
  instead of slashes) under its own index, and puts the comma-separated join of all of them under the
  interface index list itself.
- `ClassRuntimeAnnotationWorker` walks the class attributes, takes the `RuntimeVisibleAnnotationsAttribute`,
  decodes each `Annotation` from the `Utf8Info` at its `typeIndex` (leading `L` becomes `@`, `/` becomes
  `.`, a trailing `;` is dropped) and puts the text under the annotation, under the attribute and under
  the annotation list.
- `Utf8ToStringWorker implements ToStringWorker<Utf8Info>` — `doWork(Utf8Info utf8Info)` returns
  `new String(utf8Info.getBytes())`.

## Related Documentation
### Technical Details
- [Worker Pipeline Design](../../design/worker-pipeline/01-worker-pipeline.md) - the identity-map renderer family
### Source Files
- src/main/java/annotate4j/classfile/manipulator/worker/ClassAccessFlagWorker.java - class flags and the class/interface keyword
- src/main/java/annotate4j/classfile/manipulator/worker/ClassIndexWorker.java - the abstract index-to-name resolution
- src/main/java/annotate4j/classfile/manipulator/worker/ThisClassIndexWorker.java - the this class name
- src/main/java/annotate4j/classfile/manipulator/worker/SuperClassIndexWorker.java - the super class name
- src/main/java/annotate4j/classfile/manipulator/worker/InterfaceIndexWorker.java - the interface names
- src/main/java/annotate4j/classfile/manipulator/worker/ClassRuntimeAnnotationWorker.java - the runtime-visible annotations
- src/main/java/annotate4j/classfile/manipulator/worker/Utf8ToStringWorker.java - the string of a `Utf8Info` entry
### Related Functions
- [Class Member Signatures](./01-class-member-signatures.md) - the member declarations that follow the class header

## Implementation Notes
`ClassIndexWorker` returns an empty map when the constant pool entry at the index is not a `ClassInfo`
or when its name entry is not a `Utf8Info`, so an unresolved index is silent. `ClassAccessFlagWorker`
is exercised by `src/test/java/annotate4j/classfile/tests/AccessFlagPrintingTest.java`, which reads the
single value of the returned map; the source of that worker notes that there is no `ACC_RECORD` flag in
a class file, a record being identified by the `Record` attribute and the `java/lang/Record` superclass.
`InterfaceIndexWorker` and `ClassRuntimeAnnotationWorker` also store a joined aggregate text under the
list object, so a viewer can print either the list as a whole or one entry.
