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
tokens of the fingerprints only; the relational passes 2..K that the stage 4 added live
in the same class behind the second `match(...)` signature —
[the section of the task 4.1](#the-relational-passes-21k-task-41) below — and the
`ContributorRules` and the weakened wave are still to come. The local baseline that
`match(Map)` answers is the pass 0 plus exactly one pass, the shape the stage 3 pinned.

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

### The relational passes 2..K (task 4.1)

The stage 4 turned the plan section 4.5 into code: the evidence of a class without a
verdict is its local tokens **plus** the relational tokens the anchors bound so far
spell, and after every pass the full verdicts with an awarded name become the anchors of
the next pass. The handler calls the second signature,
`match(input, inputIndexes, baseIndexes, anchors)` — the relational indexes of the
input, the relational indexes of the base and the anchor map in the
`obfuscated → original` shape the `AnchorResolver` takes; the anchor map the caller
passes is what the run starts from, the pass 0 adds the preserved names on top of it.
The one-argument `match(Map)` stays the local baseline of the stage 3: the pass 0 and
one pass, no relational reads — the form the tests of the stage 3 pin byte for byte.

**Both sides of the base.** The relational reads are taken for the base as well as for
the input, because the tokens compare in both directions:

- **the input** — `KnownMatch` reads `Fingerprinter.relations` beside every fingerprint
  over the same universe and builds `MatchIndexes.of(prints, relations)`; the matcher
  resolves the tokens of every undecided class through the `AnchorResolver` with the
  anchors bound so far (the pass 0 anchors and every full verdict the previous passes
  named), so the `F`/`BC`/`SUB` tokens carry the *original* name of the anchor source;
- **the base** — `KnownIndex` reads the relations of every variant in the same pass
  that reads the fingerprint (the model is dropped after both stand), merges them per
  binary name into the name-level `MatchIndexes` (empty fingerprints, relations only —
  the `F`-token owners of the base are external and can be no anchor), and spells the
  relational tokens of every variant through the `AnchorResolver` with the **identity
  map** of the base: the name of every base class stands for itself. The own references
  (`F`/`BC`/`SUB`) come from the read of the variant; the back links (`B`) are
  name-level facts — the merged reads of every variant that references a member of the
  name — so a token names every member of the class that any variant of any referencing
  name touches. The tokens stand on the variants
  (`KnownVariant.relationalTokens()`, `relations()`), with their own weight
  (`relationalWeight()`, `fullWeight()` = local + relational).

**The weights stay one system.** The relational tokens join the same document
frequencies and the same postings as the local ones — they never collide (`BC`/`SUB`/`B`
spell no local shape, and an anchored `F` carries the descriptor shape `L*;` a real
descriptor never is) — so `df` of a relational token is the number of the variants
whose relational read spells it, `N` is the variant count of the whole base, and the
weight is `ln(N/max(1, df))` with the same `df = 0` policy, the same `DF_MAX` 3000
posting cut and the same `RARE_DF` 20 rarity as the local tokens. The multiplicities
follow the local rule exactly: a relational token repeated in one class counts with its
multiplicity capped at `CAP` 3, on the input side into the evidence weight and on the
candidate side into the variant weight. The weights of the local tokens do not move —
`passes=1` reproduces the stage 3 report byte for byte (pinned on a synthetic base).

**The chosen reading of the denominator of P — symmetric.** The plan says «local tokens
plus relational through the current anchors» and leaves the candidate side open (the
reading 4 of the stage file). The implementation extends both sides the same way: from
the pass 2 on, the recall is the matched weight over the whole weight of the input side
(local and relational evidence together) and the precision is the matched weight over
the whole weight of the variant — its `fullWeight()`, the local tokens and the
relational ones together. The shape «matched weight / the whole weight of its own side»
survives on both shares; the alternative — keeping the precomputed local weight of the
variant as the denominator — would let a candidate win on relational tokens it barely
holds and would break the symmetry the two-directional comparison lives on. The
thresholds of the decision cascade, the band over `altR`, the gap over score and the
tie-break do not move.

**The growth of the anchors.** After a pass whose next pass will read the map, every
full verdict with an awarded name — the band shares one package and fits in `maxAlt`,
so the plan calls the primary proven (the reading 1 of the stage file) — becomes an
anchor: obfuscated name → the first element of `names()`. A verdict without a name
(`M-NAME-AMBIGUOUS`, `M-TWO-KINDS`, the fired thresholds), a twin of a group and a
class that lost the uniqueness (`M-TAKEN`) anchor nothing; a verdict-only or, later, a
contributor-only match anchors nothing either. The growth is written into the result:
`MatchResult.anchorsByPass()` carries the size of the map after every pass, and the
summary spells it in the anchors line — `anchors: 5 (pass 0: 1, pass 1: 2, pass 2: 5)`.
The map grows only while a next pass exists: at `passes=1` the run leaves the map where
the pass 0 put it, which keeps the one-pass report identical to the stage 3.

**The names of the anchors are protected.** The uniqueness of every pass claims the
*original* name of every anchor — the pass 0 anchor its own name, a grown anchor the
name it was awarded — and holds it with the highest claim there is against every
claimant of every later pass: a singleton whose winner is an anchor-held name keeps the
verdict and the numbers, loses the name and takes `M-TAKEN`. A decided class keeps its
report row with its numbers; from the pass that named it on it is an anchor and is not
re-decided. The twins are recomputed inside every pass over the classes that pass still
decides — two identical fingerprints decided by the same pass form one group and take
no name and no `M-TAKEN`; a later identical fingerprint meets the anchor claim of the
earlier winner and takes `M-TAKEN`, because the name was already given out — the
growth makes the awards monotonic.

**The stop condition.** The run stops when a pass adds no new full verdict — no new
anchor — or after `passes` passes, whichever comes first. The ceiling is the
`passes` parameter; the anchor record shows how many passes ran. The passes are also
the place where the matcher keeps its cost flat: a class whose relational reads touch
none of the anchors added since its last decision decides identically to that pass —
its decision is reused (the pre-twins state is kept per class), and only the classes
the new anchors can move are decided again. The reuse is a pure optimization: the
rendered report of a run is the same as with every class decided from scratch every
pass, which the tests of the stage pin both ways.

**The default of `passes` is six.** The plan section 4.5 bounds the passes at K ≤ 6
with the stop condition; the appendix B re-runs carried the K ≤ 6 of the prototype into
the safe default («the token V and K ≤ 6 passed the repeated run on two builds: +32
LIBRARY, the false verdicts 1 → 0»), and the `safe-r60` profile of the fresh checks
whose numbers the stage 3 published as its target carried `passes=6`. The default
therefore moved from 1 to 6 in `MatchOptions.DEFAULT_PASSES`; `--rule passes=N` stays
the override, and `passes=1` is the byte-compatible local baseline.

**The relational passes are silent without anchors.** An empty anchor map gives no
relational token anywhere — the resolver answers nothing, the evidence stays local,
the pass repeats the previous one and the stop condition ends the run. `passes=6`
over a base with no material changes no verdict, and `usePreservedNames=false` drops
only the free anchors of the pass 0: the anchors the passes grew stay, and the
relational gains through them happen exactly as with the preserved names on.

The `ContributorRules`, the `MIXED` verdict and the weakened wave `LIKELY_LIBRARY`,
and the codes `M-PARTIAL`/`M-WEAK-METHOD`/`M-PRIMARY-UNKNOWN` are still the tasks
4.2–4.4.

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
`--known-app` sources — the relational reads and the anchored tokens of the variants
are taken in the same run, with the identity map of the base; the input is loaded
through a `ClassSpace` per artifact — the base entry of every node, the module
descriptors left out, one binary name per class, since a repeat inside an input is an
error unlike in the base — and fingerprinted *and* relationally read over the whole set
of the names of the input, the `MatchIndexes` of the input built beside the
fingerprints; the `Matcher` runs its passes over both sides' indexes; the truth is
built only when a mapping was given; `MatchReport` writes the TSV and hands the summary
its counters. The summary lists the inputs, the base with its diagnostics count when
there are any, the platform, the effective options serialized in the `rules:` line, the
verdict counters, the reason counters with the counts descending and the codes
breaking the ties, the anchors with the per-pass growth, the twin groups, the report
path — then, with `--expect-mapping`, the metrics of the evaluation against the same
gates as before (false `LIBRARY` on application truth over 1%, any wrong-kind name —
exit 1), and the `RESULT:` line. On the bench stand the whole run — the base of 17 536
variants, the input of 3 969 classes, the match and the evaluation — finishes in about
a minute and a half, the build of the base taking most of it; the report of two runs
over one command line is byte-identical.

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

## The relational passes and the growth of the anchors (task 4.1)

The stage 4 turned the safe default to `passes` 6 and re-pinned the bench. The numbers
below were measured 2026-12-13 on the same dataset (`fresh-2026-12-12`, the command
lines in [functions/07](../functions/07-known-class-match.md)); the bench test
published them on its first run with the explicit cause «the numbers are not taken
yet» and pins them now — the protocol of the stage, never an assignment.

| run | полнота LIBRARY | ложных LIBRARY на APP | wrong other-kind | full / exact primary | якоря |
|---|---|---|---|---|---|
| stage 4, с APP-базой | **636 из 3 332 (19.0%)** | **1 из 573 (0.1%)** | **0** | 619 / 606 (97.8%) | 704, по проходам 120 → 622 → 694 → 701 → 703 → 704 |
| stage 4, libonly | 637 из 3 332 (19.1%) | 2 из 573 (0.3%) | 0 | — | 581, по проходам 53 → 506 → 572 → 578 → 580 → 581 |

Against the stage 3 baseline of the same command line (recall 563 = 16.8%, false 1,
wrong-kind 0, full 544, exact 532 = 97.7%): the relational passes add **+73 recall
(+2.2 п. п.)** while the false verdicts stay at **one** — the hard gates of the section
6 hold with the same margin as the stage 3. The primary names grow with the recall
(619 full rows, 97.8% exact — the same 97%+ band). The vendored classes still take no
LIBRARY verdict (the pass 0 anchors of the typed base answer APP). The libonly
direction holds as before: without the APP base the false verdicts grow (2 against 1).

The fixtures of the stage 1 (`KnownMatchAcceptanceTest`, the `r8-fixtures` group) hold
their gates over the new default: renaming 10 of 11, optimizing 3 of 6 — as pinned —
and shrinking **10 of 10** (the pin of 9 carries it with its slack of one class; the
growth is the measured fact the relational passes bring to the fixture, false 0,
wrong-kind 0, exact 100% everywhere).

The growth of the anchor map by the passes shows where the recall comes from: the pass
1 of local tokens names 622 − 120 = 502 classes (the anchors grow 120 → 622 after it),
the first relational pass adds 72 (→ 694), and the next passes trickle 7, 2, 1 — the
stop condition would end the run on its own once the growth stops, here the ceiling of
six passes ran out first. The `anchors:` line of the summary spells the same record.

The census of the blockers moves with the recall (the CLI truth reading of the run,
637 APP-truth classes without the vendored prefixes): `M-STRUCTURE` 1190 (the stage 3
had 1081 — the relational evidence changes the best candidate of some classes to an
incompatible one), `M-RECALL` 1039 (1079), `M-RARE` 475 (568), `M-WEAK-EVIDENCE` 370
(498), `M-AMBIGUOUS` 120 (48), `M-NAME-AMBIGUOUS` 54 (50), `M-TAKEN` 8 (7),
`M-NO-CANDIDATE` 7 (13), `M-TWO-KINDS` 2 (3) — the classes the passes decided came
mostly from the former `M-WEAK-EVIDENCE`, `M-RARE` and `M-RECALL` masses, whose
evidence the anchored tokens completed. The distribution the acceptance of the stage
(4.5) reads beside its own numbers.

The cost of the stage 4, measured on the same machine: the base build with the
relational reads and the anchored tokens of the variants is **~2:00** (123 s in the
bench suite JVM; 82–100 s in a warm single probe; the combined `Fingerprinter.read`
walk keeps the relational reads near the cost of the fingerprint pass itself — two
passes over every `code[]` became one), the input read with its relations ~22 s, and
the match over the six passes **~1:34** — 35–37 s for each of the first two passes (the
second is the first relational one), ~18 s for the third and seconds after that,
because a class whose relational reads touch none of the anchors added since its last
decision reuses that decision (a pure optimization — the rendered report is the same as
with every class decided from scratch). The whole CLI run over the dataset — the base,
the input, the match, the report and the self-evaluation — takes **2:36 wall clock**
(the stage 3 took 2:06 — the price of the five extra passes), exits 0 with
`RESULT: OK`, and peaks at **~2.4 GB RSS** (the stage 3 measured ~4.2 GB); the bench
suite, which builds the base three times and runs the matcher six times inside one
JVM, peaks near 6 GB there.

## The contributor rules of the merged classes (task 4.2)

The stage 4 added `ContributorRules`: strictly after the passes stop and before any
experimental wave, every class of the input still without a verdict is taken apart
into its sources. The verdict answers *what the class is* — APP, LIBRARY or MIXED —
never *what it is called*; the reading of the plan («род, имя и primary — разные
результаты», and the line 24 of the stage file: the contributor-only match is no name
for a merged class, D24) is fixed in code: the outcome carries no name, no
alternatives, becomes no anchor and lends no relational token to any later decision —
there is no later pass that could read one.

**The evidence.** The evidence of the class is recomputed the way a pass would: the
local tokens of the fingerprint plus the relational tokens the `AnchorResolver` spells
for the anchors bound *at the stop of the passes* — the reading of the stage file
(«его доказательство последнего прохода (локальные + реляционные через якоря на момент
стопа)»): the final anchor map, which may hold anchors a reused decision never saw. On
the relational fixture this moves a class the one-pass run left unknown
(`a/KeptUser`, whose pass 0 anchor is its supertype): the passes=1 pin of the stage 4.1
changed by exactly this row — the pins were consciously re-taken. The multiset, the
cap of three and the `ln(N/df)` weights are the base's own; the candidates are the
union of the postings of the evidence tokens — the same mechanism the passes use.

**The rules of a step.** The best candidate over the *remainder* is ranked by
`score = R × P^beta` with the tie-break of the passes (score → R → P → the variant
order). R is the matched weight over the weight of the remainder; P is the matched
weight over the whole weight of the candidate — its full weight, the symmetric reading
the stage 4.1 fixed for the candidate side. A step stands when R ≥ `mixMinR` 0.35,
P ≥ `mixMinP` 0.20, the distinct rare tokens of the explanation ≥ `mixRare` 2, and the
lead of the best over a rival ≥ `mixGap` 0.15 on the recall over the remainder. The
first rule that fails ends the search; the sources found stay. The same-name versions
of a base class are one candidate family here: a step that accepts a name twice sums
the shares into one source.

**The rival, and the weighed reading of reading 5.** A rival is a candidate that
explains *the same* tokens as the best of this step — and not any second candidate; a
candidate over other tokens is a source of the next step. The stage file measures the
overlap over «множества токенов, объяснённых лучшим» with the best as the scale; the
implementation weighs the overlap instead of counting distinct tokens: the rival's
share of the best one's explanation must reach one half *by weight*. The measured
reason: every two same-shaped candidates share the common `D`-shape and `C` tokens
whose weight is zero — a count over distinct tokens makes them all rivals (the
overlap of two of them sits at two common tokens out of four and reads ≥ half), the
gap collapses to zero and no merged class ever comes through; the weights separate the
true rival (the same strings, the same substance) from the neighbour that only shares
the shape. The rival's recall for the gap is its own matched weight over the same
remainder; the rival needs no thresholds of its own — the gap does the work.

**No structure filter.** The compatibility filter of the passes does not apply to a
donor, and the test pins the case: a merged class of five methods is explained by
donors of two methods — the filter (at most one method more than the candidate) would
reject every honest explanation of a merged input, which is why the plan turns it off
here.

**The verdict.** APP when any source is a class of the application (the kind by
`KnownIndex.SourceKind` of the variants of its name — the safe direction: such a class
goes to the «rest», never into the LIBRARY count and never into the false LIBRARY
gate); LIBRARY when the non-overlapping explanation reaches `libShare` 0.85 of the
original evidence; MIXED otherwise. The reading of the *non-overlapping explanation*
(the owner's decision): the share of the original evidence the union of the
explanations covers, every token counted once — the steps remove the tokens they
explain, so the explanations of the sources are disjoint by construction and the
shares sum to the coverage; the report spells them per source. A residue above zero
carries the code `M-PARTIAL` (the table 4.6), warning on a MIXED verdict — a contested
outcome, by the spirit of the codes table (the kind argument warns) — and informing
where a verdict was obtained and only a remainder stays.

**The stats cell.** The convention «код + числа» of the stage 3 stands: the numbers of
a contributor row are its own — `cov=<share> src <name>=<share>...`, the decimal comma
of the report, the sources in the search order; the code `M-PARTIAL` stands in front
of the numbers when a residue stays. The names cell of a contributor row stays empty
(the alternatives of the failed pass are dropped — they are not the explanation
anymore), and `kind` stays `verdict`, so the evaluator of the stage 1 reads the row
like any verdict-only row: the primary metrics stay over the `full` rows, a MIXED
verdict is neither recall nor a false LIBRARY, and a contributor LIBRARY counts into
the recall like a pass LIBRARY — the recall of the run now comes from the two
mechanisms together (`MatchEvaluationTest` pins the reading; the parser needed no
change).

**The measured numbers.** The dataset run of the bench stand (the protocol of 4.5,
2026-12-13, `fresh-2026-12-12`, the safe default with the contributor analysis): the
contributor analysis gave **73 verdicts** — 5 LIBRARY, 14 APP, 54 MIXED — over the 3 335
classes the passes left unknown. The bench suite measured **~200–230 s per full handler
run** (the stage 4.1 measured 2:36 wall clock for the whole CLI run — the contributor
analysis adds on the order of a minute: one extra scoring walk over the ~3 300 unknown
classes, steps included). The
recall moved **636 → 641 of 3 332 (19.0% → 19.2%)**; the false LIBRARY verdicts stayed
at **1 of 573 (0.1%)** and it is the same class the pass decided (`qi0` →
`kotlin/jvm/functions/Function2`, R 0.82 over a 175-variant-wide candidate) — the
contributor analysis added no false verdict and no wrong-kind name (0). Of the
contributor verdicts: the 5 LIBRARY all stand on library truth (the truth names of the
rows are exactly the sources — `SavedHttpRequest`, `FastOutLinearInInterpolator`,
`ArrayMap` ← `SimpleArrayMap` + `ArrayMap`, `BZip2CompressorInputStream`,
`DensityCompatHelperApi34Impl`); the 14 APP verdicts carry an APP source with the mean
share 0.505 and stand 12 on application truth and 2 on library truth (both synthesized
lambdas whose class-line truth is unreliable — and the APP verdict is the safe
direction anyway); the 54 MIXED verdicts stand all on library truth with no APP source
among their shares — a missed recall, counted nowhere, never a lie. The census of the
former blockers moved by exactly the 73 rows: `M-STRUCTURE` 1190 → 1161 (29 explained),
`M-RECALL` 1039 → 996 (43 explained), `M-AMBIGUOUS` 120 → 119 (1 explained),
`M-RARE` 475, `M-WEAK-EVIDENCE` 370, `M-NAME-AMBIGUOUS` 54, `M-TAKEN` 8,
`M-NO-CANDIDATE` 7, `M-TWO-KINDS` 2 — untouched: a class whose evidence never reached
the minimum explains no donor pair under the `mixRare` 2 of a step. The fixture run of
the `r8-fixtures` group holds its gates over the contributor analysis (renaming now
decides 11 of 11 — the last class took a contributor APP verdict without a name,
shrinking 10 of 10, optimizing 3 of 6, false 0, wrong-kind 0, exact 100% everywhere —
every count inside its pinned slack).

The bench test pins the contributor counts beside the gates (LIBRARY 5, APP 14, MIXED
54, ±2) together with the recall 641, the false 1, the full 619 and the exact 606.

## The primary decision and the kinds of the outcome (task 4.3)

The plan section 4.6 lists two separate fields of the `ClassMatch` record — the *kind*
of the outcome (primary-full / без имени / contributor-only / слитый / нет) and the
*primary decision* (`PRIMARY` / `CONTRIBUTOR_ONLY` / `UNKNOWN`). The implementation
carries both, and fixes the reading of how they reach the report:

**The kinds live in the `kind` column of the TSV, which keeps its eight columns.** The
reading 6 of the stage file fixed the column as the carrier («новые виды решения
расширяют колонку так, чтобы `MatchEvaluation` считал primary-метрики только по
`full`-строкам»), and the primary decision is a total function of the kind, so a ninth
column would spell the same fact twice and move every byte-level pin for nothing. The
five values and their meaning:

| `kind` | outcome | `primaryDecision` |
|---|---|---|
| `full` | the pass decided the class and the name rule awarded the name — the pass 0 anchors included | `PRIMARY` |
| `verdict` | a verdict without a name a pass wrote: a twin of the decision D7, a lost uniqueness (`M-TAKEN`), a band that shares no package (`M-NAME-AMBIGUOUS`) | `UNKNOWN` |
| `contributor` | the contributor analysis (task 4.2) explained the class with **one** source | `CONTRIBUTOR_ONLY` |
| `merged` | the contributor analysis explained the class with **two and more** sources | `CONTRIBUTOR_ONLY` |
| `none` | nothing explained the class: the passes and the analysis both left it without a verdict | `UNKNOWN` |

The mapping is a bijection by construction — `ClassMatch.primaryDecision()` derives the
claim from the shape of the outcome itself (an awarded name → `PRIMARY`; sources →
`CONTRIBUTOR_ONLY`; otherwise `UNKNOWN`), so the accessor and the column cannot
disagree, and `MatchReportTest` pins the whole table cell by cell.

**The rule of the truth category 3 holds by construction.** A merged class (several
class-lines in the mapping, the category 3 of the plan) must not be called by the name
of one of its donors (D24): the donor explains a fragment of the code, it does not prove
the name of the class. The implementation never faces the temptation: the contributor
outcome carries no name at all — `ContributorRules` returns an empty names list, the
report leaves the names cell empty, and the sources with their shares stand in the stats
cell — so a `CONTRIBUTOR_ONLY` class has no name a rename query could take. The
`PRIMARY` decisions are exactly the outcomes whose name the name rule of a pass proved
(one package, ≤ `maxAlt`, no twins, uniqueness won): the reading 2 of the stage file
(«доказанный primary» = имя, выданное правилом имени прохода) — while the primary
classifier of the plan is an open research (6.x), there is no other proven primary.

**ПОКА исполнимым остаётся только вердикт.** `primaryDecision` is report-only in this
stage: `CONTRIBUTOR_ONLY` gives no rename query, anchors nothing, and the evaluation
reads no metric from it — the kinds `contributor`/`merged` are not `full`, so the
evaluator's primary metrics (full rows, exact primary, wrong-kind names) skip them by
the same reading as before, and the pins of the dataset run do not move (`606 of 619
full rows, 97.8% exact` — `MatchEvaluationTest` pins the reading on a hand-count report:
a contributor LIBRARY counts into the recall like any LIBRARY, and a contributor row
cannot misname, because it carries no name). The classifier of 6.x may later promote
`CONTRIBUTOR_ONLY` rows into named ones; the column of this stage stays the honest
record of what is proven now.

The measured kinds of the dataset run (the safe default of the stage 4, 2026-12-13):
`full` stands at the pinned 619 rows and the contributor kinds at the pinned 73 verdicts
of the task 4.2 — the kind column renames the rows the run already wrote, no verdict
moved; the census of the blockers reads the same rows by their stats cells as before,
nothing changed.

## The experimental wave LIKELY_LIBRARY (task 4.4)

The stage added the weakened wave of the plan decision D20 behind the `wave2` key of
`MatchOptions` — `false` by default, and the run turns it on only by the explicit
`--rule wave2=true`. The wave exists for measurement: the checks of 2026-12-11 (the
reason D20 gives) found the prototype's marked run carrying 207 wave2-`LIBRARY` verdicts,
85 of them merged classes and 35 with R under 0.60, with no measured false ones — not
enough for the gate by the principle of erring on the safe side. So the wave's verdict
is `LIKELY_LIBRARY`, never `LIBRARY`, and the implementation holds every border the plan
names, each pinned by a test:

- **No name, no band.** The wave outcome carries no name — the report row keeps the
  names cell empty and does not fall back to the alternatives of its own decision: the
  names at the loosened thresholds are the very guesses D20 refuses (the prototype
  measured 92–94% name accuracy there, and an executable wave with names was already
  rejected by the check). The numbers of the wave decision stay in the stats cell in the
  `R/P/rare/alts` shape — the R distribution of the additions is read from them — and a
  wave decision that fired the name rule (`M-NAME-AMBIGUOUS`, the kind proven, the name
  not) carries that code by the usual code+numbers convention.
- **No anchor.** The wave adds nothing to the anchor map, and it runs after every pass
  that could read one — there is no later pass a wave verdict could lend a relational
  token to. The fixture test pins the anchor map of the wave run equal to the map of
  the safe run, and the neighbour of a wave-decided class gains nothing.
- **No split, no rename, no fullness.** Stage 5 applies names only to `PRIMARY` rows,
  and a LIKELY_LIBRARY row is never one (no name, primary UNKNOWN); the evaluation
  counts the wave into no recall, no gate and no primary metric — the fullness of the
  wave is published on its own line and never enters the executable recall of 6.1.
- **The order.** The wave runs strictly after the contributor analysis (the reading of
  the line 392 of the plan: «классы, не решённые проходами **и** contributor-анализом»),
  and it re-decides only the classes still without a verdict — a class the passes or the
  analysis decided keeps its row, which the fixture test pins on the merged classes of
  the task 4.2: with `wave2=true` they stay the contributor verdicts they were.
- **Its own rules decide.** The wave re-decides once, on a copy of the options under the
  D20 candidate configuration — `minR` 0.50, `minP` 0.08, `minRare` 1, every other
  parameter (the gap, the band, the kinds argument, the compatibility filter, the
  evidence minimum) the run's own. The thresholds are never reused as the global ones:
  `--rule minR=…` loosens nothing but the run it names, and the wave copy is built where
  the wave runs. A class the wave rules did not decide keeps the row the passes wrote.

The evaluation reads the wave against a baseline report (`evaluate(report, truth,
baseline)`): the additions are the LIKELY_LIBRARY verdicts the baseline held UNKNOWN,
counted with their truth kinds beside them — `wave2OnLibraryTruth()` against
`wave2OnAppTruth()`, the wave's own risk line — and with the R distribution of the
stats cells. The hard gates cannot move: a LIKELY_LIBRARY verdict is no `LIBRARY`, so
it is no false one and no recall; the wrong-kind gate reads names, and the wave gives
none. The summary publishes the wave on its own line — `wave2: off` under the default,
`wave2: n LIKELY_LIBRARY` when the run turned it on.

The measured numbers of the dataset stand below, beside the comparison D20 names.

**The measured numbers.** The wave run of 2026-12-13 on `fresh-2026-12-12` (the same
command line as the safe default with `--rule wave2=true` added, evaluated against the
baseline report of the safe default; the bench test publishes them on every run and
pins them exactly — the run is byte-deterministic):

| run | LIKELY_LIBRARY | on library truth | on app truth | R distribution of the additions | false LIBRARY (was) | cost |
|---|---:|---:|---:|---|---:|---:|
| `wave2=true` against the safe default | **168** | **158** | **10** | ≥0.81: 62, 0.70–0.81: 27, 0.60–0.70: 16, 0.50–0.60: 32, the fired name rule: 31 | **1 (1)** | +235 s |

The reading: the wave decided 168 classes the passes and the contributor analysis had
both left unknown — 158 of them on classes of library truth (the «wave2-добавки» the
owner reads beside the executable recall of 6.1, never inside it), **10 on classes of
application truth — the wave's own risk line**: had the wave been executable, those
would have been false LIBRARY verdicts, which is exactly why D20 keeps it experimental.
The false LIBRARY verdicts of the run stayed at **one** (the same pass-decided class as
without the wave), the wrong-kind names at zero, and the exit at 0 — the hard gates
cannot read the wave. The R distribution shows the loosened band working as planned:
32 additions stand in the [0.50, 0.60) window the safe default holds back, and 31 rows
carry the fired name rule (`M-NAME-AMBIGUOUS` — the wave proved the kind, not the name;
their stats cell leads with the code, which the R-bucket reader spells as `?`).

Against the comparison of the plan (D20, the BEST5 prototype): the prototype marked 207
wave2-`LIBRARY`, 85 of them merged classes and 35 with R under 0.60. This wave is
smaller and cleaner: the merged classes never reach it — the contributor analysis of
the task 4.2 explains them first (73 verdicts: 5 LIBRARY, 14 APP, 54 MIXED), the
reading of the line 392 («не решённые проходами **и** contributor-анализом») pinned by
a test; the loosened band stands at 32 rows, comparable with the prototype's 35; and
the verdict is `LIKELY_LIBRARY` — report-only, no name, no anchor, no split, no share
of the executable recall. The conditions of the future inclusion D20 names stand
unchanged: the contributor analysis of the residue (done, 4.2), a second application
and a second version of R8 — pending.

## The acceptance of the stage 4 (task 4.5)

The numbers of the stage are taken, not assigned; every run publishes its table on
stdout and pins it. The safe default of the stage 4 runs on every stand — `passes` 6
with the relational passes and the growing anchors, the contributor analysis after the
passes, the wave off (`wave2: off` in every summary, no LIKELY_LIBRARY anywhere in the
default reports) — and the hard gates of the plan section 6 are asserted as they stand
everywhere: false `LIBRARY` on application truth at most 1% **without a waiver**,
wrong-kind names never. Nothing was softened to take a number.

### The fixtures, three profiles (`KnownMatchAcceptanceTest`)

The fixture of stage 1, no dataset: the compiled fixture sources are the application
base, the obfuscated jar of the profile is the input, the run evaluates itself against
the mapping of the same run (`--expect-mapping`), R8 9.6.0-alpha09. The stage 4 default
changed the picture the stage 3 measured: the renaming profile explains the class stage
3 left unknown with a nameless contributor APP verdict (the class is explained, the
name is not given out, so `full` and `exact` stay where they were), and the shrinking
profile decides its formerly unknown class with a full named verdict (`full` 9 → 10):

| профиль | credible | решено (APP) | ложных LIBRARY | wrong other-kind | full-строк | exact primary | exit |
|---|---:|---:|---:|---:|---:|---:|---:|
| (а) `RENAME_ONLY` | 11 | 11 (100%) | **0** | **0** | 10 | 10 (100%) | 0 |
| (б) `SHRINK_ONLY` | 10 | 10 (100%) | **0** | **0** | 10 | 10 (100%) | 0 |
| (в) `OPTIMIZE` | 6 | 3 (50,0%) | **0** | **0** | 3 | 3 (100%) | 0 |

The optimized profile keeps its measured place: 3 of 6 decided, exact 100% — the
inline/merge-heavy input holds classes whose evidence one pass over the local tokens
does not explain, and the profile is read for exactly that fact; criterion 6.1 stays on
the release bench stand. Two runs of one profile write byte-identical reports.

### The dataset, with the application base and without (`KnownMatchBenchTest`)

The real `KnownMatch` end to end over `fresh-2026-12-12`: `--known known/lib` (104
jars), `--known-app app-classes.jar`, input `obf-release.jar` (3969 classes), `--mapping`
+ `--expect-mapping`, the safe default; the truth in the bench semantics (573 APP + 64
vendored). The two runs of one command line write byte-identical reports:

| прогон | полнота LIBRARY | ложных LIBRARY на APP | wrong other-kind | full / exact primary | якоря | вердикты |
|---|---|---|---|---|---|---|
| с APP-базой | 641 из 3332 (19,2%) | **1 из 573 (0,1%)** | **0** | 619 / 606 (97,8%) | 704 | LIBRARY 642, APP 143, MIXED 54, UNKNOWN 3130, LIKELY_LIBRARY 0 |
| libonly | 643 из 3332 (19,3%) | 2 из 573 (0,3%) | 0 | 501 / 488 (97,4%) | 581 (проход 0: 53) | LIBRARY 645, APP 0, MIXED 58, UNKNOWN 3266, LIKELY_LIBRARY 0 |

Vendored: 0 of the 64 take a LIBRARY verdict (they stand in the APP base of the typed
sources, D25 — their preserved names are pass-0 anchors with APP verdicts). The
contributor verdicts of the task 4.2 stand beside the pass verdicts: 5 LIBRARY, 14 APP,
54 MIXED — 73 rows, counted into the recall only through the 5 LIBRARY ones. Without
the APP base the false verdicts grow (2 against 1 — the direction the fresh checks
taught, pinned strictly greater), the anchors fall 704 → 581 — 53 of them are the
pass-0 classes of preserved library names, the rest the relational passes grew — and
the APP verdicts disappear (0), while the recall itself stays at the full run's level
(643 against 641: the weights change with the APP variants gone, not the direction). The wave measurement of the task 4.4 stands on its own line above
(168 additions = 158 on library truth + 10 on application truth), never inside this
table.

The CLI reading of the same full run (`--expect-mapping` without the vendored
prefixes): false LIBRARY 1 of 637 (0,1%), wrong-kind names 0, `RESULT: OK`, exit 0 —
the same gates hold in both semantics; the run costs 3:18 wall clock at about 2.6 GB
peak RSS.

### The growth over the passes

The stage file asks the growth per pass; the `--rule passes=N` runs give it (each run
stops at its ceiling; `passes=1` repeats the stage 3 byte for byte — pinned by the
tests of the task 4.1):

| passes | полнота LIBRARY | доля | ложных LIBRARY | якорей после последнего прохода |
|---:|---:|---:|---:|---:|
| 1 | 563 из 3332 | 16,8% | 1 | 120 |
| 2 | 631 | 18,9% | 1 | 622 |
| 3 | 638 | 19,1% | 1 | 694 |
| 4 | 639 | 19,2% | 1 | 701 |
| 5 | 641 | 19,2% | 1 | 703 |
| 6 (дефолт) | 641 | 19,2% | 1 | 704 |

The gain of the relational passes is +78 (16,8% → 19,2%), and it saturates fast: pass 2
brings +68 of it, pass 3 +7, passes 4–6 +3 together — the anchor map grows 120 → 622 →
694 → 701 → 703 → 704, and the last passes re-decide fewer and fewer classes whose
relational reads touch the new anchors. The safety number never moves across the
curve: false LIBRARY 1 at every ceiling.

### The census of the blockers, before and after

The census of the first fired rule, full run, stage 3 against stage 4:

| код | этап 3 | этап 4 | |
|---|---:|---:|---|
| `M-STRUCTURE` | 1081 | **1161** | крупнейший остаток |
| `M-RECALL` | 1079 | **996** | второй остаток |
| `M-RARE` | 568 | 475 | |
| `M-WEAK-EVIDENCE` | 498 | 370 | contributor-анализ не трогает |
| `M-AMBIGUOUS` | 48 | 119 | |
| `M-PARTIAL` | — | 71 | новый код задачи 4.2 |
| `M-NAME-AMBIGUOUS` | 50 | 54 | |
| `M-NO-CANDIDATE` | 13 | 7 | |
| `M-TAKEN` | 7 | 8 | |
| `M-TWO-KINDS` | 3 | 2 | |

The reading: the +78 recall of the relational passes came out of the evidence rules —
`M-RECALL` −83, `M-RARE` −93, `M-WEAK-EVIDENCE` −128 — but the same lifted evidence
pushes more classes into the structural and band rules: a class whose relational tokens
name a candidate now argues about shape (`M-STRUCTURE` +80) or ties with a neighbour
(`M-AMBIGUOUS` +71). The contributor analysis explains 73 rows (its `M-PARTIAL` 71 is
the new code on the partially explained ones) and never touches `M-WEAK-EVIDENCE` —
those 370 classes hold fewer than `minEvidence` 5 tokens, there is nothing to take
apart; the measured fact stands as the boundary of the contributor reach.

### The extended base (the check 6.3)

The plan section 6.3 asks: adding extraneous libraries — and other versions of the
libraries the base holds — must not lower the safety by more than one percentage
point. The dataset base (104 jars, 17536 variants) grew by six jars of the testkit
corpus the `pom.xml` declares: the four artifacts the base never holds — lucene-core
2.9.4, guava r07, jsr305 3.0.2, snakeyaml 2.3 — and the two other versions of the
coordinates it does hold — commons-lang3 3.4 (against the base's 3.18.0) and
kotlin-stdlib 1.0.7 (against the base's 2.5.0). The bench test finds every jar through
the code source of its marker class on the test class path, never a machine-local
path (`KnownMatchExtendedBaseBenchTest`, group `bench`):

| прогон | вариантов базы | полнота LIBRARY | ложных LIBRARY на APP | wrong other-kind | vendored LIBRARY | full / exact | якоря |
|---|---:|---|---|---|---|---|---:|
| базовый (104 jar) | 17536 | 641 из 3332 (19,2%) | **1 из 573 (0,1%)** | **0** | 0 | 619 / 606 (97,8%) | 704 |
| +6 jar корпуса | 19916 (+2380) | 613 из 3332 (18,3%) | **1 из 573 (0,1%)** | **0** | **0** | 603 / 588 (97,5%) | 683 |

The safety metric of the check did not move at all: false LIBRARY 1 of 573 in both
runs — the same single pass-decided class (`e9`, an androidx compose class), R 0.72
against 0.71 — wrong-kind names at zero, vendored at zero, against the absolute
ceiling of 6 rows (0,1% + 1 п. п. = 1,1% of 573) the check allows. The recall moved
641 → 613 (−0,8 п. п.) and the exact primary 606 → 588: the added variants change the
document frequencies and the weights of the tokens the corpus jars share with the base
(the two same-coordinate jars above all), so some decisions fall below the thresholds —
the drift the check anticipates (DF_MAX/RARE_DF already guard the wide tokens), in the
safe direction, and the safety never followed it. The contributor verdicts drifted 5/14/54
→ 4/13/54 with the same causes. The expectation of the owner stands: полнота может
чуть сдвинуться, безопасность — нет.

### The goal of the stage and the gap

The goal of the plan section 6.1 — the executable recall ≥ 25% — is a **goal, not a
gate**: the stage measured **19,2%** (641 of 3332) and publishes the gap instead of
weakening anything.

- **Against the prototype's 26,1%** (the `safe-r60` profile of the fresh checks): the
  prototype carried `tokFieldShape` — the field-shape token of its local fingerprint,
  which this implementation does not spell; the prototype's +6,9 п. п. over the stage
  number is the lever that token turns, and it belongs to the feature side, outside
  the stage 4 (recorded in the open problems). The comparison by the safety numbers is
  clean: the prototype `safe-strict` held 1 false (0,20%), the stage holds 1 (0,1%),
  wrong-kind names at zero everywhere.
- **Against the stage 3 baseline 563±35 (16,8%)**: +78, +2,3 п. п. over the baseline,
  the interval the stage 3 pinned for the drift of this stage; the growth curve above
  shows the relational passes saturating at pass 3.
- **The largest residues**: `M-STRUCTURE` 1161 (a lifted candidate argues about the
  shape — the merged and inlined inputs legitimately hold more methods than any one
  donor, the one-to-one filter of the passes cannot pass them, and the contributor
  analysis reaches only the classes whose evidence names candidates) and `M-RECALL`
  996 (the evidence — local plus relational — does not reach R 0,60). Together with
  `M-WEAK-EVIDENCE` 370 (fewer than 5 tokens: nothing to match, nothing to take apart)
  they hold the classes the levers outside this stage address: the field-shape token,
  the method hashes D21 (the plan's stage 6), the primary-classifier research 6.x.
- **The readings that keep the recall down on purpose** (each pinned in the design of
  its task): the weighed rival of the task 4.2 — a candidate explaining the same tokens
  (the weighed overlap at least half the best's) blocks the step below `mixGap`, the
  count-based rival the measurement rejected would have blocked *every* merged class,
  and no rival at all would return the unsafe gluing; the original-name claim of the
  task 4.1 — an anchor of a grown pass holds its name against every later claimant like
  a pass-0 anchor, so a late claimant loses the name (`M-TAKEN`, 7 → 8) and keeps only
  its verdict: the exact-primary recall pays a class or two for the names the pass 1
  already gave out.

## The apply pipeline (stage 5, task 5.1)

The flag `--rename <out.jar>` turns the report of the match into a written jar: the
verdicts the run proved become the requests of `Renamer`, the mechanism refuses what it
cannot make consistent, the jar is written and — only after the post-check over the jar
read again stays green — published under the destination the flag named. The pipeline
lives in `KnownMatchApply`, one door of the handler (`KnownMatch`): the code of the
`match` package is read, never changed, and the work goes through the classes of the
model and the `rename` mechanism, not through bytes.

### The flag, the preflight and the gates

The flags of the application (here `--rename`; `--split` and `--mapping-out` follow in
the task 5.3) demand **exactly one input artifact** — the preflight refuses anything
else with exit 2 before a byte is read (the reading 10 of the stage file). `--rename`
cannot combine with `--evaluate`: the evaluate mode matches nothing and applies
nothing. Without the flag the run keeps its whole freedom of the input list, and the
reports are byte-identical to the match-only ones.

**The gates hold before anything is applied.** With `--expect-mapping` the run
evaluates its own report first; a failed gate — false `LIBRARY` on application truth
over 1%, any wrong-kind name — blocks the whole pipeline: nothing is renamed, nothing
is written, no destination is touched, the summary spells `rename: blocked by the
failed gates (failures N)` and the exit is 1. The direction is the safe one: the
evaluation is the only machinery that can say the run is unsafe, and an unsafe report
must not rename a jar; without a truth (`--mapping`) there are no gates and nothing
blocks — the names come from the proven primaries of the match alone.

### The requests

One request per row with a proven primary (`primaryDecision() == PRIMARY`, the task
4.3) and a name: the new name is the first element of `names()`. There is **no filter
by verdict** — an APP verdict with a name from the `--known-app` base renames as well
as a LIBRARY one (the reading 5 of the stage file). The rows that give no request:
every row without a name — contributor and merged (D24: a contributor of a merged
class is never called by a name of its donors), a verdict-only decision, a lost
uniqueness (`M-TAKEN`), the twins while the task 5.2 is not in — and every
`LIKELY_LIBRARY` row (D20: no name, no rename, no split). A row whose awarded name is
its own name — the pass 0 anchor of a class that was never obfuscated — is a request
that changes nothing and is reported as **already named**. Everything is built in the
sorted order of the binary names, so two runs of one input ask in one order.

### The discard, with its budget

`Renamer` cannot drop requests and clears its state after `apply()`, so every subset
is checked by a **new** `Renamer` (the plan 4.7.2): the whole set first; when the
check reports errors, the suspects are addressed by the heuristics over the locations
of the problems — a location that is the new name of a request addresses that request
(`E-NAME-INVALID` spells the new name in its location), a location that names a file
addresses the request for that file (`E-NAME-TAKEN` — the holder of the taken name,
the access errors — the referring file) — and every suspect is checked **alone**; the
ones that fail alone cannot be renamed in this jar whatever the others do, and are
refused with their own codes. When the suspects pass alone, every remaining request is
checked alone; when still nothing can be blamed on one request, the set is divided
deterministically in halves by the sorted binary names and each half is settled the
same way. Two sets that are green alone and red together are refused as a whole with
the codes of the last report: a cross-interaction the isolation cannot blame on one
request is not something v1 minimizes.

The budget of the discard is **8 × |requests| + 64** substantive checks (the reading 6
of the stage file); when it runs out, the unsuccessful remainder is refused as a whole
with the codes of the last report. No minimality is promised; what is promised is
determinism: the sorted order of the requests, the fixed order of the heuristics, the
fixed halving. A refused request is **no failure of the run** — the class keeps its
name and the apply report carries the codes of `Renamer`.

### The write, the staging and the post-check

After a green check of the final set, the expected state of the references comes from
the same `Renamer` that will apply — `expectedState()` **before** `apply()` (the plan
4.7.4: the state after the application is not the state to expect). The baseline of
the validator (`RenameOracles.baseline`) is taken over the input space before the
application. The jar is written to a sibling staging file of the destination — named
`.<name>.staging.jar` (the reading fixed here: the loader of the space re-reads the
staging for the post-check and takes a file by its `.jar`/`.zip` suffix, so the bare
`.<name>.staging` would not read back; the file is still a sibling the destination
never sees, and the writer inside writes to its own temporary file and moves it into
place as usual).

The staging is read again (`ClassSpace.load`) and asked the oracles of a renaming,
every found line a failure:

- the round trip the writer promises: every entry of the input is present — the
  renamed classes under their new paths, the signatures the writer removed as the only
  gap — and every entry's unpacked content is what the space held;
- `newViolations` between the baseline and the state of the re-read jar with the new
  names written back — the **strict criterion** (the reading 2 of the stage file): a
  new violation, a disappeared one, a warning the baseline did not hold — all are
  differences, exactly as in the `classes` mode of `RenameSweep` and the corpus tests
  of the renaming. A false difference from the dex2jar noise of the baseline is not
  silently waived: the numbers are published and the owner is asked. The one false
  difference the dataset produced (2026-12-13) was a bug of the normalization, not of
  the criterion: the applied `w3 → …/Android` prefix-mangled the state key of the
  untouched `…/AndroidEngineContainer` in the back-normalization of the oracle state —
  fixed on the boundaries of a name in `RenameOracles.back` (design 06), the criterion
  unchanged; after the fix the dataset run publishes the jar (the follow-up commit);
- `redumpDifferences` — the class files written again as they were read;
- `staleTypes` and `referencesOutside` with the map «old → new» of the applied
  renames;
- `postLinkDifferences` between the expected state and the snapshot of a **new**
  `Linker` over the re-read jar with the **same** composite provider the renaming used
  (`CompositeExternalDeclarationProvider` of `--platform`, or the platform of the
  machine without it) — never the linker of the applied space and never
  `expectedState()` after the application.

The input is not required to be executable (after dex2jar there is no
`StackMapTable`), so no initialization check runs. Green — the staging is moved onto
the destination, atomically when the file system can. Red — the staging is deleted,
the destination is not created and not replaced, the failures are counted
(`RESULT: FAILURES=N`, exit 1). For the tests the pipeline carries a package-private
seam of the `RenameSweep.Hook` shape: `KnownMatchApply.Hook.afterApply` is called
after the application and before the write, so a test breaks a model and sees the
post-check refuse the destination.

### The apply report and the summary

The apply report is written beside the match report: `<name>-apply.tsv` (the name
without `.tsv`, plus `-apply.tsv`), UTF-8, sorted by `obf`. The columns: `obf`,
`action` (`RENAMED` or `KEPT`), `new` (the new name — for an already-named row its own
name — or empty for a refused one), `code` (the codes of `Renamer`, `;`-separated, for
a refused row). The eight-column TSV of the match and its pins stay untouched. The
summary carries the lines of the pipeline:

    rename: requested N, applied K, refused R
    rename: unchanged U already named          (when U > 0)
    rename refused: E-ACCESS-BROKEN 1          (when R > 0; the census, codes sorted)
    write: <path> (W-SIGNATURES-REMOVED n)     (the count when signatures were removed)
    publish: <path>                            (green move)
    publish: not published (post-check failures n) / (the write failed)

`requested` counts every row of the apply report: the rename requests and the
already-named rows together (the reading fixed here — `applied + refused + unchanged =
requested`); a refused row is not a failure, so `RESULT: OK` with refusals stands, and
the exit stays 0. When the post-check refuses the destination, every line it found is
printed into the summary as `post-check: <line>` — the strict criterion never waives a
difference silently: the numbers are published and the owner decides. Two runs of one
command line write byte-identical apply reports and jars equal by entries and unpacked
content (the reading 8 and the criterion 6.3).

### The twins (the decision D7, the task 5.2)

The twin groups are formed by the matcher (`markTwins`, before the uniqueness — the
names inside a group are already taken away, the code is `M-NAME-AMBIGUOUS`, the
alternatives stay in the report). The apply gives every member the honest name of D7:
the **common prefix of the alternatives of the group** — the character-wise longest
common prefix — and the suffix `$$twin<N>`, where `N` is the number of the member in
the sorted order of the obf names of the group, from 1. The true name is never handed
out, **not even when the number of the classes equals the number of the alternatives**:
to pair them up would be a guess, and a guessed name in a decompiler misleads more
than the honest `$$twin` (D7) — the prefix stays a prefix, the suffix marks the guess.
A twin is renamed although its `primaryDecision()` is `UNKNOWN` — D7 says «всегда» —;
the anchor and the ordinary primary classes of the same run rename as usual, and the
twin requests go into the same `Renamer` set and into the same discard as every other
request: a twin name that is taken in the input (a class the jar already holds under
`prefix$$twin<N>`) refuses that member alone with the code of `Renamer`, its group
member renames.

The prefix is a **prefix**: alternatives of one band usually share the package, so the
prefix is non-empty; when it is empty (the alternatives of different top packages), it
falls back to the word `twin` and the name is `twin$$twin<N>` (the reading 4 of the
stage file: «пустой страхует fallback `twin`»). With a single alternative the prefix
is that alternative itself, still only as a prefix. The reading fixed here by the test
`theTwinNameIsTheCommonPrefixAndTheSuffix`: `lib/pa/Dup` + `lib/pb/Dup` →
`lib/p$$twin<N>`, `aaa/Same` + `bbb/Same` → `twin$$twin<N>`, one alternative
`lib/pair/Pair` → `lib/pair/Pair$$twin<N>`.

The stage 5.1 run had pinned the twin-free requests as the border of the task; the
task 5.2 consciously re-takes that pin — the twins join the requests — and the
`new` cell of the apply report spells `prefix$$twin<N>` for them, never the true
candidate (pinned over the jar, the apply report and, in the task 5.3, the mapping).

## The mapping out (stage 5, task 5.3)

The output flag is **`--mapping-out <file>`**: the plan 4.8 spoke of `--mapping` as
the output, but with the stage 1 the flag is taken — it is the input of the truth for
`--expect-mapping`/`--evaluate`. The reading was marked for the owner and resolved by
it: the input stays `--mapping`, the output is the new `--mapping-out`, and in v1 the
flag is legal **only together with `--rename`** — a wrong command line otherwise,
exit 2 (proposed-mapping without a written jar is outside v1). The same reading
extends the preflight of the apply: `--rename`, `--split` and `--mapping-out` all
demand exactly one input artifact, and none of them combines with `--evaluate`.

The file is built over the **applied** `RenameChange.CLASS` changes of the pipeline —
which are exactly the kept requests of the discard: `apply()` is all or nothing, a
green run reports no errors, so every kept request was applied and no other class
change exists. The consequence the plan asks for holds by construction: a refused
request spells no line (the class kept its obfuscated name), an already-named row
spells no line (nothing was applied), the twins spell their honest
`prefix$$twin<N>` lines (they are applied changes). The direction of the line is the
standard one, `restored -> obfuscated:`, the names dotted, the lines sorted by the
restored name, UTF-8, no header and no date — two runs of one command line write a
byte-identical file. The members are not spelled (4.9: the members are not restored in
v1).

**The mapping is written after the publication of the destination**, inside the
pipeline and behind the green post-check: the mapping always corresponds to the jar
that is actually there. A run whose post-check refused the destination writes no
mapping, and a run that had nothing to apply (every row already named or refused)
writes none either — no published jar, no mapping. The failure mode is pinned through
the seam: the test breaks a model after the application, sees the destination refused
and the mapping absent, and sees the file written on the green path.

**The independent consumer.** `MappingFile.parse` reads the file back without any
knowledge of the pipeline: the parse keys every class by the obfuscated side of its
class line — the direction of the format — so the pairing reads
`originals(obf) ⊇ {restored}` for every `RENAMED` row of `-apply.tsv`, one `PURE`
category per applied class, and the class count of the parse equals the applied count.
The pairing of the mapping and the apply report converges row by row; the r8-fixture
acceptance runs the same pairing over the RENAME_ONLY fixture end to end.

## The split (stage 5, task 5.3)

`--split <directory>` writes the two parts `library.jar` and `rest.jar` into the
directory — the names fixed by the plan. The plan 4.7 demands a **filtered writer over
the existing `StoredEntry`**: the current `JarWriter` writes a whole space, and
rebuilding spaces through `addClass` would lose the original bytes, the original paths
and the resources. The writer is `EntryJarWriter` of the space package, beside
`JarWriter` (design 03): it writes a given list of entries by the writer's own
contract — the order given, the unchanged bytes, a renamed class under its new
canonical path, nothing partial, the temporary file and the move into place — and it
adds nothing and drops nothing: what belongs to an output is the caller's decision.
`JarWriter` itself is unchanged; the reuse takes the package-private mechanics (the
content, the zip entry, the preflight, the temporary file, the discard), and the
signature predicate `isSignatureFile` is public now for the one caller outside the
package — the visibility widened, the rule untouched.

**The routing.** The classes go by the **executable** verdicts of the match rows: a
row with the verdict `LIBRARY` — every class file of its family, the multi-release
versions with their base — to `library.jar`; every other verdict (`APP`, `MIXED`,
`UNKNOWN`, `LIKELY_LIBRARY`) to `rest.jar`. The family is never separated: the
versioned files are addressed by the binary name of their class, so they follow their
base wherever it goes. Every non-class entry — resources, the manifest, the directory
entries — goes to `rest.jar`. The signature entries go to **neither** part,
unconditionally — not only when class files changed: the parts are incomplete jars,
and a signature over an incomplete jar states something untrue. A class file with no
match row (a module descriptor of the input) lands in `rest.jar`, outside the census.

**The order with the rename** (the reading 3 of the stage file): the split runs after
the rename and its publication, over the same renamed space; the caller hands the
applied map «new → obf» in, and the part of a class is decided by the verdict of its
**input** row while the bytes are the renamed ones — the counters of the parts are
counted over the verdicts of the input rows. `--split` without `--rename` is legal
and addresses the input names directly. A failed rename phase — the gates blocked it,
or the post-check refused the destination — skips the split (exit 1, no parts): an
unpublished jar is not split. A failed **part write** is a failure of the run (exit
1); the other part is still written.

**The parts and their summary.** Both parts are written even when empty — an empty
part is an empty jar (the reading 7). The parts are not self-contained: no rename
oracle is applied to them (the reading 9), and their publication is the writer's own
temporary-file-and-move protection — no staging of the apply pipeline on top. The
summary carries two lines, after the pipeline lines:

    split: library <entries> entries / <classes> classes, rest <entries> entries / <classes> classes
    split verdicts: library LIBRARY n; rest UNKNOWN m, LIKELY_LIBRARY k

The census is the reading fixed here (the form is the executor's choice, documented in
functions/07): the verdicts of the part in the fixed order `LIBRARY, APP, MIXED,
UNKNOWN, LIKELY_LIBRARY`, only the non-zero counts, keyed by the input rows the same
way the parts are keyed. The existing lines of 5.1/5.2 do not move.

## The acceptance of the stage 5 (task 5.5)

The numbers of the stage are taken, not assigned; the first run publishes what it
measures. The owner's reading of the acceptance, taken on 2026-12-14: the dataset
end-to-end apply run is **not** pinned by a bench test — the run takes 35–55 minutes
and would put a 45+ minute bench behind every verification and into the CI of the
stage 7. Instead the acceptance takes **one real CLI run of the full pipeline** (match,
`--rename`, `--mapping-out` and `--split` in one command line, the recipe in
functions/07) with its logs and numbers recorded here, while the properties of the
pipeline — the oracles, the sibling publication, the mapping read back by the
independent consumer, the part policy — are pinned by the fixture tests the tasks
5.1–5.3 already delivered, and the acceptance audit closes the one corner the fixtures
did not hold (the MIXED row, the commit `1e95ca0`). The hard gates of the plan section
6 hold as they stand in every run of the stage: false `LIBRARY` on application truth at
most 1% **without a waiver**, wrong-kind names never; nothing was softened.

### The fixtures (group `r8-fixtures`, 12 tests, all green over `RENAME_ONLY`)

| тест | что закреплено |
|---|---|
| `KnownMatchApplyAcceptanceTest` (3) | match → `--rename` end to end: exit 0, the destination published, the staging gone; every applied name an exact primary original of the truth; the renamed + already-named rows of the apply report equal the full rows of the match report (8 renamed + 2 R8-kept names = 10); the written jar holds every applied name and stays green under `staleTypes`, `referencesOutside`, `redumpDifferences` and the strict `newViolations` |
| `KnownMatchSplitAcceptanceTest` (3) | match → rename → `--mapping-out` → `--split` in one command line; the mapping read back by `MappingFile.parse` (one PURE category per applied class, the parse class count equal to the applied count, dotted lines with the colon); the parts by the verdicts — the fixture application decides no LIBRARY verdicts, so `library.jar` is the written empty jar and `rest.jar` holds every class under its applied path with the renamed bytes |
| `KnownMatchAcceptanceTest` (4) | the match gates on the three profiles stand (RENAME_ONLY 11 of 11 decided, 0 false, 0 wrong-kind, 10 full / 10 exact; SHRINK_ONLY 10 of 10; OPTIMIZE 3 of 6) — the pins of the stages 3–4 |
| `FingerprintSurvivalTest` (2) | the fingerprints survive the renaming (the pin of the stages 1–2) |

The ordinary build holds the same contour synthetically: `KnownMatchApplyTest` (15),
`KnownMatchSplitTest` (13), `KnownMatchMappingTest` (8), `RenameOraclesBoundaryTest`
(6), `EntryJarWriterTest` (5) and the runnable example of the task 5.4 inside
`DocumentationTest`.

### The dataset, the full pipeline in one command line (CLI, not a test)

`java -Xmx26g … KnownMatch --known known/lib --known-app app-classes.jar --mapping
mapping.txt --expect-mapping --report match-report.tsv --rename out.jar --mapping-out
applied-mapping.txt --split split-parts/ obf-release.jar` over `fresh-2026-12-12`
(2026-12-14): **exit 0, `RESULT: OK`**, wall 55:09.87, peak resident 26 968 524 KB
(≈ 25.7 GiB).

| line | measured |
|---|---|
| match (the pins of the stages 3–4 unmoved) | recall LIBRARY 641 of 3332 = 19.2% (excluding wave2 641); false LIBRARY on APP truth 1 (0.1%) of 637; wrong other-kind 0; full 619 / exact primary 606 (97.8%); anchors 704 (120/622/694/701/703/704); twins 20 classes in 6 groups; verdicts LIBRARY 642, APP 143, MIXED 54, UNKNOWN 3130, LIKELY_LIBRARY 0; `wave2: off` |
| rename | `requested 724, applied 599, refused 5` (`E-ACCESS-BROKEN 5`), `unchanged 120 already named`; `write` + `publish` of the 4.2 MB `out.jar`; not a single post-check line (the strict criterion with the names normalized on the boundaries — the precedent of the false difference is in the strict-criterion bullet and in the RenameOracles section) |
| mapping out | 599 lines exactly, the direction `restored -> obfuscated:`, dotted, no header and no date; 20 twin lines with `$$twin` (the spot check `…TextFieldSelectionManager$updateClipboardEntry$1$$twin1 -> lo2:`) |
| split | `library 642 entries / 642 classes, rest 3379 entries / 3327 classes` (642 + 3327 = 3969 — every class of the input); verdicts `library LIBRARY 642; rest APP 143 MIXED 54 UNKNOWN 3130`; `library.jar` 783 KB, `rest.jar` 3.4 MB |
| signatures | none in either part (the input holds none either) |
| placement | the applied class sits in `library.jar` under its new name (`androidx/core/view/WindowInsetsCompat.class`, no `a13.class`); the twins follow the verdict of their band (the reading 3): 14 LIBRARY-band twins in `library.jar` under `…$$twin<N>`, 6 APP-band twins in `rest.jar` — 14 + 6 = 20 |

The heap of the apply phase: `-Xmx26g` is the configuration of three successful runs
(peak resident 25.7–27.7 GiB); `-Xmx24g` dies OOM inside the post-check — the check
holds the input space, the renamed copy and both link snapshots at once (the
`Renamer.Rehearsal` cost of every `check()`, the known limitation). Long (~1 hour) runs
must not live in the background shells of the agent — a detached `setsid` process with
a completion marker survives the session.

## Spike: the method-region provenance (6.4)

The research spike of the stage 6, task 6.4a: the provenance of the code of the
unresolved classes — merged and inlined ones — explained region by region. The spike
lives wholly in the test tree (`RegionProvenanceSpike` of the bench/spike group beside
its two tests) and touches nothing of the matcher: no verdict, no anchor, no name, no
rename, no split — the boundary is pinned by `RegionSpikeBoundaryTest` (a region match
of the spike gives a `DIRECT` row of the spike report while the default match run over
the same fixture is byte-identical before and after the spike). The verdicts
`DIRECT`/`INLINED`/`AMBIGUOUS` (with the two service states `PARTIAL`/`NONE` of the
report) are report-only; the numbers below are taken, not assigned — the protocol
constants were fixed before the first measured run and stand in the source.

### The protocol

- **The unit** is one <em>input region × donor segment</em> pair, never "a method maps
  to one donor". A region is a strict-channel segment of a method of a pool class; a
  donor segment is the same shape over the methods of the base variants.
- **Events.** One normalized 64-bit event per instruction — the normalization of the
  prototype `MatchSpikeC` in its dex2jar-tolerant form (the `ldc` forms merged, the
  branches by the opcode alone, the slots dropped, `self`/`other` for the internal
  owners, the constants and the external member names kept). One reading the prototype
  did not take: the universe of the normalization is **shared between the sides** — a
  class is `other` when it is known to either side — so an input reference to a library
  class spelled by name and the donor reference to the same class spelled internally
  normalize alike. A switch contributes no event: it is a boundary.
- **Segments (dispatcher-aware, catch-filtered).** A body is cut at the switch
  instructions (92% of switch methods diverge through dex2jar — the measured ceiling of
  the research 4.5) and at the exception-table boundaries (83% of catch methods
  diverge). A segment touching a try range or a handler is *catchy*; catchy segments
  and segments of undecodable bodies stay out of the primary channel on both sides and
  are counted (the measured cost of the filter is below). Segments under 10 events stay
  out too. The cut points measured on the dataset: the donor side left out 7 239 catchy
  and 87 938 small segments of 158 577 cut; the input side left out 3 534 catchy and
  6 649 small, and indexed 8 347 regions of 569 988 events.
- **k-grams and the index.** k=3 inside one segment; an inverted index over the donor
  segments (grams in more than 1024 segments are not indexed; a gram weighs
  `ln(Nseg/df)`); the candidate accumulation takes grams of df ≤ 256 only. The postings
  pack a 43-bit gram prefix and a 21-bit segment id — a documented truncation whose
  collision space over the 3.0M distinct grams of the base is a fraction of one pair.
- **The local alignment.** The matching k-grams of a candidate pair give the anchors;
  the patience line selects the longest chain of anchors with increasing positions on
  both sides (skips admitted — the converter and the inliner insert and drop events);
  the chain answers with `fwd` (the share of the region events it covers) and `rev`
  (the share of the segment events). A pair is evidence at `rev ≥ 0.60` and
  `fwd ≥ 0.30`; the region candidates are the top 40 segments by gram weight.
- **The verdicts (report-only).** `AMBIGUOUS` when a donor class of another name stands
  within 0.15 of the best pair (both at least 0.60); else `DIRECT` at the double-high
  gate (fwd and rev ≥ 0.85); else `INLINED` when the union of the accepted pairs covers
  ≥ 0.85 of the region; else `PARTIAL`; else `NONE`. In the region rows of the report
  the `fwd`/`rev` cells belong to the pair the global assignment gave the region, while
  the verdict stands on the best pair of the region — the two can differ.
- **The global non-overlapping coverage.** Per class the evidence pairs sort by covered
  segment events; the greedy accepts a pair when the region, the donor method (the
  method key across the variants) and the donor segment are all unused — one donor
  method explains at most one region, the contributions of a class never double-book a
  region. The class coverage counts **region-side** covered events (an early draft
  counted the donor side, which inflates a big donor segment over a smaller region —
  the published run counts the region side).
- **The would-be verdict (report-only).** The executable rule of the plan line 396:
  `APP` when an application donor stands among the assigned pairs; else `LIBRARY` when
  the library donors cover ≥ 0.85 of the class region events; else `MIXED` at ≥ 0.20;
  else `NONE`.

### The measured run (the full pools, 2026-12-14)

`RegionProvenanceSpike` over `fresh-2026-12-12`, the pools of the stage 5 baseline
report (`match-report.tsv` of the safe default): MIXED 54, M-STRUCTURE 1161,
M-RECALL 996, and beside them M-WEAK-EVIDENCE 370; the truth v2 of the dataset. Two
runs of one command line write byte-identical tables (the report files; the timing
line goes to the stdout of the run only). The full tables live in the stage 6 report;
the summary:

| metric | MIXED 54 | M-STRUCTURE 1161 | M-RECALL 996 | M-WEAK-EVIDENCE 370 |
|---|---:|---:|---:|---:|
| candidate recall@1 | 13.0% | 3.2% | 4.2% | 0.3% |
| candidate recall@3 | 29.6% | 6.5% | 8.3% | 0.3% |
| candidate recall@5 | 37.0% | 10.1% | 13.5% | 0.3% |
| mean class coverage | 0.092 | 0.085 | 0.120 | 0.004 |
| would-be LIBRARY gains (library truth) | 1 | 10 | 43 | 0 |
| would-be LIBRARY flips (application truth) | 0 | 0 | 3 | 0 |
| would-be APP additions (application truth) | 2 | 10 | 17 | 0 |
| would-be APP on library truth | 0 | 10 | 5 | 0 |

The regions: 8 347 strict-channel regions, verdicts DIRECT 103, INLINED 49, AMBIGUOUS
562, PARTIAL 651, NONE 6 981 — AMBIGUOUS dominates the explained regions (the
boilerplate of `equals`/`hashCode`/small constructors matches many donors at the same
similarity). The assigned region→donor pairs: 1 359, of which 331 (24.4%) carry a
donor among the contributors of the truth (the truth names the owners of inlined
members at the class granularity — the published boundary of the check).

The strict variant of the decision material: count toward the would-be verdicts only
the assignments of the DIRECT/INLINED regions — 9 LIBRARY gains, **0 flips**, 2 APP
additions, 0 wrong-kind APP.

The cost: base read 21.9 s (104 jars + the application base, 142 390 methods with
code), index 0.36 s, match 7.4–7.7 s, wall ≈ 31 s per run, peak resident 1.25–1.33 GiB
at `-Xmx8g`. The run is cheap enough to iterate.

### The reading for the owner

- The channel sees real provenance the class-level matcher does not: the DIRECT rows
  name the merged donors of the pools (`SubstituteLoggerFactory`, `TransferParameters`,
  `EnumEntriesList`) at a 24.4% pair precision, and the strict variant is clean —
  9 LIBRARY gains with 0 flips.
- The wide variant (every assignment counts) would add 54 LIBRARY verdicts on library
  truth — against 3 flips (0.47% of the 637 application-truth classes of the CLI truth;
  the baseline carries 1 false) and 15 would-be APP verdicts on library truth, a wrong
  direction the hard gates of the plan do not count today.
- The candidate stage (the gram shares alone) is weak — recall@5 of 10–13% on the two
  big pools — while the alignment stage carries the signal; the recall@K column is the
  lower bound of what the channel sees, not its ceiling.
- M-WEAK-EVIDENCE is structurally out of reach: 370 classes hold 8 strict-channel
  regions in total — there is nothing to align.
- The optional sub-spike of the DEX line-position channel was **not performed** (the
  time-box of the spike went to the primary channel and its variants; the inputs stand
  in the dataset, `dex-release/classes.dex`, no obstacle — the channel stays open).

### The decision of the owner (the acceptance 6.5, 2026-12-14)

The channel is **not included** in the executable verdicts — it stays report-only.
The grounds: (a) the plan gates the inclusion of a mechanism on **≥ 2 applications**
and one is available (the accepted deviation of the stage) — nothing of the stage 6
may go the executable way; (b) the wide variant (+54 `LIBRARY` = +1.6 p.p., 3 flips
of 0.47% on the weak `AMBIGUOUS` regions of 12–17 events) is not enough against the
goal of +190 classes up to the 25% fullness, and the strict one (+9, 0 flips) is
marginal; (c) the candidate stage is weak (recall@5 of 10–13% on the big pools), the
signal carries the alignment; (d) the unexplored DEX line-position channel may
strengthen the candidate stage — an open channel for a re-evaluation when a second
application appears. Nothing of the stage 6 enters the matching: the bench pins
(the false `LIBRARY` at exactly 1, the recall 641±35) are not moved by any mechanism
of the stage.

*Last updated: 2026-12-14*

## The class naming of R8 (task 6.2, R1–R3)

The research of the class naming order: what the R8 sources say (R1), whether the
measured naming-order law holds across R8 versions (R2), how consistent the order is
between the anchors of the matcher (R3), and whether the anchor-interval priority may
be built (R4 — not built). The spike lives wholly in the test tree beside the 6.4 one:
`NamingOrderSpike` (the dataset reading: mapping, output jar, match report, the
matcher's own anchors) with `NamingOrderSpikeTest` (bench group, the light run, form
and byte-identity), and `NamingOrderR8Runner` with `NamingOrderFixtureTest` under the
`r8-fixtures` profile (the R2 version matrix over the fixture shape; the runner
carries its own synthetic sources of 60 renamable classes and leaves the fixed list
of `R8Fixtures.sources()` and the stage 1 fixture tests untouched). The matcher
package and `handler/KnownMatch` are not changed; the spike writes only into its own
output directory (`--out`).

### R1: the algorithm in the sources (revisions pinned)

The public repository is `https://r8.googlesource.com/r8`. The tag of the dataset
compiler **`9.5.29` exists** (annotated tag `f1d02c086438eeb5e8399d4596198a2825a1a074`,
peeled to the commit `5a601911729a8d0aad8c41580cabed9126d0afc9` "Version 9.5.29").
**A tag `9.6.0-alpha09` does not exist in the public repository** (verified by
`git ls-remote` — no ref matches `9.6` beyond the release branch `refs/heads/9.6`); the
closest public revision of the fixture pin is the commit `713d683b` "Version
9.6.0-alpha09" on that release branch (424 commits behind its head
`37a1cd77f902e1eb4b4bf3ac58a381bbfe9b87a8`). The three files the naming lives in —
`ClassNameMinifier`, `Minifier` (both of the package `com.android.tools.r8.naming`)
and `SymbolGenerationUtils` (the package `com.android.tools.r8.utils`) — are
**byte-identical between the tag `9.5.29` and the commit `713d683b`**, so one reading
covers both revisions.

The algorithm, as the sources spell it:

- **Entry.** `Minifier.run` builds the `MinificationClassNamingStrategy` (or the L8
  variant under library desugaring) and `new ClassNameMinifier(appView, strategy,
  appView.appInfo().classesWithDeterministicOrder())`, then `computeRenaming`.
- **The iteration order.** `DexApplication.classesWithDeterministicOrder()` sorts the
  program classes by their `DexType` natural order; the visitor
  (`CompareToVisitorWithSyntheticEquivalence.visitDexType`) compares the descriptors
  lexicographically. **Repackaging runs before the minifier** (`R8.java`:
  `Repackaging.run` at line 803, `new Minifier(...)` at 879), so the sorted
  descriptors are the repackaged ones: with the package obfuscation of the bench
  everything lands in one package and the order inside it is the order of the simple
  names — with the inner names `Outer$…` sorting **before** their outer, because `$`
  (0x24) sorts before the `;` (0x3B) that closes an outer descriptor. The measured
  "families walk together, the parent after the descendants" is this sort, not a
  family mechanism: in the default path there is none.
- **The reserve pass.** The classpath types (including pruned ones), the kept classes
  (`reservedDescriptor`) and the missing classes are registered as used — the used
  set is **global and case-insensitive** (`StringUtils.toLowerCase`).
- **The counter is per namespace.** `ClassNameMinifier.Namespace` holds
  `dictionaryIndex` and `nameIndex` (starting at 1); a namespace is one (repackaged)
  package (`getStateForClass`) or, when `keepInnerClassStructure()` is on (the
  `Signature` or `InnerClasses` attribute kept — `InternalOptions.keepInnerClassStructure()`),
  one renamed outer class (`getStateForOuterClass` renames the outer **first**, when
  the first inner of it appears; the dataset of the bench keeps the attributes, yet
  only one renamed inner of 2716 carries the `$` shape — the live contexts of the
  InnerClasses attributes do not survive the shrink for the rest).
- **The dictionary.** `-classobfuscationdictionary` entries are consumed first, in
  order, per namespace (`nextString`); generated names skip the dictionary entries
  and `RESERVED_NAMES` ({boolean, byte, char, double, float, int, long, short, void,
  it, by, do, if}) — **every skip burns a counter value** — and the Android `R`
  names; the collision loop repeats while `isUsed`. The bench carries an empty
  dictionary.
- **The generator.** `SymbolGenerationUtils.numberToIdentifier(nameIndex,
  DONT_USE_MIXED_CASE)`: a bijective numeration over `IDENTIFIER_CHARACTERS` =
  `0123456789a…zA…Z` with the casing off — the position 0 (printed **first**,
  little-endian) cycles base-26 `a…z` (the letters, offset +10), the following
  positions cycle base-36 `0123456789a…z` digits first. So 1→`a` … 26→`z`,
  27→`a0`, 28→`b0` … 52→`z0`, 53→`a1` … 962→`zz`, 963→`a00` …
- **The dangling pass.** After the class pass, `renameDanglingTypes` renames pruned
  types still spelled in signatures through the default namespace — the names of this
  pass continue the counter **after** every class-pass name (measured: the one
  dangling rename of the dataset, `_COROUTINE._BOUNDARY` → `u23`, holds the maximum
  counter value 3843 and is absent from the output jar).

**"62, not 36" explained.** The naive expectation — 36 groups, one per senior digit —
fails twice. First, the junior digit cycles **26** values, so the senior digit
advances every 26 consumed counter values, not 36. Second, the observed "groups" are
the runs of the last character along a sorted order, and every exclusion fragments
them: the kept and synthesized classes sit inside the counter without being counted,
the dangling types and the reserved words burn values invisibly, and the families and
the simple-name ties reorder the sorted sequence against the counter. The measured
numbers stand beside the recorded evidence: 68 runs along the bare simple-name order
(664 along the full original name — the fragmentation regime of the recorded 737 on
`14b76d5` and 62 on `e18c5a7`; the old builds keep their recorded numbers as
evidence, the exact old sort key was not preserved).

**The model of the 2026-12-11 research — confirmed with three refinements:** the
junior digit prints first (little-endian); the families are the descriptor sort (the
default path has no explicit family logic, and in the inner-attribute path the parent
renames *before* the children); the same-name ties of different packages resolve
through the repackaging numeric suffixes — the 50 mismatches of the simulation below
are exactly these ties.

### R2: the version matrix (`NamingOrderFixtureTest`)

The fixture shape: 60 renamable synthetic classes (48 probes with two inner classes
every eighth, plus the kept `Main`), RENAME_ONLY, the pinned R8 of the profile; both
artifacts offline. The dataset cell reads `fresh-2026-12-12` (compiler 9.5.29 from
the `mapping.txt` header; 3969 classes of the input, 2716 renamed clean + 1 dangling
+ 1126 synthesized-renamed + 128 kept + 673 removed).

| Сборка | Версия R8 | Доля имён в порядке простого имени | Цепочек (старший разряд) | R1-симуляция по порядку дескрипторов |
|---|---|---|---|---|
| фикстуры (60 классов) | `9.6.0-alpha09` | 58/58 = **100%** | 43 runs | 60/60 exact, monotone |
| фикстуры (60 классов) | `9.6.1` | 58/58 = **100%** | 43 runs | 60/60 exact, monotone |
| датасет `fresh-2026-12-12` | `9.5.29` | 2418/2713 = **89.1%** (295 инверсий) | 68 runs (664 по полному имени) | 3789/3839 exact (98.7%), monotone, 50 расхождений = связи имён |
| старая сборка `14b76d5` | `9.5.29` | не пересчитывается: mapping утрачен | записанные 737 (`14b76d5`) / 62 (`e18c5a7`) — evidence | — |

**The law is confirmed on both fixture versions** (every name follows the
simple-name order, the counter simulation is exact and monotone) **and on the
dataset** at 89.1% along the bare simple-name order — while the descriptor-order
simulation, the true iteration order of R1, is **monotone with 98.7% exact hits**: all
295 inversions of the simple-name reading are the family shape (`Outer$Inner` sorts
before `Outer`) and the same-name ties — the model explains every deviation it
predicts. The second version of R8 confirms the law (the gate item of the line 551).

### R3: the anchor pairs and the interval oracle (`NamingOrderSpike`)

The anchors are the exact `MatchResult.anchors()` of the safe-default matcher over
the dataset — **704** (the stage 5 baseline; the heavy run of the spike reproduces
the number): 120 kept classes and 584 classes with proven names, of which 501 sit on
renamed classes with decodable counter names — the other proven names spell originals
the mapping does not list (the merged-away originals). The pairs are the anchors adjacent by counter
value; a pair is
value-consistent when every clean renamed class whose counter value lies strictly
between the anchors carries a simple name strictly between the anchors' simple names.
The oracle narrows the base dictionary (17 552 variants, 16 757 distinct simple
names) to the simple names strictly between the anchors around an undecided
single-source class and checks the truth source inside. Two heavy runs write
byte-identical tables.

| Метрика | `fresh-2026-12-12` (9.5.29,matcher-якоря 704) | записано за `14b76d5` (evidence) |
|---|---|---|
| Пары якорей с чистыми классами между | 362 | 453 |
| Непротиворечивые пары | **277 = 76.5%** | 208 = 45.9% |
| Оракул «истина в интервале якорей» | **1025 из 1184 = 86.6%** | 142 из 356 = 39.9% |
| Медианное окно кандидатов | 51 из 17 552 (сужение ×344) | 9 из 17 496 (×1944) |

The fresh build is roughly twice as consistent as the old one — but **the R4
threshold of the plan (≥ 95%) is not reached**: 76.5% over the exact matcher anchors
(75.0% over the proven-name rows of the baseline report, 79.4% over the strongest
scored subset — every variant stands far below the line).

### The decision on R4 (task 6.2d — not performed)

R1 described the algorithm and the model was confirmed; R2 confirmed the law on the
second version of R8; **R3 measured 76.5% of value-consistent anchor pairs — below
the 95% the plan demands for the self-check** — so the priority mechanism is not
built: the candidates are not narrowed, no flag of `MatchOptions` appears, the
off-run equals the baseline by construction. The gates of the line 551 stay unmet in
their checkable part (the false-rate and the recall gain were never measured — the
mechanism they gate does not exist), and the direction the measured numbers give —
the oracle narrows ×344 for 86.6% of the undecided single-source classes — is a
candidate-prioritization signal, not the proof the plan's self-check demands. The
research closes report-only: the counter model of R1 explains every name of the
dataset except the ties, the law holds across the versions, but the order between
two anchors is not predictable enough to gate a verdict on.

*Last updated: 2026-12-14*
