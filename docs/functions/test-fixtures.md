# Test Fixtures

The `test-fixtures` module holds the non-compiled resource fixtures that the match and rename test suites
read off the class path: a small Java sample application (`match/fixture-app`), a committed R8 2.x
mapping sample (`src/test/resources/match/mapping-sample.txt`) and the sources of the renaming program
(`rename/base` + `rename/records`). None of these files is part of the production build; they are
loaded as resources, compiled in memory at test time and fed to the manipulator. The sample
application and the renaming program are curated so that specific class-file features (feasible
class merging, unreachable code, lambdas, annotations, records, string constants that share a
constant-pool entry with a type name) exist in the input, so the match, rename and shrink
scenarios have something predictable to observe.

## Documents

- [Match Fixture Application](./test-fixtures/01-match-fixture-app.md) - the sample application compiled and obfuscated by the match tests
- [R8 Mapping Sample](./test-fixtures/02-mapping-sample.md) - the committed R8 2.x mapping text parsed by the mapping-file tests
- [Rename Program Sources](./test-fixtures/03-rename-program-sources.md) - the sources of the program renamed end-to-end by the rename tests
- [Fixture Corpus Design](../design/test-fixtures/01-fixture-corpus.md) - how the fixtures are shaped and which scenarios they feed
