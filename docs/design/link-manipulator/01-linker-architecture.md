# Linker Architecture Design

## Overview

The subsystem is a stack of read-only layers over a `ClassSpace`. Each layer answers a narrower
question than the one above it and is cached by the linker:

1. **Classification** — `SiteTable` says what kind of number every index field of the class-file model
   holds, and is self-checked against the type graph of the model.
2. **Walk** — `InstanceWalker`, driven by the model types and the table, reports every value as a
   `ReferenceSite`; `FileSites` collects one file's sites, the roles of its `Utf8` entries, the
   consumers of its `NameAndType` entries, the uses of its `String` entries and the problems it
   yields.
3. **View and hierarchy** — `RuntimeView` fixes which file of each multi-release class a runtime sees;
   `EntryInfo` reads what one file declares and `ExternalDeclarationProvider` answers the same for
   classes outside the space (`ExternalClass`).
4. **Resolution** — `Resolver` applies the lookup and selection rules over the hierarchy of one view,
   producing `Resolution` and `Selection` values; `OverrideRules` is the one override relation, asked
   of an `OverrideContext`.
5. **Index and snapshot** — `UsageIndex` walks every file, view and site once to answer `mentions`,
   `uses` and to build a `LinkSnapshot` of `ResolutionState`, `SelectionState` and `UsageState`.

## Architecture / Components

### Linker

**File:** src/main/java/annotate4j/classfile/manipulator/link/Linker.java
**Purpose:** the public facade; holds the space, the external provider, the version stamp, the view
list and every cache, and delegates down the stack.
**API / Interface:**

```java
public final class Linker {
    public Linker(ClassSpace space)
    public Linker(ClassSpace space, ExternalDeclarationProvider externals)
    public long versionStamp()
    public List<RuntimeView> views()
    public Resolution resolve(RuntimeView view, ClassFileEntry entry, int poolIndex)
    public Selection selection(RuntimeView view, ReferenceSite site)
    public LinkSnapshot snapshot()
}
```

Every entry-taking method rejects a `ClassFileEntry` that is not one of the files of the space with
`IllegalArgumentException`; `resolve` and `selection` also reject a view that is not in `views()`.

### SiteTable and the walk

**File:** src/main/java/annotate4j/classfile/manipulator/link/SiteTable.java
**Purpose:** classifies the ordered `short`, `short[]` and `List<Short>` fields reachable from
`ClassFile` as `<declaring class>#<field>` → `SiteKind`, and refuses a model field without a row.
**API / Interface:**

```java
public static void check()
public static SiteKind kind(Class<?> owner, String field)
public static boolean zeroAllowed(Class<?> owner, String field)
```

**File:** src/main/java/annotate4j/classfile/manipulator/link/InstanceWalker.java
**Purpose:** walks a loaded model by its `@FieldOrder` fields and the site table, never by name,
carrying the path of the structures that hold a site as a `SiteAddress`.

### RuntimeView, Resolver and the override rule

**File:** src/main/java/annotate4j/classfile/manipulator/link/Resolver.java
**Purpose:** the lookup and the selection rules of one view; the view's files and the provider's
classes are both seen as a `Type` that answers the same questions.
**API / Interface:**

```java
final class Resolver implements OverrideContext
```

A lookup ends in the nested `Lookup` (status, targets, reason), built by its static factories
`found(MemberKey target)`, `candidates(List<MemberKey> targets)` and `notFound(String reason)`.

**File:** src/main/java/annotate4j/classfile/manipulator/link/OverrideContext.java
**Purpose:** what the override rule reads — `superclass(String)`, `runtimePackage(String)` and
`declared(String, String, String)` — so the resolver and the renaming mechanism are judged by one
rule over their own view of the same classes.

### Usage index and snapshot

**File:** src/main/java/annotate4j/classfile/manipulator/link/UsageIndex.java
**Purpose:** one pass over the space that produces the mentions of every class, the uses of every
member and the states of a snapshot, all in a fixed order.
**File:** src/main/java/annotate4j/classfile/manipulator/link/LinkSnapshot.java
**Purpose:** the comparable state of the space, with `renamed(...)` mapping it forward through a
renaming's intent.

## Design Decisions

- **Nothing is mutated.** Every question is answered from the model as it is; a renaming compares a
  `LinkSnapshot` mapped forward with the snapshot of a freshly built linker.
- **One stamp per linker.** A linker is built for one state of the space; `versionStamp()` is the
  number a caller compares with `ClassSpace.versionStamp()` to know whether it is still current.
- **Self-checking classification.** `SiteTable.check()` runs in every constructor, so a structure the
  model gains without a row fails loudly instead of being skipped.
- **No guessing where the specification does not decide.** A lookup that meets several maximally
  specific superinterface methods is kept as a set (`Resolution.Status.CANDIDATES`), and a virtual
  invocation that selects no method or several is reported as such (`Selection.isIndefinite()`)
  instead of being resolved to one.
- **Nothing throws over unreadable input.** `EntryInfo` leaves out a member or supertype whose index
  leads nowhere; the external providers answer `Optional.empty()` for a class they cannot read; the
  gaps that remain visible become `RenameProblem` values on the file.
- **Ordering is part of the contract.** Mentions, uses and snapshot states are ordered by file, view,
  site, kind, member and run-time class, so two indexes of one space are equal and reports are
  reproducible. `SiteRef` numbers pool sites first and the sites after them down from
  `Integer.MAX_VALUE`, so appending constant-pool entries moves no reported place.
- **One cache per question.** `Linker` memoizes the `FileSites`, the `EntryInfo`, the resolutions and
  the invocations of a file, the `Resolver` of a view and the `LogicalMember` of a member; the usage
  index is built once behind double-checked locking.

## Source Files

- src/main/java/annotate4j/classfile/manipulator/link/Linker.java - the facade and its caches
- src/main/java/annotate4j/classfile/manipulator/link/SiteTable.java - the classification of index fields
- src/main/java/annotate4j/classfile/manipulator/link/InstanceWalker.java - the walk over a loaded model
- src/main/java/annotate4j/classfile/manipulator/link/FileSites.java - what one file yields
- src/main/java/annotate4j/classfile/manipulator/link/RuntimeView.java - one runtime's set of files
- src/main/java/annotate4j/classfile/manipulator/link/Resolver.java - lookup and selection
- src/main/java/annotate4j/classfile/manipulator/link/OverrideRules.java - the override rule
- src/main/java/annotate4j/classfile/manipulator/link/UsageIndex.java - mentions, uses and snapshot states
- src/main/java/annotate4j/classfile/manipulator/link/LinkSnapshot.java - the state of the space

## Related Documentation

- [link-manipulator Functions](../../functions/link-manipulator.md) - what the module does from the user's side
- [link-manipulator Design Index](../link-manipulator.md) - the design index of the module
