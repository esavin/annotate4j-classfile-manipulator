# Known Match Handler Tests Function

## Description

`KnownMatchTest` drives the `KnownMatch` command line in its matching and evaluation modes on
synthetic bases the test builds: the base of `--known`/`--known-app` is indexed, the input jar is
fingerprinted, the matcher runs and `MatchReport` writes its TSV, while the command line rejects
what it cannot run and the evaluation modes fail the run when the acceptance gates fail.

## Key Features

- The default mode really matches: a run without a base marks every class `UNKNOWN`; the report
  carries the verdict, the name and the numbers of a decided class; a class outside the base stays
  `UNKNOWN` with the code of the rule that fired.
- The same command line writes the same report twice — the report is byte-identical.
- The `--rule` overrides change the outcome, and the wave-2 rule marks a held-back class
  `LIKELY_LIBRARY`.
- `--expect-mapping` evaluates the report of the run against the mapping; `--mapping` fills the
  truth columns of the report.
- `--evaluate <report.tsv>` matches nothing and scores an existing report: a red report fails the
  run, a green report passes.
- The command line rejects what it cannot run and the run fails with its exit code.
- `--platform` is recorded in the summary of a run that names it, and a run without it records no
  platform.

## Related Documentation

### Source Files
- src/test/java/annotate4j/classfile/manipulator/handler/KnownMatchTest.java - the matching run, the report, the overrides and the evaluation gates
- src/main/java/annotate4j/classfile/manipulator/handler/KnownMatch.java - the handler under test and its command line

### Related Functions
- [Known Match Apply Tests](./05-known-match-apply-tests.md) - the `--rename` mode of the same command line
- [Split and Mapping Output Tests](./06-split-and-mapping-output-tests.md) - the `--split` and `--mapping-out` outputs of the same command line

## Implementation Notes

The fixture bases are Java sources compiled in the test (`GREETER`, `RC_ONE` and the mapping and
report texts of the class) and packed with `JarFixtures`. `new KnownMatch().run(args, stream)` is
called with a stream over a `ByteArrayOutputStream` so the summary and the exit code of one run can be
asserted; the tests pin the TSV header
`obf\tverdict\tkind\tnames\tcategory\ttruth_verdict\tstats\ttruth` as a report shape. The command
line accepted by the handler is the `USAGE` text of `KnownMatch` — `--known`, `--known-app`,
`--platform`, `--mapping`, `--expect-mapping`, `--evaluate`, `--vendored-prefix`, `--rule`,
`--report`, `--rename`, `--mapping-out`, `--split` and the input jars — and the `--rule` keys
listed there (`minEvidence`, `minR`, `minP`, `minRare`, `gap`, `beta`, `altR`, `maxAlt`,
`usePreservedNames`, `passes`) are the overrides the test varies.
