# Known-Class Match

## Overview

The `KnownMatch` handler recognizes the classes of an obfuscated application against a
base of known libraries and application classes: it reads the input jar, the base and —
for the acceptance run — the mapping R8 emitted, and reports one verdict per class. The
plan is `classfile-known-class-match-plan.md` (a sibling of the repository); the bench,
the mapping reader, the truth model and the evaluation it builds on live in
[Known-Class Match — the Bench](../design/07-known-class-match.md).

Stage 1 ships the plumbing: the command line, the report TSV, the summary with its
`RESULT:` line, the exit codes and the evaluation mode. Stage 2 adds the foundation the
matcher of stage 3 compares on: the fingerprint of one class — the structural facts and
the local tokens `S`, `N`, `C`, `F`, `D`, `V` (see below) — and the platform names with
the composite provider of external declarations over the platform jar. Stage 3 completes
the handler: the base of `KnownIndex`, the matcher with its pass 0 anchors and its
pass 1, and the report — the default mode really matches, and every `UNKNOWN` carries
the code of the rule that fired where the skeleton once wrote `M-NOT-BUILT`.

## Command line

```
java -cp <classes> annotate4j.classfile.manipulator.handler.KnownMatch \
  --known known/lib --known-app known/app-classes.jar \
  --mapping mapping.txt --expect-mapping \
  --report match-report.tsv \
  obf-release.jar
```

- `--known <path>` — the base of the libraries, repeatable: a jar, a directory of jars
  or an `.aar` (its `classes.jar` is read).
- `--known-app <path>` — the base of the application classes, repeatable, same shapes.
- `--platform <path>` — the platform jar the members resolve against, for example
  `android.jar` (stage 2): the composite provider of the external declarations reads the
  classes of the jar first and falls back to the platform of the running machine behind
  it, so the classes of the JDK stay known — android.jar does not replace the platform
  of the machine. The run names the platform in its summary with a `platform: <path>`
  line; without the option the provider of the machine answers alone.
- `--mapping <path>` — the mapping of the run; the truth and the evaluation read it.
- `--expect-mapping` — after the run, evaluate the report of the run against the
  mapping and add the metrics of the plan section 6 to the summary.
- `--evaluate <report>` — evaluate an existing report TSV against the mapping and match
  nothing; this is how the prototype reports of the bench are scored.
- `--vendored-prefix <prefix>` — the vendored prefixes of the dataset manifest, slash
  form, repeatable.
- `--rule <string>` — the overrides of the thresholds, `key=value` pairs joined by `;`
  (`minR=0.05;minRare=1`). The keys are the parameters of `MatchOptions` below; an
  unknown key, a missing `=` or a value that does not parse is a wrong command line —
  exit 2, nothing ran. The overrides compose over the safe defaults, and the summary
  spells the effective options in its `rules:` line.
- `--report <path>` — the report TSV, `match-report.tsv` by default.
- `--rename <out.jar>` — apply the verdicts of the run: rename what the match proved
  (the primary rows with a name, the task 5.1) and write the jar. The flag demands
  **exactly one** input jar — anything else is a wrong command line, exit 2, nothing
  ran — and cannot combine with `--evaluate`. With `--expect-mapping` the gates of the
  plan hold before anything is applied: a failed gate renames nothing and writes
  nothing (exit 1). The apply writes its own report beside the match report and prints
  its lines into the summary (the apply pipeline below).
- `--mapping-out <file>` — write the mapping of the applied class renames in the
  R8/ProGuard format, the standard direction `restored -> obfuscated:` (the task 5.3).
  The input of the truth stays `--mapping`: the two names live side by side — `--mapping`
  is what the run reads, `--mapping-out` is what it writes. In v1 the flag is legal
  **only together with `--rename`** — without it the command line is wrong, exit 2 —
  and the file is written only after the destination is published, so the mapping
  always matches the written jar (a run that publishes nothing writes no mapping).
- `--split <directory>` — split the input into the two parts `library.jar` and
  `rest.jar` by the executable verdicts of the run (the task 5.3). The flag demands
  exactly one input jar, like the other apply flags, and cannot combine with
  `--evaluate`. Without `--rename` it is legal and splits the input space under its
  own names; with `--rename` it runs after the renamed jar is published, over the same
  renamed space — the parts hold the renamed classes, the counters stay by the verdicts
  of the input rows. A failed rename (the gates, or the post-check that refused the
  destination) skips the split: exit 1, no parts.
- the operands — the obfuscated input jars of the run.

## Exit codes

- **0** — the run is fine; ordinary `UNKNOWN` verdicts and warnings are allowed.
- **1** — the run failed, or the acceptance gates of the evaluation failed (more than
  1% false `LIBRARY` on application truth, or any wrong-kind name).
- **2** — the command line or the preflight is wrong, and nothing ran.

The summary on stdout ends with `RESULT: OK` or `RESULT: FAILURES=<n>`, where n is the
number of failed gates and failures; every failure is listed with its numbers above.

## The apply pipeline (stage 5, task 5.1)

With `--rename <out.jar>` the run applies its own verdicts through `Renamer`:

- the requests are the rows with a proven primary and a name; the new name is the
  first element of `names()`. The rows without a name — contributor, merged,
  verdict-only, `M-TAKEN`, `LIKELY_LIBRARY` — give no request; a class that already
  carries its awarded name (a pass 0 anchor of an unrenamed jar) is reported as
  already named. The twins of the decision D7 join since the task 5.2: renamed
  although nothing is proven about their primary, each under the common prefix of the
  alternatives of its group and the suffix `$$twin<N>` — `N` by the sorted order of
  the obf names of the group, from 1; the true candidate never becomes the name of a
  twin, not even when the classes and the alternatives are equal in number. An empty
  common prefix (the alternatives of different top packages) falls back to the prefix
  `twin`, so the name reads `twin$$twin<N>`. What the rename mechanism refuses (for
  example a renaming that breaks a package-private use from a class the run does not
  rename, or a twin name the jar already holds) is left as it is and reported with the
  codes of `Renamer` — a refused request is **not** a failure of the run;
- the jar is written into a sibling staging file `.<name>.staging.jar` of the
  destination and read again; the destination is replaced only when the post-check is
  green — the oracles of `RenameOracles` over the re-read jar with the same platform
  provider the renaming used, the entries and the unpacked content compared with the
  input. On a red post-check the staging is deleted, the destination stays as it was,
  and the exit is 1;
- the signatures (`META-INF/*.SF`, `*.RSA`, `*.DSA`, `*.EC`) are removed when class
  files changed, with the count in the summary (`W-SIGNATURES-REMOVED n`).

The apply report stands beside the match report: `<name>-apply.tsv` (UTF-8, sorted by
`obf`), the header `obf	action	new	code`, one row per request:

```
obf            action    new                   code
a/Greeter      RENAMED   lib/greeter/Greeter
a/Hidden       KEPT                            E-ACCESS-BROKEN
a/Twin1        RENAMED   lib/twin/Te$$twin1
lib/extra/Kept KEPT      lib/extra/Kept
```

The `code` cell carries the codes of `Renamer` (`;`-separated) for a refused request
and stays empty for a renamed one and for an already-named row. The summary lines of
the pipeline (between `report:` and `RESULT:`):

```
rename: requested N, applied K, refused R
rename: unchanged U already named
rename refused: E-ACCESS-BROKEN 1
write: <path> (W-SIGNATURES-REMOVED n)
publish: <path>
```

`requested` counts every row of the apply report; `publish:` names the published jar,
or reads `publish: not published (post-check failures n)` when the post-check refused
the destination — then every found line is printed verbatim as `post-check: <line>`
before the `RESULT:` line. The match TSV and its pins do not change.

## The mapping out (stage 5, task 5.3)

With `--mapping-out <file>` the run writes the mapping of what it applied — the file
stands beside the published jar and is written **after** it, so a mapping always
describes the jar it came with:

- the format is the R8/ProGuard mapping, the direction of the line being
  `restored -> obfuscated:` — the restored name first, exactly as `MappingFile.parse`
  reads the truth of a run. The names are dotted (`com/example/Foo`), the members are
  not spelled (v1 restores the classes only);
- the lines are built over the **applied** class renames alone: a refused request is
  out (it kept its obfuscated name), an already-named row is out (nothing was
  applied), the twins of the decision D7 are in under their `prefix$$twin<N>` names;
- the lines are sorted by the restored name, the file is UTF-8, and it holds no
  header, no date and no comment: two runs of one command line write a byte-identical
  file;
- `MappingFile.parse` reads the file as an **independent consumer**: the parse keys
  every class by the obfuscated side of its line, so `originals(obf)` holds the
  restored name of the applied row — the pairing of `-apply.tsv` and the mapping
  agrees row by row.

## The split (stage 5, task 5.3)

`--split <directory>` writes the two parts of the plan — **`library.jar`** and
**`rest.jar`**, the names fixed — into the directory:

| what | where it goes |
|---|---|
| a class of a row with the verdict `LIBRARY` | `library.jar`, every class file of the family |
| its multi-release versions (`META-INF/versions/N/…`) | behind their base class: a family is never separated |
| a class of any other verdict — `APP`, `MIXED`, `UNKNOWN`, `LIKELY_LIBRARY`, the twins | `rest.jar` |
| every non-class entry — resources, the manifest, the directory entries | `rest.jar` |
| the signature entries (`META-INF/*.SF`, `*.RSA`, `*.DSA`, `*.EC`) | **neither part** — unconditionally, the parts are incomplete jars |
| a class file with no match row (a module descriptor of the input) | `rest.jar` |

Both parts are written even when empty — an empty part is an empty jar. The parts are
written by the filtered writer of the space package (`EntryJarWriter`) over the stored
entries: the unchanged classes keep their original bytes, the renamed ones are taken
under their new paths from the applied space, and the parts keep the order of the
input. The parts are not self-contained — no rename oracle is applied to them — and
their publication is the writer's own temporary-file-and-move protection.

With `--rename` the split runs after the renamed jar is published, over the same
renamed space: the classes are addressed through the applied map «new → obf», so the
part of a class is decided by the verdict of its input row while its bytes are the
renamed ones. Without `--rename` the split addresses the input names directly. When
the rename phase failed — the gates blocked it, or the post-check refused the
destination — the split is not performed and the exit is 1.

The summary carries the split on two lines, after the pipeline lines:

```
split: library 14 entries / 7 classes, rest 10 entries / 3 classes
split verdicts: library LIBRARY 7; rest UNKNOWN 2, LIKELY_LIBRARY 1
```

The first line counts the entries and the class files of the parts; the second is the
census of the verdicts of the parts in the fixed order `LIBRARY, APP, MIXED, UNKNOWN,
LIKELY_LIBRARY`, only the non-zero counts — the counts follow the verdicts of the
report rows. A failed part write is printed as `split: the part … cannot be written: …`
and fails the run (exit 1); the other part is still written.

## The report (stage 3)

The report TSV holds one row per class of the input, with the columns of the plan
section 4.6:

| column | what |
|---|---|
| `obf` | the binary name of the class of the input |
| `verdict` | `LIBRARY`, `APP`, `MIXED`, `UNKNOWN`, or the experimental `LIKELY_LIBRARY` of the wave (the task 4.4, only with `--rule wave2=true`) |
| `kind` | the kind of the outcome (the stage 4, task 4.3): `full` when the verdict carries awarded names, `verdict` for a verdict without a name the passes wrote, `contributor` when the analysis explained the class with one source, `merged` with two and more sources, `none` when nothing explained the class — the evaluator counts the primary names over the `full` rows only |
| `names` | the awarded names, the primary first; when no name is awarded — the alternatives of the band, so the list stays in the report for the twins and for the lost uniqueness too; pipeline-separated |
| `category` | the truth category of the plan (1 kept, 2 renamed, 3 merged, 4 synthesized) |
| `truth_verdict` | the provenance kind of the truth: `LIBRARY`, `APP` or `VENDORED` |
| `stats` | the numbers in the shape `R/P/rare/alts` with a decimal comma; an anchor carries none; the rules that stop before a winner spell the code alone, the rules after a winner keep both, the code and the numbers (`M-RECALL 0,50/1,00/1/0`); a contributor row spells `cov=<share> src <name>=<share>...` |
| `truth` | the contributors the truth names, sorted, in brackets |

The three truth columns (`category`, `truth_verdict`, `truth`) fill only when the run
was given `--mapping`; an ordinary run leaves them empty, and a class the truth says
nothing credible about keeps them empty even with a mapping given. Two runs of one
command line write byte-identical reports: the match is deterministic.

## The summary (stage 3)

Under its `known-class match` header the summary lists one `input <path>: N classes`
line per input, the base line — `known: <classes> classes, <variants> variants of the
base (<library> library sources, <app> application sources)`, with a
`base diagnostics: n` line when the base read met anything worth naming — the
`platform:` line with `--platform`, the effective options in the `rules:` line, and the
counters of the run: `verdicts: LIBRARY n, APP m, MIXED k, UNKNOWN l, LIKELY_LIBRARY p`,
`problems:` with the counts of the reason codes (the counts descending, the codes
breaking the ties; `problems: none` when every class took a verdict), `anchors:` and
`twins:`, the wave line `wave2: off` (or `wave2: n LIKELY_LIBRARY`), then the `report:`
path. With `--expect-mapping` the metrics of the evaluation follow, and the summary ends
with `RESULT: OK` or `RESULT: FAILURES=<n>`.

The `anchors:` line spells the growth of the anchor map by the passes of the stage 4:
`anchors: 5 (pass 0: 1, pass 1: 2, pass 2: 5)` — the total first, then the size of the
map after the pass 0 and after every pass that a next pass followed, the last two
entries equal when the stop condition ended the run. A run that never grew the map
keeps the short form `anchors: 1` — the one-pass baseline of the stage 3.

Every fired rule gives one `MatchProblem`
(`src/main/java/annotate4j/classfile/manipulator/match/MatchProblem.java`) — the code,
the level, the numbers of the decision in the message and the class of the input as the
location, in the same record shape as the problems of the renaming. There is no error
level: the matching never refuses to work, it explains why a class stays unknown. The
contested outcomes warn (`M-STRUCTURE`, `M-PRECISION`, `M-AMBIGUOUS`, `M-TWO-KINDS`),
the plain reasons inform — a base that does not hold the class and a threshold that
held it back are what the profile is for.

## The fingerprint of one class (stage 2)

`Fingerprinter` (`src/main/java/annotate4j/classfile/manipulator/match/Fingerprinter.java`)
reads the immutable `Fingerprint` of one class of the model
(`annotate4j.classfile.structure.ClassFile`): the structural facts and the multiset of
the local tokens below, each a string with a type prefix. A token never spells a class of
the input: external is a class that is not in the input, and the renaming of the input
changes no token — the local fingerprint of every class survives a renaming of the class
and of every internal class it names.

The operands of the instructions are read out of the raw `code[]` array at the offsets
`InstructionWalker.walk(byte[])` of the model gives
([InstructionWalker](https://github.com/esavin/annotate4j-classfile/blob/master/src/main/java/annotate4j/classfile/utils/InstructionWalker.java));
the package imports no instruction model. An array the walk cannot decode to its end
gives the tokens of the instructions before the problem offset and one fact of an
incomplete read per method, which the report carries instead of silently truncating.

The facts: the kind (`CLASS`/`INTERFACE`/`ANNOTATION`/`ENUM`, from the access flags), the
category of the superclass (`NONE`/`OBJECT`/`INTERNAL`/`EXTERNAL`, without the name), the
number of interfaces and the counters of fields, methods and constructors. The counters
are the compatibility filter of the plan section 4.5 — a veto, never a proof.

The tokens and their normalization:

| prefix | what | from | normalization |
|---|---|---|---|
| `S:` | string constant | `ldc`, `ldc_w` → `CONSTANT_String_info` | the string, as is (`S:label-42`) |
| `N:` | numeric constant | `ldc`/`ldc_w` → `CONSTANT_Integer_info`/`_Float_info`, `ldc2_w` → `_Long_info`/`_Double_info`; `iconst_m1`…`iconst_5`, `bipush`, `sipush`, `lconst_0`, `lconst_1` | integer by value (`N:i:100000`), fractional by bits (`N:f:1069547520`, `N:d:4612811918334230528`) |
| `C:` | external class | `new`, `anewarray` (the component class), `checkcast`, `instanceof`, `multianewarray` (the array class, `C:[[I`), `ldc` of a class; the superclass; the interfaces; the `Exceptions` attribute | binary name, slash form (`C:java/util/ArrayList`); the source kind of every token — `new`, `anewarray`, `multianewarray`, `checkcast`, `instanceof`, `ldc`, `super`, `interface`, `exceptions` — stands in `Fingerprint.classSources()` |
| `F:` | reference to a member of an external owner | `getstatic`, `putstatic`, `getfield`, `putfield`, `invokevirtual`, `invokespecial`, `invokestatic`, `invokeinterface` | owner, name and descriptor whole (`F:java/lang/Math.abs:(I)I`); an internal owner gives no token |
| `F:` | reference to a member of an internal anchor | the same opcodes, the owner bound to an anchor | the original name of the anchor; the member name only when the platform holds it, the descriptor as the shape (`F:com/example/orig/Greeters.greet:()L*;`, without the name `F:com/example/orig/Greeters:()L*;`) |
| `D:` | form of a declared method | `method_info` | descriptor shape, `L*;` for every class type; the name only for `<init>`, `<clinit>` and the names the platform holds (`D:<init>:()V`, otherwise `D:(L*;)L*;`) |
| `V:` | form of a declared field descriptor | `field_info` | the descriptor shape: `V:I`, `V:[I`, `V:L*;` |
| `BC:` | the class creates, arrays or casts an anchor | `new`, `anewarray`, `multianewarray`, `checkcast`, `instanceof`, the operand bound to an anchor | the original name of the anchor (`BC:com/example/orig/Circle`), one token per reference |
| `SUB:` | the class extends an anchor or implements it | the superclass and the interfaces, an anchor among them | the original name of the anchor (`SUB:com/example/orig/Greeter`) |
| `B:` | the back-link: an anchor references a member of this class | the index «owner → referencers», the references of the anchors | like `F`, with the original name of the anchor source (`B:com/example/orig/Main.greet:()L*;`, without the platform name `B:com/example/orig/Main:L*;`) |

The names the platform holds are a constructor parameter of `Fingerprinter`, built from
the `--platform` jar by `PlatformNames`
(`src/main/java/annotate4j/classfile/manipulator/match/PlatformNames.java`): the plain
names of every method of every class of the jar that is neither static nor private — the
names no program may rename without breaking an override. The initializers are not in
the set: no method overrides them, and the `D` token keeps them by its own rule. Without
`--platform` the set is empty, and every `D` token but the initializers carries the
shape alone.

The weight of a token at the fingerprint level is its multiplicity in the multiset,
bounded by three: a constant repeated twenty times weighs no more than one repeated
three times, and `Fingerprint.count(token)` gives the uncapped count. This is the weight
the matcher of stage 3 sums into the `ln(N/df)` scores of the plan section 4.3; the
same weight bounds the control shares the survival test measures on the fixture —
«сохранилось» and «объяснено» for `S`, `N`, `C`, `F` and `V` — whose protocol and
measured table live in [the bench design](../design/07-known-class-match.md).

## The relational indexes and the anchor resolver (stage 2)

`MatchIndexes`
(`src/main/java/annotate4j/classfile/manipulator/match/MatchIndexes.java`) builds three
indexes over the fingerprints of the input and the relational reads beside them:

- **owner → referencers** — the classes that reference a member of the owner: the `F`
  tokens of the fingerprints spell the external owners, the relational reads hold the
  owners of the input, because a token never spells an internal name;
- **class → creators and casters** — `new`/`anewarray`/`multianewarray` stand in the
  creators list, `checkcast`/`instanceof` in the casters list, always different lists of
  one class; the external classes come out of the `C`-token kinds of the fingerprints,
  the classes of the input out of the relational reads, and the array creation stands
  under the class the operand names (the component of `anewarray`, the array class of
  `multianewarray`);
- **supertype → subtypes** — the internal superclasses and interfaces of the relational
  reads.

`ClassRelations`
(`src/main/java/annotate4j/classfile/manipulator/match/ClassRelations.java`) is the
per-class read behind the two internal indexes: the superclass and the interfaces of the
input with their names, the references the five creating and casting opcodes make to the
classes of the input (the component class of `anewarray`; the array class of
`multianewarray` names no member of the input, so it stands in the `C` tokens, not here),
and the member references whose owner is a class of the input. It is produced by
`Fingerprinter.relations(ClassFile, Set<String> inputNames)` over the same
`code[]` offsets the tokens come from.

`AnchorResolver`
(`src/main/java/annotate4j/classfile/manipulator/match/AnchorResolver.java`) turns the
indexes into tokens when anchors are bound. The anchors are a parameter — the map from
the obfuscated binary name to the original binary name (stage 3 binds them from the
base, the tests build them explicitly). For one class of the input the resolver gives:

- `F:` — the references of the class to the members of an anchor, with the original name
  of the anchor; the member name only when the platform holds it, the descriptor as the
  shape;
- `BC:` — one token per creating or casting reference to an anchor;
- `SUB:` — the supertypes that are anchors;
- `B:` — the back-links: which anchors reference the members of this class, with the
  original name of the anchor source and the platform rule of the `F` token.

Every token spells the original name, never the name of the input; without anchors — an
empty map — the resolver gives nothing, which is the behaviour of every pass before the
first anchor is bound. The tokens come out sorted and repeated as their references are:
the evidence is a multiset, like the fingerprint itself.

## The platform jar and the composite provider (stage 2)

With `--platform` given, the external declarations of the run are read by
`CompositeExternalDeclarationProvider`
(`src/main/java/annotate4j/classfile/manipulator/link/CompositeExternalDeclarationProvider.java`):
the platform jar first — `PlatformJarExternalDeclarationProvider` projects the classes it
holds straight out of their class files, no class of the jar is loaded into the machine —
and the platform of the running machine behind it. The classes of the JDK stay known with
a platform given, and the android classes are known only with the jar. One cache serves
both sources: a name is asked for once, every answer — a projection or an empty one — is
kept, and two queries of one name give one answer. The projection carries the whole
makeup the renaming needs: the flags, the superclass and the interfaces, every field,
method and constructor, and the signature-polymorphic methods of `MethodHandle` and
`VarHandle` marked by their own class-file bytes. The provider is what a run hands to
`new Renamer(space, options, externals)`; the wiring of the matcher — stage 3.

## The known base (stage 3)

`KnownIndex`
(`src/main/java/annotate4j/classfile/manipulator/match/KnownIndex.java`) is the base the
matcher ranks against, built at every run from the `--known` and `--known-app` sources.
A source is any of:

- a **jar** or a **zip** — every `.class` entry read once, in the order the archive
  holds it;
- a **directory** — walked sorted; every jar, zip and `.aar` inside is read, and loose
  `.class` files of the walk are read as artifacts of one class;
- an **`.aar`** — read through its `classes.jar`, which is extracted into a temporary
  file and deleted after the read;
- a single **`.class` file**.

`--known` names the LIBRARY sources, `--known-app` the APP sources; both are repeatable
and take the same shapes. The name of every class comes out of `this_class` of the class
file, never out of the entry path (the application jar of the bench keeps its classes
under `.../classes/` path prefixes); a module descriptor is skipped. The fingerprints of
the base follow the same `--platform` names as the input: a `D` token keeps a method
name only when the platform pins it, on both sides.

One binary name holds a **list of variants** — one per physical class file per
artifact — because a library often stands in the base in several versions; a
`META-INF/versions/N` file is a variant of its own with the version recorded. The base
reports what it met, it never refuses to work:

| diagnostic | when |
|---|---|
| `W-KNOWN-KIND-CONFLICT` | one name stands in both a LIBRARY and an APP source (the count and the names are on the index, both variants stay) |
| `W-KNOWN-DUPLICATE-CLASS` | one artifact holds the same binary name twice |
| `W-KNOWN-AAR-NO-CLASSES` | an `.aar` without `classes.jar` |
| `W-KNOWN-UNREADABLE-ENTRY` | a class file the model cannot parse |

Over the variants the index counts the document frequency of every token (in how many
variants it stands), the weights `ln(N / df)` — a token the base never holds is weighed
with `df` as one, so a weight is never `Infinity` — and the postings «token → the
variants holding it» for the tokens whose `df` is at most 3000; a token with `df` at
most 20 is rare. The multiplicity of a token in one class counts with the cap of three,
in the evidence weight of the variant as in the scores of the matcher. A class outside
the base holds no posting and no name: its match stays `UNKNOWN`.

## The matcher and its options (stage 3; the relational passes of the stage 4)

`Matcher`
(`src/main/java/annotate4j/classfile/manipulator/match/Matcher.java`) matches the
classes of the input against the base: the pass 0 binds the anchors, the pass 1 ranks
every class without a verdict over its local tokens, and the passes 2..K — the stage 4,
on by default — add the anchored relational tokens to both sides and grow the anchor
map after every pass, until a pass adds no new full verdict or `passes` runs out.
`MatchResult` carries one `ClassMatch` per class — the verdict, the names (the primary
first), the alternatives, the code of the fired rule, the twin group and the numbers —
plus the map of the anchors, the per-pass anchor counts and the options of the run.

### MatchOptions

The thresholds of the decision rules are the immutable `MatchOptions`
(`src/main/java/annotate4j/classfile/manipulator/match/MatchOptions.java`) with the
safe defaults of the plan (the decision D14, appendix B; the passes of the stage 4).
Every `with...` method returns a copy with one parameter changed — the object never
mutates, so the `--rule` overrides compose without side effects; `MatchOptions.parse(String)`
reads the `key=value;...` string of the command line over the defaults and rejects an
unknown key or a wrong value as a preflight error:

| parameter | default | what it does |
|---|---|---|
| `minEvidence` | 5 | the smallest evidence weight a decision may stand on |
| `minR` | 0.60 | the smallest recall of the winner (0.50 — experimental, not the default) |
| `minP` | 0.00 | the smallest precision of the winner; 0.00 turns the rule off, 0.05 is stricter |
| `minRare` | 2 | the smallest number of the matched rare tokens |
| `gap` | 0.15 | the smallest score gap of the next candidate behind the alternatives |
| `beta` | 0.50 | the exponent of the ranking score `R × P^beta` |
| `altR` | 0.03 | the width of the R band the alternatives are picked in |
| `maxAlt` | 8 | the widest list of the names one verdict may carry |
| `usePreservedNames` | true | false gives the pass 0 no anchors — the debug run of the plan; the anchors the passes grow stay |
| `passes` | 6 | the ceiling of the relational passes (K ≤ 6 of the plan); the run stops when a pass adds no new full verdict; `passes=1` is the one-pass local baseline of the stage 3 |
| `mixMinR` | 0.35 | the smallest recall a contributor step must reach over the remainder (the task 4.2) |
| `mixMinP` | 0.20 | the smallest share of the source a contributor step must explain |
| `mixRare` | 2 | the smallest number of the distinct rare tokens a contributor step must match |
| `mixGap` | 0.15 | the smallest recall lead over a rival that explains the same tokens |
| `maxSources` | 6 | how many sources one merged class may take at most |
| `libShare` | 0.85 | the non-overlapping explanation a contributor verdict needs for LIBRARY over MIXED |
| `wave2` | false | the experimental wave of the stage 4 (the task 4.4, the decision D20): the classes the passes and the contributor analysis both left unknown are re-decided under the wave thresholds and the passing ones take `LIKELY_LIBRARY` — off by default, measurement only |

`serialize()` spells the values in the `key=value;...` shape the summary prints, with a
decimal point and two fixed decimals, always in the same order — the safe defaults give
`minEvidence=5;minR=0.60;minP=0.00;minRare=2;gap=0.15;beta=0.50;altR=0.03;maxAlt=8;usePreservedNames=true;passes=6;mixMinR=0.35;mixMinP=0.20;mixRare=2;mixGap=0.15;maxSources=6;libShare=0.85;wave2=false`.
The default of six is the K ≤ 6 of the plan section 4.5 whose repeated runs the
appendix B carried into the safe default; `--rule passes=N` overrides it, and a run at
`passes=1` repeats the one-pass report byte for byte. The wave never reuses the run's
own thresholds: it re-decides on a copy of the options with `minR` 0.50, `minP` 0.08 and
`minRare` 1 (the constants `WAVE_MIN_R`/`WAVE_MIN_P`/`WAVE_MIN_RARE` of the D20
candidate configuration), so `--rule minR=…` never loosens the run itself.

### The rules and their codes

For every class of the input without a verdict the matcher gathers the candidates from
the postings of its tokens, weighs the evidence with the capped multiplicities and the
`ln(N/df)` weights of the base, ranks by `score = R × P^beta` (equalities: score → R →
P → binary name) and runs the rules in one fixed order; the first fired rule names the
outcome:

| code | when |
|---|---|
| `M-WEAK-EVIDENCE` | the evidence weight is below `minEvidence` |
| `M-NO-CANDIDATE` | no posting names a candidate |
| `M-STRUCTURE` | the best candidate fails the compatibility filter — no victory |
| `M-RECALL` | the recall of the winner is below `minR` |
| `M-PRECISION` | the precision of the winner is below `minP` (never fires under the default 0.00) |
| `M-RARE` | fewer than `minRare` distinct rare tokens match |
| `M-AMBIGUOUS` | the next candidate outside the band trails by less than `gap` |
| `M-TWO-KINDS` | the alternatives argue about LIBRARY and APP — no verdict |
| `M-NAME-AMBIGUOUS` | a verdict without a name: the band spans packages, exceeds `maxAlt`, or the class is a twin |
| `M-TAKEN` | the name went to another class of the input — an anchor, a twin group or a better score |
| `M-PARTIAL` | the sources of a merged class (the task 4.2) leave a residue unexplained; warns on a MIXED verdict, informs where APP or LIBRARY was obtained |

The alternatives are the candidates whose recall falls within `altR` of the winner's;
the name list is the band only when it shares one package and fits in `maxAlt`. Two
classes with equal fingerprints form a twin group before the uniqueness: they keep the
verdict and the alternatives, but no true name is given out inside the group, and no
member takes `M-TAKEN`. The verdict of a decided class is the kind of the winner's
name: LIBRARY or APP.

### The relational passes 2..K (stage 4)

From the pass 2 on the evidence of every class still without a verdict gains the
anchored tokens the `AnchorResolver` spells for the anchors bound so far —
`F:<original>…`/`BC:<original>`/`SUB:<original>`/`B:<original>…`, the original name of
the anchor source — and the candidate side reads the relational tokens the base
computed for every variant with the identity map of its own names. Both sides of every
share grow the same way: R is the matched weight over the whole evidence weight (local
and relational together), P the matched weight over the whole weight of the variant.
The relational tokens weigh with the same `ln(N/df)`, the same `DF_MAX` posting cut,
the same `RARE_DF` rarity and the same multiplicity cap of three as the local tokens;
their `df` counts the variants whose relational read spells the token. After every
pass whose map a next pass reads, every full verdict with an awarded name (one
package, ≤ `maxAlt`) becomes an anchor — obfuscated name → the first name of `names()`
— and its name is protected against every later claimant like a pass 0 anchor: a
singleton whose winner is anchor-held keeps the verdict and the numbers and takes
`M-TAKEN`. The run stops when a pass adds no new full verdict, `passes` being the
ceiling. A twin becomes no anchor; a class decided by an earlier pass keeps its row
and is not re-decided. `usePreservedNames=false` drops only the free anchors of the
pass 0 — the grown anchors and their gains stay.

The numbers of the decision travel in the `stats` cell of the report in the shape
`R/P/rare/alts` with a decimal comma and two decimals, for example
`1,00/1,00/2/1` — the shape the evaluation of the stage 1 reads. An anchor carries no
numbers: its verdict came from the preserved name, and its stats cell stays empty. The
rules that stop before a winner (`M-WEAK-EVIDENCE`, `M-NO-CANDIDATE`, `M-STRUCTURE`)
have no numbers to carry, so their cell spells the code alone; a rule that fired after
a winner keeps both, the code and the numbers, so a row carries its reason and its
numbers at once.

### The contributor rules of the merged classes (stage 4, task 4.2)

After the passes stop, every class still without a verdict is taken apart into its
sources by `ContributorRules`: the best candidate explains a part of the evidence, its
tokens are removed, the remainder explains the next one, up to `maxSources` sources.
Every step needs a recall over the remainder of at least `mixMinR`, a share of the
source of at least `mixMinP`, at least `mixRare` distinct rare tokens — and a lead of
`mixGap` over a rival, a candidate that explains the same tokens (the weighed overlap
at least half the best one's explanation). The verdict: APP when any source is a class
of the application base, LIBRARY when the non-overlapping explanation reaches
`libShare` of the evidence, MIXED otherwise. The compatibility filter of the passes
does not apply to a donor: a merged class holds more methods than any one of its
donors, and that is legitimate.

A contributor verdict says what the class is, never what it is called: the verdict
column takes MIXED beside LIBRARY and APP, the `names` cell stays empty (a contributor
is not a name — the truth category 3 of the plan forbids naming a merged class after
one of its donors), and the class becomes no anchor. The row carries the sources in the
`stats` cell in the shape `cov=<share> src <name>=<share>...` with a decimal comma —
the coverage of the original evidence and the disjoint share of every source in the
search order — with the code `M-PARTIAL` in front of it when a residue stays:

```
a/PartMix   MIXED    verdict        M-PARTIAL cov=0,80 src lib/donor/Alpha=0,40 lib/donor/Beta=0,40
a/Merged    LIBRARY  verdict        cov=1,00 src lib/donor/Alpha=0,50 lib/donor/Beta=0,50
```

The evaluation reads a contributor row like any verdict-only row: the primary metrics
count the `full` rows only, a MIXED verdict is neither recall nor a false LIBRARY, and
a contributor LIBRARY counts into the recall like a pass LIBRARY — the recall of the
run now comes from the two mechanisms together. The summary counts MIXED in the
verdicts line and `M-PARTIAL` in the problems line.

The `kind` column of a contributor row carries the source count (the stage 4, task
4.3): `contributor` for one source, `merged` for two and more — the five kinds of the
plan section 4.6 (`full`, `verdict`, `contributor`, `merged`, `none`) map one to one
onto the primary decision the plan names beside them (`PRIMARY`, `UNKNOWN`,
`CONTRIBUTOR_ONLY`, `CONTRIBUTOR_ONLY`, `UNKNOWN`), and the primary names of the
evaluation stay over the `full` rows: a `CONTRIBUTOR_ONLY` class carries no name, so it
cannot enter the exact-primary count and cannot misname. The truth category 3 of the
plan (a merged class) is never named after one of its donors: the contributor row holds
no name to take.

### The experimental wave LIKELY_LIBRARY (stage 4, task 4.4)

`--rule wave2=true` turns the weakened wave of the plan decision D20 on; the key is
`false` by default, and the summary spells it in the `rules:` line of every run. The
wave runs strictly after the contributor analysis and re-decides only the classes the
passes and the analysis both left without a verdict: the decision runs once more on a
copy of the options under `minR` 0.50, `minP` 0.08, `minRare` 1, and the classes its own
rules decide take the `LIKELY_LIBRARY` verdict — never `LIBRARY`.

The borders of the verdict, all pinned by tests: no name is given out and the band of
the wave decision is not published (the names at the loosened thresholds are the guesses
D20 refuses — the prototype measured 92–94% name accuracy there); the row carries no
anchor, and there is no later pass that could read one; a rename query or a `--split`
entry can never come out of it (the stages that apply names skip every row without an
awarded name); the class it decided is not re-decided, and a class the passes or the
contributor analysis decided is never taken by the wave. A wave row may carry the code
of the rule its own decision fired after the winner (`M-NAME-AMBIGUOUS` — the wave
proved the kind, not the name) by the usual code+numbers convention.

The summary publishes the wave on its own line: `wave2: off` under the default,
`wave2: 3 LIKELY_LIBRARY` when the run turned it on. The evaluation reads a LIKELY_LIBRARY
row into no gate and no recall: it is no false `LIBRARY` on the application truth (the
hard gate of section 6 never moves because of the wave), it joins no executable recall,
and the primary metrics skip it — the row carries no name. Against a baseline report the
evaluator counts the additions (`wave2 additions detected: n` with the R distribution of
the stats cells), split by the truth kinds beside it. The fullness of the wave is
published on this separate line and never enters the executable recall of 6.1.

## The acceptance runs (stage 3; re-pinned by the stage 4)

Two runs stand behind the numbers of the stage 3 acceptance (measured 2026-12-13, the
tables in [design/07](../design/07-known-class-match.md#the-acceptance-of-the-stage-3-task-34)):
the fixture run of the `r8-fixtures` group and the dataset run of the `bench` group.
The stage 4 (task 4.1) re-pinned the dataset run over the new safe default — `passes` 6
with the relational passes and the growing anchors; the recall moved 563 → 636
(16.8% → 19.0%) with the false verdicts staying at one and wrong-kind names at zero.
The task 4.2 pinned the contributor verdicts beside them: 73 more rows carry a verdict
after the contributor analysis (5 LIBRARY, 14 APP, 54 MIXED), the recall moved
636 → 641 (19.2%), and the safety numbers did not move (the tables in
[design/07](../design/07-known-class-match.md#the-relational-passes-and-the-growth-of-the-anchors-task-41)).

The fixtures, no dataset needed — the compiled fixture sources are the application
base, the obfuscated jar of the profile is the input, the mapping of the same run is
the truth (`KnownMatchAcceptanceTest`, runs under `-Pr8-fixtures`):

```bash
mvn -o -B clean verify -Pr8-fixtures,dex2jar -Ddex2jar.home=/path/to/dex-tools \
    -Dmaven.repo.local=<repository>
```

The dataset, the real command line of the bench stand — the run evaluates itself
against the mapping with `--expect-mapping` and exits 0 when the hard gates hold (the
false `LIBRARY` verdicts on application truth at most 1%, no wrong-kind name):

```bash
java -cp <manipulator classes>:<annotate4j-core jar>:<annotate4j-classfile jar> \
    annotate4j.classfile.manipulator.handler.KnownMatch \
    --known fresh-2026-12-12/known/lib \
    --known-app fresh-2026-12-12/app-classes.jar \
    --mapping fresh-2026-12-12/mapping.txt --expect-mapping \
    --report match-report.tsv \
    fresh-2026-12-12/obf-release.jar
```

The libonly run is the same line without `--known-app`; its report is evaluated
separately (`--evaluate <report>` with `--known-app` and `--vendored-prefix com/k2fsa/`
named), because without the application base the handler's own truth holds no
application classes and the gates would read nothing. The dataset run is pinned by the
bench test `KnownMatchBenchTest` (`-Dbench.dataset=/path/to/fresh-2026-12-12`, skipped
without it): it repeats the full run twice — the two reports must be byte-identical —
and the libonly run, then asserts the gates and the pinned numbers. The wave
measurement of the task 4.4 is the dataset line with `--rule wave2=true` added; its
report is evaluated against the baseline report of the safe default, the additions
counted with their truth kinds beside them — the bench test runs it as a measurement
and pins the counts separately, the default pins never reading the wave.

## The acceptance runs of the stage 4 (task 4.5)

The stage 4 numbers stand behind three runs; every one repeats the safe default of the
implementation (`passes` 6, the contributor analysis, the wave off — the `rules:` line
of every summary spells it), and the hard gates are asserted as they stand everywhere:
false `LIBRARY` on application truth at most 1% without a waiver, wrong-kind names
never.

- **The fixtures ×3** (`KnownMatchAcceptanceTest`, group `r8-fixtures`, no dataset —
  the command above): the run of every profile evaluates itself against the mapping of
  the same run; the gates and the measured table of the three profiles are asserted in
  `docs/design/07-known-class-match.md` (the acceptance of the stage 4).
- **The dataset, three directions** (`KnownMatchBenchTest`, group `bench`): the full
  run, the libonly run and the wave measurement of the section above — the tables in
  design/07. The full run twice writes byte-identical reports.
- **The extended base, the check 6.3** (`KnownMatchExtendedBaseBenchTest`, group
  `bench`): the full command line with six more `--known` sources — the four corpus
  artifacts the dataset base never holds (lucene-core 2.9.4, guava r07, jsr305 3.0.2,
  snakeyaml 2.3) and the two other versions of the coordinates it does hold
  (commons-lang3 3.4 against the base's 3.18.0, kotlin-stdlib 1.0.7 against the base's
  2.5.0):

```bash
java -cp <manipulator classes>:<annotate4j-core jar>:<annotate4j-classfile jar> \
    annotate4j.classfile.manipulator.handler.KnownMatch \
    --known fresh-2026-12-12/known/lib \
    --known <repo>/org/apache/lucene/lucene-core/2.9.4/lucene-core-2.9.4.jar \
    --known <repo>/com/google/guava/guava/r07/guava-r07.jar \
    --known <repo>/com/google/code/findbugs/jsr305/3.0.2/jsr305-3.0.2.jar \
    --known <repo>/org/yaml/snakeyaml/2.3/snakeyaml-2.3.jar \
    --known <repo>/org/apache/commons/commons-lang3/3.4/commons-lang3-3.4.jar \
    --known <repo>/org/jetbrains/kotlin/kotlin-stdlib/1.0.7/kotlin-stdlib-1.0.7.jar \
    --known-app fresh-2026-12-12/app-classes.jar \
    --mapping fresh-2026-12-12/mapping.txt --expect-mapping \
    --report match-report-extended.tsv \
    fresh-2026-12-12/obf-release.jar
```

The bench test finds the six jars through the code source of one marker class per
artifact on the test class path (the corpus versions the `pom.xml` declares), so the
command is never a machine-local guess. The safety metric of the check: the false
`LIBRARY` verdicts on application truth stay within one percentage point of the
baseline share — measured 1 of 573, the same single class as without the extra jars;
wrong-kind names at zero. The recall may drift a little (the added variants change the
document frequencies of the shared tokens; measured 641 → 613, the safe direction) —
the tables in design/07. The per-pass growth of the relational passes reads from the
`--rule passes=N` runs: `passes=1` repeats the stage 3 byte for byte, the anchors line
of the summary spells the map size after every pass.

## The acceptance runs of the stage 5 (task 5.5)

The acceptance of the apply stage stands behind three build runs and one real CLI run
(the command of the section above). The owner's reading, taken on 2026-12-14: the
dataset end-to-end apply run is **not** a bench test — the run takes 35–55 minutes and
would sit in the CI of the stage 7; its numbers are the measured facts of the stage
report and of design/07, while the properties of the pipeline stay pinned by the
fixtures of the tasks 5.1–5.3 plus the MIXED-row test of the audit (`1e95ca0`).

- **The ordinary build** — `mvn -o -B clean verify -Dmaven.repo.local=<repo>`:
  521 tests, 0 failures — the synthetic pins of the pipeline
  (`KnownMatchApplyTest` 15, `KnownMatchSplitTest` 13, `KnownMatchMappingTest` 8,
  `RenameOraclesBoundaryTest` 6, `EntryJarWriterTest` 5) and the runnable README
  example of the task 5.4 inside `DocumentationTest`; the 16 skipped are the bench
  group without `-Dbench.dataset`.
- **The fixture acceptance** — `mvn -o -B clean verify -Pr8-fixtures,dex2jar
  -Ddex2jar.home=/tmp/classfile-match/tools/dex-tools-v2.4 -Dmaven.repo.local=<repo>`:
  538 tests, 0 failures — the apply acceptance
  (`KnownMatchApplyAcceptanceTest` 3), the split acceptance
  (`KnownMatchSplitAcceptanceTest` 3), the match gates on the three profiles
  (`KnownMatchAcceptanceTest` 4) and `FingerprintSurvivalTest` (2) — the numbers in
  design/07.
- **The bench pins of the stages 1–4** — `mvn -o -B clean test -Dbench.dataset=…
  -Dtest='KnownIndexBenchTest,MatchEvaluationBenchTest,MappingFileBenchTest,MatchTruthBenchTest,KnownMatchBenchTest,KnownMatchExtendedBaseBenchTest'`:
  14 tests, 0 failures, 0 skipped.
- **The dataset end-to-end CLI run** — the command of the section above; the run of
  2026-12-14: exit 0, `RESULT: OK`, `requested 724, applied 599, refused 5`, `unchanged
  120 already named`, not a single post-check line, the mapping out of 599 lines with
  20 `$$twin` lines, `split: library 642 entries / 642 classes, rest 3379 entries /
  3327 classes`, wall 55:09.87 at the peak resident ≈ 25.7 GiB. The heap of 26 GB is
  the configuration of the successful runs — 24 GB dies OOM inside the post-check; a
  run of an hour must not live in a background shell of the agent (use `setsid` and a
  completion marker).

## The end-to-end apply run of the dataset (stage 5)

The full pipeline of the stage on the bench dataset — match, rename, mapping out and
split on `obf-release.jar` in one command line; the recipe of the acceptance run of
the task 5.5, which runs it as the bench test and as the CLI run:

```bash
java -Xmx26g -cp <manipulator classes>:<annotate4j-core jar>:<annotate4j-classfile jar> \
    annotate4j.classfile.manipulator.handler.KnownMatch \
    --known fresh-2026-12-12/known/lib \
    --known-app fresh-2026-12-12/app-classes.jar \
    --mapping fresh-2026-12-12/mapping.txt --expect-mapping \
    --report match-report.tsv \
    --rename out.jar --mapping-out mapping-out.txt --split split \
    fresh-2026-12-12/obf-release.jar
```

The heap of 26 GB covers the apply phase, which holds the input space and both link
snapshots at once; the match phase of the run dies before it (the frame of the stage
5.1). The run of 2026-12-13 over `fresh-2026-12-12` produced, as its pipeline counters:
`rename: requested 724, applied 599, refused 5` with the census
`rename refused: E-ACCESS-BROKEN 5` and `rename: unchanged 120 already named` — the
numbers the acceptance run of the task 5.5 pins. The mapping out holds the 599 applied
renames and is read back by `MappingFile.parse`; the split writes `library.jar` and
`rest.jar` beside the published jar, the verdicts of the report rows deciding the
parts (the default run carries no `LIKELY_LIBRARY`, so `rest.jar` holds every
`UNKNOWN` class and all resources, `library.jar` the `LIBRARY` classes under their
applied names). Two runs of one command line give the same report, `-apply.tsv`,
mapping and parts — by entries and unpacked content.

*Last updated: 2026-12-14*
