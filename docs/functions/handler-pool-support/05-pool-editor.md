# Constant Pool Editor Function

## Description
`PoolEditor` is the editor of the constant pool of one class file: the one place where an entry of the
pool is changed or added, and where an index of the model is pointed at another entry. The renaming
mechanism — the edit plan and the `Renamer` — asks it for every change of a pool. It changes no model
on its own and nothing it does moves an index: an existing entry is changed in place or bypassed by a
copy at the end of the pool, so not one byte of a `code[]` array is rewritten and not one
`attribute_length` changes.

## Key Features
- Construction: `PoolEditor(ClassFile file, FileSites sites)` binds one instance to one class file and
  is created with the roles of its entries — what the reference linker found when it walked the file.
  Sites describing another class file are refused.
- Lookups and additions: `utf8(String text)` and `nameAndType(String name, String descriptor)` return
  the index of the entry the pool holds or append a new one at the end of the pool. Entries are found
  by their bytes, never by their decoded text alone.
- Copies: `copyNameAndType(int index, String name, String descriptor)` and
  `copyString(int stringInfoIndex, String text)` append a copy of an existing entry with new texts;
  the original stays where it is and keeps its text. A copy is always a new entry, even when the pool
  already holds a pair with the same texts.
- Pointing: `setClassName(int classIndex, String name)` points a `CONSTANT_Class_info` entry at the
  `Utf8` entry of the binary name, and `redirect(ReferenceSite site, int newIndex)` points a model
  site at another entry. A site that is the operand of an instruction is refused: that index is a byte
  of `code[]`.
- In-place changes: `setText(int utf8Index, String text)` rewrites a `Utf8` entry, but only when the
  entry is read as a type or as a member name and as nothing else and the file has no attribute the
  specification does not define; `canChangeInPlace(int utf8Index)` asks the same question without the
  refusal.
- Accounting: `constantPoolCount()`, `positions()`, `room()`, `requireRoom(int additions)` and
  `isChanged()`. The most positions a pool holds is `MAX_POSITIONS` (`0xFFFE`).
- Undo: `undo()` takes every change back in the inverse order of their making, and an operation that
  fails rolls back everything the editor did before it, so a sequence of edits is all or nothing.

## Related Documentation
### Technical Details
- [Transactional Edits and Staged Publication](../../design/handler-pool-support/01-transactional-edits-and-staged-publication.md) - the undo log and the all-or-nothing edit model
### Source Files
- src/main/java/annotate4j/classfile/manipulator/pool/PoolEditor.java - the pool indexes, the edit operations, the role bookkeeping and the undo log
### Related Functions
- [Rename Sweep Acceptance Tool](./04-rename-sweep.md) - the sweep that exercises the renamings built on this editor

## Implementation Notes
The invariants after every operation: the index of an existing entry does not change; a new entry goes
to the end of the list the pool already is (the list is never replaced, since entries, instructions
and the validator context hold it); a chain of a text and the entry that needs it is refused whole,
before its first link is added; `constant_pool_count` is one more than the size of that list; every
new entry has its tag and knows the pool it belongs to, and a `Utf8` entry its `length` and its bytes.
A `Utf8` entry whose bytes are not the canonical encoding of the text it decodes to is not taken for
that text. The lookups do not walk the pool: the editor keeps an index of the `Utf8` entries by
decoded text and of the `NameAndType` entries by name and descriptor, both kept in step with every
change. Roles follow the changes: a site pointed at another entry gives its role to that entry and
takes it from the one it left. The models are not copied and not swapped — the objects keep their
identity through an edit, an undo and an edit again.
