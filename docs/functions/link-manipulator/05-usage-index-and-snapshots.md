# Usage Index and Link Snapshots Function

## Description

Beyond one reference at a time, the subsystem answers whole-space questions: which places name a
class, which places use a member, and what the state of the whole space is in a form that survives
the linker. `UsageIndex` builds all three in one pass over every file, every view and every site, in
a fixed order so that two indexes of the same space are equal and a report is reproducible.
`LinkSnapshot` is the frozen state: plain data a renaming can map through its intended renames and
compare with the snapshot of a linker built afterwards.

## Key Features

- `Linker.mentions(String className)` returns every place a class is named: the name of a
  `CONSTANT_Class_info` entry (the class or an array of it), the inside of a descriptor, and a
  signature naming it — by full binary name or as the outer class of the suffix form
  `Lpkg/Outer<TT;>.Inner;`. A string constant that merely spells the name is not a mention.
- `Linker.uses(MemberKey member)` returns every use of a member, keyed by its logical or its
  physical key: references that resolve to it, candidate sets it belongs to, invocations that select
  or invoke it, and the places that name it without a reference.
- `UsageKind` tells a resolution from a selection apart and a member reference from a place that
  names a member without one: `RESOLUTION`, `CANDIDATE`, `SELECTION`, `INVOCATION`,
  `ENCLOSING_METHOD`, `ANNOTATION_ELEMENT`, `ENUM_CONSTANT`, `METHOD_HANDLE`, `UNKNOWN`.
- `dependsOnView()` separates the uses the specification decides in a runtime view from the facts of
  a file.
- `LinkSnapshot` is a record of `versionStamp`, `resolutions` (`ResolutionState`), `selections`
  (`SelectionState`) and `usages` (`UsageState`), in a fixed order.
- `LinkSnapshot.renamed(...)` maps the snapshot forward through the classes and members a renaming
  intends, so the expectation can be compared with the state a new linker finds.
- `Linker.address(SiteRef)` turns the compact coordinates of a snapshot entry back into the location
  a report quotes.

## Related Documentation

### Technical Details

- [Linker Architecture Design](../../design/link-manipulator/01-linker-architecture.md) - the index as
  the top layer of the subsystem

### Source Files

- src/main/java/annotate4j/classfile/manipulator/link/UsageIndex.java - the index of mentions, uses and snapshot states
- src/main/java/annotate4j/classfile/manipulator/link/Usage.java - one use
- src/main/java/annotate4j/classfile/manipulator/link/UsageKind.java - how a place uses a member
- src/main/java/annotate4j/classfile/manipulator/link/UsageState.java - one use in a snapshot
- src/main/java/annotate4j/classfile/manipulator/link/LinkSnapshot.java - the state of the whole space
- src/main/java/annotate4j/classfile/manipulator/link/ResolutionState.java - one reference in a snapshot
- src/main/java/annotate4j/classfile/manipulator/link/SelectionState.java - one virtual invocation in a snapshot
- src/main/java/annotate4j/classfile/manipulator/link/SiteRef.java - the coordinates of a place

### Related Functions

- [Linker Reference Graph](./01-linker-reference-graph.md) - the methods that expose the index
- [Member Resolution and Selection](./03-resolution-and-selection.md) - how a resolution or a selection is computed
- [Member Identity and Multi-Release Consistency](./06-member-identity-and-multirelease.md) - the keys the index is keyed by

## Implementation Notes

`UsageIndex` is a package-private final class built by `UsageIndex.of(Linker)`; `Linker` builds it
lazily and keeps it in a `volatile` field. Its state records:

```java
public record Usage(UsageKind kind, MemberKey member, ReferenceSite site, RuntimeView view, String runtimeClass)
public record UsageState(UsageKind kind, MemberKey member, SiteRef site, int runtime, String runtimeClass)
public record ResolutionState(SiteRef site, int runtime, RefKind kind, String owner, String name, String descriptor,
                              Resolution.Status status, List<MemberKey> targets)
public record SelectionState(SiteRef site, int runtime, String mnemonic, MemberKey resolved,
                             SortedMap<String, List<MemberKey>> selected)
public record LinkSnapshot(long versionStamp, List<ResolutionState> resolutions, List<SelectionState> selections,
                           List<UsageState> usages)
```

- Ordering is the contract: the file in the space, then the view, then the site of the file, then the
  kind of the use, then the member, then the run-time class. `UsageState`, `ResolutionState`,
  `SelectionState` and `SiteRef` implement `Comparable` on that order.
- A fact of a file — an annotation element, a constant of an enumeration, an enclosing method —
  belongs to the member in every file of its class: it is indexed under the physical key of each
  declaration, and under the logical key only when the class is not in the space.
- A `Usage` carries the `RuntimeView` and the linker resolves the address; a `UsageState` carries the
  runtime number (`-1` for a fact of a file) and a `SiteRef`. `Linker.address(SiteRef)` goes back to
  the `ReferenceSite`.
- `SiteRef(int file, String entry, int site)` names a place by coordinates a renaming does not move:
  the position of the file in `Linker.files()`, the class with the identity of its multi-release
  version (`pkg/Cls@base`, `pkg/Cls@17`), and the number of the site in the walk. Sites of constant
  pool entries come first from 0; a site after them is numbered down from `Integer.MAX_VALUE`, so
  entries a renaming appends to the pool move no site number.
- `LinkSnapshot.renamed` has two overloads:

```java
public LinkSnapshot renamed(UnaryOperator<String> classNames, UnaryOperator<MemberKey> members)
public LinkSnapshot renamed(UnaryOperator<String> classNames, MemberMapping members)
```

`MemberMapping` supplies `map(MemberKey key, SiteRef site, int runtime)` and, defaulted to it,
`mapReference(MemberKey symbolic, SiteRef site, int runtime)` — the latter lets the reference of a
multi-release jar take another name in another view. The mapping changes the classes and the members
of the snapshot and keeps the files and the places the same: the file of a place is re-derived from
the class name it becomes up to the last `@`.
