# Class Space Tests Function

## Description

The four `focused` test classes of
`src/test/java/annotate4j/classfile/manipulator/space` that pin `ClassSpace`: how a directory, a
single class file, a jar or a model added by hand becomes a space of class nodes and stored
entries, what the space refuses, and what it writes back. Every fixture is a jar or a directory
the test builds itself: sources are compiled with `ClassFileFixtures.compileDirectory`, packed
with `JarFixtures.jar()`, and loaded through `ClassSpace.load`, `ClassSpace.add` or
`ClassSpace.addClasses`.

## Key Features

- `ClassSpaceTest` — a directory source and a hand-added model: nodes are named by `this_class`
  and not by the path of the file, a resource is reachable by its relative path, entries keep
  their source, their path and their order, and the model handed to `addClass` stays the same
  object. Shared helpers of the package (`directorySource()`, `compiledClasses()`, `names(space)`)
  live here.
- `ClassSpaceJarTest` — a jar is read entry by entry in the order of its central directory,
  directory entries and resources included; a multi-release jar gives one node with one file per
  version (the access flags may differ per version), and a module descriptor is a node named by
  its module, never by `module-info`. Its `everyKindOfEntry()` and `multiRelease()` fixtures
  build the jars the writer tests of the package reuse.
- `ClassSpaceRefusalTest` — the same class, module or multi-release version twice is a
  `ClassSpaceException` that names the class and both files; two modular jars are two modules but
  two descriptors that would be written under one path collide; a class file that names neither
  its class nor its module is refused; a class file the model cannot read fails with
  `FieldReadException` naming the entry; whatever fails, the space is left as it was.
- `ClassSpaceVersionedModelTest` — `addClass(binaryName, version, file)` makes a model the file of
  that version of the node: version 0 is the base file, a version of 9 or above is the file under
  `META-INF/versions/N/`; the file is written under the directory of its version and a class that
  exists only as a versioned file has no base file.

## Related Documentation

### Source Files
- src/test/java/annotate4j/classfile/manipulator/space/ClassSpaceTest.java - directory and hand-added sources
- src/test/java/annotate4j/classfile/manipulator/space/ClassSpaceJarTest.java - jar, multi-release and module-descriptor reading
- src/test/java/annotate4j/classfile/manipulator/space/ClassSpaceRefusalTest.java - the refusals and the untouched space
- src/test/java/annotate4j/classfile/manipulator/space/ClassSpaceVersionedModelTest.java - models added for a version
- src/main/java/annotate4j/classfile/manipulator/space/ClassSpace.java - the space under test
- src/main/java/annotate4j/classfile/manipulator/space/StoredEntry.java - the entry the space keeps as it was stored

### Related Functions
- [Jar Writer Tests](./02-jar-writer-tests.md) - what the space writes back

## Implementation Notes

The reading of a jar is silenced for loader warnings through
`annotate4j.classfile.tests.corpus.LoaderWarnings.silence()` (the corpus test package of this
repository, outside the module roots); `ClassSpaceJarTest.load` and `ClassSpaceRefusalTest.load`
wrap it. The tests assert on `StoredEntry.originalPath()`, `outputPath()`, `source()`,
`sourceSequence()`, `ordinal()`, `method()`, `comment()`, `lastModifiedTime()` and
`originalBytes()`, and on `ClassNode.base()`, `files()` and `version(...)`; `ClassSpace` exposes
`classes()`, `entries()`, `entry(path)`, `node(name)`, `versionStamp()`, `markChanged(...)` and
`write(path)`. The fixture classes `ClassFileFixtures`, `JarFixtures` and `JarComparison` come
from the `annotate4j-classfile-testkit` test dependency declared in `pom.xml`, not from a source
file of this repository.
