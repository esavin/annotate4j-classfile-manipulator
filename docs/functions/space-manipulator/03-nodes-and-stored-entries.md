# Nodes and Stored Entries Function
## Description
The data model a space exposes. A *node* (`ClassNode`) is one logical class — or one module descriptor — with
its physical files; a *file* (`ClassFileEntry`, a `StoredEntry`) is one physical version of that node together
with the model read from its bytes; a *resource* or directory entry is a plain `StoredEntry`. Entries are a
layer over the model, not a field of it: a class file entry holds its `ClassFile`, and the model does not
know that it has a path.

## Key Features
- `ClassNode`: `name()` (binary name of the class, or the real name of the module), `isModule()`, `files()`
  (immutable, base file first then versioned files by ascending version), `base()` (`Optional<ClassFileEntry>`,
  empty for a class that exists only as versioned files), `version(ClassFileEntry)` (`OptionalInt`),
  `accessFlags(ClassFileEntry)` (the file's `access_flags` as an unsigned `u2`, `IllegalArgumentException`
  when the file is not of the node).
- `ClassFileEntry`: `classFile()` (the owned, mutable model), `version()` (`0` for the base file),
  `binaryName()` (read from the model on every call; `IllegalStateException` when the model has no class
  name), `isModule()` (`ACC_MODULE = 0x8000`), `isChanged()`, `outputPath()` and
  `outputPathUnder(String binaryName)`.
- `StoredEntry`: `source()`, `originalPath()`, `outputPath()`, `sourceSequence()`, `ordinal()`,
  `isDirectory()`, `isClassFile()`, `originalBytes()` (a copy; `null` for a directory entry and a model added
  by hand), `lastModifiedTime()`, `comment()`, `method()`, `location()`.
- Output path rule of a class file: a module descriptor keeps its original path (`module-info.class`, in the
  root or under `META-INF/versions/N/`); any other class keeps its original path while it keeps the name of
  its class, and gets its canonical path `<binary name>.class` (or
  `META-INF/versions/N/<binary name>.class`) when its name changed or when it was added by hand.
- `ClassNames` (package-private): `className(ClassFile)` reads `this_class` → `CONSTANT_Class_info` →
  `CONSTANT_Utf8_info`, `isModule(ClassFile)` tests `ACC_MODULE`, `moduleName(ClassFile)` reads the
  `module_name_index` of the `Module` attribute. A malformed model resolves to `null` instead of throwing.

## Related Documentation
### Technical Details
- [Space Manipulator Design](../../design/space-manipulator/01-space-architecture.md) - the node / file / resource layering
### Source Files
- src/main/java/annotate4j/classfile/manipulator/space/ClassNode.java - the logical class or module and its files by version
- src/main/java/annotate4j/classfile/manipulator/space/ClassFileEntry.java - the class file entry, its model, version, name and output path
- src/main/java/annotate4j/classfile/manipulator/space/StoredEntry.java - the stored entry: bytes, path, time, comment, compression method, location
- src/main/java/annotate4j/classfile/manipulator/space/ClassNames.java - names read out of a model without throwing
### Related Functions
- [Space Loading and Sources](./01-space-loading-and-sources.md) - how these objects are created and attached
- [Multi-Release Layout](./05-multi-release-layout.md) - the version a file carries and the prefix of its output path

## Implementation Notes
Constant-pool indexes are `u2` values kept in a `short`, so `ClassNames` reads every index with `& 0xFFFF`
and treats index `0`, an index past the end of `getConstantPoolList()` and a placeholder entry alike as
`null`. `ClassNode.files` is a `TreeMap<Integer, ClassFileEntry>` keyed by multi-release version, which is
what gives `files()` its base-first ordering and lets `version(file)` be answered by scanning for the same
object instance (`==`). `StoredEntry.bytes()` is the package-private, uncopied accessor the writers use;
`originalBytes()` clones. `location()` renders `<source>!<originalPath>` for an entry of a source and
`(added by hand)` / `<path> (added by hand)` for a hand-made model.
