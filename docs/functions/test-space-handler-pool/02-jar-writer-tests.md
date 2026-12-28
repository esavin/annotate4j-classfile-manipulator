# Jar Writer Tests Function

## Description

The five `focused` test classes of
`src/test/java/annotate4j/classfile/manipulator/space` that pin the contract of `JarWriter` and
of `ClassSpace.write`: what a jar is promised to look like after it went through a space, what a
changed space writes, what happens when the write fails, what the writer refuses before it
creates anything, and what it does with the signature of a signed jar. The fixtures are jars a
test builds with `JarFixtures` — directory entries stored and deflated, entries stored and
deflated, extra fields, comments and an archive comment — and compare with `JarComparison`.

## Key Features

- `JarWriterTest` — a space loaded from a jar is written back entry by entry: the paths and their
  order, the content, the time, the comments and the compression method are kept, the report of a
  space that was only read is empty, and the writer can be driven directly as
  `new JarWriter(space).write(path)`. A directory source is written as a jar with the files of
  the directory by their relative paths and no directory entry.
- `JarWriterChangeTest` — the jar is written back equal at the promised level and no further (not
  the compressed bytes, the time to the second); a class file whose content changed keeps the
  path it was stored under, a versioned file included; written and loaded again, the space keeps
  the identity of its nodes; versioned entries in an output whose manifest does not say
  `Multi-Release` are reported.
- `JarWriterFaultTest` — whatever fails on the way (a model that cannot be dumped, a disk lost
  after some entries, a move that fails at the end), the destination is as it was — a file that
  existed holds its previous bytes, a file that did not exist is not created — and no temporary
  file is left; without an atomic move the jar is replaced all the same, and writing over the
  source of the space works.
- `JarWriterPreflightTest` — the writer does not trust the space: two entries under one path and a
  path that would change the version of a class when written and read again (a class added by
  hand under `META-INF/versions/9/...`, a base file renamed by hand into such a path) are refused
  with nothing written; a zip with one name twice is refused already when it is read.
- `JarWriterSignatureTest` — a signed jar that was not changed keeps its signature files and still
  verifies with `jarsigner`; when a class file changed or was added by hand, the signature
  entries of `META-INF` and its `SIG-*` files are not carried over and the report names each with
  `W-SIGNATURES-REMOVED`, the manifest being left as it was.

## Related Documentation

### Source Files
- src/test/java/annotate4j/classfile/manipulator/space/JarWriterTest.java - the round trip on every kind of entry
- src/test/java/annotate4j/classfile/manipulator/space/JarWriterChangeTest.java - the promised level and a changed space
- src/test/java/annotate4j/classfile/manipulator/space/JarWriterFaultTest.java - the untouched destination and the left-over file
- src/test/java/annotate4j/classfile/manipulator/space/JarWriterPreflightTest.java - what is refused before anything is created
- src/test/java/annotate4j/classfile/manipulator/space/JarWriterSignatureTest.java - signatures kept or removed
- src/main/java/annotate4j/classfile/manipulator/space/JarWriter.java - the writer under test
- src/main/java/annotate4j/classfile/manipulator/space/JarWriteReport.java - the problems and the removed signatures

### Related Functions
- [Class Space Tests](./01-class-space-tests.md) - the fixtures and the space the writer reads
- [Filtered Entry Writer Tests](./03-entry-jar-writer-tests.md) - the same contract over a subset of the entries

## Implementation Notes

`JarWriteReport.problems()` returns `Problem(code, message, location)` records; the codes named
in the source are `W-SIGNATURES-REMOVED` (`JarWriteReport.SIGNATURES_REMOVED`) and
`W-MR-MANIFEST` (`JarWriteReport.MULTI_RELEASE_MANIFEST`), and `removedSignatures()` returns the
locations of the signature problems. `JarWriter.isSignatureFile(String path)` is the predicate the
tests pin. A failing model dump surfaces as
`annotate4j.core.bin.dump.exceptions.FieldWriteException`; the fault tests provoke it by breaking
`constantPoolCount` of a model before `markChanged`. `JarWriterSignatureTest.signedJar` skips the
test with `SkipException` when the JDK of the run has no `keytool` and `jarsigner`. The helpers
`ClassSpaceJarTest.everyKindOfEntry()`, `ClassSpaceJarTest.load(Path)` and
`ClassSpaceRefusalTest.load(Path)` are reused across the package. The fault tests inject their
failures through the package-private `JarWriter.hook(Hook)` seam, whose `afterEntry(entry)` and
`moveIntoPlace(temporary, target)` callbacks stand between the entries and at the last move.
