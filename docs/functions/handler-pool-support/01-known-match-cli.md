# Known Match Command Function

## Description
`KnownMatch` is the command-line handler of the known-class match. One run builds the base from the
`--known` and `--known-app` sources, fingerprints and relationally reads the classes of the input
jars with the same `Fingerprinter`, runs the `Matcher` over both sides, writes the report TSV and
prints a summary that ends with a `RESULT:` line. The same command owns the two optional follow-up
stages over the single input jar: applying the verdicts as renames (`--rename`, `--mapping-out`) and
splitting the space into two parts (`--split`). A second mode, selected by `--evaluate`, scores an
existing report against a mapping and matches nothing.

## Key Features
- Command line: `--known <path>`, `--known-app <path>`, `--platform <path>`, `--mapping <path>`,
  `--expect-mapping`, `--evaluate <report.tsv>`, `--vendored-prefix <prefix>`, `--rule <string>`,
  `--report <path>`, `--rename <out.jar>`, `--mapping-out <file>`, `--split <directory>` and one or
  more `<input.jar>` operands.
- `--rule <string>` carries `MatchOptions` overrides as `key=value` pairs joined by `;`
  (`minEvidence`, `minR`, `minP`, `minRare`, `gap`, `beta`, `altR`, `maxAlt`,
  `usePreservedNames`, `passes`); an unknown key is a wrong command line.
- Preflight of the apply flags: `--rename`, `--split` and `--mapping-out` need exactly one input jar,
  `--mapping-out` needs `--rename`, `--expect-mapping` needs `--mapping`, and none of
  `--rename`, `--split`, `--mapping-out` can be combined with `--evaluate`.
- Hard gates: when the evaluation reports failures, the run renames nothing and reports
  `rename: blocked by the failed gates (failures <n>)`.
- Ordering of the follow-up stages: the rename runs first over the input space; the split runs after
  a successful rename, addressing the classes through the applied map, and never after a failed apply.
- Exit codes: `0` when the run is fine (ordinary `UNKNOWN` verdicts and warnings are allowed), `1`
  when the run failed or the acceptance gates failed, `2` for a bad command line or a failed preflight.

## Related Documentation
### Technical Details
- [Transactional Edits and Staged Publication](../../design/handler-pool-support/01-transactional-edits-and-staged-publication.md) - the staged write and verification the apply stage is built on
### Source Files
- src/main/java/annotate4j/classfile/manipulator/handler/KnownMatch.java - the CLI, its options, the match, evaluate and apply wiring
### Related Functions
- [Known Match Apply Pipeline](./02-known-match-apply.md) - what `--rename` and `--mapping-out` run
- [Known Match Split](./03-known-match-split.md) - what `--split` runs

## Implementation Notes
`KnownMatch.main(String[] args)` lowers the logging of the `annotate4j.core` logger to `SEVERE` so the
load warnings of the model do not drown the summary, and exits with the code `run(String[] args,
PrintStream out)` returns. The nested `Run` type exposes `exitCode()` and `summary()`. The match runs
in a frame of its own (`match(Options, StringBuilder)` returning a `Matched` record of the result, the
input space and the gate failures) so that the base and index memory dies before the apply phase. The
test seam is `hook(KnownMatchApply.Hook)`, which is handed to the `KnownMatchApply` the run creates.
`--mapping-out` paths are written only after the destination jar is published.
