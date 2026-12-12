# Known-Class Match Design — the Bench

*Area: the `r8-fixtures`/`dex2jar` test profiles and the bench dataset. Plan:
`classfile-known-class-match-plan.md` (a sibling of the repository); stage 1 task 1.1
builds the fixtures described here. The mapping reader, the truth model and the evaluation
are the next tasks of the stage; this document grows with them.*

## Overview

The known-class match recognizes the classes of an obfuscated application by comparing
their fingerprints against a base of known libraries and application classes. The bench
that develops and accepts the mechanism rests on three independent inputs:

1. the **R8 fixtures** — a small Java application compiled and obfuscated inside the test
   run, with the mapping R8 emits captured as the ground truth (this document);
2. the **mapping reader** over the R8 mapping 2.x format (a later task of the stage);
3. the **bench dataset with its manifest** — the real obfuscated application (release and
   debug builds of one Android project) whose APK, mapping and base jars are hashed once
   and then referenced by hash (the plan decision D26).

## The R8 fixtures (task 1.1)

`R8Fixtures` compiles the sources of `src/test/resources/match/fixture-app` through the
`ClassFileFixtures` of the model testkit (`--release 8`), jars them through `JarFixtures`
and hands the jar to the pinned R8 through its builder API
(`R8Command.builder` + `R8.run`):

- the library is the running JDK: `JdkClassFileProvider.fromSystemJdk()`;
- the output is a **classfile jar** (`ClassFileConsumer.ArchiveConsumer`), so the default
  pipeline needs no dex converter and the jar loads back through the model;
- the mapping is captured with `StringConsumer.FileConsumer` (the `--pg-map-output`
  equivalent);
- every diagnostic R8 reports is collected into the `Result.warnings()` list.

The keep rules protect two classes, `Main` (the entry point) and `Greeter` (the kept
interface); everything else is renamed. Three rule profiles cover the stage:

| Profile | Rules | Observable preconditions (checked by `R8FixturesTest`) |
|---|---|---|
| `RENAME_ONLY` | `-dontshrink -dontoptimize` | all ten input classes survive in the jar and in the mapping; at least six unkept names change; the jar loads through the model |
| `SHRINK_ONLY` | `-dontoptimize` | the unreferenced `Unused` class and the never-called `Strings.unusedHelper` are gone; the kept classes survive |
| `OPTIMIZE` | default optimization | the mapping holds member lines whose owner is outside their own class line (`Shape.describe` recorded inside `Main`); whole classes (`Greeters`, `Strings`) disappear when their code is inlined; the kept classes survive |

Two facts of the pinned R8 shape these preconditions and are recorded here on purpose:

- the **classfile output does not desugar lambdas** — the lambdas of the fixture stay
  `invokedynamic` calls, so no `com.android.tools.r8.synthesized` marker appears in this
  pipeline; the synthesized-marker parsing belongs to the mapping reader and its synthetic
  mappings, and the bench-like DEX path belongs to the `dex2jar` profile;
- **horizontal class merging was not observed** in the classfile output of the pinned
  version on this fixture; merged-class truth (two or more class-line originals behind one
  output class) is exercised by the bench dataset and by synthetic mappings, not promised
  by the fixture.

Two runs of the same profile give the same mapping text and the same jar entries (names
and unpacked content), so a fixture change cannot disguise itself as a matcher change.

### The pinned R8 and the `r8-fixtures` profile

The profile `r8-fixtures` in `pom.xml` (activation property `r8-fixtures`, run as
`-Pr8-fixtures`) adds the test source root `src/test/java-r8` and the test dependency
`com.android.tools:r8:${r8.version}` — `9.6.0-alpha09` by default. The compiler the bench
dataset was actually built by is **R8 9.5.29** (the header of the dataset mapping says so);
that version is embedded in the Android Gradle plugin and is not published to Google
Maven, so the profile pins the nearest published version of the same lineage and
`-Dr8.version=` switches between the pinned versions (for instance the stable `9.6.1`).
The repository `https://maven.google.com` exists only inside the profile, so an ordinary
offline build neither downloads nor compiles nor runs any R8 test.

The first profile run resolves the artifact from Google Maven; later runs work offline
against the local repository. To switch to the second pinned version of the plan, pass
`-Dr8.version=9.6.1` (published on the same repository). If a build runs the profile and
then the ordinary build without `clean`, the classes of `src/test/java-r8` linger in
`target/test-classes`; surefire ignores them in an ordinary run, and the same discipline
as the `jdk24-differential` profile applies — run the next ordinary build with `clean`.

The `dex2jar` profile (activation property `dex2jar`, run as `-Pdex2jar`) carries the same
profile body as `r8-fixtures` (both add `src/test/java-r8` and the R8 dependency, so the
two may be combined) and repeats the bench pipeline: `R8Fixtures.obfuscateDex` writes DEX
with `--min-api 1` pinned through `R8Command.parse` — the target runtime of the bench, for
whose sake the lambdas desugar and the mapping holds the synthesized markers the classfile
output does not have — and the installed converter turns the container back into a jar.
The converter location comes from `-Ddex2jar.home=/path/to/dex-tools` (the directory that
holds `d2j-dex2jar.sh`); without the property the dex test skips with an explicit reason
and the rest of the profile runs as usual. The test asserts the round trip as a whole:
every class the mapping spells the jar holds under the same obfuscated name.

## The bench dataset and its manifest (D26)

`/tmp/classfile-match/fresh-2026-12-12/` holds the first aligned dataset: the release and
debug APKs, the release `mapping.txt`, the dex2jar jars, the extracted application classes
and the 104 base jars, together with `manifest.json` and `MANIFEST.sha256` (the SHA-256 of
every input, every dataset jar and every base jar, plus the artifact coordinates). The
evaluation expectations of the stage refer to this manifest and to the measured report
`classfile-known-class-match-plan/fresh-checks-2026-12-12.md` next to the plan:
the safe default gives 28.9% executable `LIBRARY` recall with 0 false `LIBRARY` on
application truth, BEST5 gives 39.5% with 2, exact primary 96.0–96.4%.

## The mapping reader (task 1.2)

`MappingFile` reads the R8 mapping 2.x format (`annotate4j.classfile.manipulator.match`):

- class lines `original -> obfuscated:` build `originals(obf)` — the class-line originals;
- member lines — including the position ranges `6:17:void f(...):12:12 -> a` — build
  `owners(obf)`, the owners the member lines name; a member line may spell several
  members separated by colons, and a member line without an explicit owner belongs to the
  original of the class line it follows;
- marker comments are facts, not errors, wherever they stand: `com.android.tools.r8.synthesized`
  marks its class (the marker follows the class line, inside the block, indented or not),
  `sourceFile` names the origin file, `residualsignature` carries the signature of a
  reshaped member, and an unknown marker id is preserved verbatim as a
  `MappingFile.Marker` with its attachment;
- the classes of the `R8$$REMOVED$$CLASS$$n` slots are recognized by their name pattern.

The four truth categories derive from the same facts: kept (one class line with
`original == obf`), pure (one renamed original), merged (several class lines),
synthesized (the marker, whatever the class lines are).

Two facts of the bench mapping (R8 9.5.29, the compiler the bench dataset was actually
built by; the profile of the fixtures pins the published 9.6.0-alpha09, since 9.5.29 is
not published to Google Maven) are recorded here: **the mapping never repeats a class
line** — a merged class names its originals through the member owners, not through class
lines (the dataset: 4643 classes, 118 kept, 3379 pure, 0 merged by class lines, 1146
synthesized, 673 removed slots); and **R8 abbreviates the package of an owner repeated
from a nearby member line** (`_BOUNDARY.FileProcessEntry` for
`_COROUTINE._BOUNDARY.FileProcessEntry`), so an owner is not always fully qualified and
is kept verbatim. The category counts are pinned by `MappingFileBenchTest`, which runs
against the dataset when `-Dbench.dataset=` names it and skips with an explicit reason
otherwise.

*Last updated: 2026-12-12*
