# Contributor Analysis Function
## Description
Explains the classes the passes left without a verdict by taking them apart into their sources.
`ContributorRules.analyze(...)` runs a greedy search over the candidates — the best one explains a
part of the evidence, its tokens are removed, the remainder explains the next one — and returns a
contributor outcome with the sources and their shares, or `null` when no source passes the rules.
The experimental wave of `Matcher` re-decides the rest under loosened thresholds.

## Key Features
- The evidence is recomputed the way the last pass would: the local tokens of the fingerprint plus the
  relational tokens the `AnchorResolver` spells for the anchors bound at the stop, one multiset with
  multiplicities capped at `KnownIndex.CAP` and the `ln(N/df)` weights of the base; the candidates are
  the union of the postings.
- A step takes the best candidate ranked by `score = R × P^beta` (ties: score → R → P → variant
  order) and stands when `R ≥ mixMinR` 0.35, `P ≥ mixMinP` 0.20, the distinct rare tokens of the
  explanation `≥ mixRare` 2 and the lead over a rival `≥ mixGap` 0.15. The first rule that fails ends
  the search: the remainder stays unexplained, the sources found so far stay.
- A rival is a candidate that explains *the same* tokens as the best of the step — the weight of the
  multiset intersection of the two explanations at least half the weight of the best one's. Variants of
  the best's own name are no rivals; a candidate over other tokens is a source of the next step.
- The compatibility filter of the passes does not apply to a donor: a merged input legitimately holds
  more methods and interfaces than any one of its donors.
- The verdict is APP when any source is a class of the application (`SourceKind` of the variants of
  its name), LIBRARY when the non-overlapping explanation reaches `libShare` 0.85 of the original
  evidence, MIXED otherwise. The outcome carries no name, no alternatives and becomes no anchor; a
  residue above zero carries the code `M-PARTIAL`.
- `MatchResult.ClassMatch` renders a contributor outcome through `sources()` (a list of
  `MatchResult.Source(String name, double share)`), `coverage()`, `contributor()` and a `stats()`
  shape `cov=<share> src <name>=<share>...`; `primaryDecision()` then answers
  `PrimaryDecision.CONTRIBUTOR_ONLY`.
- `MatchOptions.maxSources()` 6 caps the widest list of sources of one merged class.
- **Experimental wave** (`MatchOptions.wave2()`, off by default, only by the explicit `wave2=true` rule
  key): the classes the passes and the contributor analysis both left without a verdict are re-decided
  on a copy of the options with `WAVE_MIN_R` 0.50, `WAVE_MIN_P` 0.08 and `WAVE_MIN_RARE` 1, and the
  passing ones take `LIKELY_LIBRARY` — never LIBRARY, no name, no band, no anchor.

## Related Documentation
### Technical Details
- [Match Pipeline Design](../../design/match-manipulator/01-match-pipeline.md) - where the contributor analysis and the wave sit in the run
### Source Files
- src/main/java/annotate4j/classfile/manipulator/match/ContributorRules.java - the greedy search, the step rules, the rival and the verdict
- src/main/java/annotate4j/classfile/manipulator/match/Matcher.java - the insertion points after the passes and the wave loop
### Related Functions
- [Matching Passes and Verdicts](./04-matching-passes.md) - the passes whose UNKNOWN rows this analysis picks up
- [Match Rule Options](./03-match-rule-options.md) - the `mix...` thresholds, `libShare` and the wave constants
- [Match Report and Problems](./06-match-report.md) - the `contributor`/`merged` kinds and the `M-PARTIAL` code

## Implementation Notes
The analysis runs strictly after the main passes and before any experimental wave, and only for a
class still carrying `Verdict.UNKNOWN`. The steps remove the tokens they explain, so the explanations
of the sources are disjoint by construction and their shares sum to the coverage; `coverage()` counts
every original token once. The severity of `M-PARTIAL` lives in `MatchProblem.of` — warning on a
MIXED verdict, informing where a verdict was obtained — and the row of a class the analysis cannot
explain keeps the row the passes wrote.
