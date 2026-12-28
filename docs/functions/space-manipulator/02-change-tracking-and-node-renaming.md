# Change Tracking and Node Renaming Function
## Description
The space owns the mutable `ClassFile` models of its entries, so it needs to be told when a caller changed one.
`markChanged` and `renameNode` are the two announcements; each advances `versionStamp()`, the number every
cached analysis of the space compares its own stamp against. The `Linker` of the space is the built-in
consumer: it is rebuilt on demand whenever the stamp moved.

## Key Features
- `public void markChanged(ClassFileEntry entry)` — marks the model of an entry as changed, so the entry is
  written from its model from then on instead of its original bytes, and advances the stamp. The model is
  not compared with anything; calling it again for the same entry is allowed. An entry that is not in the
  space fails with `IllegalArgumentException`.
- `ClassFileEntry.isChanged()` exposes the flag; `markChanged()` is package-private, so the space is the only
  one that can set it.
- `public void renameNode(String oldName, String newName)` — re-keys a class node after the renaming
  mechanism has already changed the `this_class` of every file of the node. It refuses when the space holds
  no class under `oldName`, when `oldName` names a module (`node.isModule()`), when the space already holds a
  node under `newName`, or when a file of the node does not declare `newName` in its model. Renaming a node
  to its own name is a no-op. The node keeps its place among the nodes: the `LinkedHashMap` is rebuilt with
  the one key changed.
- `public long versionStamp()` — the stamp; an empty space has `0`. It grows by one for every source added, for
  every class added by hand, for every `markChanged` and for every effective `renameNode`.
- `public Linker linker()` — the reference linker of the space at the current stamp, built with
  `new Linker(this)` on first use and cached until the stamp changes. It changes nothing itself; the
  renaming mechanism asks it what to change.

## Related Documentation
### Technical Details
- [Space Manipulator Design](../../design/space-manipulator/01-space-architecture.md) - the space-owns-its-models contract and the stamp
### Source Files
- src/main/java/annotate4j/classfile/manipulator/space/ClassSpace.java - `markChanged`, `renameNode`, `versionStamp`, `linker`
- src/main/java/annotate4j/classfile/manipulator/space/ClassFileEntry.java - the `changed` flag and the `binaryName()` read from the model on every call
### Related Functions
- [Nodes and Stored Entries](./03-nodes-and-stored-entries.md) - `ClassNode.rename` and `ClassFileEntry.isChanged`, the state these announcements change
- [Jar Writing](./04-jar-writing.md) - a changed class file is written from its model, and its signature files are dropped

## Implementation Notes
`ClassFileEntry.binaryName()` is read from the model every time (`ClassNames.className(classFile)` or
`ClassNames.moduleName(classFile)`), which is what lets `renameNode` verify, before it touches the node, that
every file of the node already declares `newName`; a model left without a class name raises
`IllegalStateException`. A module cannot be renamed — its name is the name of the module its descriptor
declares — so `renameNode` rejects a node with `isModule()` as if no such class existed. Changing a model
without announcing it bypasses the stamp and the `changed` flag and is not supported: the jar writer would
keep writing the original bytes.
