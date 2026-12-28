# Known Match Split Function

## Description
`KnownMatchSplit` splits the space of a match run into the two parts the plan names: `library.jar`
and `rest.jar`, written into the directory the `--split` flag gives. The parts are written by the
filtered writer `EntryJarWriter` over the stored entries of the space, so the original bytes, paths
and resources survive; the space is never rebuilt for the split.

## Key Features
- Routing by the executable verdicts of the match rows: a row with the verdict `LIBRARY` sends every
  class file of the class — the multi-release versions together with their base — to `library.jar`;
  every other verdict (`APP`, `MIXED`, `UNKNOWN`, `LIKELY_LIBRARY`) and every class without a match
  row goes to `rest.jar`.
- Non-class entries — resources, the manifest, directory entries — always go to `rest.jar`.
- Signature entries go to neither part, unconditionally: the parts are incomplete jars and a
  signature over an incomplete jar is a lie (`JarWriter.isSignatureFile`).
- A class is never separated from its own versions: the family is addressed by the binary name, so
  the versioned files follow their base.
- Addressing after a rename: when a rename ran before the split, the caller hands the applied map
  `new → obf` in, so the verdicts are looked up by the obfuscated name of the input row while the
  bytes written are the renamed ones. Without a rename the parts are addressed by the input names.
- Both parts are written even when empty, and neither is self-contained: no rename oracle is applied
  to them and the run never merges them back.
- The names of the parts are the constants `LIBRARY_JAR` and `REST_JAR`.

## Related Documentation
### Technical Details
- [Transactional Edits and Staged Publication](../../design/handler-pool-support/01-transactional-edits-and-staged-publication.md) - publication of the derived artifacts
### Source Files
- src/main/java/annotate4j/classfile/manipulator/handler/KnownMatchSplit.java - the routing, the two part writes and the summary lines
### Related Functions
- [Known Match Command](./01-known-match-cli.md) - the CLI that runs the split under `--split`
- [Known Match Apply Pipeline](./02-known-match-apply.md) - the applied map the split is addressed by

## Implementation Notes
`split(ClassSpace space, MatchResult result, Map<String, String> newToObf, Path directory)` creates
the directory when missing and returns an `Outcome` record of `summary()` and `failures()`. A part
that cannot be written is recorded as a failure and the other part is still written. The summary has
two lines: the entry and class counters of both parts (`split: library <n> entries / <n> classes,
rest ...`), and a census line `split verdicts:` listing the non-zero verdict counts of each part in
the fixed order `LIBRARY`, `APP`, `MIXED`, `UNKNOWN`, `LIKELY_LIBRARY`. A class without a match row
lands in the rest part and is counted in the census nowhere. The publication of a part is the
built-in move of the writer: a temporary file next to the part, moved into place when complete.
