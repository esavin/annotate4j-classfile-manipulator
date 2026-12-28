# Fingerprint Survival Measurement Function

## Description

Measures what survives of a class fingerprint when R8 obfuscates the class. The fixture
application is compiled without R8 for the source side and obfuscated by the pinned R8 for
the output side, the pairs come out of the class lines of the mapping, and for every
fingerprint type the test counts two shares per pair.

## Key Features

- The five counted types, in the order of the protocol: `TYPES = List.of("S", "N", "C", "F", "V")`.
- Two shares per type per pair: the share of the source weight the output still holds
  (survived) and the share of the output weight the source explains (explained). A token's
  weight is its multiplicity in the fingerprint bounded by `CAP = 3`.
- Only the class lines with exactly one original are paired; a pair whose fingerprints do
  not carry the type on either side is skipped, so the average runs over the pairs where
  the type stands.
- `PINNED_RENAME_ONLY` pins the survived and explained shares of the renaming profile
  within `TOLERANCE = 0.05`; the directional property the tests assert without any number
  is `explained >= survived` for every type.
- `PINNED_DIRECTION` pins the direction of the optimized profile per type (`"lower"`): both
  shares fall below the renaming profile's for every type, because inlining moves code into
  the surviving classes.
- Like the acceptance tests, the pins begin empty and the tests fail with an explicit
  message that the measured numbers are not taken yet; the measured table is printed on
  stdout by `print(...)` before the assertions run.

## Related Documentation

### Source Files
- src/test/java-r8/annotate4j/classfile/manipulator/match/FingerprintSurvivalTest.java - the measurement and its assertions
- src/test/java/annotate4j/classfile/manipulator/match/ - the shared `Fingerprint`, `MappingFile` and match test kit the test imports

### Related Functions
- [R8 Fixture Generation](./01-r8-fixture-generation.md) - the obfuscated jar and mapping the pairs come from
- [Known-Match Acceptance Runs](./02-known-match-acceptance.md) - the report-level acceptance over the same fixtures

## Implementation Notes

The test class runs in group `r8-fixtures`. `measure(R8Fixtures.Result)` parses the mapping
through `MappingFile.parse`, fingerprints every class file of the obfuscated jar, and walks
`mapping.classes()` to pair originals with outputs. `weigh(...)` computes the capped token
counts per type, matches them with `Math.min` of the two counts and accumulates the shares;
`Shares` also tracks the pairs counted as full or zero for either share, which the printed
table shows as `full(s/e)` and `zero(s/e)`.

Tokens are recognised by their `type + ":"` prefix in `print.tokens()`, so the token naming
scheme is what ties the fingerprint format to this test.
