# JDK 24 Differential Reading Function

## Description

Reads the renamed output of the test corpus twice — once with the project's own class file
model and once with `java.lang.classfile`, the class file API of the JDK (final since
JDK 24) — and reports every place where the two readings disagree. It catches the errors a
byte-exact round trip cannot see: a wrong split of fields of the same total width reads and
writes the same bytes, and a pool entry the renaming added or changed is read by the JDK
parser too.

## Key Features

- Three test methods of `JdkClassFileDifferentialTest`, one per renaming family of the
  corpus: `theModelAgreesWithTheJdkParserOnEveryFileOfTheRenamedCorpus`,
  `theModelAgreesWithTheJdkParserOnEveryFileOfTheRenamedMembers` and
  `theModelAgreesWithTheJdkParserOnEveryFileOfTheRenamedFamilies`.
- What is compared, per file:
  - the constant pool — its size and, at every index, the tag of the entry, with the
    second slot of a wide entry accounted for;
  - the attribute names of the class, of every field, of every method and of the
    `Code` attribute, in the order of the table (a wrong `attribute_length` in either
    reader desynchronizes its table, so the name sequences diverge);
  - the field and method counts;
  - for every method with code, the number of instructions, and the offset and length of
    every instruction, plus the total against `code_length` — the instruction boundaries.
- `RenamedCorpus` produces the files under test by driving the real `Renamer` on the corpus
  sources: `files()` renames every ordinary class behind the package prefix `renamed/`.
  `memberFiles()` and `familyFiles()` use a renamer over corpus-style sources
  with string constants adapted (`RenameOptions.defaults().adaptClassStrings(true)`).
- `memberFiles()` renames the members: `renameField(...)` and `renameMethod(...)` under the
  generated names, the private and static methods, one name per member, and the string
  constants adapted.
- `familyFiles()` renames the members of the member renaming plus every internal override and
  selection family of the non-private instance methods through the renamer's families, one
  name per family.
- A file of a multi-release version is written under its version and a module descriptor is
  not renamed but is among the files all the same.

## Related Documentation

### Technical Details
- [Variant Test Harness Design](../../design/test-r8-jdk24/01-variant-test-harness.md) - how the `jdk24-differential` profile compiles this source root at release 24

### Source Files
- src/test/java-jdk24/annotate4j/classfile/tests/corpus/JdkClassFileDifferentialTest.java - the differential reading and its report
- src/test/java-jdk24/annotate4j/classfile/tests/corpus/RenamedCorpus.java - the renamed corpus files the comparison runs over
- src/test/java/annotate4j/classfile/tests/corpus/CorpusSpaces.java - the corpus side of the shared test kit this source root imports (`Corpus`, `Corpus.CorpusFile`, `Corpus.Source`)

Note: `Corpus` is not a source file of this worktree; it reaches the test compile through
the `annotate4j-classfile-testkit` test dependency declared in pom.xml.

### Related Functions
- [R8 Fixture Generation](./01-r8-fixture-generation.md) - the other optional-profile test source root

## Implementation Notes

`compareAll(String what, List<Corpus.CorpusFile> corpus)` walks the file list, collects the
differences into a `List<String>` and prints one line per comparison
(`[differential] … files compared with the java.lang.classfile reading: … differences`). At
most `MAX_REPORTED = 20` differences are printed in full. A file that either reader refuses
counts as a difference, since the exception is caught and recorded. Each run also asserts
that the corpus is not empty (`files > 1000`).

`RenamedCorpus` caches its three file lists statically and computes each once per JVM, over
the corpus sources in parallel (`IntStream.range(...).parallel()`), with a `LoaderWarnings`
scope around the loading. The member and family renaming runs in rounds: the requests are
made, `renamer.check()` is consulted, members reported as `RenameProblem.LOOKED_UP_BY_NAME`
are taken out of the candidate set, and the loop re-asks (at most 12 rounds) until nothing
new is refused. What the mechanism refuses outright — `<init>`/`<clinit>`, members the linker
reports as `LogicalMember.Status.DIVERGES`, and `values`/`valueOf` of an enum whose
superclass is `java/lang/Enum` — is excluded from the candidate set from the start, as are
enum fields. The space is written to a temporary jar and the class files are read back out
of it, so the compared bytes are the bytes the renamer actually wrote.

This source root compiles only under the Maven profile `jdk24-differential` (activated by the
`jdk24-differential` property), which adds `src/test/java-jdk24` as a test source root and
sets the `testRelease` compiler setting to 24; the normal build stays on release 21. Because the test
classes are compiled at release 24, a following normal build should run with `clean`.
