# Filtered Entry Writer Tests Function

## Description

`EntryJarWriterTest` pins the writer that puts a **subset** of the stored entries of a
`ClassSpace` into a jar — the writer the split of the known class match writes its parts
through. It is the same contract as `JarWriter` restricted to the entries it is handed: the writer
adds nothing and drops nothing, the caller decides what a part holds.

## Key Features

- Every entry is written under its `StoredEntry.outputPath()`, in the order given, whether the
  entry is a class file, a resource or a directory entry.
- An unchanged entry is written from its original bytes, a renamed class from its model under its
  new canonical path.
- Nothing partial: a changed class file is serialized before its entry is started, and the jar is
  produced through a temporary file next to the destination and moved into place.
- An empty subset is a written empty jar, so a part of the split exists even when no entry belongs
  to it.
- The output is deterministic: the same subset written twice gives the same jar.
- The `W-MR-MANIFEST` finding of the writer is reported the same way as through `JarWriter`:
  versioned class entries behind a manifest that does not say `Multi-Release: true`.

## Related Documentation

### Source Files
- src/test/java/annotate4j/classfile/manipulator/space/EntryJarWriterTest.java - the subset, the bytes, the renamed path and the empty subset
- src/main/java/annotate4j/classfile/manipulator/space/EntryJarWriter.java - the writer under test
- src/main/java/annotate4j/classfile/manipulator/space/JarWriter.java - the writer whose internals it reuses

### Related Functions
- [Jar Writer Tests](./02-jar-writer-tests.md) - the whole-space writer and the shared contract
- [Split and Mapping Output Tests](./06-split-and-mapping-output-tests.md) - the handler that hands the entries of a part to this writer

## Implementation Notes

The test builds its space in a `@BeforeClass` method (`buildTheSpace`) from three compiled classes
and one resource it keeps as `originalContent`, so that the bytes of the unchanged entries can be
compared against what the space stored. `EntryJarWriter` is constructed with the list of entries
to write — `new EntryJarWriter(List<StoredEntry> entries)` — and its `write(Path destination)`
returns a `JarWriteReport`; a renamed class in the fixture space is produced through
`annotate4j.classfile.manipulator.rename.Renamer` with `RenameOptions`, and the jar is read back
with `java.util.zip.ZipFile`.
