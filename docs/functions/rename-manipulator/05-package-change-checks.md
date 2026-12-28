# Package Change Checks Function

## Description

A renaming that gives a class another package can take an access away, end a nest, make or end an override
relation of methods with default access, or move a class with default access out of the run-time package of
the sealed class it extends. `PackageChange` computes every such relation in the world before the renaming
and in the world after it, and reports what held before and does not hold after. `Hierarchy` is the
representation of one world — the classes of one runtime view under one naming of them — that both
computations read.

## Key Features

- `PackageChange.check(Linker linker, ClassRenames names, RenameOptions options, List<RenameProblem>
  problems)` adds `E-ACCESS-BROKEN` at the place that loses an access and `E-OVERRIDE-CHANGED` at the place
  where a move changes which methods with default access override one another.
- The rules it applies, as the JVM specification writes them:
  - **Access** (5.4.4): a class is accessible to a class of the same run-time package, or to everyone when
    it is public; a member when it is public, when it is protected and the referring class is the declaring
    class or a subclass of it, when it has default access and is declared in the same run-time package, when
    it is private and both are of one nest.
  - **The protected check of the verifier** (4.10.1.8): a `getfield`, a `putfield` or an `invokevirtual` of
    a protected member of a superclass in another run-time package requires the object on the stack to be of
    the referring class or a subclass of it. The mechanism does not follow the stack; it proves the rule when
    the class the reference names is the referring class or a subclass of it, and refuses every other case
    the renaming makes cross-package.
  - **Method handles** (5.4.3.5): what `REF_invokeSpecial`, `REF_newInvokeSpecial` and a protected member of
    the kinds `REF_getField`, `REF_putField` and `REF_invokeVirtual` may name from another run-time package.
  - **Nests** (5.4.4, 4.7.28, 4.7.29): a member of a nest is in the run-time package of its host, or it is
    the host of its own nest.
  - **Sealed classes** (5.3.5, 4.7.31): a direct subclass or subinterface of a sealed class that does not
    have `ACC_PUBLIC` is in the same run-time package as the sealed class.
  - **Overriding** (5.4.5): a method with default access is overridden from the same run-time package only —
    the rule is `OverrideRules`, asked of both worlds.
- A class outside the space that the `ExternalDeclarationProvider` does not know makes what it declares
  unknowable: a relation that could run through such a class is `W-EXTERNAL-UNKNOWN`, or an error with
  `RenameOptions.strictExternal(true)`.
- When the renaming gives every package another name and no two packages merge — a prefix in front of every
  package, for one —, two classes of the space are of one run-time package after the renaming exactly when
  they were before; only what runs through a class outside the space is checked then.

## Related Documentation

### Technical Details

- [Rename Pipeline Design](../../design/rename-manipulator/01-rename-pipeline.md) - the stage of `EditPlan.build` that runs these checks

### Source Files

- src/main/java/annotate4j/classfile/manipulator/rename/PackageChange.java - the access, nest, sealed and override checks of a move
- src/main/java/annotate4j/classfile/manipulator/rename/Hierarchy.java - the classes of one runtime view under one naming

### Related Functions

- [Request Resolution and Reports](./02-request-resolution-and-reports.md) - `RenameOptions.strictExternal` and the problem codes
- [Final State Oracles](./07-final-state-oracles.md) - the rehearsal that re-asks the reference relations on the final bytes

## Implementation Notes

`Hierarchy` implements `OverrideContext` and is built by two factories, `Hierarchy.before(Linker linker,
RuntimeView view, ClassRenames names)` and `Hierarchy.after(Linker linker, RuntimeView view, ClassRenames
names)`; only the names and the packages differ between the two. Its record
`Type(String name, boolean known, int flags, boolean interfaceType, String superclass, List<String>
interfaces, String nestHost, List<String> nestMembers, List<String> permitted)` is a class or an interface as
a world sees it, with `has(int flag)` for its flags. A class of a multi-release jar is read from the file the
view selects for it; a class the view has no file for is read from its lowest file, so that every class of
the space is a type of every world. `ARRAY_INTERFACES` holds `java/lang/Cloneable` and `java/io/Serializable`,
the interfaces every array type implements.
