# Known-Class Match

## Overview

The `KnownMatch` handler recognizes the classes of an obfuscated application against a
base of known libraries and application classes: it reads the input jar, the base and —
for the acceptance run — the mapping R8 emitted, and reports one verdict per class. The
plan is `classfile-known-class-match-plan.md` (a sibling of the repository); the bench,
the mapping reader, the truth model and the evaluation it builds on live in
[Known-Class Match — the Bench](../design/07-known-class-match.md).

Stage 1 ships the plumbing: the command line, the report TSV, the summary with its
`RESULT:` line, the exit codes and the evaluation mode. The matcher itself arrives in
stage 3; until then every class of the input is `UNKNOWN` with the problem code
`M-NOT-BUILT`.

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
- `--platform <path>` — the platform jar the members resolve against; accepted from
  stage 1, used from stage 2.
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

*Last updated: 2026-12-12*
