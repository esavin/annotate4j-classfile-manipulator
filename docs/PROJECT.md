# annotate4j-classfile-manipulator — Project Documentation

> annotate4j-classfile-manipulator — Java/Kotlin project. Auto-generated navigation hub for the
> incremental documentation map maintained by the vibedocing pipeline.

- **Source root:** `/home/eugene/work/classfile/annotate4j-classfile-manipulator`
- **Default branch:** `master`

How to keep this map current: [maintaining.md](./maintaining.md)

## Repository / Module Map

<!-- vibedocing:module-map (generated from the snapshot plan) -->
- **link-manipulator** — src/main/java/annotate4j/classfile/manipulator/link
- **rename-manipulator** — src/main/java/annotate4j/classfile/manipulator/rename
- **match-manipulator** — src/main/java/annotate4j/classfile/manipulator/match
- **worker-pipeline** — src/main/java/annotate4j/classfile/manipulator/worker
- **space-manipulator** — src/main/java/annotate4j/classfile/manipulator/space
- **handler-pool-support** — src/main/java/annotate4j/classfile/manipulator/handler, src/main/java/annotate4j/classfile/manipulator/pool
- **docs** — docs
- **test-match** — src/test/java/annotate4j/classfile/manipulator/match
- **test-rename-link** — src/test/java/annotate4j/classfile/manipulator/rename, src/test/java/annotate4j/classfile/manipulator/link
- **test-space-handler-pool** — src/test/java/annotate4j/classfile/manipulator/space, src/test/java/annotate4j/classfile/manipulator/handler, src/test/java/annotate4j/classfile/manipulator/pool
- **test-corpus** — src/test/java/annotate4j/classfile/tests
- **test-r8-jdk24** — src/test/java-r8/annotate4j/classfile/manipulator/match, src/test/java-jdk24/annotate4j/classfile/tests/corpus
- **test-fixtures** — src/test/resources

## Function Documentation

<!-- Module indexes (functions/<module>.md) and flat docs (functions/<number>-<name>.md)
     are linked here as functions are documented. -->
- [Link Manipulator](functions/link-manipulator.md)
- [Rename Manipulator](functions/rename-manipulator.md)
- [Match Manipulator](functions/match-manipulator.md)
- [Worker Pipeline](functions/worker-pipeline.md)
- [Space Manipulator](functions/space-manipulator.md)
- [Handler and Pool Support](functions/handler-pool-support.md)
- [Project Documentation](functions/docs.md)
- [Match Manipulator Tests](functions/test-match.md)
- [Rename and Link Manipulator Tests](functions/test-rename-link.md)
- [Space, Handler and Pool Tests](functions/test-space-handler-pool.md)
- [Corpus and End-to-End Tests](functions/test-corpus.md)
- [R8 and JDK 24 Compatibility Tests](functions/test-r8-jdk24.md)
- [Test Fixtures](functions/test-fixtures.md)


## Technical Design Documents

<!-- Module indexes (design/<module>.md) and flat docs (design/<number>-<name>.md) are
     linked here as designs are documented. -->
- [Link Manipulator Design](design/link-manipulator.md)
- [Rename Manipulator Design](design/rename-manipulator.md)
- [Match Manipulator Design](design/match-manipulator.md)
- [Worker Pipeline Design](design/worker-pipeline.md)
- [Space Manipulator Design](design/space-manipulator.md)
- [Handler and Pool Support Design](design/handler-pool-support.md)
- [Documentation System Design](design/docs.md)
- [Match Manipulator Tests Design](design/test-match.md)
- [Rename and Link Tests Design](design/test-rename-link.md)
- [Corpus and End-to-End Tests Design](design/test-corpus.md)
- [Variant Test Source Sets Design](design/test-r8-jdk24.md)
- [Test Fixtures Design](design/test-fixtures.md)
- [Space, Handler and Pool Tests Design](design/test-space-handler-pool.md)


---

## Sync Status

> The single source of truth for incremental re-runs. The pipeline advances `baseline` to
> the last fully-processed project commit and **fills the fields below automatically**
> after every run — do not edit them by hand. After you sync new upstream changes into
> `/home/eugene/work/classfile/annotate4j-classfile-manipulator`, re-running the pipeline documents only `baseline..HEAD`.

- **Project source:** `/home/eugene/work/classfile/annotate4j-classfile-manipulator`
- **Branch:** `master`
- **Baseline commit:** `99ac3adb8c93` — docs: complete the documentation map of the plan (known-class-match plan stage 7, task 7.3) - the documents 07 of functions and design were complete after the stages 1-6, but the map around them was not: the match package was absent from every package list and area tag, the R8 fixture tree and the profiles were undescribed, and the root README still told the pre-plan story. The root README gains the match package in the Packages line and in 'Packages and capabilities' (the sixteen classes named as read from the tree: AnchorResolver, ClassRelations, ContributorRules, Fingerprint, Fingerprinter, KnownIndex, MappingFile, MatchEvaluation, MatchIndexes, MatchOptions, MatchProblem, MatchReport, MatchResult, MatchTruth, Matcher, PlatformNames), links to docs/functions/07-known-class-match.md and docs/design/07-known-class-match.md in the Documentation section, a short paragraph behind the KnownMatchExample naming the r8-fixtures profile (the pinned R8 from https://maven.google.com, offline after the prefetch, -Dr8.version= for the second pin), the CI job known-match-r8 and the pointer to design/07, and the CI enumeration of the bootstrap paragraph names all three jobs; the stale '294 tests' of 'Building and testing' is dropped for the composition of the suite instead of a number that rots (the count moves with every plan stage, the DocumentationTest never checked it - the choice is recorded in the stage report). docs/README.md describes the match package in the module map with the same sixteen classes, adds the match tests and the stage-6 spikes (RegionProvenanceSpike, NamingOrderSpike) beside MatchArchitectureTest to the tests paragraph, describes src/test/java-r8 with the profiles r8-fixtures/dex2jar, the google-maven resolution of the pinned R8 and the explicit skip semantics of the bench and dex tests, and names the verify and known-match-r8 jobs beside the bootstrap, pointing to design/02 for rename-sweep. docs/project-conventions.md lists src/test/java-r8 among the source roots, describes the two R8 profiles in the build rules, adds the match item and the KnownMatch/KnownMatchApply/KnownMatchSplit entries to the module shape, the r8 fixture tree to the tests enumeration, and the match area tag. verified mvn -o -B test -Dtest='DocumentationTest,KnownMatchTest,MatchArchitectureTest,CorpusFixturesTest' green (22 tests, 0 failures, the KnownMatchExample of the README compiled and executed) on JDK 25 with the isolated Maven repository; grep confirms match in both package lists and in the area tags, src/test/java-r8 and r8-fixtures in all three documents, known-match-r8 in README, docs/README.md and design/02, and the two 07 documents themselves untouched; Last updated 2026-12-14 in all three edited files
- **Last synced:** 2026-12-28 (through `99ac3adb8c93`)
