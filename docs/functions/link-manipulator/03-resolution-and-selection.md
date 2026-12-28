# Member Resolution and Selection Function

## Description

This cluster answers what a symbolic member reference means once a multi-release space is read as
one runtime view. `RuntimeView` fixes which file of each class a runtime sees; `Resolver` applies
the lookup and selection rules of the JVM specification over the hierarchy the view selects plus the
classes the external provider knows; `Resolution` and `Selection` carry the outcome; and
`OverrideRules` states the one override relation both the resolver and the renaming mechanism use.

## Key Features

- Runtime views model the physical layout of a multi-release jar: the base view and one view per
  multi-release threshold, where every class is the newest of its files not above the runtime;
  version 0 of a file counts as the base.
- One lookup per (owner, kind, name, descriptor) in a view, cached, because the files of a jar share
  most of their references.
- The lookup reports what the specification says and never guesses: one declaration (`RESOLVED`), a
  set the specification lets a virtual machine choose from arbitrarily (`CANDIDATES`), or nothing
  (`UNRESOLVED`) with a reason — including a chain that ran into a class nobody knows.
- `Resolution.Origin` records where the named member is declared relative to the space, as a
  property of the reference: `DECLARED_IN_OWNER`, `DECLARED_IN_ANCESTOR`, `EXTERNAL_OWNER`,
  `EXTERNAL_ANCESTOR`.
- A virtual invocation is selected for every class of the space that the view has a file for: one
  method, none (an `AbstractMethodError` at run time) or several (an
  `IncompatibleClassChangeError`); the linker reports both exceptional cases and never picks one.
- `OverrideRules.canOverride` is the single implementation of the override rule, asked of an
  `OverrideContext`, so what the resolver selects and what a renaming preserves are the same
  relation.

## Related Documentation

### Technical Details

- [Linker Architecture Design](../../design/link-manipulator/01-linker-architecture.md) - where the
  resolver sits in the layer stack

### Source Files

- src/main/java/annotate4j/classfile/manipulator/link/Resolver.java - the lookup and the selection
- src/main/java/annotate4j/classfile/manipulator/link/Resolution.java - the outcome of one reference
- src/main/java/annotate4j/classfile/manipulator/link/Selection.java - what a virtual invocation selects
- src/main/java/annotate4j/classfile/manipulator/link/RuntimeView.java - one runtime's set of files
- src/main/java/annotate4j/classfile/manipulator/link/OverrideRules.java - the override rule of the specification
- src/main/java/annotate4j/classfile/manipulator/link/OverrideContext.java - what the override rule reads
- src/main/java/annotate4j/classfile/manipulator/link/RefKind.java - the kind of a member reference

### Related Functions

- [Linker Reference Graph](./01-linker-reference-graph.md) - `Linker.resolve`, `resolutions`, `invocations` and `selection`
- [External Declaration Providers](./04-external-declaration-providers.md) - the classes outside the space the lookup may meet
- [Member Identity and Multi-Release Consistency](./06-member-identity-and-multirelease.md) - the `MemberKey` targets a resolution reports

## Implementation Notes

`RuntimeView` public surface (`RuntimeView.java`):

```java
public int runtimeVersion()
public boolean isBase()
public String name()
public ClassFileEntry effective(String nodeName)
public boolean selects(ClassFileEntry entry)
public List<ClassFileEntry> selected()
```

`name()` is `"base"` for the base view and `"runtime <N>"` otherwise. The constructor is
package-private and takes the `ClassSpace` and the runtime version; `Linker` builds the views.

`Resolution` is a record over `RuntimeView view, ClassFileEntry entry, int poolIndex, RefKind kind,
String owner, String name, String descriptor, Origin origin, Status status, List<MemberKey> targets,
String reason`, with `member()` (the logical key) and `ownerIsInternal()`. `Status` is `RESOLVED`,
`CANDIDATES` or `UNRESOLVED`; `Origin` is `DECLARED_IN_OWNER`, `DECLARED_IN_ANCESTOR`,
`EXTERNAL_OWNER` or `EXTERNAL_ANCESTOR`.

`Selection` is a record over `RuntimeView view, ReferenceSite site, Resolution resolution,
Map<String, List<MemberKey>> selected, boolean externalPossible`, with `selected(String
runtimeClass)` and `isIndefinite()` (true when some run-time class selects no method or more than
one).

The rules the `Resolver` applies, as its own javadoc states them:

- Field resolution — the class itself, then its direct superinterfaces recursively, then its
  superclass recursively.
- Method resolution — an interface as the owner is refused; then the class and its superclasses (a
  class declaring exactly one method of that name declares it signature polymorphic, which resolves
  whatever the descriptor); then the superinterfaces, kept as a set when no method is maximally
  specific.
- Interface method resolution — a class as the owner is refused; the interface itself; a public
  non-static method of `Object`; then the superinterfaces as above. A private or static method of a
  superinterface is never inherited.

`OverrideRules` public surface:

```java
public static boolean canOverride(String overridingClass, int overridingFlags, String overriddenClass, int overriddenFlags,
                                  String name, String descriptor, OverrideContext context)
public static String runtimePackage(String binaryName)
```

An instance method cannot override when either side is `ACC_PRIVATE` or `ACC_STATIC`; a public or
protected overridden method can always be overridden; a default-access one only inside the same
run-time package, or transitively through a public or protected method of a class strictly between
the two declaring classes, in the package of the overridden method. `runtimePackage` returns the
binary name up to the last `/`, or the empty string for the default package. Both
`OverrideRules` and `Resolver` guard the hierarchy walk with a `MAX_CHAIN` limit against a cyclic
hierarchy.

`Resolver` is package-private (`final class Resolver implements OverrideContext`); its `Lookup`
classifies a lookup as `found`, `candidates` or `notFound(reason)`. `RefKind` is `FIELD`, `METHOD` or
`INTERFACE_METHOD`, with `ofDescriptor(String)` (a method descriptor starts with `(`) and
`isMethod()`.
