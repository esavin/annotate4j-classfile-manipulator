# Match Manipulator

The match manipulation subsystem decides, for every class of an obfuscated input jar, whether the
class is explained by a known library, by the application itself, or by a merge of several sources.
It works on fingerprints rather than on names: `Fingerprinter` reduces a class file to structural
facts plus a multiset of tokens that never spell an internal class name, `KnownIndex` builds a typed
base out of the `--known` and `--known-app` sources with document frequencies, weights and postings,
and `Matcher` runs the pass 0 anchors, the local pass and the relational passes 2..K under the
thresholds of `MatchOptions`, growing the anchor map after every pass. `AnchorResolver` spells the
relational tokens (`F`, `B`, `BC`, `SUB`) of the anchors bound so far, `ContributorRules` takes the
still-unexplained merged classes apart into their sources, `MatchReport` renders the outcome as the
eight-column TSV plus summary counters, and `MappingFile`/`MatchTruth`/`MatchEvaluation` score a
report against the R8 mapping of the bench.

## Documents

- [Known Base Index](./match-manipulator/01-known-base-index.md) — `KnownIndex`: library and application sources, variants, document frequencies, weights, postings, diagnostics
- [Class Fingerprinting](./match-manipulator/02-class-fingerprint.md) — `Fingerprinter`, `Fingerprint`, `ClassRelations`, `PlatformNames`: the local tokens and the relational read
- [Match Rule Options](./match-manipulator/03-match-rule-options.md) — `MatchOptions`: the thresholds of the decision rules, `--rule` overrides and their serialization
- [Matching Passes and Verdicts](./match-manipulator/04-matching-passes.md) — `Matcher`, `MatchIndexes`, `AnchorResolver`, `MatchResult`: anchor growth, scoring, decision rules, twins and uniqueness
- [Contributor Analysis](./match-manipulator/05-contributor-analysis.md) — `ContributorRules` and the experimental wave: taking a merged class apart into its sources
- [Match Report and Problems](./match-manipulator/06-match-report.md) — `MatchReport`, `MatchProblem`: the report TSV, the counters and the fired-rule records
- [Truth Model and Evaluation](./match-manipulator/07-truth-and-evaluation.md) — `MappingFile`, `MatchTruth`, `MatchEvaluation`: scoring a report against the mapping

Design overview: [Match Manipulator Design](../design/match-manipulator.md)
