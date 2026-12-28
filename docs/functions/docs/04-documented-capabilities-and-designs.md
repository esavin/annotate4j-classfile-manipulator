# Documented Capabilities and Designs Function

## Description

The map itself: the capability documents under `docs/functions/` and the technical design
documents under `docs/design/` describe what the manipulator does and how it is built. Each
document carries the fixed template (description, key features, related documentation, technical
design link, source files, implementation notes) and a `*Last updated:*` / `*Areas:*` footer, and
each is linked from the hub.

## Key Features

### Capability documents (`docs/functions/`)
- **Class Space and Jar Writing** — `docs/functions/04-class-space-and-jar-writing.md`: loading jars
  (multi-release included), directories and class files into one class space and writing them back
  entry by entry, with the `ClassSpace` and jar-writing API snippets.
- **Rename Sweep** — `docs/functions/05-rename-sweep.md`: the `RenameSweep` command line acceptance
  run over jars (`roundtrip`, `classes`, `members`, `families`), its oracles and the CI job of the
  acceptance run.
- **Renaming** — `docs/functions/06-renaming.md`: classes, packages, members, override/selection
  families and record components renamed consistently, the codes of the report, the limitations and
  the deferred work.
- **Known-Class Match** — `docs/functions/07-known-class-match.md`: the `KnownMatch` command line —
  the known bases, the report TSV, the `RESULT:` summary, the exit codes, `--evaluate` /
  `--expect-mapping`, the apply pipeline, `--mapping-out` and `--split`.

### Design documents (`docs/design/`)
- **Test Corpus** — `docs/design/02-test-corpus.md`: how the manipulator tests use the shared
  corpus, read-only versus per-test class spaces, the renaming oracles, mutation checks and the
  `rename-sweep` CI job.
- **Class Space and Jar Writer** — `docs/design/03-class-space-and-jar-writer.md`: nodes and
  entries, all-or-nothing loading, multi-release paths, output-path preflight and the atomic jar
  writer.
- **Reference Linker** — `docs/design/04-reference-linker.md`: the self-checked site table, the
  walk, `Utf8` roles, external declarations, runtime views, resolution/selection and the post-link
  snapshot.
- **Pool Editor** — `docs/design/05-pool-editor.md`: in-place edits and copies without moving
  indexes, role tracking, pool limits and the undo log.
- **Renaming** — `docs/design/06-renaming.md`: the descriptor/signature grammars, requests, edit
  plan, rehearsal, string adaptation, resource warnings and renaming oracles.
- **Known-Class Match — Bench, Truth and Evaluation** — `docs/design/07-known-class-match.md`: the
  R8 fixture profiles of `r8-fixtures`, the mapping reader, the truth model with the `VENDORED`
  kind, the evaluation metrics and the bench dataset manifest, through the relational passes, the
  apply/split pipeline and the R8 class-naming spikes.

## Related Documentation

### Technical Details
- [Documentation System Design](../../design/docs/01-documentation-system.md) - the templates and the layout these documents follow

### Source Files
- docs/functions/04-class-space-and-jar-writing.md - capability document for the class space and jar writing
- docs/functions/05-rename-sweep.md - capability document for the `RenameSweep` command line
- docs/functions/06-renaming.md - capability document for the renaming mechanism
- docs/functions/07-known-class-match.md - capability document for the `KnownMatch` command line
- docs/design/02-test-corpus.md - design document for the test corpus
- docs/design/03-class-space-and-jar-writer.md - design document for the class space and jar writer
- docs/design/04-reference-linker.md - design document for the reference linker
- docs/design/05-pool-editor.md - design document for the pool editor
- docs/design/06-renaming.md - design document for the renaming mechanism
- docs/design/07-known-class-match.md - design document for the known-class match bench, truth and evaluation

### Related Functions
- [Documentation Hub and Map](./01-documentation-hub-and-map.md) - the hub that links every one of these documents
- [Documentation Verification](./03-documentation-verification.md) - the test that keeps their links and examples valid

## Implementation Notes

These documents describe the manipulator packages documented separately in the pipeline map
(`annotate4j.classfile.manipulator.space`, `.link`, `.pool`, `.rename`, `.match`, `.handler`,
`.worker`). The numbering of `docs/functions/` and `docs/design/` starts at `02` / `04` in this tree
— the lower numbers are not present in the repository, and `DocumentationTest` only requires unique
numbers per directory, not contiguous ones.

Java examples that declare a `public class` in `docs/functions/` are compiled and run by
`DocumentationTest`, so their snippets must keep working against the current public API.
