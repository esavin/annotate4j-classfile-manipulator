# R8 Mapping Sample Function

## Description

`src/test/resources/match/mapping-sample.txt` is a committed R8 mapping file in the 2.x format,
kept as the fixed input of the mapping-file parsing tests. `MappingFileTest` loads it from the test-resources class path,
copies it into a temporary file and parses it with
`MappingFile.parse(Path)`, so the parser is exercised on a realistic, externally produced mapping
rather than only on hand-written snippets.

## Key Features

- **2.x header** - the file opens with the `com.android.tools.r8.mapping` marker at version `2.2`,
  preceded by the compiler header comments (`# compiler: R8`, `# min_api: 26`, the map id and hash
  lines).
- **Synthesized and residual-signature markers** - member entries carry
  `com.android.tools.r8.synthesized` and `com.android.tools.r8.residualsignature` comments with a
  `signature` field, and the test asserts that a synthesized marker survives parsing.
- **Removed classes** - the first entries are `_COROUTINE.ArtificialStackFrames ->
  R8$$REMOVED$$CLASS$$0` and `_COROUTINE.CoroutineDebuggingKt -> R8$$REMOVED$$CLASS$$1`, the shape that
  the removed-class recognition code works on.
- **Metadata comments** - `sourceFile` markers (`CoroutineDebugging.kt`, `R8$$SyntheticClass`) appear
  under obfuscated class names, the format used by the frame/rewrite metadata of R8.
- **Duplicated class blocks** - the obfuscated class `u23` (from `_COROUTINE._BOUNDARY`) is emitted
  twice with its member table, so a parser has to tolerate repeated blocks for the same class.
- **Member and range syntax** - the file mixes rewritten member entries (`<type> <owner>.<name> -> X`)
  with line-range entries such as `2:5:void ...<clinit>():388:388 -> <clinit>`.

## Related Documentation

### Technical Details
- [Fixture Corpus Design](../../design/test-fixtures/01-fixture-corpus.md) - how this sample fits the fixture corpus

### Source Files
- src/test/resources/match/mapping-sample.txt - the R8 2.x mapping sample

### Related Functions
- [Match Fixture Application](./01-match-fixture-app.md) - the application whose obfuscated mapping the match tests generate themselves
- [Rename Program Sources](./03-rename-program-sources.md) - the other committed resource fixture

## Implementation Notes

`MappingFileTest.theBenchMappingSampleParses` copies the resource to a temporary directory before
parsing (the parser works on a `Path`) and asserts that at least four classes are parsed and that a
`com.android.tools.r8.synthesized` marker is present. The sample is self-contained text: no compiler
or R8 run is needed to use it, which keeps the parsing tests available in the offline build.
