# Known-Class Match Design — the Bench

*Area: the `r8-fixtures`/`dex2jar` test profiles and the bench dataset. Plan:
`classfile-known-class-match-plan.md` (a sibling of the repository); stage 1 task 1.1
builds the fixtures described here, the later tasks of the stage build the mapping
reader, the truth model and the evaluation, and this document grows with them. The bench
shares the test infrastructure with the rest of the repository: the corpus conventions
live in [Test Corpus](./02-test-corpus.md), and the spaces the match later reads and the
renamer it later applies are the ones of [Class Space and Jar
Writer](./03-class-space-and-jar-writer.md) and [Renaming](./06-renaming.md).*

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

## The truth model (task 1.2a)

`MatchTruth` holds, for one class of the input:

- `primaryOriginal` — the single class-line original, when there is exactly one;
- `classSources` — all class-line originals;
- `contributors` — `classSources` ∪ the owners the member lines name;
- `truthCompleteness` — `complete` when the class lines name the class, `partial` when
  only member owners speak, `unknown` when nothing speaks;
- the kind `LIBRARY` / `APP` / `VENDORED`: an original compiled into the application is
  `APP`, an application original under one of the vendored prefixes of the dataset
  manifest is `VENDORED` (the bench vendors the sherpa-onnx Kotlin API under `com/k2fsa/`,
  64 classes — without the separate kind a correct LIBRARY verdict on them reads as a
  false one and the gates break), everything else is `LIBRARY`; an application
  contributor anywhere in the truth makes the whole class `APP`.

Classes with `truthCompleteness=unknown` leave every denominator of the evaluation; they
are never counted as `LIBRARY`. One reading of the truth is deliberately narrower here
than in the prototype evaluator of the fresh checks: the prototype counted the
class-line originals only for blocks that also hold member lines, which dropped the
memberless kept classes (100 of the bench dataset) out of every denominator. The truth
model counts the class lines, as the plan defines; the dataset numbers under this
semantics are `MatchTruthBenchTest`'s pins: 3969 credible, LIBRARY 3332, APP 573,
VENDORED 64, unique primaries 2823 (the fresh-checks report counted 3741 credible and
2600 primaries under its narrower reading; the conclusions of both readings are the
same).

## The evaluation (task 1.3)

`MatchEvaluation` reads a report TSV and the truth model and counts, always over every
class with credible truth including the kept ones:

- the confusion matrix truth kind → verdict, with the vendored classes called LIBRARY
  beside the application kind, not inside it;
- the executable `LIBRARY` recall over `LIBRARY` truth, with and without the wave2
  additions of a baseline report, and the false `LIBRARY` on `APP` truth — the hard gate
  of the plan (≤ 1%), with the wave2 share of the falses;
- the primary names where one class-line original exists outside the synthesized
  classes: top1 exact, primary in alternatives, wrong same-kind and wrong other-kind
  (the zero gate);
- the source sets against the class-line originals: any contained, the exact set, micro
  recall and micro precision;
- the truth coverage of the report;
- against a baseline report: the wave2 additions — verdicts where the baseline said
  `UNKNOWN` — with their recall distribution.

The blocker census of plan decision D23 is filled by the stages 3–4; the text rendering
mirrors the fresh checks of 2026-12-12 so the prototype and the implementation read the
same way. The dataset numbers under this evaluation are `MatchEvaluationBenchTest`'s
pins: the safe default recalls 935 classes (28.0%) with 0 false `LIBRARY` and 0
wrong-kind names, `minR` 0.50 recalls 1089 with 2 falses, BEST5 recalls 1296 with the
231 wave2 additions and no new false ones, and the library-only base recalls 1298 with
5 falses — the same order of conclusions as the fresh-checks report, under the truth
semantics of this repository.

## Normalization sanity (task 1.5, the P2 seed)

`MethodHashSanityTest` compiles the fixture application twice without R8 and normalizes
every method body into its opcode sequence through the `InstructionWalker` of the model:
the operands — the constant pool indexes and the branch offsets — do not take part, the
opcodes do. On the fixture the normalization is exact: **28 bodies out of 28 come out
identical, including all 22 short bodies (at most eight instructions)**, with the catch
and switch methods as buckets of their own (one body each, never excluded). The
orientation of the plan stands: at least 85% of the short bodies must normalize
identically for the P2 method-level index to be seeded; the bench measured 88% on the
dex2jar output of the audit, where the converter rebuilds exactly the catch and switch
methods — the buckets the test counts separately.

## The fingerprint (task 2.1)

`Fingerprinter` reads the immutable `Fingerprint` of one class of the input
(`src/main/java/annotate4j/classfile/manipulator/match/Fingerprint.java`): the
structural facts — the kind from the access flags (`CLASS`/`INTERFACE`/`ANNOTATION`/
`ENUM`), the category of the superclass (`NONE`/`OBJECT`/`INTERNAL`/`EXTERNAL`, the name
is not kept), the number of interfaces and the counters of fields, methods and
constructors — and the multiset of the local tokens `S`, `N`, `C`, `F`, `D`, `V` of the
plan section 4.3. The normalization of every token is tabled in
[the function document](../functions/07-known-class-match.md); the decisions behind it:

- **Operands come out of `code[]`, not out of an instruction model.** The offsets the
  `InstructionWalker` of the model gives are the only reading of the method bodies — the
  match package imports no `annotate4j.classfile.structure.operation`, and the guard
  `MatchArchitectureTest` fails the build that breaks the rule. A fingerprint and a walk
  of the same bytes therefore cannot disagree silently.
- **A token never spells an internal name.** External is a class that is not in the
  input; `C` and `F` tokens name external classes and members only, `D` and `V` tokens
  spell shapes (`L*;` for every class type, through the `Descriptors` of the model).
  This is what makes the local fingerprint survive a renaming: `FingerprintRenamerTest`
  renames a class of the compiled fixture through `Renamer` and checks the fingerprint of
  the renamed class and of its user unchanged, token for token.
- **Integer constants by value, fractional by bits.** `N:i:` holds the value (an
  `iconst`/`bipush`/`sipush`/`lconst` operand or a `CONSTANT_Integer_info`/`_Long_info`
  constant), `N:f:` and `N:d:` hold the raw bits of `CONSTANT_Float_info` and
  `CONSTANT_Double_info` — the value a `float`/`double` literal survives, the decimal
  text does not. A constant no token names — a `CONSTANT_MethodType_info`,
  `CONSTANT_MethodHandle_info` or a dynamic constant — is skipped: the plan keeps
  `invokedynamic` out of the first version, and the classfile output of the fixture
  pipeline does not desugar lambdas (recorded under the fixtures above).
- **A `D` token keeps a name only when nothing may rename it.** `<init>` and
  `<clinit>` always; a platform name — the constructor parameter `Fingerprinter(Set)` of
  the names the platform jar holds (the task 2.2 reads the set from `--platform`) — when
  given. Without a platform every other method is its descriptor shape alone
  (`D:(L*;)L*;`), because the name an obfuscator may have renamed carries no evidence.

### Why the counters are not proof

The counters survive a renaming — renaming changes names, not the number of members —
but they survive every other class of the same shape too. The plan section 3.3 splits
what survives obfuscation into what *identifies* (the string and numeric constants, the
member shapes, the external names — the tokens above) and what merely *narrows*: two
classes with the same counters are the norm in a library (the fixture `Circle` and `Rect`
are built exactly alike on purpose). A counter mismatch is a hard veto — the candidate
of the base cannot be this class — but a match of the counters proves nothing, so the
matcher (stage 3) uses them as the compatibility filter of the plan section 4.5 and never
as score evidence.

### The policy of an incomplete `code[]`

A `code[]` array the `InstructionWalker` cannot decode to its end — an undefined opcode,
an instruction that runs past the array — stops the tokens at
`Walk.getProblemOffset()`: the instructions before the problem stand, the rest are not
guessed. The fingerprint adds one `IncompleteCode` fact per method with the member it
happened in, the offset and the text of `Walk.getProblem()`, and `fullyDecoded()` says
`false`. The fact is part of the fingerprint's equality, so a comparison cannot hide it,
and the report of the run carries it — the read was cut short and says so, instead of
silently truncating the class to a shorter token list. `FingerprinterTest` builds such a
method by hand (an undefined opcode after an `iconst_1`) and pins the tokens before the
problem, the offset and the problem text.

On the fixture the fingerprints compare through `Map<String, Fingerprint>` keyed by the
binary name; the equality of `Fingerprint` covers the facts, every token and every
incomplete-read fact, which is what the renaming invariant above asserts.

## The platform jar, its names and its projection (task 2.2)

`--platform` names the platform jar of the run — `android.jar` for the bench. Two
readings of the jar share one rule: **the class file speaks for itself** — every class is
read through the class space of the project
(`ClassSpace.load` / `ClassFileEntry.classFile()`, the same models the renaming edits),
and no class of the jar is loaded into the running machine. A jar the model cannot read
is a platform without classes: every query answers empty, nothing throws.

### The set of the overridable names

`PlatformNames.of(platformJar)`
(`src/main/java/annotate4j/classfile/manipulator/match/PlatformNames.java`) reads every
class file of the jar once, in the order the jar holds it, and keeps the plain name of
every `method_info` whose `access_flags` carry neither `ACC_STATIC` nor `ACC_PRIVATE`.
These are the names the platform pins: a class of the application may override,
inherit or implement such a method, and the renaming of the name in the application
would break the override — so the fingerprint must not treat a `D` token of that name as
renameable evidence. The set is sorted and parameterizes
`Fingerprinter(Set<String> platformNames)`; without a platform it is empty, and the `D`
token keeps only the initializers, which the set never holds: nothing overrides an
initializer, and the `D` rule of task 2.1 keeps `<init>` and `<clinit>` by its own
clause.

### The projection the renaming reads

`PlatformJarExternalDeclarationProvider`
(`src/main/java/annotate4j/classfile/manipulator/link/PlatformJarExternalDeclarationProvider.java`)
projects a class of the jar into the `ExternalClass`/`ExternalMember` model of the
linkage package: the `access_flags` of the class file, the superclass of
`super_class` — none for an interface, as the provider of the machine spells it —, the
direct interfaces, and every declared field, method and constructor with the flags of
the class file. A method of `java/lang/invoke/MethodHandle` or
`java/lang/invoke/VarHandle` whose descriptor names exactly one parameter of
`Object[]` and whose flags carry `ACC_NATIVE` and `ACC_VARARGS` is marked signature
polymorphic (the JVM specification, section 2.9.3) — by the bytes of the jar itself, so
a jar that ships the two classes under its own major version projects the same answers
the reflection-based provider gives for the classes of the machine. An array type is
unknown here — no jar holds one; the fallback serves it.

### The composite and its boundaries

`CompositeExternalDeclarationProvider`
(`src/main/java/annotate4j/classfile/manipulator/link/CompositeExternalDeclarationProvider.java`)
holds the jar provider and `ExternalDeclarationProvider.platform()` behind it, asked in
this order, with one cache over both sources: a binary name is resolved once, and the
answer — the projection of the jar, the projection of the machine, or the empty one — is
kept, so two queries of one name give one answer and the run is deterministic. The
boundary is the plan's own: **android.jar does not replace the platform of the machine.**
The jar stands in front of it — the classes of the JDK stay known with `--platform`
given (an Android-only provider would make every one of them unknown), and the classes
of the jar are known only with the jar, since the machine does not load them. The
composite is what the tests hand to `new Renamer(space, options, externals)`:
`PlatformRenamerTest` renames a method of a class that extends the android `View` of the
synthetic fixture jar — with the composite the report holds no problem of an unknown
external declaration, with `ExternalDeclarationProvider.none()` the same rename names
the ancestor unknown (`W-EXTERNAL-UNKNOWN`: a warning by default, an error under
`strictExternal(true)`); a class rename under the composite applies and keeps every
android reference. The wiring of the provider into the handler and the matcher —
stage 3; the summary of the run already names the platform with its
`platform: <path>` line.

## The relational indexes and the anchor resolver (task 2.3)

The matcher of stage 3 binds anchors — classes of the input whose original name is
known — and then every relational fact to or from an anchor becomes speakable: the
token spells the original name, which the candidate of the base spells too. Stage 2
builds the machinery the passes walk; nothing in it decides a verdict.

### Why the internal names stay out of the fingerprint

A relational index needs names the tokens never spell: the superclass of the input a
fingerprint holds only as a category, the member reference to an internal owner stands
in no `F` token, the class a `new` of the input creates names no `C` token. Storing
those names in the `Fingerprint` would break the renaming invariant the plan pins —
`FingerprintRenamerTest` checks that a renaming of the input changes no local
fingerprint — so the internal facts live in a parallel read instead:
`Fingerprinter.relations(ClassFile, Set<String> inputNames)` returns a
`ClassRelations` with the internal superclass and interfaces (the superclass first, the
interfaces in their order), the references the five creating and casting opcodes make to
the classes of the input (the component class of `anewarray`; the array class of
`multianewarray` is no member name of the input, so the `C` token spells it and the
index reads it there), and the member references whose owner is a class of the input,
in the instruction order. The read walks the same `code[]` offsets the tokens come from
and is volatile by design: it describes the input as the class files spell it, never
survives a renaming, and never enters a fingerprint, an equality or a report.

### The three indexes

`MatchIndexes.of(Map<String, Fingerprint>, Map<String, ClassRelations>)` builds:

- **owner → referencers** — from the `F` tokens (external owners) and the relational
  reads (the owners of the input); every referencing class stands, the constructor call
  of a `new` included, for `invokespecial` of `<init>` is a member reference like any
  other;
- **class → creators and casters** — the kinds of the `C` tokens
  (`Fingerprint.classSources()`, new with task 2.3: the token → the kinds that produced
  it, `new`/`anewarray`/`multianewarray`/`checkcast`/`instanceof`/`ldc`/`super`/
  `interface`/`exceptions`) for the external classes, the class references of the
  relational reads for the classes of the input; the creating kinds and the casting
  kinds land in different lists of one class, which is what separates `new` from
  `checkcast`/`instanceof` and feeds the `BC` tokens;
- **supertype → subtypes** — the internal superclasses and interfaces; both sides of the
  relation are restorable, the subtypes of an interface and the supertypes of an
  implementation alike.

Every set is sorted at the build and frozen; two runs over one input answer the same
way.

### The resolver and its tokens

`AnchorResolver` takes the anchors as a parameter — the map from the obfuscated binary
name to the original binary name; stage 3 binds them from the base (pass 0) and from the
previous passes, the tests build them explicitly. For one class of the input it gives,
sorted and repeated as the references are:

- `F:<original>.<member>:<shape>` — the references of the class to the members of an
  anchor (the plan section 4.3, the second `F` row); the member name stands only when
  the platform pins it — the same `PlatformNames` set the `D` tokens read — and the
  descriptor comes out as the shape, so the token is `F:<original>:<shape>` when the
  name is dropped;
- `BC:<original>` — the class creates, arrays or casts an anchor, one token per
  reference;
- `SUB:<original>` — the class extends an anchor or implements it;
- `B:<original>.<member>:<shape>` — the back-link: what an anchor does with this class.
  The index «owner → referencers» names the anchors that touch the members of the
  class, the relational read of the anchor holds the references themselves, and the
  token spells the anchor source with the member of this class it uses. This is the
  direction the forward tokens cannot cover: the class that is being matched is no
  anchor, so its own name is not spellable yet — the anchor's name is.

`BC` and `SUB` stand on the referencing class and spell the anchor it references; `B`
stands on the referenced class and spells the anchor that references it. All of them
carry the original name of the anchor source, and none spells the name of the input —
the invariant the local tokens hold extends to the relational ones. Without anchors the
resolver gives nothing: the empty map is the state of every pass before the first one is
bound, and a class outside the input holds no relational tokens at all. The weights
`ln(N/df)` and the passes that consume the tokens — stage 3.

## The fixture survival shares (task 2.4)

`FingerprintSurvivalTest`
(`src/test/java-r8/annotate4j/classfile/manipulator/match/FingerprintSurvivalTest.java`,
the `r8-fixtures` group) measures the control shares of the plan section 3.3 on the
fixture of stage 1, no bench dataset needed. The protocol of the stage file, in the
test's own words: the sources are compiled without R8 for the source side, obfuscated by
the pinned R8 for the output side (`R8Fixtures.obfuscate`); the pairs come out of the
class lines of the mapping (`MappingFile.parse`, one original per class line — the kept
and the pure classes; the classes the optimization removed have no pair and leave the
denominators); both sides are fingerprinted; the weight of a token is its multiplicity
bounded by three; for every type `S`, `N`, `C`, `F` and `V` the test counts «сохранилось»
(the share of the source weight the output still holds) and «объяснено» (the share of
the output weight the source explains) and averages over the pairs where the type
stands, the full and the zero shares as counters of their own.

The measured table of the first run (2026-12-13, R8 9.6.0-alpha09, 11 pairs on the
renaming profile, 6 on the optimized one), published by the test on stdout and pinned
afterwards with the ±5 percentage point tolerance of the stage file:

| type | (a) `RENAME_ONLY` survived | (a) explained | (v) `OPTIMIZE` survived | (v) explained |
|---|---|---|---|---|
| `S` | 1.000 | 1.000 | 0.533 | 0.410 |
| `N` | 1.000 | 1.000 | 0.250 | 0.250 |
| `C` | 1.000 | 1.000 | 0.875 | 0.917 |
| `F` | 0.896 | 0.938 | 0.485 | 0.474 |
| `V` | 1.000 | 1.000 | 0.000 | 0.000 |

Three facts the measurement recorded, none of them assigned in advance:

- **The renaming profile holds everything but the string-concatenation idioms.** R8
  canonicalizes `new StringBuilder()` plus `append(String)` into
  `new StringBuilder(String)` even under `-dontoptimize`, which moves the weight
  between `F` tokens (`StringBuilder.<init>:()V` out, `<init>:(Ljava/lang/String;)V`
  in) and keeps `F` at 0.896/0.938 while `S`, `N`, `C` and `V` hold their whole weight.
  The direction of the plan section 3.3 — «объяснено» ≥ «сохранилось» for every type —
  holds on this profile, per pair the output totals never exceed the source ones.
- **The optimized profile loses every share, and inverts the direction.** The inlining
  moves the code of the removed classes (`Greeters`, `Strings`) into the surviving
  ones, so a surviving pair holds output strings its own source never had — for `S`
  and `F` «объяснено» falls below «сохранилось» — and the removed pairs take their
  weight out of the averages entirely (`V` is 0 on both sides: the fields of the
  surviving `Circle` and `Rect` are folded into constants and removed). The test pins
  the lower shares for every type, never a threshold.
- **The fixture is small and the profile (a) is the control one.** Eleven classes, two
  keep rules, no dex converter: the shares say what the *fixture* tolerates, not what
  the bench dataset of 3.3 measures — the bench numbers (the kept/merged/synthesized
  distribution, the real library code, the dex2jar round trip) live in the plan
  section 3.3, and this table is the fixture-side sanity line under the same protocol.
  The test reprints the table on every run, so a fixture or R8 change that moves the
  shares beyond the pins fails loudly instead of silently.

## The known base and its index (task 3.1)

`KnownIndex`
(`src/main/java/annotate4j/classfile/manipulator/match/KnownIndex.java`) is the typed
base the matcher of stage 3 ranks against: every class of every known library and of the
application itself, read once, fingerprinted, and indexed by token.

### Reading without the class space

The base is never read through `ClassSpace.load`: the class space forbids two classes
with one binary name (`ClassSpaceException`), while a repeat of a name between the
versions of the base is the norm the index exists for — one library often stands in the
base in several versions, and each version explains a class of the input in its own way.
So every artifact gets its own walk over the raw entries, in the match package: a jar or
a zip through `JarFile`, a directory through a sorted `Files.walk` (the jars, zips,
`.aar` files and loose `.class` files it holds), an `.aar` through its `classes.jar`, a
single `.class` file as an artifact of one class. Each entry is parsed once by the
`EntrySizeSupportLoader` of the model — one reading per artifact, the prototype's own
pattern — and the binary name comes out of `this_class` of the model, never out of the
path the entry sits under: the application jar of the bench keeps its classes under
`.../classes/` path prefixes a path-read name would carry into the base. A module
descriptor (`ACC_MODULE`) is no class of the base and is skipped. The parsed models live
only for the build — each is dropped as soon as its fingerprint stands — so the build
never holds two copies of the base.

### The typed sources and the variants

`Builder.addLibrary(path)` adds a LIBRARY source (the CLI reads it from `--known`),
`Builder.addApplication(path)` an APP one (`--known-app`); the sources are read in the
order they were added. For every binary name the index keeps the **list** of its
variants — one variant per physical class file per artifact — each with its kind, its
origin (the artifact file name), its multi-release version (`0` for a base file, `N` for
a `META-INF/versions/N` entry, which is a variant of its own) and its
`Fingerprint`. `variants(name)` gives the list, `names()` every name, `variantCount()`
is the `N` of the weights. The fingerprints are read over the whole set of the names of
the base — a class is external to a base fingerprint only when no variant of the base
holds it — and the builder takes the fingerprinter as a parameter
(`Builder.fingerprinter`), so the platform names of task 2.2 shape the `D` tokens of the
base the same way they shape the tokens of the input.

### The diagnostics, never exceptions

The build explains what it met instead of failing or passing silently:

- `W-KNOWN-KIND-CONFLICT` — one binary name stands in both a LIBRARY and an APP source.
  The count is `kindConflicts()`, the sorted names `kindConflictNames()`, both variants
  stay in their kinds;
- `W-KNOWN-DUPLICATE-CLASS` — one artifact holds the same binary name twice (the
  artifact was handed over twice, or carries foreign classes); both physical reads stay;
- `W-KNOWN-AAR-NO-CLASSES` — an `.aar` without `classes.jar`; the base reads nothing
  from it;
- `W-KNOWN-UNREADABLE-ENTRY` — a class file the model cannot parse; the entry is
  skipped, the rest of the artifact stands.

All of them are `Diagnostic`s of the index (`diagnostics()`), none throws: a base that
cannot be read in full is still a base, and the report says what was missed.

### The document frequencies, the weights and the postings

`df` of a token is the number of the **variants** whose fingerprint holds it; the weight
of a token is `ln(N / df)` over the whole base, with the explicit `df = 0` policy: a
token the base never holds is weighed with `df` as one — `ln(N / max(1, df))`, the
weight of the rarest evidence is `ln(N)` — never with a silent `Infinity`. The evidence
weight of a variant (`KnownVariant.weight()`) sums the weights of its distinct tokens
with the multiplicity capped at `CAP` 3 — the same cap the survival shares of task 2.4
and the matcher of 3.2 count with. The parameters are the appendix B table:
`DF_MAX` 3000, `RARE_DF` 20, `CAP` 3, the `df = 0` policy spelled out. The postings
(`postings(token)`) hold every variant whose fingerprint holds the token, sorted by
name, origin, version and read order; they exist only for the tokens with `df` at most
`DF_MAX` 3000 — on the bench dataset the widest token, `C:java/lang/Object`, stands in
12220 variants and names no candidates — and a token with `df` at most `RARE_DF` 20 is
rare (`rare(token)`), the mark the matcher counts its `minRare` by.

### The boundaries

No index file is built: the base is assembled at every run (the plan decision D10 is a
P2) — on the bench dataset the whole build, the 104 library jars and the application jar
(17536 variants, one per name; the 16 `module-info.class` files of the library jars are
skipped) reads and fingerprints in about a minute. The build is deterministic: the
sources in the order they were added, the walk of a directory sorted, every posting
sorted. The base does not have to be complete: a class of the input no variant of the
base holds leaves no posting and no name, and its match stays `UNKNOWN` — the safe
outcome the plan names.

## The matcher, pass 1 (task 3.2)

`Matcher`
(`src/main/java/annotate4j/classfile/manipulator/match/Matcher.java`) turns the base and
the fingerprints of the input into one `MatchResult` — a `ClassMatch` per class, the map
of the anchors, and the `MatchOptions` the run kept. The pass 1 works over the local
tokens of the fingerprints only; the relational passes 2..K with the anchored tokens,
the `ContributorRules` and the weakened wave are the stage 4 — `passes` stays 1 in the
options and the wave D20 is off.

### Pass 0: the anchors

A class of the input whose binary name the base holds has kept its name: with
`usePreservedNames` (default true) it becomes an anchor — the verdict carries its own
name, the kind answers the variants of the name in the base, APP when any variant of
the name stands in an APP source (a name in both kinds answers APP, the convention the
truth model of the stage 1 fixed), and the stats cell stays empty: the verdict came
from the name, not from evidence, so no decision numbers exist for it. The anchors are
also the map `obf → original` the `AnchorResolver` of the stage 4 takes; here the two
names are equal. With `usePreservedNames` false the pass 0 binds nothing and the same
class goes through the pass 1 like every other — the debug run of the plan, whose
release verdict must not change.

### The evidence, the candidates, the score

The evidence of a class is the multiset of its local tokens: every distinct token
counted with the multiplicity capped at `CAP` 3 and weighed by `ln(N/df)` of the base —
the same cap and the same weights the variant weights of the index count. The
candidates are the union of the postings of its tokens. For one candidate:

- **R, the recall** — the share of the evidence the candidate explains: the matched
  weight over the whole evidence weight, every matched token counted with the
  *input-side* multiplicity capped at 3;
- **P, the precision** — the share of the candidate the evidence explains: the matched
  weight over the weight of the variant, every matched token counted with the
  *candidate-side* multiplicity capped at 3 (the variant weight the index precomputed);
- **score = R × P^beta**, `beta` 0.50 — the ranking key.

The ranking sorts by score, then R, then P, then the binary name — and for the variants
of one name by origin, version and read order, the order `KnownVariant.compareTo`
carries. The plan spells the tie-break as score → R → P → binary name; the variant
order behind the name is this design's completion, needed because one name may stand in
the base in several versions.

### The compatibility filter

The filter is a veto, never a proof: the kinds match (class, interface, annotation,
enum), the input holds at most one method and two fields more than the candidate and
not more interfaces, the superclass stays in its category — and, when external, is the
same class, read from the `C` token whose source is `super` — and the external
interfaces of the input (the `C` tokens with the source `interface`) stand in the
candidate. The `abstract` and `final` flags stay out (the optimizer both drops and
gains them), and the constructor count stays out too: the plan's filter list does not
name it, and `methodCount` includes the constructors already. The veto reads the
structural facts of `Fingerprint` only — counters cannot prove anything (the plan
section 3.3), they can only argue a shape away.

**The chosen reading of the veto.** The plan drops the incompatible candidates at step
3 and the codes table says «the best candidate is incompatible». The implementation
follows the task text — *the incompatible best candidate is no victory*: when the
best-scoring candidate fails the filter, the class takes `M-STRUCTURE` and no verdict,
even if a compatible candidate stands behind it. A lower candidate that argues against
a better explanation is not trusted. When the best candidate is compatible, the
incompatible ones behind it simply leave the ranking, the band and the gap.

### The decision rules

One fixed cascade, the first fired rule names the outcome — the order of the table of
the plan section 4.5:

| order | rule | code | safe default |
|---|---|---|---|
| 1 | evidence weight | `M-WEAK-EVIDENCE` | ≥ 5 |
| 2 | candidates exist | `M-NO-CANDIDATE` | the postings name at least one variant |
| 3 | the best is compatible | `M-STRUCTURE` | the filter above |
| 4 | recall of the winner | `M-RECALL` | ≥ 0.60 (0.50 — experimental, not the default) |
| 5 | precision of the winner | `M-PRECISION` | ≥ 0.00 — off; 0.05 is the stricter parameter |
| 6 | rare matches | `M-RARE` | ≥ 2, distinct matched tokens with `df` ≤ `RARE_DF` 20 |
| 7 | gap | `M-AMBIGUOUS` | the next candidate trails by ≥ 0.15 |
| 8 | one kind in the band | `M-TWO-KINDS` | the alternatives agree in LIBRARY/APP |
| 9 | one name out of the band | `M-NAME-AMBIGUOUS` | one package, ≤ `maxAlt` 8 |

`M-PRECISION` is this design's name for the precision rule: the codes table of the plan
section 4.6 gives it no code, and a fired rule must name itself in the report. With the
safe default `minP` 0.00 the rule never fires.

**The chosen readings of the band and of the gap.** The alternatives are the compatible
candidates whose recall falls within `altR` 0.03 of the recall of the *winner* — the
winner is the score-best candidate, and the band is a band over R, never over score, as
the plan says; building the band around the winner's own recall keeps the winner inside
it, which a band around the maximal R would not guarantee. The gap rule weighs the
score of the winner against the score of the first compatible candidate outside the
band: the ranking metric is the score, the band deviates from it deliberately, and the
incompatible candidates are no explanations to trail behind. Both readings are the
conventions of this implementation, chosen where the plan text allows two; the
prototype numbers of the stage 3.4 compare against them.

The verdict of a decided class is the kind of the winner's name — APP when any variant
of the name stands in an APP source. The name list comes out of the band only when all
its names share one package and fit in `maxAlt`; otherwise the verdict stands and the
name does not (`M-NAME-AMBIGUOUS`). The list of alternatives — the distinct names of
the band, in the ranking order — stays on the result either way: the report of the
decision D7 needs it even where the name is withheld.

### First the twins, then the uniqueness

The classes with equal fingerprints — equal facts, equal tokens, therefore equal
candidates, equal scores and one band of alternatives — form a **twin group** (the
decision D7) before the rule «one source — one class of the input» speaks. The chosen
key is the equality of the fingerprints: the task text says «equal fingerprints», the
stage file says «the same set of indistinguishable alternatives», and the first implies
the second — equal fingerprints cannot give different bands. Two classes with one band
but different fingerprints are *not* twins: they are distinguishable, and the
uniqueness rule is exactly what resolves them. Inside a group the true name is not
given out: the members keep the verdict and the list of alternatives, carry the code
`M-NAME-AMBIGUOUS` (a verdict without a name — the codes table has no twin code of its
own) and a twin group number; the suffix `$$twin<N>` is the stage 5.

Then the uniqueness. Every awarded name is claimed by its class, every twin group
claims the winners of its members, and every anchor claims its own name — the anchor
holds it with the highest claim there is. A name held by an anchor or by a twin group
is out of reach for a singleton: the singleton keeps the verdict and the numbers, loses
the names and takes `M-TAKEN`. Among the singletons the best score keeps the name —
score → R → P, and, where the plan's «binary name» cannot split the claimants because
they claim one and the same name, the name of the claimant itself — and the rest take
`M-TAKEN`: the verdict and the numbers stay, the names do not. The stage test pins the
shape: two indistinguishable classes stay both without a name and without `M-TAKEN`,
and a third, distinguishable class claiming their name loses it.

### What the stage 4 adds

The anchors of the pass 0 become the map of the `AnchorResolver`; the anchored `F`,
`B`, `BC` and `SUB` tokens, the passes 2..K with the stop condition, the full verdicts
as the anchors of the next pass, `ContributorRules`, `MIXED` and `LIKELY_LIBRARY`, and
the codes `M-PARTIAL`/`M-WEAK-METHOD`/`M-PRIMARY-UNKNOWN` belong to the stage 4. The
`passes` parameter of `MatchOptions` stays 1 here.

## The report and the problems (task 3.3)

`MatchReport` (`src/main/java/annotate4j/classfile/manipulator/match/MatchReport.java`)
turns the `MatchResult` of the matcher into the two forms of output the plan section
4.6 names, and `MatchProblem`
(`src/main/java/annotate4j/classfile/manipulator/match/MatchProblem.java`) carries the
reason of every fired rule. The skeleton code `M-NOT-BUILT` of the stage 1 is gone: a
class of the input is unknown because a rule of the plan says so, and the rule is named.

### The columns of the TSV

The eight columns are the ones the evaluation of the stage 1 reads, and their contents
follow the plan of 4.6 with three readings the implementation fixes:

- **`kind`** is `full` exactly when the verdict carries awarded names — the evaluator
  counts the primary names over the `full` rows only — and `verdict` otherwise, the
  skeleton's own usage;
- **`names`** holds the awarded names, and, when no name is awarded, the alternatives
  of the band: the plan says the list of alternatives stays in the report even for the
  twins of the decision D7 and for the names the uniqueness took away, and the TSV has
  no second column for it. The evaluator reads the cell for its source-set metrics the
  same way, so a prediction of alternatives behaves like a prediction of names;
- **`stats`** holds the numbers in the `R/P/rare/alts` shape — except where there are
  none. The rules that stop before a winner (`M-WEAK-EVIDENCE`, `M-NO-CANDIDATE`,
  `M-STRUCTURE`) score nothing: their cell spells the code alone. A rule that fired
  after a winner keeps both, the code and the numbers
  (`M-RECALL 0,50/1,00/1/0`): the census of the blockers reads the reason of every
  class and its numbers from one row, and the evaluator of the stage 1 parses the cell
  it knows how to parse — the `full` rows carry numbers only, as before. An anchor
  keeps its empty cell.

The rows go out in the sorted order of the names, one newline at the end — two runs of
one command line write byte-identical reports, which the fixtures pin and the bench
run confirms.

### The truth columns

`category`, `truth_verdict` and `truth` fill only when the run was given a mapping:
without one they stay empty, an ordinary run reports the match and not the truth. The
category is the 1–4 of the plan derived from the same facts `MappingFile.category`
reads — synthesized 4, several class lines 3, one class line equal to the class itself
1, otherwise 2 — over the truth, so a class the truth says nothing credible about
keeps the cells empty even with a mapping given. `truth_verdict` is the provenance
kind the truth names (`LIBRARY`/`APP`/`VENDORED`), `truth` the contributors — the
class-line originals together with the owners of the member lines — sorted, in
brackets.

### The problems, without an error

Every fired rule gives one `MatchProblem(code, severity, message, location)` by the
model of `rename.RenameProblem`, with two levels and no `ERROR`: the matching never
refuses to work, it explains why a class is unknown or keeps no name. The plain
reasons — the base does not hold the class (`M-NO-CANDIDATE`), the evidence is too
light, a threshold held the winner back (`M-RECALL`, `M-RARE`), the name is not given
out (`M-NAME-AMBIGUOUS`, `M-TAKEN`) — inform; the contested outcomes warn (`M-STRUCTURE`
—the best explanation argues about the shape — `M-PRECISION`, the winner shows almost
nothing of its own, `M-AMBIGUOUS`, two candidates nearly tie, `M-TWO-KINDS`, the band
argues about the kind). The messages spell the numbers of the decision against the
thresholds of the run; the location is the class of the input the problem is about —
the binary name in the slash form, the same cell the TSV spells in `obf` — the
deeper addresses of the validator format come with the method-level evidence of a
later stage. The report hands the records out per class and over all classes, so the
census of the blockers can join them with the truth by the name.

### The handler, end to end

`KnownMatch` assembles the run in one order: the `--rule` string parses first — an
unknown key or a value that does not parse is a wrong command line, exit 2, nothing
read; the platform names come from `--platform` and shape the one `Fingerprinter` both
sides are read with; the base is built by `KnownIndex.Builder` from the `--known` and
`--known-app` sources; the input is loaded through a `ClassSpace` per artifact — the
base entry of every node, the module descriptors left out, one binary name per class,
since a repeat inside an input is an error unlike in the base — and fingerprinted over
the whole set of the names of the input; the `Matcher` runs; the truth is built only
when a mapping was given; `MatchReport` writes the TSV and hands the summary its
counters. The summary lists the inputs, the base with its diagnostics count when there
are any, the platform, the effective options serialized in the `rules:` line, the
verdict counters, the reason counters with the counts descending and the codes
breaking the ties, the anchors and the twin groups, the report path — then, with
`--expect-mapping`, the metrics of the evaluation against the same gates as before
(false `LIBRARY` on application truth over 1%, any wrong-kind name — exit 1), and the
`RESULT:` line. On the bench stand the whole run — the base of 17 536 variants, the
input of 3 969 classes, the match and the evaluation — finishes in about a minute and
a half, the build of the base taking most of it; the report of two runs over one
command line is byte-identical.

## The acceptance of the stage 3 (task 3.4)

The numbers of this section were measured 2026-12-13 on the dataset manifest of the
plan decision D26 (`fresh-2026-12-12`, the command lines in
[functions/07](../functions/07-known-class-match.md)) and on the fixture of the stage 1
under the pinned R8 9.6.0-alpha09; both acceptance tests publish them on every run and
pin them, the hard gates fall on a violation and are never softened. The evaluation
reads every report under the truth model of this repository — the class-line truth over
3 969 credible classes (3 332 LIBRARY, 573 APP, 64 VENDORED).

### The fixtures, three profiles

The fixture application is compiled once without R8; that jar is the application base
(`--known-app`), the obfuscated jar of every profile is the input, and the run evaluates
itself against the mapping of the same run (`--expect-mapping`) over the safe defaults.
The hard gates of the plan section 6 hold on every profile: no false `LIBRARY` on the
application truth (the whole base is one application source, and every decided class
carries an APP verdict), no wrong-kind name, and the primary names hold the 97% of the
plan on all three profiles:

| profile | credible | decided APP | false LIBRARY | wrong other-kind | full rows | exact primary | exit |
|---|---:|---:|---:|---:|---:|---:|---:|
| (a) `RENAME_ONLY` | 11 | 10 (90.9%) | 0 | 0 | 10 | 10 (100%) | 0 |
| (b) `SHRINK_ONLY` | 10 | 9 (90.0%) | 0 | 0 | 9 | 9 (100%) | 0 |
| (v) `OPTIMIZE` | 6 | 3 (50.0%) | 0 | 0 | 3 | 3 (100%) | 0 |

The classes left out stay `UNKNOWN` with `M-WEAK-EVIDENCE` — one per profile of (a) and
(b), three on (v): the evidence minimum of the safe default holds them back, nothing is
misnamed. Two classes of the fixture (the entry point and the kept interface) are the
pass 0 anchors of every profile. The optimized profile decides half of its classes and
keeps the accuracy of the names it awards: the inlined and merged classes carry evidence
their own sources cannot explain under one pass of local tokens, so the share falls —
the measured fact this profile is read for, and the criterion 6.1 stays where the plan
puts it, on the release bench stand. The two runs of the renaming profile write
byte-identical reports.

### The dataset, with the application base and without

The real `KnownMatch` runs end to end over the dataset: 104 library jars as `--known`,
`app-classes.jar` as `--known-app`, `obf-release.jar` of 3 969 classes as the input, the
mapping of the dataset given for `--expect-mapping`, the safe defaults (D14: `minR`
0.60, no wave2, one pass). The libonly run repeats it without `--known-app`:

| run | LIBRARY recall | false LIBRARY on APP | wrong other-kind | full / exact primary | anchors | verdicts |
|---|---|---|---|---|---|---|
| with the APP base | 563 of 3 332 (16.8%) | **1 of 573 (0.1%)** | **0** | 544 / 532 (97.7%) | 120 | LIBRARY 564, APP 115, UNKNOWN 3 290 |
| libonly | 563 of 3 332 (16.8%) | 2 of 573 (0.3%) | 0 | 434 / 423 (97.4%) | 53 | LIBRARY 565, APP 0, UNKNOWN 3 404 |

The confusion of the full run under the truth model: LIBRARY truth 2 769 `UNKNOWN` and
563 `LIBRARY`; APP truth 521 `UNKNOWN`, 51 `APP` and 1 false `LIBRARY`; the 64 vendored
classes all take `APP` — they stand in the application base (the typed sources of D25)
and their preserved names make them pass 0 anchors. That is the difference from the
prototype numbers of the fresh checks, where 62 vendored classes took `LIBRARY`: the
prototype's `isApp` heuristic missed the dotted `com.k2fsa.` names (its finding 6),
while the typed base assigns the kind the provenance gives. Both runs pass the hard
gates — false `LIBRARY` on the application truth far below 1%, wrong-kind names none —
and the libonly direction holds: without the APP base the false verdicts grow (2 against
1), the vendored classes lose their verdicts entirely (their names stand in no source of
the libonly base), and the anchors fall from 120 to 53.

Two readings of the recall number, both documented rather than explained away:

1. **16.8% is the pass 1 boundary of the stage.** The prototype of the plan measured the
   same growth path on the same kind of input: 17.3% after the pass of local tokens,
   26.1% after the relational passes (the plan section «Итерация 4»). The relational
   passes with anchors are stage 4; the goal of 6.1 («не ниже 25% для безопасного
   baseline») belongs to the release profile with the full matcher, and the stage 4
   acceptance reads this number as its baseline.
2. **Against the fresh checks by false, the comparable profile is `safe-strict`**, the
   plain audit thresholds without the candidate options: it measured 1 false (0.20%)
   where this run measures 1 (0.1%) — not worse. The `safe-r60` row of the fresh checks
   (0 false, recall 28.9% under the member-gated evaluator) carried `tokFieldShape=1;
   passes=6` — six passes and a field-shape token the stage 3 does not implement; its
   numbers are the target of the stages 4–5, published as evidence, not as acceptance.

The whole full run — the base of 17 536 variants, the input of 3 969 classes, the match
and the self-evaluation — takes about two minutes on the development machine (measured
2:06 wall clock, the base build taking most of it); the libonly run is a little lighter
(16 698 variants, 53 anchors). The report of the run is byte-identical across runs and
across sessions: the acceptance test re-writes it twice per invocation and compares the
bytes, and the file matched the report of the stage 3.3 verification byte for byte.

*Last updated: 2026-12-13*
