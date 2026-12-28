# Documentation System Design

## Overview

The documentation of annotate4j-classfile-manipulator lives under the repository's `docs/` root
and is organised as a fixed three-level map: a navigation hub, one document per capability cluster,
and one document per technical design area. Two rule files state how the map is maintained, and a
TestNG suite asserts the machine-checkable part of those rules so the map cannot silently rot. The
whole system is plain markdown plus one test — there is no site generator and no doc build step.

## Architecture / Components

### The docs root (fixed layout)
**File:** docs/README.md

**Purpose:** the navigation hub — project overview, repository/module map, Java package map, entry
points, and the two navigation sections that link every document of `functions/` and `design/`.

**API / Interface:** the layout declared by the test:
```java
    /** What the docs root may hold: nothing else belongs there. */
    private static final Set<String> DOCS_ROOT_ENTRIES =
            Set.of("README.md", "update-documents.md", "project-conventions.md", "functions", "design");
```

**Purpose of the level:** the root is restricted to exactly these five entries; no other file or
subfolder belongs there, and the source tree's directory names are never mirrored inside
`functions/` or `design/`.

### The rule files
**File:** docs/update-documents.md

**Purpose:** the generic methodology — the three levels and their templates, when a code change
requires a doc update (and when it does not), how to update, path hygiene for renames, the seven
item quality checklist, what counts as a "function", the documentation principles, the file
organization and a DO / DON'T list.

**File:** docs/project-conventions.md

**Purpose:** everything project-specific — identity and sibling dependencies
(`annotate4j-core`, `annotate4j-classfile`, `annotate4j-classfile-testkit`), the Maven build and
its optional profiles, the package shape of `annotate4j.classfile.manipulator.*`, the source-path
style, the ground-truth rules, the `*Areas:*` tags and the contributor notes.

### The document directories
**File:** docs/functions/

**Purpose:** Level 2, capability documents named `<number>-<name>.md`. The documents present are
`04-class-space-and-jar-writing.md`, `05-rename-sweep.md`, `06-renaming.md` and
`07-known-class-match.md`.

**File:** docs/design/

**Purpose:** Level 3, technical design documents named `<number>-<name>.md`. The documents present
are `02-test-corpus.md`, `03-class-space-and-jar-writer.md`, `04-reference-linker.md`,
`05-pool-editor.md`, `06-renaming.md` and `07-known-class-match.md`.

### The enforcement test
**File:** src/test/java/annotate4j/classfile/tests/docs/DocumentationTest.java

**Purpose:** turns the checklist into assertions: layout and naming, relative links, cited
`src/...` paths, hub navigation, and compilable/runnable Java examples. It resolves the repository
root from the surefire `basedir` property and inspects the root `README.md` plus every file under
`docs/`.

**API / Interface:**
```java
    /** {@code 04-class-space-and-jar-writing.md}: a number, a hyphen, lower-case words. */
    private static final Pattern DOC_NAME = Pattern.compile("\\d+-[a-z0-9]+(?:-[a-z0-9]+)*\\.md");

    /** A markdown link; an image ({@code ![...]}) is not a navigation link. */
    private static final Pattern LINK = Pattern.compile("(?!!)\\[[^]]*]\\(\\s*([^)\\s]+)\\s*(?:\"[^\"]*\")?\\s*\\)");

    /** A repository path as the docs cite it: a path from the repository root. */
    private static final Pattern SOURCE_PATH = Pattern.compile("(?<![A-Za-z0-9_./-])src/[A-Za-z0-9/._-]+");
```

## Design Decisions

- **Documentation is part of the repository.** The map lives in `docs/` next to the code and is
  updated in the same commit as the behavior it describes; there is no separate wiki or generated
  site.
- **A fixed, minimal docs root.** Only `README.md`, `update-documents.md`,
  `project-conventions.md`, `functions/` and `design/` may exist there, and the source tree's
  folders are never mirrored inside the document directories. The layout stays predictable for a
  reader and for the test.
- **Capability granularity.** One document per capability cluster rather than per class or method;
  an internal layer without a user-facing entry point belongs in `design/`, not in `functions/`.
- **Rules split by kind.** The generic methodology and the project-specific facts live in two
  files, so the methodology is reusable while identity, paths and area tags stay project-local.
- **Machine-checkable rules are a test.** The quality checklist that can be checked by a program is
  asserted by `DocumentationTest`, a commit that breaks it fails the build; the validator
  rule-table check of the model repository is deliberately not repeated here.
- **Repository-root-relative citations only.** Files of this repository are cited by their path from
  the repository root (never prefixed with `docs/` or the workspace folder); files of the sibling
  repositories are cited by class name in backticks or by an absolute GitHub URL, so no relative
  link ever escapes the checkout.
- **Examples are executable.** A fenced `java` block that declares a `public class` in the hub or in
  `docs/functions/` is compiled against the current classpath and, when it declares a `main`, run —
  documentation snippets cannot drift away from the API.

## Source Files

### Documentation root
- docs/README.md - the navigation hub, the module/package map and the entry points
- docs/update-documents.md - the maintenance methodology, the templates and the quality checklist
- docs/project-conventions.md - the project-specific rules: identity, stack, path style, ground truth, area tags

### Capability documents
- docs/functions/04-class-space-and-jar-writing.md - loading and writing class spaces
- docs/functions/05-rename-sweep.md - the `RenameSweep` acceptance command line
- docs/functions/06-renaming.md - the renaming mechanism
- docs/functions/07-known-class-match.md - the `KnownMatch` command line

### Design documents
- docs/design/02-test-corpus.md - the shared test corpus and the corpus oracles
- docs/design/03-class-space-and-jar-writer.md - the class space and the jar writer
- docs/design/04-reference-linker.md - the reference linker
- docs/design/05-pool-editor.md - the constant pool editor
- docs/design/06-renaming.md - the renaming design
- docs/design/07-known-class-match.md - the known-class match bench, truth and evaluation

### Enforcement
- src/test/java/annotate4j/classfile/tests/docs/DocumentationTest.java - the test that asserts the checkable documentation rules

## Related Documentation

- [docs Functions](../../functions/docs.md) - what the module does from the user's side
- [docs Design Index](../docs.md) - the design index of the module
