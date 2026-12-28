# Member Identity and Multi-Release Consistency Function

## Description

A member of a class that exists in several multi-release files is one member to a renaming but
several declarations to a class file. This cluster gives that member two keys — a logical key without
a file and a physical key with the identity of the file — collects the declarations each file makes,
and reports when those declarations do not agree, because a renaming that rewrites a reference must
know which declaration it is rewriting.

## Key Features

- `MemberKey` names a member by owner, name and descriptor, plus the multi-release version of the
  file that declares it: `owner#name:descriptor` for the logical key, `owner@base#name:descriptor` or
  `owner@17#name:descriptor` for the physical one.
- `Linker.member(String owner, String name, String descriptor)` returns a `LogicalMember` over every
  file of the class, with the status `FOUND`, `NOT_FOUND` or `DIVERGES`.
- Declarations agree when the access flags are the same and — for a member that is not private and
  for a method rather than a field — when the superclass and the interfaces of the declaring files are
  the same, since those decide what the member overrides and what resolves to it.
- A divergence is reported as one `RenameProblem.MR_DIVERGES` of severity
  `RenameProblem.Severity.ERROR` per file of the class, with the address of the file.
- `Linker.declaration(ClassFileEntry entry, String name, String descriptor)` answers for one file:
  the `Declaration` of a method when the descriptor starts with `(`, of a field otherwise.
- `Linker.supertypes(ClassFileEntry entry)` returns the `Supertypes` one file declares, so the files
  of one class may be compared.

## Related Documentation

### Technical Details

- [Linker Architecture Design](../../design/link-manipulator/01-linker-architecture.md) - the per-file
  declaration information the resolver and the naming layer share

### Source Files

- src/main/java/annotate4j/classfile/manipulator/link/MemberKey.java - logical and physical member keys
- src/main/java/annotate4j/classfile/manipulator/link/LogicalMember.java - a member over all files of its class
- src/main/java/annotate4j/classfile/manipulator/link/Declaration.java - one declaration in one file
- src/main/java/annotate4j/classfile/manipulator/link/EntryInfo.java - what a class file declares
- src/main/java/annotate4j/classfile/manipulator/link/Supertypes.java - what a class file says about its class
- src/main/java/annotate4j/classfile/manipulator/link/AccessFlags.java - the access flags and their questions

### Related Functions

- [Linker Reference Graph](./01-linker-reference-graph.md) - the `member`, `declaration` and `supertypes` methods
- [Member Resolution and Selection](./03-resolution-and-selection.md) - the keys resolutions report as targets
- [Usage Index and Link Snapshots](./05-usage-index-and-snapshots.md) - the uses keyed by physical and logical keys

## Implementation Notes

```java
public record MemberKey(String owner, String name, String descriptor, int entryVersion) implements Comparable<MemberKey> {
    public static final int LOGICAL = -1;
    public static MemberKey of(String owner, String name, String descriptor)
    public boolean isPhysical()
    public MemberKey logical()
    public MemberKey in(int version)
    public boolean isField()
}
```

- `entryVersion` is 0 for the base file, `N` for the file of version `N` and `MemberKey.LOGICAL` for
  the logical key; `isField()` is `!descriptor.startsWith("(")`.
- `LogicalMember` is a record over `String owner, String name, String descriptor, Status status,
  List<Declaration> declarations, List<RenameProblem> problems` with `key()`; `Status` is `FOUND`,
  `NOT_FOUND` or `DIVERGES`.
- `Linker` builds a `LogicalMember` by asking every file of the class node for its declaration through
  `EntryInfo`; a class node that is a module, or that declares the member nowhere, gives `NOT_FOUND`.
  `DIVERGES` comes with the problems and with the declarations still listed, by ascending version.
- `Supertypes` is a record over `String name, int accessFlags, boolean module, boolean interfaceType,
  String superclass, List<String> interfaces, String nestHost, List<String> nestMembers,
  List<String> permittedSubclasses` with `has(int flag)`. It is read from the file itself, so the
  files of one multi-release class may differ.
- `EntryInfo` is package-private: `Linker.info(ClassFileEntry)` caches one per file. It reads the
  class name, flags, superclass, interfaces, the fields and methods by `name:descriptor`, the nest and
  the permitted subclasses. Nothing there throws on a malformed file — an index that leads nowhere
  gives no name and the member or supertype is left out.
- `AccessFlags` holds the flags as the class file keeps them (`PUBLIC`, `PRIVATE`, `PROTECTED`,
  `STATIC`, `FINAL`, `INTERFACE`, `ABSTRACT`, `SYNTHETIC`, `ANNOTATION`, `ENUM`, `MODULE`, and the
  method-only bits such as `BRIDGE`, `VARARGS`, `NATIVE`, `SYNCHRONIZED`, `STRICT`) and the questions
  asked of them, among them `has(int flags, int flag)` and `level(int flags)` (the access level
  `PUBLIC`, `PROTECTED`, `PRIVATE` or 0).
