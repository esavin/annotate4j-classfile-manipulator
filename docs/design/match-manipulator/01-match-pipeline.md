# Match Pipeline Design
## Overview
A run has five stages: build the typed base over the known library and application sources
(`KnownIndex`), reduce every class on both sides to a name-independent fingerprint plus a relational
read (`Fingerprinter`, `Fingerprint`, `ClassRelations`), decide every class of the input over the
local tokens and then over the anchored relational tokens (`Matcher`, `AnchorResolver`, `MatchIndexes`,
`MatchOptions`), take the still-unexplained merged classes apart into their sources
(`ContributorRules`), and render the outcome (`MatchReport`, `MatchProblem`) or score it against the
mapping (`MappingFile`, `MatchTruth`, `MatchEvaluation`). The command-line caller lives outside this
package: `KnownMatch` in `src/main/java/annotate4j/classfile/manipulator/handler/KnownMatch.java`
reads the `--known` / `--known-app` / `--platform` / `--rule` options and drives the stages.

## Architecture / Components

### Known base index
**File:** src/main/java/annotate4j/classfile/manipulator/match/KnownIndex.java
**Purpose:** holds the known classes as binary name → list of `KnownVariant`s (one per physical class
file per artifact), with document frequencies, `ln(N/max(1, df))` weights, postings, the rare flag and
the variant-level relational tokens; collects diagnostics instead of throwing.
**API / Interface:**
```java
public Builder addLibrary(Path source)
public Builder addApplication(Path source)
public Builder fingerprinter(Fingerprinter fingerprinter)
public KnownIndex build() throws IOException
public List<KnownVariant> postings(String token)
public double weight(String token)
public MatchIndexes relationalIndexes()
```

### Fingerprint and relational read
**File:** src/main/java/annotate4j/classfile/manipulator/match/Fingerprinter.java
**Purpose:** reads the local tokens `S`, `N`, `C`, `F`, `D`, `V` and the structural counters into an
immutable `Fingerprint`, and the internal references the tokens never spell into a `ClassRelations`;
`read(ClassFile, Set)` returns both from one walk of every `code[]` array.
**API / Interface:**
```java
public Fingerprint fingerprint(ClassFile file, Set<String> inputNames)
public Read read(ClassFile file, Set<String> inputNames)
public ClassRelations relations(ClassFile file, Set<String> inputNames)
public record Read(Fingerprint fingerprint, ClassRelations relations)
```

### Relational indexes and anchor resolver
**File:** src/main/java/annotate4j/classfile/manipulator/match/MatchIndexes.java
**Purpose:** answers, per binary name, who references a member of the owner (`referencers`), who
creates or casts a class (`creators`, `casters`), who extends or implements a supertype (`subtypes`),
and which member references a class makes into an owner (`backRefs`).
**File:** src/main/java/annotate4j/classfile/manipulator/match/AnchorResolver.java
**Purpose:** spells the relational tokens of the anchors bound so far with the *original* name of each
anchor — `F`, `BC`, `SUB` and the back-link `B`; the member name stands only when the platform pins it.
**API / Interface:**
```java
public List<String> tokens(String className, Map<String, String> anchors, MatchIndexes indexes)
public List<String> tokens(String className, ClassRelations own,
                           Map<String, String> anchors, MatchIndexes indexes)
```

### Matcher
**File:** src/main/java/annotate4j/classfile/manipulator/match/Matcher.java
**Purpose:** runs pass 0 (preserved names become anchors), pass 1 (local tokens) and passes 2..K
(relational tokens on both sides), ranking candidates by `score = R × P^beta`, applying the
compatibility veto and the ordered decision rules, then the twin groups and the uniqueness claim;
afterwards the contributor analysis and, when switched on, the experimental wave.
**API / Interface:**
```java
public MatchResult match(Map<String, Fingerprint> input)
public MatchResult match(Map<String, Fingerprint> input, MatchIndexes inputIndexes,
                         MatchIndexes baseIndexes, Map<String, String> anchors)
```

### Contributor rules
**File:** src/main/java/annotate4j/classfile/manipulator/match/ContributorRules.java
**Purpose:** greedy decomposition of a merged class: the best candidate explains a part of the
evidence, its tokens are removed, the remainder explains the next one, up to `maxSources`; the
verdict is APP, LIBRARY or MIXED and never a name.
**API / Interface:**
```java
public MatchResult.ClassMatch analyze(String obf, Fingerprint print,
                                      Map<String, String> anchors,
                                      MatchIndexes inputIndexes)
```

### Report and problems
**File:** src/main/java/annotate4j/classfile/manipulator/match/MatchReport.java
**Purpose:** renders the eight-column TSV (`obf`, `verdict`, `kind`, `names`, `category`,
`truth_verdict`, `stats`, `truth`) and the summary counter lines; `MatchProblem` records the rule that
decided each row.
**API / Interface:**
```java
public static final String HEADER =
        "obf\tverdict\tkind\tnames\tcategory\ttruth_verdict\tstats\ttruth";
public String tsv()
public String verdictsLine()
public static String resultLine(int failures)
```

### Truth and evaluation
**Files:** src/main/java/annotate4j/classfile/manipulator/match/MappingFile.java,
src/main/java/annotate4j/classfile/manipulator/match/MatchTruth.java,
src/main/java/annotate4j/classfile/manipulator/match/MatchEvaluation.java
**Purpose:** the R8 mapping reader, the per-class truth it feeds, and the metrics counted over a report
TSV with an optional baseline report.
**API / Interface:**
```java
public static MappingFile parse(Path file) throws IOException
public static MatchEvaluation evaluate(Path report, MatchTruth truth, Path baseline)
        throws IOException
```

## Design Decisions

**A fingerprint never spells an internal name.** The `C` and `F` tokens name only external classes and
owners — the binary names of the input are a parameter of every `Fingerprinter` call. The internal
facts live in `ClassRelations` beside the fingerprint, which is why a renaming of the input leaves
every local fingerprint unchanged and why the internal references can only enter a comparison through
anchors.

**Tokens carry multiplicity, capped and weighed.** Each distinct token counts with its multiplicity
capped at `KnownIndex.CAP` and weighed by `ln(N/max(1, df))` of the base, with the explicit `df = 0`
policy so a token the base never holds never yields `Infinity`.

**Recall and precision are symmetric.** R is the matched weight over the whole weight of the input
side, P the matched weight over the whole weight of the variant (`KnownVariant.fullWeight()`); from
the pass 2 on both sides gain the relational tokens, and the same shape holds.

**Anchors grow only from proven names.** Only a full verdict with an awarded name (a band sharing one
package that fits in `maxAlt`) becomes an anchor; a verdict without a name, a twin and a lost
uniqueness anchor nothing. The run stops when a pass adds no new full verdict or after `passes`
passes, and the growth selects the classes to re-decide through their relational dependencies
(`dependsOnAny`).

**The compatibility filter is a veto, never a proof.** The kind, the member counters and the
superclass category can reject the best candidate (`M-STRUCTURE`), but they never award a verdict; a
lower compatible candidate is not trusted over a better explanation that argues about the shape. The
`abstract` and `final` flags and the constructor count stay out of the filter.

**Twins first, then uniqueness.** Classes with equal fingerprints share candidates, scores and band,
so they are grouped before the «one source — one class of the input» rule speaks: a twin group keeps
its verdict and its alternatives but gives out no name. Then every anchor claims its original name and
the losing singletons take `M-TAKEN` while keeping verdict and numbers.

**A contributor is never a name.** The contributor analysis decides the kind of a merged class only;
its outcome carries no name and becomes no anchor, and its `M-PARTIAL` residue informs or warns
according to the verdict.

**The experimental wave is report-only.** Under `wave2=true` the remaining classes are re-decided on a
copy of the options with the loosened thresholds and take `LIKELY_LIBRARY` — never LIBRARY, no name,
no band, no anchor; the evaluation counts its additions against a baseline report on their own line.

## Source Files
- src/main/java/annotate4j/classfile/manipulator/match/KnownIndex.java - the typed base, its variants, weights, postings and diagnostics
- src/main/java/annotate4j/classfile/manipulator/match/Fingerprinter.java - the reader of the local tokens and the relational facts
- src/main/java/annotate4j/classfile/manipulator/match/Fingerprint.java - the immutable fingerprint and its structural enumerations
- src/main/java/annotate4j/classfile/manipulator/match/ClassRelations.java - the relational read of one class
- src/main/java/annotate4j/classfile/manipulator/match/PlatformNames.java - the overridable platform member names
- src/main/java/annotate4j/classfile/manipulator/match/MatchIndexes.java - the relational indexes of one side
- src/main/java/annotate4j/classfile/manipulator/match/AnchorResolver.java - the relational tokens of the bound anchors
- src/main/java/annotate4j/classfile/manipulator/match/Matcher.java - the passes, the ranking and the decision rules
- src/main/java/annotate4j/classfile/manipulator/match/MatchOptions.java - the immutable thresholds, the override parser and the serializer
- src/main/java/annotate4j/classfile/manipulator/match/ContributorRules.java - the decomposition of a merged class
- src/main/java/annotate4j/classfile/manipulator/match/MatchResult.java - the outcome per class, the anchor map and the verdict enum
- src/main/java/annotate4j/classfile/manipulator/match/MatchReport.java - the TSV rows and the summary counters
- src/main/java/annotate4j/classfile/manipulator/match/MatchProblem.java - the fired-rule record
- src/main/java/annotate4j/classfile/manipulator/match/MappingFile.java - the R8 mapping reader
- src/main/java/annotate4j/classfile/manipulator/match/MatchTruth.java - the per-class truth model
- src/main/java/annotate4j/classfile/manipulator/match/MatchEvaluation.java - the metrics over a report TSV

## Related Documentation

- [match-manipulator Functions](../../functions/match-manipulator.md) - what the module does from the user's side
- [match-manipulator Design Index](../match-manipulator.md) - the design index of the module
