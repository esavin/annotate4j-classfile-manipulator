# Linker Reference Graph Function

## Description

`Linker` is the public entry point of the link manipulation subsystem. Built once over a
`ClassSpace`, it answers, for the whole space and for one class file at a time, where pool indexes
are stored, what each member reference resolves to in each runtime view, what a virtual invocation
selects on every run-time class, which places name a given class, which places use a given member,
and which parts of a file the linker cannot see. It changes nothing in the model: it is a query
object over one state of the space.

## Key Features

- One linker per state of the space: `versionStamp()` records the stamp of the space when the linker
  was created, so a caller can tell whether the linker is still current.
- The whole type graph is self-checked on construction: the constructors call `SiteTable.check()`
  and throw `IllegalStateException` when an index field of the model has no row.
- Runtime views of a multi-release space: the base view plus one view per multi-release threshold,
  in ascending version order.
- Per-file answers, cached on first use: `file(ClassFileEntry)` (`FileSites`), `resolutions(...)`,
  `invocations(...)`, `problems(ClassFileEntry)` and the declarations of the file.
- Whole-space answers, built lazily behind a volatile index: `mentions(String)`, `uses(MemberKey)`,
  `snapshot()` and `address(SiteRef)`.
- Member-level answers: `member(String, String, String)` returns a `LogicalMember` over all files of
  a class, and `declaration(ClassFileEntry, String, String)` returns one file's `Declaration`.

## Related Documentation

### Technical Details

- [Linker Architecture](../../design/link-manipulator/01-linker-architecture.md) - the layered
  architecture the linker sits on top of
- [Member Resolution and Selection](./03-resolution-and-selection.md) - what `resolve`,
  `resolutions` and `selection` answer with
- [Usage Index and Link Snapshots](./05-usage-index-and-snapshots.md) - what `mentions`, `uses`,
  `snapshot` and `address` answer with

### Source Files

- src/main/java/annotate4j/classfile/manipulator/link/Linker.java - the linker itself
- src/main/java/annotate4j/classfile/manipulator/link/RuntimeView.java - one runtime view of the space

### Related Functions

- [Reference Site Discovery](./02-reference-site-discovery.md) - the sites and roles the linker caches per file
- [Member Identity and Multi-Release Consistency](./06-member-identity-and-multirelease.md) - `member` and `declaration`
- [External Declaration Providers](./04-external-declaration-providers.md) - where the linker reads classes outside the space

## Implementation Notes

Public surface read from `Linker.java`:

```java
public Linker(ClassSpace space)
public Linker(ClassSpace space, ExternalDeclarationProvider externals)
public List<ClassFileEntry> files()
public List<RuntimeView> views()
public Supertypes supertypes(ClassFileEntry entry)
public Resolution resolve(RuntimeView view, ClassFileEntry entry, int poolIndex)
public List<Resolution> resolutions(ClassFileEntry entry)
public List<Invocation> invocations(ClassFileEntry entry)
public Selection selection(RuntimeView view, ReferenceSite site)
public List<ReferenceSite> mentions(String className)
public List<Usage> uses(MemberKey member)
public List<RenameProblem> problems(ClassFileEntry entry)
public LinkSnapshot snapshot()
public String address(SiteRef site)
public LogicalMember member(String owner, String name, String descriptor)
public Optional<Declaration> declaration(ClassFileEntry entry, String name, String descriptor)
public FileSites file(ClassFileEntry entry)
```

- The one-argument constructor uses `ExternalDeclarationProvider.platform()`.
- `files()` is the class files of the space in the order of `space.entries()`, base and versioned
  files alike; every entry-taking method rejects an entry that is not one of these with
  `IllegalArgumentException`.
- Views are `new RuntimeView(space, 0)` followed by one `RuntimeView(space, threshold)` per distinct
  positive `version()` of the files. `resolve` and `selection` reject a view that is not in
  `views()` with `IllegalArgumentException`.
- `invocations(ClassFileEntry)` keeps only the instruction operands whose mnemonic is one of
  `invokevirtual`, `invokespecial`, `invokestatic`, `invokeinterface`; an operand whose class,
  name or descriptor entry leads nowhere is not an invocation.
- `problems(ClassFileEntry)` surfaces the `RenameProblem` values the file walk found
  (`RenameProblem.OPAQUE_ATTRIBUTE` for an attribute the specification does not define,
  `RenameProblem.UNPARSABLE_CODE` for a `code[]` the model could not decode).
- `mentions`, `uses`, `snapshot` and `address` share one lazily-built index, guarded by double-checked
  locking and stored in a `volatile` field.
