# Known Base Index Function
## Description
Builds the typed base the matcher draws its candidates from: the known classes of the libraries
and of the application, read straight through the class-file model, indexed by binary name with one
or more physical variants per name, weighted by document frequency, and queried through postings.
`KnownIndex` is constructed through its `Builder`; the handler `KnownMatch` (in the handler module)
fills it from the `--known` and `--known-app` command-line sources.

## Key Features
- `Builder.addLibrary(Path source)` adds a LIBRARY source, `Builder.addApplication(Path source)` an
  APP one; a source is a jar or zip, a directory of jars (loose `.class` files included), an `.aar`
  (read through its `classes.jar`, extracted into a temporary file and deleted after the read) or a
  single `.class` file. `Builder.fingerprinter(Fingerprinter fingerprinter)` supplies the
  fingerprinter used for the read, `Builder.build()` produces the index.
- The binary name comes out of `this_class` of the model, never out of the entry path; a module
  descriptor is skipped; a `META-INF/versions/N` entry is a variant of its own with the version
  recorded.
- One name holds a list of `KnownVariant`s (one per physical class file per artifact), kept in read
  order: `variants(String name)`, `names()`, `classCount()`, `variantCount()`.
- Each variant carries its `Fingerprint`, its `ClassRelations`, its `relationalTokens()` (spelled
  through `AnchorResolver` with the identity map of the base), its `weight()`, its
  `relationalWeight()` and `fullWeight()` (local plus relational), plus `kind()` (`SourceKind`
  LIBRARY/APP), `artifact()`, `origin()`, `version()`.
- Weights: `documentFrequency(String token)` counts the variants whose fingerprint holds the token,
  `weight(String token)` is `ln(N / max(1, df))` with the explicit `df = 0` policy (never
  `Infinity`), `postings(String token)` exists for `df` at most `DF_MAX` 3000, and a token with
  `df` at most `RARE_DF` 20 is rare according to `rare(String token)`. Multiplicity in one class
  counts capped at `CAP` 3.
- `relationalIndexes()` gives the name-level `MatchIndexes` of the base.
- Diagnostics are collected, never thrown: `KIND_CONFLICT` (`W-KNOWN-KIND-CONFLICT`) with
  `kindConflicts()` and `kindConflictNames()` for a name standing in both a LIBRARY and an APP
  source, `DUPLICATE_CLASS` (`W-KNOWN-DUPLICATE-CLASS`), `AAR_WITHOUT_CLASSES`
  (`W-KNOWN-AAR-NO-CLASSES`) and `UNREADABLE_ENTRY` (`W-KNOWN-UNREADABLE-ENTRY`); the list is
  `diagnostics()`.
- `fingerprinter()` exposes the fingerprinter the base was read with, so the input side is read the
  same way the base was.

## Related Documentation
### Technical Details
- [Match Pipeline Design](../../design/match-manipulator/01-match-pipeline.md) - where the base index sits in the match pipeline
### Source Files
- src/main/java/annotate4j/classfile/manipulator/match/KnownIndex.java - the base index, its builder, variants and diagnostics
### Related Functions
- [Class Fingerprinting](./02-class-fingerprint.md) - the `Fingerprint` and `ClassRelations` every variant carries
- [Match Rule Options](./03-match-rule-options.md) - the thresholds the candidates are scored under
- [Matching Passes and Verdicts](./04-matching-passes.md) - the consumer of the postings, weights and variants

## Implementation Notes
The index is assembled at every run (no index file is built) and the build is deterministic: sources
in the order they were added, the walk of a directory sorted, the postings sorted. The base is read
with `Fingerprinter.read(ClassFile, Set)` so the fingerprint and the relational read come out of one
walk. `MatchIndexes.ofRelations(Map)` is the package-private builder the base uses for its
name-level relational indexes: the fingerprints stand empty and the internal maps are frozen without
the defensive copies the public `MatchIndexes.of(Map, Map)` makes.
