# Project Conventions — annotate4j-classfile-manipulator

> Per-project rules for maintaining the documentation in `docs/`. The generic methodology
> (when to update, templates, quality checklist) lives in
> [`./update-documents.md`](./update-documents.md). Read both files before updating the docs.

## Identity
- **Project name:** annotate4j-classfile-manipulator
- **Default branch:** master
- **Language:** Java
- **Layout:** single-module Maven jar `pom.xml`
  (`io.github.esavin:annotate4j-classfile-manipulator:1.0`, `maven.compiler.release` `21`), no
  nested modules.
- **Sibling dependencies:**
  - `annotate4j-core` (`io.github.esavin:annotate4j-core:1.0`,
    [esavin/annotate4j-core](https://github.com/esavin/annotate4j-core)) — the annotation-driven
    binary loader/dumper and `MemberCache`, brought in transitively through the model;
  - `annotate4j-classfile` (`io.github.esavin:annotate4j-classfile:1.0`,
    [esavin/annotate4j-classfile](https://github.com/esavin/annotate4j-classfile)) — the
    class file model (`ClassFileDescriptor`, `structure`, `loader`, `dump`, `version`,
    `validation`, `utils`, `ImageSweep`), a compile-scope dependency;
  - `annotate4j-classfile-testkit` (`io.github.esavin:annotate4j-classfile-testkit:1.0`, nested
    `testkit/` project of `annotate4j-classfile`) plus the seven corpus jars of Maven
    Central — test-scope dependencies only.
  None of the four artifacts is published to a remote Maven repository yet: they are
  installed into the local Maven repository in that order before `mvn verify` (see the
  root `README.md`). Cross-repository links use absolute GitHub URLs
  (`https://github.com/esavin/annotate4j-classfile-manipulator`,
  `https://github.com/esavin/annotate4j-classfile`,
  `https://github.com/esavin/annotate4j-core`), never relative `../...` links that do not
  resolve inside a single repository checkout.

## Stack / language conventions
- **Language:** Java (sources under `src/main/java`, tests under `src/test/java`,
  renaming program sources under `src/test/resources/rename`, the tests of the optional
  `jdk24-differential` profile under `src/test/java-jdk24`, the R8 fixture sources and
  suites of the known-class match under `src/test/java-r8`; `.java` files).
- **Build:** Maven (`pom.xml`), jar `io.github.esavin:annotate4j-classfile-manipulator:1.0`;
  tests use TestNG `7.9.0` and `maven-surefire-plugin` `3.2.5` (`parallel=classes`,
  `threadCount=4`). Code under `src/main/java` and `src/test/java` compiles with
  `--release 21`; an API of JDK 24+ (`java.lang.classfile`) belongs to the
  `jdk24-differential` profile (`src/test/java-jdk24`, `<testRelease>24</testRelease>`).
  The optional profiles `r8-fixtures` and `dex2jar` add `src/test/java-r8`
  (build-helper-maven-plugin) and the pinned R8 test dependency
  `com.android.tools:r8` (`r8.version` `9.6.0-alpha09` by default, `-Dr8.version=`
  switches to the second pinned version; resolved only inside the profiles from the
  Google Maven repository — the prefetch for offline runs is described in the comment
  of `pom.xml`).
- **What the library is:** the class file manipulation layer over
  `annotate4j-classfile` — a class space over jars, directories and single class files
  with an entry-preserving jar writer, a reference linker, a constant pool editor, a
  renaming mechanism for classes, packages, members, families and record components, and
  the `RenameSweep` acceptance CLI, plus the older `ClassHandler` / `JarHandler` /
  `StubGenerator` / `worker` classes.
- **Module / package shape:** one package tree `annotate4j.classfile.manipulator`:
  - `annotate4j.classfile.manipulator.space` — `ClassSpace`, `ClassNode`,
    `ClassFileEntry`, `StoredEntry`, `JarWriter`, multi-release paths and manifest,
    output-path rules;
  - `annotate4j.classfile.manipulator.link` — `Linker`, `SiteKind`, `SiteTable`,
    `InstanceWalker`, `FileSites`, `ReferenceSite`, external declarations, runtime views,
    `Resolver`, `OverrideRules`, `UsageIndex`, `LinkSnapshot`;
  - `annotate4j.classfile.manipulator.pool` — `PoolEditor`;
  - `annotate4j.classfile.manipulator.rename` — `Renamer`, `EditPlan`, `FilePlan`,
    `Rehearsal`, `RenameOracles`, `RenameOptions`, `RenameReport`, `RenameProblem`;
  - `annotate4j.classfile.manipulator.match` — `Fingerprinter`, `Fingerprint`,
    `KnownIndex`, `PlatformNames`, `MatchIndexes`, `AnchorResolver`, `ClassRelations`,
    `Matcher`, `ContributorRules`, `MatchOptions`, `MatchReport`, `MatchProblem`,
    `MatchResult`, `MatchTruth`, `MatchEvaluation`, `MappingFile` (the match package
    imports no `annotate4j.classfile.structure.operation` — `MatchArchitectureTest`
    and a guard step of the CI job `known-match-r8` keep the rule);
  - `annotate4j.classfile.manipulator.handler` — `RenameSweep`, `KnownMatch` (with the
    package-private pipelines `KnownMatchApply` and `KnownMatchSplit`),
    `SweepSupport`, `ProblemKinds`, `ClassHandler`, `JarHandler`, `StubGenerator`;
  - `annotate4j.classfile.manipulator.worker` — the 15 `Worker` classes that print or
    extract parts of the model.
  Tests of the manipulator packages mirror them under
  `src/test/java/annotate4j/classfile/manipulator/`; the corpus tests of the manipulator
  live in `src/test/java/annotate4j/classfile/tests/corpus/` (with `CorpusSpaces`,
  `LinkerSpaces` and `SiteOracle`), the program test in
  `src/test/java/annotate4j/classfile/tests/rename/`, the differential test of the
  renamed corpus in `src/test/java-jdk24/annotate4j/classfile/tests/corpus/`, and the
  R8 fixture suites of the known-class match in
  `src/test/java-r8/annotate4j/classfile/manipulator/match/`.
  No package is shared with the main jars of `annotate4j-core` or `annotate4j-classfile`.
- **Authoritative rules:** none beyond this file; the repo has a `README.md` and the
  documentation map in `docs/`.

## Source path style (IMPORTANT)
- Cite source files of **this** repository as paths **relative to the repository root**
  — exactly as they appear here (e.g. `src/main/java/...`, `src/test/java/...`,
  `src/test/java-jdk24/...`, `src/test/resources/rename/...`, `pom.xml`,
  `.github/workflows/build.yml`).
- Never prefix paths with `docs/` or with the name of the folder the repository clone
  lives in: such paths do not resolve.
- Never write a `../` relative markdown link into a sibling checkout: every relative link
  must resolve inside this repository.
- Files of `annotate4j-classfile` (including `testkit/src/...`) and `annotate4j-core`
  are **not** in this tree: cite them by class name in backticks (for example
  `EntrySizeSupportLoader`, `ValidationContext`, `ModifiedUtf8`, `Corpus`,
  `JarFixtures`) or by an absolute GitHub URL
  (`https://github.com/esavin/annotate4j-classfile/blob/master/...`). A bare `src/...`
  or `testkit/src/...` token of a sibling repository fails `DocumentationTest`.

## Ground truth rules (IMPORTANT)
- The **only** source of truth is the current repository content (and, for inherited
  model APIs, the sibling `annotate4j-classfile` / `annotate4j-core` checkout in the
  current session).
  Do not use prior knowledge about this project — other releases, older versions,
  forks, upstream articles or public documentation — for package names, class/method
  names, option keys, entry points or file paths.
- Every identifier (class, method, field, constant, option key) you mention must have
  been **read from the repository in the current session**; copy signatures and option
  keys **verbatim** (copy-paste, never retype from memory).
- If you cannot verify something in the repository, do not write it — omit it or mark
  it explicitly as unverified in the doc footer.
- What `annotate4j-classfile` and `annotate4j-core` provide is cited as a dependency
  (`ClassFileDescriptor`, `ClassFile`, `EntrySizeSupportLoader`, `EntrySizeDumpBuilder`,
  `ValidationContext`, `RuleBasedClassFileValidator`, `Loader`, `DumpBuilder`,
  `StructureDescriptor`, the annotations `FieldOrder`, `ContainerSize`, `Inject`), not
  re-documented: the model's own map is `annotate4j-classfile/docs/`
  ([esavin/annotate4j-classfile](https://github.com/esavin/annotate4j-classfile)).

## Area tags
Documents are tagged `*Areas: ...*` by **package / subsystem**. The tags of this project:

- `annotate4j-classfile-manipulator` — the project as a whole (the hub, the conventions,
  the corpus tests);
- `annotate4j.classfile.manipulator.space` — the class space and jar writer;
- `annotate4j.classfile.manipulator.link` — the reference linker;
- `annotate4j.classfile.manipulator.pool` — the constant pool editor;
- `annotate4j.classfile.manipulator.rename` — the renaming mechanism;
- `annotate4j.classfile.manipulator.match` — the known-class match;
- `annotate4j.classfile.manipulator.handler` — `RenameSweep`, `KnownMatch` and the older handlers;
- `annotate4j.classfile.manipulator.worker` — the model printing/extraction workers;
- `annotate4j.classfile.utils`, `annotate4j.classfile.validation` — model packages used
  directly by a documented manipulator layer (for example the descriptor/signature
  grammars in the renaming design).

Examples: `*Areas: annotate4j.classfile.manipulator.space*`,
`*Areas: annotate4j.classfile.manipulator.handler, annotate4j.classfile.manipulator.rename*`.

## Notes for contributors
- Include short interface/API snippets in design docs where helpful — copied verbatim
  from the source file you read.
- When files are renamed or deleted, search the docs for every citation of the old path
  (`grep -rn "old/path/File.java" docs/ README.md`) and fix them all; remove references
  to deleted files.
- Any change to `annotate4j-classfile` requires reinstalling the model jar and
  re-running `mvn verify` here, because this project compiles against the installed
  `annotate4j-classfile-1.0.0.jar`.
- The seven corpus jars in `pom.xml` are pinned test fixtures read as bytes only: never
  upgrade their versions (including via Dependabot — see `.github/dependabot.yml` and
  `docs/design/02-test-corpus.md`).

---
*Last updated: 2026-12-14*
*Areas: annotate4j-classfile-manipulator*
