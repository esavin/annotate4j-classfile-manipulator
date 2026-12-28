# Pool Editor Tests Function

## Description

The `focused` suite of `src/test/java/annotate4j/classfile/manipulator/pool/PoolEditorTest.java`
that pins the operations of `PoolEditor` on one class file: how a text, a name-and-type pair, a
copied entry or a class name enters the constant pool, when an entry may be changed in place and
when it is refused, and how a reference site is pointed at another entry. Each test compiles a
small fixture with `ClassFileFixtures`, loads it into a `ClassSpace` (or adds a hand-built
`ClassFile` with `ClassSpace.addClass`), takes the `ReferenceSite` list the linker produced for
that file and drives the editor through `fixture.editor()`.

`PoolEditorTest` is also the helper home of the pool package: `fixture(...)`, `pool(model)`,
`entry(model, index)`, `text(model, index)`, `indexOfUtf8`, `indexOfNameAndType`,
`indexOfString`, `indexOfClass`, `dump(model)`, `codeOf(model, name)`, `sites(file, owner, field)`,
`the(...)` and `assertUtf8(...)` are `static` and are reused by `PoolEditorLimitTest`,
`PoolEditorUndoTest` and `FullPool`.

## Key Features

- **`utf8(String)`** — a text the pool already holds is reused and nothing is added; a text the
  pool does not hold is appended at the end of the same `List` (the list object is not replaced),
  `constantPoolCount()` follows as the unsigned size plus one, and the same text asked twice
  returns the same index. The length is a count of modified-UTF-8 bytes (three Cyrillic letters,
  U+0000 as two bytes, a supplementary character as six), an empty text is an entry like any
  other, `null` is an `NullPointerException` and a text longer than 65 535 bytes an
  `IllegalArgumentException`; a refused operation leaves the pool as it found it.
- **`setText(int, String)`** — every `Utf8` entry of the fixture is tried: an entry read in type
  roles only (`SiteKind.CLASS_NAME`, `SiteKind.DESCRIPTOR`, `SiteKind.SIGNATURE`) takes its own
  text (which changes nothing) and an entry with any other role (`SiteKind.MEMBER_NAME`,
  `SiteKind.STRING`, `SiteKind.ANNOTATION_ELEMENT`, `SiteKind.ANNOTATION_STRING`,
  `SiteKind.TEXT`, `SiteKind.INNER_NAME`, `SiteKind.ENUM_CONSTANT`) is refused with an
  `IllegalStateException` whose message names the roles. A real change rewrites bytes, length and
  the decoded text of the same entry object without replacing it. An index that is no `Utf8`
  entry, an index out of range and a `null` text are refused.
- **Shared entries and opaque attributes** — the `SharedPoolFixtures.classNameAndString()` class
  has one `Utf8` entry that is both `CLASS_NAME` and `STRING`, so its change is refused and the
  bytes are not touched; a file with an attribute the specification does not define
  (`FileSites.hasOpaqueAttributes()`) refuses the change of any entry the attribute may read,
  naming the attribute in the message.
- **Non-canonical bytes** — an entry whose bytes are not the canonical encoding of its decoded
  text (truncated, overlong two- and three-byte forms, each decoding to `U+FFFD`) is not
  re-encoded by a change to its own text: `setText` keeps the same byte array and the editor is
  not changed; `utf8("\uFFFD")` appends the canonical entry instead of reusing the malformed one;
  a real change writes canonical bytes.
- **`nameAndType(String, String)` and `copyNameAndType(int, String, String)`** — a pair the pool
  holds is reused; otherwise the missing texts are added and the `NameAndType` entry (tag 12,
  knowing its pool) is appended. `copyNameAndType` makes a new pair born with the final name and
  descriptor and leaves the original and its texts in place, sharing existing texts and adding
  only the `NameAndType` even for a pair the pool holds. A text that does not fit a
  `CONSTANT_Utf8_info`, a `null`, or an index that is no `NameAndType` entry is refused whole.
- **`copyString(int, String)`** — copies the `CONSTANT_String_info` (tag 8) with a new final text
  while the original keeps its own; the `ldc` operand of the fixture is an instruction site the
  editor refuses (the `code[]` does not change), the bootstrap argument of the
  `BootstrapMethod` is redirected at the copy, and after a dump and reload the original is still
  read by the instruction and the copy by the bootstrap argument alone.
- **`setClassName(int, String)`** — the same name is no change; another name points the
  `ClassInfo` at the `Utf8` entry of that name (added or reused) and leaves the old entry where it
  is; an index that is no `ClassInfo` entry and a `null` name are refused.
- **`redirect(ReferenceSite, int)` and roles** — a scalar field (`superClassIndex`) and an
  element of a list (`interfaceIndexList`) are pointed at another entry; the linker's site is a
  snapshot and is not updated by the editor, so a stale site is refused with a message naming
  both indexes. Only the index the site says it holds is accepted, the target must be the kind of
  entry the site's `SiteKind` names, a placeholder position of a long constant is not a target,
  a site of another class file is an `IllegalArgumentException`, and `null` is refused.
  `canChangeInPlace` follows the redirects: an unread text cannot be changed in place, a text
  that becomes a class name can, and a text that comes to be read as a `String` too can not —
  and that refusal takes the whole sequence back.
- **`nameAndType` lookups after redirects** — a `NameAndType` whose name or descriptor was
  redirected is found under its new name and descriptor, and the pair of the old name and
  descriptor is added again.

## Related Documentation

### Technical Details
- [Test suite architecture](../../design/test-space-handler-pool/01-test-suite-architecture.md) - the suite layout, the compiled fixtures and the hook seams

### Source Files
- src/test/java/annotate4j/classfile/manipulator/pool/PoolEditorTest.java - the operations of `PoolEditor` and the shared helpers of the package
- src/test/java/annotate4j/classfile/manipulator/pool/PoolEditorLimitTest.java - the limits of the pool
- src/test/java/annotate4j/classfile/manipulator/pool/PoolEditorUndoTest.java - the undo log
- src/main/java/annotate4j/classfile/manipulator/pool/PoolEditor.java - the editor under test
- src/main/java/annotate4j/classfile/manipulator/link/ReferenceSite.java - the site the editor is asked to redirect
- src/main/java/annotate4j/classfile/manipulator/link/FileSites.java - the linker's roles for one class file

### Related Functions
- [Pool Editor Limit Tests](./09-pool-editor-limit-tests.md) - the full pool, the index-based lookups and indexes above a signed short
- [Pool Editor Undo Tests](./10-pool-editor-undo-tests.md) - the undo log and the rollback of a failed operation

## Implementation Notes

`Fixture` is a record `(ClassSpace space, ClassFileEntry entry, ClassFile model, FileSites sites)`
with a `PoolEditor editor()` method that builds `new PoolEditor(model, sites)`.
`indexOfUtf8`, `indexOfNameAndType`, `indexOfString` and `indexOfClass` are independent walks of
the pool using `ModifiedUtf8.encode` and byte comparison, so they never trust the editor's own
indexes; `dump(model)` writes through `EntrySizeDumpBuilder`. `sites(...)` filters the linker's
sites by owner identity and field name, and `the(...)` asserts that exactly one site matches.
