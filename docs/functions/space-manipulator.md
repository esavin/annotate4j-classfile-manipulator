# Space Manipulator

The space package implements the *class space*: one in-memory model of a set of class-file sources (jars,
zip files, directories and single `.class` files) in which the classes of all sources see each other.
`ClassSpace` reads a source through `SourceReader` into entries, groups the class files into logical *nodes*
(`ClassNode`, one per class or module descriptor) with one physical *file* per multi-release version
(`ClassFileEntry`) and keeps every other entry as a plain `StoredEntry` (resource or directory entry). The
space owns the models: a change to a `ClassFile` becomes visible to the space only through
`markChanged(ClassFileEntry)`, and a class renamed through its model is announced with
`renameNode(String, String)`; both advance `versionStamp()`, the stamp every cached analysis (notably the
`Linker` of the space) compares against. Writing the space back out is done by `JarWriter` (whole space) and
`EntryJarWriter` (a caller-chosen subset of entries), both of which write to a temporary file and move it
into place only when it is complete and report their findings through `JarWriteReport`. The multi-release
layout of a jar (`META-INF/versions/<N>/...`, `Multi-Release: true`) is modelled by `MultiReleasePaths`,
`MultiReleaseManifest` and `OutputPaths`.

## Documents

- [Space Loading and Sources](./space-manipulator/01-space-loading-and-sources.md) — adding jars, directories, single class files and hand-made models to a `ClassSpace`, and querying the entries
- [Change Tracking and Node Renaming](./space-manipulator/02-change-tracking-and-node-renaming.md) — `markChanged`, `renameNode`, `versionStamp` and the cached `Linker`
- [Nodes and Stored Entries](./space-manipulator/03-nodes-and-stored-entries.md) — `ClassNode`, `ClassFileEntry`, `StoredEntry` and `ClassNames`: the shape of what a space holds
- [Jar Writing](./space-manipulator/04-jar-writing.md) — `JarWriter`, `EntryJarWriter` and `JarWriteReport`: writing the space (or a subset of its entries) back to a jar
- [Multi-Release Layout](./space-manipulator/05-multi-release-layout.md) — `MultiReleasePaths`, `MultiReleaseManifest` and `OutputPaths`: strict version paths, the `Multi-Release` manifest attribute and the output-path rule

Design overview: [Space Manipulator Design](../design/space-manipulator.md)
