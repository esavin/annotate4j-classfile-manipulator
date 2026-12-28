# Pool Editor Undo Tests Function

## Description

The `focused` suite of
`src/test/java/annotate4j/classfile/manipulator/pool/PoolEditorUndoTest.java` that pins the undo
log of `PoolEditor`: every operation records how to take its change back before it makes the
change, `undo()` takes the changes back in the inverse order of their making, and an operation
that fails in the middle of a sequence rolls back everything done before it, leaving nothing of
its own. The fixture is the `pkg/Caller` sources of `PoolEditorTest.REFERENCES` compiled with
`--release 8`, loaded into a space and read through `PoolEditorTest.fixture(...)`: the class has
a superclass, one interface, a constant field and a method call, so a single sequence can use
every operation of the editor.

## Key Features

- **`undo()` on a fresh editor** changes nothing: `isChanged()` is false and the model writes the
  same bytes.
- **Full restoration** — after the edit sequence the pool has grown and the written file has
  changed; after `undo()` the state is what it was when the editor was created: the very same
  `List` object of the pool (not replaced), the same entry object at every position, the same
  `byte[]` array and the same `getLength()` of every `Utf8` entry that was changed in place, the
  same `getConstantPoolCount()` of the model and the same `constantPoolCount()` of the editor,
  the same indexes in `getSuperClassIndex()` and `getInterfaceIndexList()`, `isChanged()` false
  and the file written byte-identical.
- **The indexes of the editor are restored too** — after `undo()`, `utf8("()Ljava/lang/String;")`
  and `nameAndType("value", "()Ljava/lang/String;")` return the entries of the pool as it is
  again and add nothing, and the roles are as they were: the entry that had been refused is
  refused again and the one that may be changed in place may be changed again. The editor may
  be used again after an undo.
- **The log is a stack** — a second `undo()` takes back what was done since the first one, and a
  third one changes nothing.
- **Rollback of a failed operation** — an edit sequence followed by a failing operation leaves
  the model exactly as the `State` recorded before the sequence, for each of the refusals:
  - `utf8("x".repeat(65536))` — `IllegalArgumentException`;
  - `setText(0, "x")` — `IllegalStateException` for an index that is no entry;
  - `redirect(...)` of a site whose owner is not what its `SiteKind` says (`CLASS_INDEX` on the
    interface list) — `IllegalStateException`;
  - `redirect(...)` of a stale site (`superClassIndex` redirected after the walk) —
    `IllegalStateException`;
  - `redirect(...)` of a site whose list of indexes does not accept a change (a structure of the
    test whose `indexes` is an immutable list) — `IllegalStateException` naming that it
    "can not be written", with the list unchanged.
- **Nothing is left in the log after a failure** — the editor that failed is a fresh one: the
  next `utf8` appends at the end of the pool, and a following `undo()` restores the state of the
  start.

## Related Documentation

### Technical Details
- [Test suite architecture](../../design/test-space-handler-pool/01-test-suite-architecture.md) - the suite layout, the compiled fixtures and the hook seams

### Source Files
- src/test/java/annotate4j/classfile/manipulator/pool/PoolEditorUndoTest.java - the undo and rollback tests and the `State` record
- src/test/java/annotate4j/classfile/manipulator/pool/PoolEditorTest.java - the `Fixture`, the edit sequence and the sharing of the fixture sources
- src/main/java/annotate4j/classfile/manipulator/pool/PoolEditor.java - the editor under test

### Related Functions
- [Pool Editor Tests](./08-pool-editor-tests.md) - the operations the edit sequence drives
- [Pool Editor Limit Tests](./09-pool-editor-limit-tests.md) - the refusal of a chain on a full pool

## Implementation Notes

The edit sequence (`edit(PoolEditor, Fixture)`) exercises every operation: `utf8`, `setText` of a
descriptor, `setClassName`, `nameAndType`, `copyNameAndType`, `copyString`, a `redirect` of a
constant attribute, the superclass, an element of the interface list, the same place again
through a refreshed site (`now(site, current)`), and two redirects of two elements of an array site of
the test (`Indexes`, a `short[]`). `State` captures the dumped bytes, the pool list and a copy of
its entries, `getConstantPoolCount()`, and per-entry `byte[]` identity and `length` in an
`IdentityHashMap`; `assertRestored` compares all of it with `assertSame` for the list and the
entry objects and for the byte arrays of the `Utf8` entries.
