# Known Match Apply Pipeline Function

## Description
`KnownMatchApply` turns the outcome of the matcher into a renamed jar. It builds the rename requests
from the verdicts, settles them into the subset the `Renamer` accepts and a deterministic refusal of
the rest, applies the kept requests, writes the jar into a staging file next to the destination, reads
that file again and asks it the oracles of a renaming. The destination is published only when every
oracle stays green; otherwise the staging file is deleted and the destination is untouched.

## Key Features
- Request derivation: `requests(MatchResult result)` returns a `Requests` record of `renames` and
  `unchanged`. Only rows with a proven primary and a name ask for a rename, the new name being the
  first element of `names()`; a row whose awarded name is its own name is reported as already named.
  Contributor rows, merged rows and verdicts without a name give no request.
- Twins: classes whose primary decision is `UNKNOWN` but that belong to a twin group are renamed with
  the honest name built from the common prefix of the group's alternatives and the suffix
  `$$twin<N>` (see `twinName(List<String> alternatives, int n)` and `commonPrefix(List<String>)`).
- Discard: a `Renamer` cannot drop requests and clears its state after `apply()`, so every candidate
  subset is checked by a new `Renamer`. Suspects are derived from the locations of the problems, each
  suspect is checked alone, and the ones that fail alone are refused with their own codes. When the
  isolation blames nothing, the set is divided deterministically in halves by the sorted binary names.
  The budget is `8 × |requests| + 64` substantive checks; an unsuccessful remainder is refused as a
  whole with the codes of the last report. No minimality is promised, and two sets that are green
  alone and red together are refused as a whole.
- Staging and publication: the jar is written to the sibling file `.<name>.staging.jar`, read again,
  and only then moved onto the destination.
- Post-check oracles: every input entry present in the output, the unchanged entries byte for byte by
  unpacked content, no new validator violations against the strict baseline, no stale types, no
  references that leave the jar, the class files written again as they were read, and the state of
  the references the renaming expects.
- Mapping out: with `--mapping-out`, the applied class renames are written as the mapping file of the
  standard direction right after the destination is published; a refused publication writes none.
- Test seam: the `Hook` interface, whose `afterApply(ClassSpace space, Map<String, String> applied)`
  runs after the application and before the write.

## Related Documentation
### Technical Details
- [Transactional Edits and Staged Publication](../../design/handler-pool-support/01-transactional-edits-and-staged-publication.md) - the staging and post-check architecture
### Source Files
- src/main/java/annotate4j/classfile/manipulator/handler/KnownMatchApply.java - the requests, the settler, the write, the post-check and the mapping out
### Related Functions
- [Known Match Command](./01-known-match-cli.md) - the CLI that runs this pipeline under `--rename`
- [Known Match Split](./03-known-match-split.md) - the split that consumes the applied map

## Implementation Notes
The pipeline works through the model classes and the mechanism of the `rename` package; it never
touches bytes by hand. The baseline of the validator is taken before the application and the expected
state of the references comes from the same `Renamer` that applied, taken before `apply()`. The
external declaration provider is the same `CompositeExternalDeclarationProvider` the renaming used.
An `Outcome` carries `summary()`, `failures()`, `published()` and `applied()` (obfuscated name to new
name, what the mapping out spells and what the split addresses the classes by). The input is not
required to be executable, so no initialization check runs here. An apply report of the refused
requests is written beside the run (`writeApplyReport`).
