# Known Match Apply Tests Function

## Description

`KnownMatchApplyTest` drives the apply pipeline behind `--rename <out.jar>`: the verdicts of the
match become the requests of `Renamer`, what the mechanism cannot do is refused with its codes in
the apply report, the jar is written and the destination is published only after a green
post-check over the jar read again. The fixtures are synthetic bases and inputs the test compiles
itself, so the whole command line can be run and the produced jar read back.

## Key Features

- The happy path: one `PRIMARY` class is renamed in every reference, the unchanged entries stay
  byte-identical, and the staging file is gone after the move.
- A refused request — for example a package-private use from a class the run does not rename — is
  reported with its code while the rest of the requests are applied.
- Rows that give no requests: a row without a name (already named), a `MIXED` row, a
  verdict-only row, a `LIKELY_LIBRARY` row and a contributor row.
- The twins of the decision D7 join the requests: a twin group is renamed to the common prefix
  and the twin suffix, and a twin request takes part in the discard.
- Determinism: two runs of the same command line write the same jar and the same apply report.
- The post-check: a failing oracle over the jar read again publishes nothing.
- Gates that block the apply; `--rename` needs exactly one input and cannot be combined with
  `--evaluate`.
- A signed jar whose classes are renamed is written unsigned — the signatures are removed.

## Related Documentation

### Source Files
- src/test/java/annotate4j/classfile/manipulator/handler/KnownMatchApplyTest.java - the rename flag, the discard, the post-check, the gates and the signatures
- src/main/java/annotate4j/classfile/manipulator/handler/KnownMatchApply.java - the apply pipeline under test
- src/main/java/annotate4j/classfile/manipulator/handler/KnownMatch.java - the command line that reaches the pipeline

### Related Functions
- [Known Match Handler Tests](./04-known-match-handler-tests.md) - the matching run, the report and the evaluation modes
- [Split and Mapping Output Tests](./06-split-and-mapping-output-tests.md) - the other two outputs of the same command line
- [Rename Sweep Tests](./07-rename-sweep-tests.md) - the acceptance run of the renaming mechanism the apply uses

## Implementation Notes

`KnownMatchApply` takes the input space, the requests and the outcome of the match (see
`new KnownMatchApply(...)` in `KnownMatch`) and reads the match through `MatchResult`; it works
through the classes of the model and the mechanism of the `annotate4j.classfile.manipulator.rename`
package and never touches bytes by hand. The post-check is driven in the test through the package-private
`KnownMatchApply.hook(Hook)` seam, whose `afterApply(ClassSpace space, Map<String, String> applied)`
runs between the write and the publication, so that a deliberately failing oracle can be
installed there. The fixtures reuse the compiled-source style of the package
(`GREETER`, `HIDDEN`, `GREETER_LIKE`) and read the produced jar with `java.util.zip.ZipFile`.
