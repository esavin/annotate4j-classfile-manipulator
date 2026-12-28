# Fingerprint, Index and Anchor Tests

## Description

The tests that pin the two inputs of the matcher: the local fingerprint of a class
(`Fingerprinter`, `Fingerprint`) and the typed known base built out of the libraries and the
application (`KnownIndex`). They also pin the relational reads of the input (`MatchIndexes`),
the tokens the bound anchors spell (`AnchorResolver`), and the overridable method names of the
platform jar (`PlatformNames`) together with their use by the renamer.

Every test compiles its own fixture with `ClassFileFixtures` and packs it with `JarFixtures`,
so the assertions depend on real class files and on nothing from the bench dataset.

## Key Features

- `FingerprinterTest` — one test per token type (`S` strings as they are, `N` integers by value
  and fractional numbers by bits, `C` external classes from every source and never a class of
  the input, `F` external members whole, `D` declared methods with the descriptor shape and the
  kept platform names, `V` declared fields as a shape), the structural facts, the operands of
  the rare opcodes, and the policy of an undecodable `code[]` array: the tokens up to the
  problem offset plus the fact that the read was cut short.
- `FingerprintRenamerTest` — the renaming invariant: renaming `fp/Anchor` to `moved/AnchorKept`
  through `new Renamer(renamed, RenameOptions.defaults(), ExternalDeclarationProvider.none())`
  changes no local fingerprint of the space, and the prints still hold real tokens such as
  `S:anchor-tag`, `D:<init>:()V` and `C:java/lang/Object`.
- `AnchorResolverTest` — with the anchors bound so far given as a map of obfuscated name →
  original name, the resolver gives the `F` token with the original name of the anchor and the
  descriptor shape, the `B`/`BC`/`SUB` tokens carry the name of the anchor source, and without
  anchors it gives nothing.
- `MatchIndexesTest` — the index «owner → referencers» holds every class that references a
  member of the owner, the created classes and the cast classes stand in different lists, and
  the index «supertype → subtypes» stands in both directions.
- `KnownIndexTest` — two versions of one binary name give one entry with two variants; a class
  in both a LIBRARY and an APP source is a diagnosed kind conflict with both variants kept; an
  `.aar` is read through its `classes.jar` and one without it is a diagnostic; the document
  frequencies and the weights `ln(N/df)` hold on a hand example; a class outside the base is
  absent from the postings; `META-INF/versions/N` files are distinct variants; a duplicate class
  inside one artifact and an unreadable class entry are diagnostics; the evidence weight caps
  the multiplicity at three; the platform names parameterize the fingerprints of the base.
- `PlatformNamesTest` / `PlatformRenamerTest` — `PlatformNames.of(AndroidFixtures.platformJar())`
  gives the plain names of the methods that are neither static nor private
  (`<init>`/`<clinit>` excluded, `of` and `hide` excluded), the same set on every build, and the
  set serves the fingerprinter; a rename through the `CompositeExternalDeclarationProvider`
  over the platform jar knows the ancestor, while `ExternalDeclarationProvider.none()` reports
  `W-EXTERNAL-UNKNOWN`.

## Related Documentation

### Technical Details
- [Test Suite Architecture](../../design/test-match/01-test-suite-architecture.md) - test taxonomy, fixtures and assertions

### Source Files
- src/test/java/annotate4j/classfile/manipulator/match/FingerprinterTest.java - the local tokens and facts
- src/test/java/annotate4j/classfile/manipulator/match/FingerprintRenamerTest.java - the renaming invariant
- src/test/java/annotate4j/classfile/manipulator/match/AnchorResolverTest.java - the anchored relational tokens
- src/test/java/annotate4j/classfile/manipulator/match/MatchIndexesTest.java - the relational indexes of the input
- src/test/java/annotate4j/classfile/manipulator/match/KnownIndexTest.java - the typed base on built artifacts
- src/test/java/annotate4j/classfile/manipulator/match/PlatformNamesTest.java - the overridable names of the platform
- src/test/java/annotate4j/classfile/manipulator/match/PlatformRenamerTest.java - the composite provider in the renamer

### Related Functions
- [Matching Rules Tests](./02-matching-rules-tests.md) - the decision rules that consume these fingerprints and this base
- [Bench Acceptance Tests](./04-bench-acceptance-tests.md) - the same index and fingerprint code at dataset scale

## Implementation Notes

The fixtures are compiled with `ClassFileFixtures.compileDirectory(sources, "--release", "8")`
and loaded through `ClassSpace.load(jar)` with the loader warnings silenced by
`LoaderWarnings.silence()`. `FingerprinterTest` also uses `ClassFileFixtures.ClassFileBuilder`
to build class files the compiler cannot produce. The known base is built with
`new KnownIndex.Builder().addLibrary(...).addApplication(...).build()` and read through
`names()`, `variants(name)`, `classCount()`, `variantCount()`, `kindConflicts()`,
`diagnostics()`, `documentFrequency(token)` and `postings(token)`; `KnownIndex.DF_MAX` and
`KnownIndex.SourceKind.LIBRARY`/`APP` are the constants the assertions lean on.
