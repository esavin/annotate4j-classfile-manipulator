# Space Architecture Design
## Overview
`ClassSpace` is one space of class-file sources in which the classes see each other. A **node**
(`ClassNode`) is one logical class or module, keyed by the binary name of the class as `this_class` spells it
— or, for a module descriptor, by the real name of the module; a **file** (`ClassFileEntry`) is one physical
version of a node; a **resource** (`StoredEntry`) is any other entry of a source. The space owns the models,
reads sources all-or-nothing, and writes its entries back out through one of two jar writers.

## Architecture / Components
### ClassSpace — the space and its contract
**File:** src/main/java/annotate4j/classfile/manipulator/space/ClassSpace.java
**Purpose:** holds the nodes, the entries and the version stamp; reads sources, attaches entries, tracks
changes, caches the `Linker`, and delegates writing to `JarWriter`.
**API / Interface:**
```java
public static ClassSpace load(Path source) throws IOException, FieldReadException, ClassSpaceException
public ClassSpace add(Path source) throws IOException, FieldReadException, ClassSpaceException
public ClassSpace addClasses(Path source) throws IOException, FieldReadException, ClassSpaceException
public ClassSpace addClass(String binaryName, ClassFile file) throws ClassSpaceException
public ClassSpace addClass(String binaryName, int version, ClassFile file) throws ClassSpaceException
public void markChanged(ClassFileEntry entry)
public void renameNode(String oldName, String newName)
public Linker linker()
public JarWriteReport write(Path jar) throws IOException, FieldWriteException
```
### SourceReader — reading one source into entries
**File:** src/main/java/annotate4j/classfile/manipulator/space/SourceReader.java
**Purpose:** turns a jar, zip file, directory or single class file into a list of entries in the order of the
source; reads every class file with `EntrySizeSupportLoader`, takes the node name from the model
(`ClassNames`) and the multi-release version from the path (`MultiReleasePaths.classVersion`), and names the
offending entry in every failure message.
### The entry model — StoredEntry, ClassFileEntry, ClassNode, ClassNames
**Files:** src/main/java/annotate4j/classfile/manipulator/space/StoredEntry.java,
src/main/java/annotate4j/classfile/manipulator/space/ClassFileEntry.java,
src/main/java/annotate4j/classfile/manipulator/space/ClassNode.java,
src/main/java/annotate4j/classfile/manipulator/space/ClassNames.java
**Purpose:** `StoredEntry` keeps what the writer needs (path, bytes, time, comment, compression method,
source, ordinal); `ClassFileEntry` adds the owned `ClassFile` model, the multi-release version and the output
path rule; `ClassNode` groups the files of one class by version (`TreeMap<Integer, ClassFileEntry>`);
`ClassNames` resolves the class or module name out of a model without throwing.
### JarWriter and EntryJarWriter — the writers
**Files:** src/main/java/annotate4j/classfile/manipulator/space/JarWriter.java,
src/main/java/annotate4j/classfile/manipulator/space/EntryJarWriter.java,
src/main/java/annotate4j/classfile/manipulator/space/JarWriteReport.java
**Purpose:** `JarWriter` writes the whole space, drops signature files when a class file changed or was added,
reports a manifest without `Multi-Release: true`, and moves the finished file into place; `EntryJarWriter`
writes a caller-chosen subset "as it is given" and reuses the `JarWriter` internals unchanged. The `Hook`
interface of each writer is the seam the tests use to inject failures.
### Multi-release rules — MultiReleasePaths, MultiReleaseManifest, OutputPaths
**Files:** src/main/java/annotate4j/classfile/manipulator/space/MultiReleasePaths.java,
src/main/java/annotate4j/classfile/manipulator/space/MultiReleaseManifest.java,
src/main/java/annotate4j/classfile/manipulator/space/OutputPaths.java
**Purpose:** the strict `META-INF/versions/<N>/<rest>` path form, the `Multi-Release` main attribute of the
manifest, and the rule that the path a class file is written under must read back as a file of the same
version.

## Design Decisions
- **All or nothing when adding a source.** `addSource` reads the whole source into a list and `attach` checks
  the whole list against the space and against itself (no class/module twice at one version, no two entries
  under one `outputPath()`, the multi-release output-path rule) before a single entry or node is added. A
  failing source leaves the space exactly as it was.
- **The space owns its models.** `addClass` keeps the very object it was given; `classes()`, `ClassNode.files()`
  and `entries()` are read-only views. A change to a `ClassFile` is invisible to the space until it is
  announced: `markChanged(ClassFileEntry)` sets the `changed` flag (writing from the model, not from the
  original bytes) and `renameNode(String, String)` re-keys the node; both advance `versionStamp()`. Cached
  analyses compare their own stamp with `versionStamp()`, and `linker()` rebuilds the `Linker` when it moved.
- **The renaming mechanism announces after it edits.** `renameNode` verifies that every file of the node
  already declares the new name in its model before it re-keys the `LinkedHashMap`, so the node never points
  at a stale name; the node keeps its place in the order of the nodes. A module cannot be renamed.
- **Entries are a layer over the model.** The model does not know its path: `ClassFileEntry.outputPath()`
  derives the path from the model on every call (`outputPathUnder(binaryName())`), which is why a renamed
  class gets its canonical path while an unchanged class keeps its original one — even one that is not
  canonical. The preflight of the writer repeats the path checks, because a rename through the models can
  invalidate a path after the space attached the entry.
- **Nothing partial in a jar.** A changed model is serialized into a buffer before its zip entry starts, the
  jar is written to a temporary file next to the destination, and the file is moved into place only when it
  is complete — atomically when the file system can, otherwise by a replace in the same directory.
- **Signatures are dropped, not rewritten.** When a class file changed or was added, the entries of a
  signature do not describe the jar any more; the writer leaves them out and reports each with a `W-` code rather
  than editing the manifest digests. A manifest without `Multi-Release: true` behind versioned entries is
  reported the same way and never rewritten.

## Source Files
- src/main/java/annotate4j/classfile/manipulator/space/ClassSpace.java - the space: sources, entries, stamp, linker, writing
- src/main/java/annotate4j/classfile/manipulator/space/SourceReader.java - reading a source into entries
- src/main/java/annotate4j/classfile/manipulator/space/ClassNode.java - one logical class or module with its files by version
- src/main/java/annotate4j/classfile/manipulator/space/ClassFileEntry.java - a class-file entry, its model and output path
- src/main/java/annotate4j/classfile/manipulator/space/StoredEntry.java - a stored resource or directory entry
- src/main/java/annotate4j/classfile/manipulator/space/ClassNames.java - class and module names read from a model
- src/main/java/annotate4j/classfile/manipulator/space/JarWriter.java - the whole-space jar writer
- src/main/java/annotate4j/classfile/manipulator/space/EntryJarWriter.java - the subset jar writer
- src/main/java/annotate4j/classfile/manipulator/space/JarWriteReport.java - the findings of a write
- src/main/java/annotate4j/classfile/manipulator/space/MultiReleasePaths.java - strict versioned path parsing
- src/main/java/annotate4j/classfile/manipulator/space/MultiReleaseManifest.java - the `Multi-Release` manifest attribute
- src/main/java/annotate4j/classfile/manipulator/space/OutputPaths.java - the output-path round-trip rule
- src/main/java/annotate4j/classfile/manipulator/space/ClassSpaceException.java - the refusal type of the space

## Related Documentation

- [space-manipulator Functions](../../functions/space-manipulator.md) - what the module does from the user's side
- [space-manipulator Design Index](../space-manipulator.md) - the design index of the module
