# Split and Mapping Output Tests Function

## Description

The two output modes of the `KnownMatch` command line that sit beside `--rename`:
`KnownMatchSplitTest` pins `--split <directory>` — the two parts `library.jar` and `rest.jar`
written through `EntryJarWriter` over the stored entries of the space — and
`KnownMatchMappingTest` pins `--mapping-out <file>` — the mapping of the applied class renames in
the R8/ProGuard format. Both tests drive the whole command line on synthetic bases and read the
written files back.

## Key Features

- `--split` routes the classes by the executable verdicts of the match: a row with the verdict
  `LIBRARY` goes to `library.jar` (every class file of it, the multi-release versions with their
  base), every other verdict (`APP`, `MIXED`, `UNKNOWN`, `LIKELY_LIBRARY`) to `rest.jar`; the
  summary counts the parts and their verdicts.
- Every non-class entry — resources, the manifest, directory entries — goes to `rest.jar`, and the
  signature entries go to neither part.
- A multi-release family is never separated: the versioned files follow their base class.
- An empty part is still written, as an empty jar; `--split` without `--rename` is legal and
  splits the input space under its own names, while a split after a rename addresses the classes
  by their new names and counts them by the verdicts of the input rows.
- A failed rename post-check skips the split and fails the run — an unpublished jar is not split;
  two runs split deterministically; `--split` needs exactly one input and cannot be combined with
  `--evaluate`.
- `--mapping-out` writes the mapping in the standard direction `restored -> obfuscated:` over the
  applied class renames alone: refused requests and already-named rows stay out, the twins of the
  decision D7 come in under their `$$twin<N>` names, and `LIKELY_LIBRARY` rows give no lines.
- The mapping file is dotted, sorted by the restored name, UTF-8, without a header or a date; two
  runs write a byte-identical file; it is written only after the destination of the jar is
  published, so the mapping always matches the written jar; `--mapping-out` needs `--rename` and
  exactly one input.
- `MappingFile.parse` reads the file as an independent consumer and pairs the names back with the
  apply report.

## Related Documentation

### Source Files
- src/test/java/annotate4j/classfile/manipulator/handler/KnownMatchSplitTest.java - the two parts, the routing policy and the empty part
- src/test/java/annotate4j/classfile/manipulator/handler/KnownMatchMappingTest.java - the mapping file, its consumers and its publication order
- src/main/java/annotate4j/classfile/manipulator/handler/KnownMatchSplit.java - the split under test
- src/main/java/annotate4j/classfile/manipulator/match/MappingFile.java - the mapping format the test parses back

### Related Functions
- [Known Match Apply Tests](./05-known-match-apply-tests.md) - the rename the split and the mapping follow
- [Filtered Entry Writer Tests](./03-entry-jar-writer-tests.md) - the writer the parts are written with

## Implementation Notes

`KnownMatchSplit` names its parts by the constants `LIBRARY_JAR = "library.jar"` and
`REST_JAR = "rest.jar"` and returns an `Outcome(summary, failures)`; a failed write of one part is
a failure while the other part is still written. The parts are written as they stand and are not
self-contained — no rename oracle is applied to them. `KnownMatchMappingTest` compiles its bases
like the other handler tests (`GREETER`, `HIDDEN`, `GREETER_LIKE`, `HIDDEN_LIKE`) and asserts the
order of the two artefacts: the publish of the jar first, then the mapping file.
