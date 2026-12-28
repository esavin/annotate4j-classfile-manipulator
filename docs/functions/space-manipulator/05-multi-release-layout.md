# Multi-Release Layout Function
## Description
Models the multi-release layout of a jar — versioned entries under `META-INF/versions/` (JEP 238) — for the
rest of the space: which multi-release version a class-file path names, whether the manifest makes the jar a
multi-release jar, and the one rule an output path must follow so that writing a space and reading it again
gives the same space.

## Key Features
- `MultiReleasePaths.PREFIX` — `"META-INF/versions/"`.
- `public static OptionalInt strictVersion(String path)` — the version of a path of the strict form
  `META-INF/versions/<N>/<rest>`, and empty for every other path. Strict means: `N` is a decimal number of 9
  or above with no leading zeros, followed by `/` and a non-empty `<rest>`; a directory such as `09` or `9.0`
  is not strict, because a virtual machine compares the directory name with the decimal string of its own
  major version and would never select such an entry. More than nine digits is also not strict.
- `public static int classVersion(String path, String location)` — `0` for a path outside the prefix, the
  strict version inside it, and `ClassSpaceException` when a class file sits under the prefix in a form that
  is not strict.
- `MultiReleaseManifest.PATH` — the constant holding the manifest path inside a jar; `isMultiRelease(ClassSpace)` and
  `isMultiRelease(List<StoredEntry>)` answer whether the main attribute `Multi-Release` of that entry is
  `true` (a missing manifest, or one that cannot be read, means not multi-release); `manifestPath(...)`
  returns that constant or `(no manifest)` for a message.
- `OutputPaths.checkMultiRelease(ClassFileEntry)` (package-private) — the output-path rule: a base file
  (`version() == 0`) must not be written under a strict `META-INF/versions/<N>/` path, and a file of version
  `N` must be written under exactly `META-INF/versions/N/`. Anything else raises `ClassSpaceException`. The
  space applies it when it attaches entries and the jar writers apply it again before writing.

## Related Documentation
### Technical Details
- [Space Manipulator Design](../../design/space-manipulator/01-space-architecture.md) - why the strict-form and output-path rules exist
### Source Files
- src/main/java/annotate4j/classfile/manipulator/space/MultiReleasePaths.java - the version prefix, the strict path form and `classVersion`
- src/main/java/annotate4j/classfile/manipulator/space/MultiReleaseManifest.java - the `Multi-Release` main attribute over a space or a list of entries
- src/main/java/annotate4j/classfile/manipulator/space/OutputPaths.java - the round-trip check of a class file's output path
### Related Functions
- [Nodes and Stored Entries](./03-nodes-and-stored-entries.md) - `ClassNode` holds one file per version and `ClassFileEntry.outputPathUnder` builds the versioned path
- [Jar Writing](./04-jar-writing.md) - the writers report versioned entries behind a manifest without `Multi-Release: true`

## Implementation Notes
`MultiReleasePaths.strictVersion` rejects a path step by step: no prefix, no second `/`, nothing after the
version directory, a non-digit character in the version, an empty version or a leading zero on a
multi-character version, more than nine digits, or a version below 9 — each returns
`OptionalInt.empty()`. `OutputPaths.checkMultiRelease` reads the actual output path
(`file.outputPath()`) and compares `MultiReleasePaths.strictVersion(path)` with `file.version()`; the two
error messages name the class or module descriptor, its location and the path that would change its version.
`MultiReleaseManifest.isMultiRelease(List<StoredEntry>)` skips class files, requires `bytes() != null` and
parses the bytes with `java.util.jar.Manifest`, trimming the attribute value before `Boolean.parseBoolean`.
