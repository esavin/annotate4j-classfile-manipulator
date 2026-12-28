# Space Loading and Sources Function
## Description
Builds a `ClassSpace` from the sources the caller names and lets the caller look up what the space holds.
A source is a `.jar` or `.zip` file, a directory or a single `.class` file; a class can also be added by hand
from an already-loaded `ClassFile` model. Adding a source is all or nothing: the whole source is read and
checked before anything is attached, so a failing source leaves the space exactly as it was.

## Key Features
- `public static ClassSpace load(Path source)` — the same as `new ClassSpace().add(source)`; returns a space
  holding the classes and resources of the source.
- `public ClassSpace add(Path source)` — adds classes, resources, the manifest and the directory entries of
  the source. A jar is read in the order of its central directory, a directory is walked recursively with its
  files sorted by relative path (`/`-separated), a single class file becomes one entry.
- `public ClassSpace addClasses(Path source)` — adds only the class files of a source, leaving out resources,
  the manifest and directory entries, so several jars can share one space without colliding on their
  manifests.
- `public ClassSpace addClass(String binaryName, ClassFile file)` and
  `public ClassSpace addClass(String binaryName, int version, ClassFile file)` — attach a model by hand; the
  space keeps that very object, not a copy. The version overload takes `0` for the base file or a number of 9
  or above for `META-INF/versions/N/`, and rejects anything else with `IllegalArgumentException`.
- Lookups: `ClassNode node(String name)`, `Collection<ClassNode> classes()`, `List<StoredEntry> entries()`
  (both read-only views) and `Optional<StoredEntry> entry(String path)` (matched on
  `StoredEntry.originalPath()`; a class added by hand has no original path).
- Each source gets a sequence number (`lastSequence + 1`); the order of the space is the pair
  `(sourceSequence(), ordinal())`, which is the order `JarWriter` keeps.
- Refusals are `ClassSpaceException` (a subclass of `IOException`): a class or module already in the space at
  the same multi-release version, two entries that would be written under one path, a class file under
  `META-INF/versions/` in a non-strict form, a name the model does not resolve, a source of no known kind. A
  class file the model cannot read fails with `FieldReadException` naming the entry.

## Related Documentation
### Technical Details
- [Space Manipulator Design](../../design/space-manipulator/01-space-architecture.md) - how `SourceReader`, `attach` and the entry model fit together
### Source Files
- src/main/java/annotate4j/classfile/manipulator/space/ClassSpace.java - `load`, `add`, `addClasses`, `addClass`, the read-only views and the all-or-nothing `attach`
- src/main/java/annotate4j/classfile/manipulator/space/SourceReader.java - reads a jar, a directory or a single class file into entries; loads every class with `EntrySizeSupportLoader`
- src/main/java/annotate4j/classfile/manipulator/space/ClassSpaceException.java - the refusal type of the space
### Related Functions
- [Change Tracking and Node Renaming](./02-change-tracking-and-node-renaming.md) - announcing changes to the attached models
- [Nodes and Stored Entries](./03-nodes-and-stored-entries.md) - what the entries returned here expose

## Implementation Notes
`SourceReader.read()` decides the kind of a source by name: a directory is walked, `.jar` / `.zip` (compared
lower-cased) is opened with `ZipFile`, `.class` is read as one entry, anything else is refused. A class file
is parsed with `new EntrySizeSupportLoader(new ByteArrayInputStream(bytes)).load()`; its node name — the
class name or, for a module descriptor, the module name — comes from the model (`ClassNames`), and its
multi-release version from the path (`MultiReleasePaths.classVersion`). `attach` re-checks the whole batch
before mutating: `OutputPaths.checkMultiRelease` for every class file, no `binaryName() + "#" + version()`
already present in the space or in the batch, and no two entries under one `outputPath()`. Only then are
`ClassNode`s created with `nodes.computeIfAbsent(..., new ClassNode(name, file.isModule()))`, the entries
appended and `versionStamp` advanced.
