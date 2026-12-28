# Documentation Maintenance Rules and Conventions Function

## Description

Two rule files govern the documentation map: `docs/update-documents.md` states the generic
methodology — when a code change requires a doc update and what the documents must contain — and
`docs/project-conventions.md` states what is specific to this project: identity, stack, source-path
style, ground-truth rules and area tags. Contributors (human or agent) read both before touching
the docs.

## Key Features

- **Purpose and core goal** — the map must stay a navigable, small, high-signal description of
  functions and architecture; every documented function traces to concrete source files; the map is
  updated in the same commit as the code.
- **Fixed docs-root layout** — the docs root contains *exactly* `README.md`, `update-documents.md`,
  `project-conventions.md`, `functions/` and `design/`; no other file or subfolder, and the source
  tree is never mirrored inside `functions/` or `design/`.
- **Three levels** — Level 1 `docs/README.md` (navigation hub), Level 2 `docs/functions/<number>-<name>.md`
  (what a capability does), Level 3 `docs/design/<number>-<topic>.md` (how and why); each level
  carries a template and an "update when" list.
- **When a change requires a doc update** — update on a new user-facing capability, a new
  module/package worth a design note, a material behavior or interface change, a significant
  architectural pattern, or a rename/move/deletion of a cited file; skip bug fixes with no new
  capability, refactors, formatting, build/CI, dependency bumps, tests and docs-only changes.
- **How to update** — check existing docs first, create or update the document, refresh the hub
  navigation, bump `*Last updated: YYYY-MM-DD*`, tag `*Areas: ...*`, stay surgical.
- **Path hygiene** — a rename/move/deletion of a cited file requires a path-fix pass over the docs:
  every mention of the old path is searched across `docs/` and the root `README.md`, replaced or
  removed, and the navigation links of the hub are fixed.
- **Quality checklist** — seven items: layout, naming (`<number>-<name>.md`, unique numbers per
  directory), links, cited paths, orphan navigation, hub sections, runnable Java examples.
- **What counts as a function** — the class space and jar writing, the renaming mechanism, and the
  CLI tools (`RenameSweep`, plus the older `ClassHandler`, `JarHandler` and `StubGenerator`); the
  reference linker and the pool editor are internal layers documented in `design/`.
- **Project conventions** — the sibling dependencies `annotate4j-core`, `annotate4j-classfile` and
  `annotate4j-classfile-testkit`, the Maven build and its optional profiles (`jdk24-differential`,
  `r8-fixtures`, `dex2jar`), the package shape of `annotate4j.classfile.manipulator.*`, the
  source-path style, the ground-truth rules, the area tags and the contributor notes (including the
  pinned corpus jars that must never be upgraded).

## Related Documentation

### Technical Details
- [Documentation System Design](../../design/docs/01-documentation-system.md) - how the rules map onto the layout and the test

### Source Files
- docs/update-documents.md - the generic maintenance methodology, templates and quality checklist
- docs/project-conventions.md - the project-specific rules: identity, stack, path style, ground truth, area tags

### Related Functions
- [Documentation Verification](./03-documentation-verification.md) - the test that asserts the checkable items of the checklist
- [Documentation Hub and Map](./01-documentation-hub-and-map.md) - the hub the rules require to be kept navigable

## Implementation Notes

`docs/update-documents.md` also fixes the Java-example rule: a fenced `java` block that declares a
`public class` in `README.md` or in `docs/functions/` is compiled and, when it declares
`public static void main(String[]`, run by `DocumentationTest`.

`docs/project-conventions.md` forbids two citation styles that the test rejects: a `docs/`-prefixed
or workspace-prefixed path for a source of this repository, and a bare `src/...` or `testkit/src/...`
path of a sibling repository (siblings are cited by class name in backticks or by an absolute GitHub
URL). Its area tags name the packages and subsystems (`annotate4j-classfile-manipulator`,
`annotate4j.classfile.manipulator.space`, `.link`, `.pool`, `.rename`, `.match`, `.handler`,
`.worker`, and the model packages `annotate4j.classfile.utils`, `annotate4j.classfile.validation`).
