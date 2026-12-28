# Jar Writing Function
## Description
Writes the entries of a space — or a caller-chosen subset of them — back to a jar. `JarWriter` writes the whole
space in the order of `ClassSpace.entries()`; `EntryJarWriter` writes exactly the entries it was given, in the
order given. Both follow the same contract: every entry under its `StoredEntry.outputPath()`, an unchanged
entry from its original bytes, a changed class file and a class added by hand from their models, and nothing
partial.

## Key Features
- `ClassSpace.write(Path jar)` is `new JarWriter(this).write(jar)`; `JarWriter(ClassSpace space)` and
  `EntryJarWriter(List<StoredEntry> entries)` both expose `JarWriteReport write(Path destination)`.
- What is promised: the names and the order of the entries, the unpacked content of every entry, the last
  modified time, the comment of an entry and which entries are directories. Not promised: the compression
  method beyond what the source says (`ZipEntry.STORED` is kept, everything else is set to
  `ZipEntry.DEFLATED`), the extra fields, the platform attributes, the archive comment, the exact compressed
  bytes.
- Signature files of the jar — a direct child of `META-INF/` whose name starts with `SIG-` or ends with
  `.SF`, `.RSA`, `.DSA` or `.EC`, tested by `public static boolean isSignatureFile(String path)` — are not
  carried over when at least one class file changed or was added; the report then holds one
  `JarWriteReport.SIGNATURES_REMOVED` problem per dropped entry (`"W-SIGNATURES-REMOVED"`).
- Versioned class entries behind a manifest that does not say `Multi-Release: true` are reported as
  `JarWriteReport.MULTI_RELEASE_MANIFEST` (`"W-MR-MANIFEST"`), located by `MultiReleaseManifest.manifestPath`.
  The manifest is never rewritten.
- `JarWriteReport`: `problems()` (each a `Problem(String code, String message, String location)`),
  `removedSignatures()` (the paths of the dropped signature entries) and a `toString()` that reads
  `no problems` or joins the problems.
- `EntryJarWriter` writes its subset as given — it adds nothing and drops nothing, so keeping signature files
  out of the parts of a split is the caller's decision; an empty subset is written as an empty jar.

## Related Documentation
### Technical Details
- [Space Manipulator Design](../../design/space-manipulator/01-space-architecture.md) - the writer contract and the shared writer internals
### Source Files
- src/main/java/annotate4j/classfile/manipulator/space/JarWriter.java - whole-space writer, preflight, signature removal, atomic move
- src/main/java/annotate4j/classfile/manipulator/space/EntryJarWriter.java - subset writer reusing the `JarWriter` internals
- src/main/java/annotate4j/classfile/manipulator/space/JarWriteReport.java - the problems of a write and their `W-` codes
- src/main/java/annotate4j/classfile/manipulator/space/MultiReleaseManifest.java - the `Multi-Release` manifest attribute asked by both writers
### Related Functions
- [Multi-Release Layout](./05-multi-release-layout.md) - the output-path preflight and the versioned path prefix the report mentions
- [Change Tracking and Node Renaming](./02-change-tracking-and-node-renaming.md) - what marks a class file as changed, so it is written from its model

## Implementation Notes
A changed class file is serialized into a buffer of its own (`ByteArrayOutputStream` +
`new EntrySizeDumpBuilder(buffer).dump(file.classFile())`) before its zip entry is started, so a model that
cannot be written leaves no half entry. The jar is written to a temporary file created next to the
destination (`.«name».«hex».tmp`, default permissions), and moved into place by `Hook.moveIntoPlace` —
`StandardCopyOption.ATOMIC_MOVE` first, a plain `REPLACE_EXISTING` move on
`AtomicMoveNotSupportedException`. On any failure the temporary file is deleted and the exception is
rethrown, with a delete failure attached via `addSuppressed`. `JarWriter.checkOutputPaths` runs again before
anything is written, because a rename through the models can invalidate a path after the space attached the
entry. The `Hook` interface (package-private) is the seam the tests use to inject failures. `EntryJarWriter`
reuses `JarWriter.content`, `zipEntry`, `checkOutputPaths`, `temporaryFile` and `discard` unchanged.
