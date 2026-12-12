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
the composite provider of external declarations over the platform jar. Until the matcher
arrives, every class of the input is `UNKNOWN` with the problem code `M-NOT-BUILT`.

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
- `--rule <string>` — the rule overrides of the run, serialized into the summary.
- `--report <path>` — the report TSV, `match-report.tsv` by default.
- the operands — the obfuscated input jars of the run.

## Exit codes

- **0** — the run is fine; ordinary `UNKNOWN` verdicts and warnings are allowed.
- **1** — the run failed, or the acceptance gates of the evaluation failed (more than
  1% false `LIBRARY` on application truth, or any wrong-kind name).
- **2** — the command line or the preflight is wrong, and nothing ran.

The summary on stdout ends with `RESULT: OK` or `RESULT: FAILURES=<n>`, where n is the
number of failed gates and failures; every failure is listed with its numbers above.

## The report

The report TSV holds one row per class of the input, with the columns of the plan
section 4.6:

| column | stage 1 |
|---|---|
| `obf` | the obfuscated name of the class |
| `verdict` | `UNKNOWN` (the matcher of stage 3 fills `LIBRARY`/`APP`/`MIXED`) |
| `kind` | `verdict` for a verdict row, `full` for a named one |
| `names` | the predicted originals, pipeline-separated |
| `category` | the mapping category the truth gives |
| `truth_verdict` | the verdict the truth names |
| `stats` | the recall/precision/rare/alternatives of the match |
| `truth` | the contributors the truth names |

Two runs of one command line write byte-identical reports: the match is deterministic.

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
| `C:` | external class | `new`, `anewarray`, `checkcast`, `instanceof`, `multianewarray` (the array class, `C:[[I`), `ldc` of a class; the superclass; the interfaces; the `Exceptions` attribute | binary name, slash form (`C:java/util/ArrayList`) |
| `F:` | reference to a member of an external owner | `getstatic`, `putstatic`, `getfield`, `putfield`, `invokevirtual`, `invokespecial`, `invokestatic`, `invokeinterface` | owner, name and descriptor whole (`F:java/lang/Math.abs:(I)I`); an internal owner gives no token |
| `D:` | form of a declared method | `method_info` | descriptor shape, `L*;` for every class type; the name only for `<init>`, `<clinit>` and the names the platform holds (`D:<init>:()V`, otherwise `D:(L*;)L*;`) |
| `V:` | form of a declared field descriptor | `field_info` | the descriptor shape: `V:I`, `V:[I`, `V:L*;` |

The names the platform holds are a constructor parameter of `Fingerprinter`, built from
the `--platform` jar by `PlatformNames`
(`src/main/java/annotate4j/classfile/manipulator/match/PlatformNames.java`): the plain
names of every method of every class of the jar that is neither static nor private — the
names no program may rename without breaking an override. The initializers are not in
the set: no method overrides them, and the `D` token keeps them by its own rule. Without
`--platform` the set is empty, and every `D` token but the initializers carries the
shape alone. The `F` tokens on internal anchors and the relational `B`/`BC`/`SUB`
tokens, the weights `ln(N/df)` and the verdicts are later stages (2.3, 3); this document
grows with them.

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

*Last updated: 2026-12-13*
