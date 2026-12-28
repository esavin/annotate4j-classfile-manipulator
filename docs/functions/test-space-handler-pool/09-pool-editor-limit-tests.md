# Pool Editor Limit Tests Function

## Description

The `focused` limit suite of
`src/test/java/annotate4j/classfile/manipulator/pool/PoolEditorLimitTest.java` plus its fixture
`src/test/java/annotate4j/classfile/manipulator/pool/FullPool.java`. `FullPool` builds byte by
byte a class file whose constant pool holds `POSITIONS` = 65534 entries — the most a `u2`
`constant_pool_count` can say — loads it through `ClassFileFixtures.load` and hands it to
`PoolEditorTest.fixture(...)`; the tests then pin what `PoolEditor` does when there is no room
left, that a lookup costs an index access and not a walk of the pool, and that an index above the
range of a signed `short` travels through every kind of field and back through a dump and
reload.

## Key Features

- **The full pool** — `editor.positions()` is 65534, `editor.room()` is 0 and
  `editor.constantPoolCount()` is 65535 while the model's `getConstantPoolCount()` is the signed
  short `(short) -1`. What the pool holds is still found (`utf8`, `nameAndType`) and adds
  nothing; `requireRoom(0)` passes, `requireRoom(1)` is an `IllegalStateException` whose message
  names `65 534`, and `requireRoom(-1)` an `IllegalArgumentException`.
- **Atomic refusal of a chain** — on the full pool `utf8("fresh")`, every `nameAndType` (one new
  text, one new descriptor, two new texts), `copyNameAndType` and `copyString` are refused and
  nothing is half added: the pool keeps `FullPool.POSITIONS` entries, the counter stays 65535
  and the editor stays unchanged. With one position left, `requireRoom(2)` and every chain of two
  (`nameAndType`, `copyString` with a new text) are refused whole — not even the text of a chain
  that cannot end is added — while `utf8("fresh")` takes position 65534; the next refusal takes
  that added entry back with it.
- **Index-based lookups** — the pool of the `pkg/Caller` fixture is wrapped in a `CountingList`
  (`AbstractList` that counts every `get(int)` and is installed with
  `model.setConstantPoolList(counting)`). After 200 rounds of `utf8("Ljava/lang/String;")`,
  `utf8("run")` and `nameAndType("value", "()Ljava/lang/String;")` the read count stays within
  six reads per lookup of a pool larger than twenty entries: an entry is found through an index,
  not by walking the pool up to it. A lookup changes nothing (`isChanged()` stays false).
- **Indexes above a signed short** — in `FullPool` the positions 128 and 255 are `String`
  entries loaded by the two `ldc` instructions of the constructor, 32768 is a `Utf8` entry and
  32769 a `Class` entry (the first index that is negative as a `short`), and 65533/65534 are the
  same at the last two positions the pool can hold.
  - The `ldc` operands are instruction sites: the linker reads them as the unsigned byte they
    are (128 and 255, `SiteKind.CONSTANT_INDEX`) and `redirect` refuses them without changing a
    byte of `code[]`.
  - `utf8(HIGH_NAME)` and `utf8(LAST_NAME)` return 32768 and 65533.
  - A scalar field holding an index of a `Class` entry (`ClassInfo.getNameIndex()`,
    `getSuperClassIndex()`) keeps the index in a signed short and yields the right value with
    `& 0xFFFF`; a list of indexes (`getInterfaceIndexList()`) and a `short[]` of a structure of
    the test behave the same.
  - The model dumped by `EntrySizeDumpBuilder` and read back has `constant_pool_count` 65535,
    every rewritten index is the `u2` it was written as, and the reloaded fixture still reports
    the two `ldc` operands at 128 and 255 pointing at their `String` entries.

## Related Documentation

### Technical Details
- [Test suite architecture](../../design/test-space-handler-pool/01-test-suite-architecture.md) - the suite layout, the compiled fixtures and the hook seams

### Source Files
- src/test/java/annotate4j/classfile/manipulator/pool/PoolEditorLimitTest.java - the three limit tests and the counting pool list
- src/test/java/annotate4j/classfile/manipulator/pool/FullPool.java - the byte-built class file with a full constant pool
- src/main/java/annotate4j/classfile/manipulator/pool/PoolEditor.java - the editor under test

### Related Functions
- [Pool Editor Tests](./08-pool-editor-tests.md) - the operations of the editor and the helpers the limit tests reuse
- [Pool Editor Undo Tests](./10-pool-editor-undo-tests.md) - the undo log and the rollback of a failed operation

## Implementation Notes

`FullPool` builds the entries with small writers (`utf8`, `classInfo`, `stringInfo`,
`nameAndType`) into a `ByteArrayOutputStream`; positions the tests need are placed at fixed
indexes and every other position is a `Utf8` filler whose text is `f<index>` (`FullPool.filler`).
The class declares two interfaces, both the `Class` entry at `HIGH_CLASS`, so a list of indexes
can be redirected; its single method is a constructor whose `code[]` is
`12 <FIRST_STRING> 57 12 <SECOND_STRING> 57 b1`. `FullPool.load(byte[])` does the read, which the
comment in the source notes takes a few seconds for a pool of this size.
