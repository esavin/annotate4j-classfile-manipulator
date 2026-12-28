# Match Rule Options Function
## Description
Holds the immutable parameters of the matcher — the thresholds of the decision rules, the contributor
step thresholds and the experimental wave flag — with the safe defaults, the `--rule` override parser
and a byte-stable serialization that the report summary prints.

## Key Features
- Safe defaults (`MatchOptions.DEFAULTS`, also the no-argument constructor): `minEvidence` 5, `minR`
  0.60, `minP` 0.00 (the precision rule off), `minRare` 2, `gap` 0.15, `beta` 0.50, `altR` 0.03,
  `maxAlt` 8, `usePreservedNames` true, `passes` 6 — exposed as the constants `DEFAULT_MIN_EVIDENCE`,
  `DEFAULT_MIN_R`, `DEFAULT_MIN_P`, `DEFAULT_MIN_RARE`, `DEFAULT_GAP`, `DEFAULT_BETA`,
  `DEFAULT_ALT_R`, `DEFAULT_MAX_ALT`, `DEFAULT_PASSES`.
- Contributor parameters: `mixMinR` 0.35, `mixMinP` 0.20, `mixRare` 2, `mixGap` 0.15, `maxSources` 6,
  `libShare` 0.85 (`DEFAULT_MIX_MIN_R`, `DEFAULT_MIX_MIN_P`, `DEFAULT_MIX_RARE`, `DEFAULT_MIX_GAP`,
  `DEFAULT_MAX_SOURCES`, `DEFAULT_LIB_SHARE`).
- Experimental wave: `wave2` defaults to `DEFAULT_WAVE2` false; the wave thresholds are the
  constants `WAVE_MIN_R` 0.50, `WAVE_MIN_P` 0.08 and `WAVE_MIN_RARE` 1.
- Accessors: `minEvidence()`, `minR()`, `minP()`, `minRare()`, `gap()`, `beta()`, `altR()`,
  `maxAlt()`, `usePreservedNames()`, `passes()`, `mixMinR()`, `mixMinP()`, `mixRare()`, `mixGap()`,
  `maxSources()`, `libShare()`, `wave2()`.
- Every parameter has a copy-with setter — `withMinEvidence(int)`, `withMinR(double)`,
  `withMinP(double)`, `withMinRare(int)`, `withGap(double)`, `withBeta(double)`, `withAltR(double)`,
  `withMaxAlt(int)`, `withUsePreservedNames(boolean)`, `withPasses(int)`, `withMixMinR(double)`,
  `withMixMinP(double)`, `withMixRare(int)`, `withMixGap(double)`, `withMaxSources(int)`,
  `withLibShare(double)`, `withWave2(boolean)` — the object itself never mutates.
- `MatchOptions.parse(String overrides)` applies `key=value` pairs joined by `;` on top of the
  defaults; a blank string gives the defaults, and an unknown key, a missing `=` or an unparsable
  value throws `IllegalArgumentException` (the caller turns it into a command-line error).
- `serialize()` prints every parameter in a fixed order with a decimal point and two fixed decimals,
  for example `minEvidence=5;minR=0.60;minP=0.00;minRare=2;gap=0.15;beta=0.50;altR=0.03;maxAlt=8;
  usePreservedNames=true;passes=6;mixMinR=0.35;mixMinP=0.20;mixRare=2;mixGap=0.15;maxSources=6;
  libShare=0.85;wave2=false`; `equals`, `hashCode` and `toString` are defined over that text.

## Related Documentation
### Technical Details
- [Match Pipeline Design](../../design/match-manipulator/01-match-pipeline.md) - how the thresholds drive the rules
### Source Files
- src/main/java/annotate4j/classfile/manipulator/match/MatchOptions.java - the immutable options, the override parser and the serializer
### Related Functions
- [Matching Passes and Verdicts](./04-matching-passes.md) - the decision rules the thresholds belong to
- [Contributor Analysis](./05-contributor-analysis.md) - the `mix...` parameters and `libShare`
- [Match Report and Problems](./06-match-report.md) - the `rules:` summary line

## Implementation Notes
The `--rule` keys are exactly the parameter names: `minEvidence`, `minR`, `minP`, `minRare`, `gap`,
`beta`, `altR`, `maxAlt`, `usePreservedNames`, `passes`, `mixMinR`, `mixMinP`, `mixRare`, `mixGap`,
`maxSources`, `libShare`, `wave2`. Booleans parse only `true`/`false` (case-insensitive); doubles use
`Double.parseDouble`, so the decimal point is a dot. Because every `with...` method returns a copy,
calibrations compose without side effects and a run keeps the options it started with.
