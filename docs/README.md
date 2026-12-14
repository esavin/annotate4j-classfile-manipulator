# annotate4j-classfile-manipulator — Project Documentation

> annotate4j-classfile-manipulator — Java library. Navigation hub for the project documentation map.
> The documentation is part of the project and is maintained together with the code:
> a change that adds or alters a capability must update it in the same commit —
> see [Maintaining This Documentation](#maintaining-this-documentation).

- **Default branch:** `master`
- **Artifact:** `annotate4j:annotate4j-classfile-manipulator:1.0`

## Repository / Module Map

The root `README.md` introduces the project: the class file manipulation layer built
over [annotate4j-classfile](https://github.com/esavin/annotate4j-classfile) — a class
space and jar writer, a reference linker, a constant pool editor, a renaming mechanism
and the `RenameSweep` acceptance tool, plus the older `ClassHandler` / `JarHandler` /
`StubGenerator` / `worker` classes.

Build: Maven, single jar module — `pom.xml` declares `groupId` `annotate4j`, `artifactId`
`annotate4j-classfile-manipulator`, `version` `1.0`, Java release `21`
(`maven.compiler.release`), TestNG `7.9.0` (test scope) and `maven-surefire-plugin`
`3.2.5` (`parallel=classes`, `threadCount=4`). The compile dependency is
`annotate4j:annotate4j-classfile:1.0` (which brings `annotate4j:annotate4j-core:1.0`);
tests also use `annotate4j:annotate4j-classfile-testkit:1.0` (from the nested `testkit/`
project of `annotate4j-classfile`) and the seven test-scoped Maven Central corpus jars.
None of the sibling artifacts is published to a remote Maven repository: the CI workflow
`.github/workflows/build.yml` checks out `annotate4j-core` and `annotate4j-classfile` as
sibling directories and installs `core` → `classfile` (`compile jar:jar install:install`)
→ `testkit` (`install`) before `mvn -B verify` here. The job `verify` runs the plain
suite on the JDK 21/25 matrix, and the job `known-match-r8` runs the same `mvn -B
verify` with the `r8-fixtures` profile on JDK 25 — the R8 fixtures of the known-class
match behind the two package-boundary guards (`src/main/java` imports no
`java.lang.classfile`; the match package imports no
`annotate4j.classfile.structure.operation`); the third job, the `rename-sweep`
acceptance run over the whole corpus, is described in
[Test Corpus](./design/02-test-corpus.md).

Tests live under `src/test/java` (corpus manipulation tests and helpers in
`annotate4j.classfile.tests.corpus`, the renaming program test in
`annotate4j.classfile.tests.rename` with resources in `src/test/resources/rename`, and
`AccessFlagPrintingTest` in `annotate4j.classfile.tests`); the match tests, the bench
suites and the stage-6 spikes (`RegionProvenanceSpike`, `NamingOrderSpike`) mirror the
match package under `src/test/java/annotate4j/classfile/manipulator/match/`, among them
the package-boundary guard `MatchArchitectureTest`. The differential test of the
renamed corpus (`JdkClassFileDifferentialTest` and `RenamedCorpus`) lives under
`src/test/java-jdk24` and compiles only in the optional `jdk24-differential` profile on
JDK 24+. The R8 fixtures of the known-class match — `R8Fixtures` (the generator that
obfuscates built sources with the pinned R8), the acceptance and survival suites
(`KnownMatchAcceptanceTest`, `KnownMatchApplyAcceptanceTest`,
`KnownMatchSplitAcceptanceTest`, `FingerprintSurvivalTest`), `R8FixturesTest`, the
self-sufficient `NamingOrderFixtureTest` with `NamingOrderR8Runner`, and
`R8Dex2JarTest` — live under `src/test/java-r8` and compile only in the optional
profiles `r8-fixtures` and `dex2jar`: the pinned R8 `com.android.tools:r8` resolves
from `https://maven.google.com`, and without `-Dbench.dataset` (the bench tests of the
dataset) or `-Ddex2jar.home` (the dex-converter test) the tests skip themselves with an
explicit reason. The shared corpus itself — seven Maven Central jars, committed fixtures,
runtime compilation and synthesized files — is shared with the model through
`annotate4j-classfile-testkit` and described in [Test Corpus](./design/02-test-corpus.md).

Java packages (all main packages under the `annotate4j.classfile.manipulator` root):

- `annotate4j.classfile.manipulator.space` — the class space and jar writer:
  `ClassSpace` (sources, nodes, entries, version stamp), `ClassNode` (one logical class
  or module per binary/module name), `ClassFileEntry` and `StoredEntry`, `SourceReader`,
  `MultiReleasePaths`, `MultiReleaseManifest`, `OutputPaths`, `ClassNames`,
  `ClassSpaceException`, `JarWriter` and `JarWriteReport`, `EntryJarWriter` (the
  filtered writer of a subset of the entries — the writer of the split of the
  known-class match).
  Files: `src/main/java/annotate4j/classfile/manipulator/space/`.
- `annotate4j.classfile.manipulator.link` — the reference linker: `Linker`, `SiteKind`,
  `SiteTable` (self-checked against the model's type graph), `InstanceWalker`,
  `ReferenceSite`, `SiteAddress`, `FileSites` (roles of `Utf8` entries, consumers,
  opaque attributes), external declarations (`ExternalDeclarationProvider`,
  `PlatformExternalDeclarationProvider`, `ExternalClass`, `ExternalMember`,
  `AccessFlags`), `RuntimeView`, `EntryInfo`, `Supertypes`, `MemberKey`, `Declaration`,
  `Resolution`, `RefKind`, `LogicalMember`, `Resolver`, `OverrideRules`,
  `OverrideContext`, `Invocation`, `Selection`, `UsageIndex`, `Usage`, `UsageKind`,
  `LinkSnapshot`, `SiteRef` and the snapshot state records.
  Files: `src/main/java/annotate4j/classfile/manipulator/link/`.
- `annotate4j.classfile.manipulator.pool` — `PoolEditor`, the one place a constant pool
  is edited or extended, with role tracking, indexes and an all-or-nothing undo log.
  Files: `src/main/java/annotate4j/classfile/manipulator/pool/`.
- `annotate4j.classfile.manipulator.rename` — the renaming mechanism: `Renamer`,
  `RenameOptions`, `RenameReport`, `RenameChange`, `RenameProblem`, `Request`,
  `Requests`, `BinaryNames`, `ClassRenames`, `Members`, `MemberRenames`, `Families`,
  `Lambdas`, `Hierarchy`, `PackageChange`, `EditPlan`, `FilePlan`, `Texts`, `InnerNames`,
  `VirtualPool`, `Rehearsal`, `StringConstants`, `ResourceWarnings`, `LookedUpByName`,
  `RenameOracles` (shared with `RenameSweep`).
  Files: `src/main/java/annotate4j/classfile/manipulator/rename/`.
- `annotate4j.classfile.manipulator.handler` — the command line tools: `RenameSweep`
  (the acceptance sweep over jars), `KnownMatch` (the known-class match of stages 1–5:
  the bases, the report, the evaluation, and the apply flags `--rename`, `--split`,
  `--mapping-out` with the package-private pipelines `KnownMatchApply` and
  `KnownMatchSplit`), package-private `SweepSupport` and `ProblemKinds`,
  and the older `ClassHandler`, `JarHandler` and `StubGenerator`.
  Files: `src/main/java/annotate4j/classfile/manipulator/handler/`.
- `annotate4j.classfile.manipulator.worker` — 15 `Worker` implementations that print or
  extract parts of a loaded model (`PrintMethodSignatureWorker`, `CollectMethodsWorker`,
  `ClassAccessFlagWorker`, `OpcodeWorker`, ...), used by the older handlers.
  Files: `src/main/java/annotate4j/classfile/manipulator/worker/`.
- `annotate4j.classfile.manipulator.match` — the known-class match: `Fingerprinter` and
  `Fingerprint` (the structural facts and the local tokens `S`/`N`/`C`/`F`/`D`/`V` of
  one class), `KnownIndex` (the known bases of libraries and application read without a
  `ClassSpace`), `PlatformNames` (the platform methods no renaming may break),
  `MatchIndexes`, `AnchorResolver` and `ClassRelations` (the relational read of the
  input), `Matcher` (the local and relational passes over `ContributorRules`),
  `MatchOptions`, `MatchReport`, `MatchProblem`, `MatchResult`, `MatchTruth`,
  `MatchEvaluation` (the metrics against the truth) and `MappingFile` (the reader of
  the R8 mapping 2.x format).
  Files: `src/main/java/annotate4j/classfile/manipulator/match/`.

Model classes used from `annotate4j-classfile` (`ClassFileDescriptor`, `ClassFile`,
`EntrySizeSupportLoader`, `EntrySizeDumpBuilder`, `OperationList`, `ValidationContext`,
`RuleBasedClassFileValidator`, `ModifiedUtf8`, `Descriptors`, `Signatures`) belong to
that repository and are documented in its own map
([annotate4j-classfile/docs/](https://github.com/esavin/annotate4j-classfile/tree/master/docs)).
The two main jars share no package.

**Entry points:**

- `annotate4j.classfile.manipulator.space.ClassSpace.load(Path)` / `add(Path)` /
  `write(Path)` — load jars, directories or class files into one space and write a jar.
- `annotate4j.classfile.manipulator.space.ClassSpace.linker()` — the `Linker` of the
  current version stamp of the space.
- `annotate4j.classfile.manipulator.rename.Renamer` — `renameClass`, `renamePackage`,
  `renameMethod`, `renameField`, `renameRecordComponent`, `check()`, `apply()`.
- `annotate4j.classfile.manipulator.handler.RenameSweep` — the command line acceptance
  sweep (`roundtrip`, `classes`, `members`, `families`) over jars.
- `annotate4j.classfile.manipulator.handler.StubGenerator` — `main(String[])` generating
  stubs from a jar through `JarHandler` and `CollectMethodsWorker`.

## Function Documentation

- [Class Space and Jar Writing](./functions/04-class-space-and-jar-writing.md) - load jars (multi-release included), directories and class files into one class space and write them back entry by entry
- [Rename Sweep](./functions/05-rename-sweep.md) - the command line acceptance run over jars: round trip and class/member/family renaming with the oracles of the written jar
- [Renaming](./functions/06-renaming.md) - classes, packages, members, override/selection families and record components renamed consistently, with the report codes and limits
- [Known-Class Match](./functions/07-known-class-match.md) - the `KnownMatch` command line: the known bases, the report TSV, the `RESULT:` summary, the exit codes and the `--evaluate`/`--expect-mapping` acceptance run

## Technical Design Documents

- [Test Corpus](./design/02-test-corpus.md) - how the manipulator tests use the shared corpus, the read-only vs per-test class spaces, the renaming oracles, mutation checks and the `rename-sweep` CI job
- [Class Space and Jar Writer](./design/03-class-space-and-jar-writer.md) - nodes and entries, all-or-nothing loading, multi-release paths, output-path preflight and the atomic jar writer
- [Reference Linker](./design/04-reference-linker.md) - the self-checked site table, the walk, `Utf8` roles, external declarations, runtime views, resolution/selection and the post-link snapshot
- [Pool Editor](./design/05-pool-editor.md) - in-place edits and copies without moving indexes, role tracking, pool limits and the undo log
- [Renaming](./design/06-renaming.md) - the descriptor/signature grammars, requests, edit plan, rehearsal, string adaptation, resource warnings and renaming oracles
- [Known-Class Match — Bench, Truth and Evaluation](./design/07-known-class-match.md) - the R8 fixture profiles of `r8-fixtures`, the mapping reader, the truth model with the `VENDORED` kind, the evaluation metrics and the bench dataset manifest

---

## Maintaining This Documentation

This documentation must evolve with the code. When your change adds a user-facing
capability, materially changes behavior or architecture, or renames/moves/deletes source
files, update the affected documents **in the same commit**. Follow:

- [update-documents.md](./update-documents.md) — when a change requires a doc update,
  templates, quality checklist;
- [project-conventions.md](./project-conventions.md) — project-specific rules: source
  path style (including sibling-repository citations), area tags, ground-truth rules.

In short:

- New capability → new or updated doc in `functions/` (+ a navigation link above).
- Architecture/design change → update `design/`.
- Renames/moves/deletions → fix every cited path (search the docs for the old path).
- Bump `*Last updated:*` in every file you touch.

The checkable part of the rules runs with the tests: `DocumentationTest`
(`src/test/java/annotate4j/classfile/tests/docs/DocumentationTest.java`, adapted from the
model's test without the validator rule-table check) checks the layout of the docs root,
the relative links, the cited `src/...` paths of this repository, the navigation of this
hub, and compiles and runs the Java examples of `README.md` and `docs/functions/`.

> **Provenance:** the manipulator documents (`functions/04–06`, `design/03–06` and the
> renaming oracles and `rename-sweep` CI description of `design/02-test-corpus.md`) were
> written together with the renaming stages of `annotate4j-classfile` between 2026-12-07
> and 2026-12-09 (`classfile-rename-plan/stage-1` through `stage-7`) and moved to this
> repository on 2026-12-11 (`classfile-split-plan.md`, steps 3–5), with package names
> updated to `annotate4j.classfile.manipulator.*` and cross-repository references made
> absolute or textual. Since then the map is maintained manually together with the code.

*Last updated: 2026-12-14*
*Areas: annotate4j-classfile-manipulator*
