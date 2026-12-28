# Matching Passes and Verdicts Function
## Description
Decides one class of the input against the known base. `Matcher` runs the pass 0 anchors, the local
pass over the local tokens and the relational passes 2..K, applying the decision rules in a fixed
order; `AnchorResolver` spells the relational tokens of the anchors bound so far; `MatchIndexes`
answers what the resolver asks; and `MatchResult` carries the outcome per class plus the anchor map.

## Key Features
- Two entry points: `Matcher.match(Map<String, Fingerprint> input)` — the pass 0 and one local pass —
  and `Matcher.match(Map<String, Fingerprint> input, MatchIndexes inputIndexes, MatchIndexes
  baseIndexes, Map<String, String> anchors)` — the relational passes, which is what the handler calls.
- **Pass 0**: a class of the input whose binary name the base holds has kept its name; it becomes an
  anchor (obfuscated name = original name) and takes its verdict from its own name. With
  `usePreservedNames` false the pass binds nothing.
- **Pass 1**: the evidence is the multiset of the local tokens, each distinct token counted with the
  multiplicity capped at `KnownIndex.CAP` and weighed by `ln(N/df)` of the base; the candidates are
  the union of the postings; the recall R is the matched weight over the whole evidence (input side)
  and the precision P is the matched weight over the weight of the variant (candidate side); the
  ranking is `score = R × P^beta`, ties broken score → R → P → variant order.
- **Passes 2..K**: the evidence gains the relational tokens the `AnchorResolver` spells for the anchors
  bound so far, and both shares grow symmetrically; a pass without anchors adds no relational token.
- **Compatibility filter** (a veto, never a proof): the kind must match, the input may hold at most
  one method and two fields more than the candidate and not more interfaces, the superclass must be
  of the same category (and, when external, the same class), and the external interfaces of the input
  must stand in the candidate. If the *best* candidate fails, the class takes `M-STRUCTURE`.
- **Decision rules**, in order, the first that fires naming the outcome: `M-WEAK-EVIDENCE`,
  `M-NO-CANDIDATE`, `M-STRUCTURE`, `M-RECALL`, `M-PRECISION` (off under the default `minP` 0.00),
  `M-RARE`, `M-AMBIGUOUS`, `M-TWO-KINDS`, `M-NAME-AMBIGUOUS`. The alternatives are the compatible
  candidates inside the `altR` band of the winner's recall; the gap rule weighs the first candidate
  outside the band against the winner. The name comes out of the band only when its names share one
  package and fit in `maxAlt`.
- **Twins, then uniqueness**, inside every pass: classes with equal fingerprints form twin groups and
  receive no true name; every anchor claims its original name against every singleton, and the losers
  take `M-TAKEN` (verdict and numbers stay, the name does not).
- **Anchor growth and stop**: after a pass whose successor will read the map, every full verdict with
  an awarded name becomes an anchor; the run stops when a pass adds no new full verdict or after
  `passes` passes. `MatchResult.anchorsByPass()` records the map size after each pass.
- `AnchorResolver.tokens(String className, Map<String, String> anchors, MatchIndexes indexes)` — and
  its overload taking the class's own `ClassRelations` — spells the tokens `F:<original>.<member>:<shape>`,
  `BC:<original>`, `SUB:<original>` and the back-link `B:<original>.<member>:<shape>`, with the member
  name standing only when the platform pins it.
- `MatchIndexes.of(Map<String, Fingerprint> prints, Map<String, ClassRelations> relations)` builds the
  indexes: `referencers(String owner)`, `creators(String name)`, `casters(String name)`,
  `subtypes(String supertype)`, `backRefs(String owner)`, `print(String className)`,
  `relations(String className)`, `classes()`, `printsOfAll()`, `relationsOfAll()`.
- `MatchResult` exposes `classes()` (one `ClassMatch` per class, sorted), `anchors()` (obfuscated →
  original), `anchorsByPass()` and `options()`. `MatchResult.Verdict` is LIBRARY, APP, MIXED,
  LIKELY_LIBRARY, UNKNOWN.

## Related Documentation
### Technical Details
- [Match Pipeline Design](../../design/match-manipulator/01-match-pipeline.md) - the pass structure and the anchor growth
### Source Files
- src/main/java/annotate4j/classfile/manipulator/match/Matcher.java - the passes, the ranking and the decision rules
- src/main/java/annotate4j/classfile/manipulator/match/AnchorResolver.java - the relational tokens of the bound anchors
- src/main/java/annotate4j/classfile/manipulator/match/MatchIndexes.java - the relational indexes of one side
- src/main/java/annotate4j/classfile/manipulator/match/MatchResult.java - the outcome per class, the anchor map and the verdict enum
### Related Functions
- [Known Base Index](./01-known-base-index.md) - the postings, weights and variants the candidates come from
- [Match Rule Options](./03-match-rule-options.md) - the thresholds every rule reads
- [Contributor Analysis](./05-contributor-analysis.md) - what happens to the classes left UNKNOWN
- [Match Report and Problems](./06-match-report.md) - the rendering of the outcome

## Implementation Notes
A pass recomputes only the classes whose relational dependencies a new anchor can move: the dirty
set of a pass is built from `dependsOnAny`, the union of the owners of the member references, the
names of the class references, the internal supertypes and the back-link referencers; the rest reuse
the cached decision of the previous pass. The cache keeps the pre-twins state because the twins and
the uniqueness write only into the decisions of their own pass. Token weights, the compatibility
facts of a variant and the variant facts with relational tokens are memoized in the matcher
(`index.weight` would otherwise log anew on every call).
