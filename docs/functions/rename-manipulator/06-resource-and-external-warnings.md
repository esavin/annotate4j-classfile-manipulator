# Resource and External Warnings Function

## Description

The mechanism rewrites class files only. Everything else in a jar that names a class by its name — a service
file, the manifest, a resource, a package directive of a module descriptor — goes on naming the old name
after the renaming, and `ResourceWarnings` reports each such place with a warning at its location. In the
other direction, `LookedUpByName` answers whether something outside the class files finds a class by its
name, because a serialized stream names a `Serializable` class by the name it had.

## Key Features

- `ResourceWarnings.check(Linker linker, ClassRenames names, boolean versionedChange, List<RenameProblem>
  problems)` walks the entries of the space that are not class files and reports:
  - `W-SERVICE-FILE`: a file of `META-INF/services/` names a renamed class in its name (the service) or in a
    line of its content (a provider);
  - `W-MANIFEST-MAIN-CLASS`: the `Main-Class` of the manifest names a renamed class;
  - `W-MANIFEST-REFERENCE`: any other attribute of the manifest, of its main section or of an entry, names
    one — `Premain-Class`, `Agent-Class`, the headers of OSGi among them. The manifest is read with
    `java.util.jar.Manifest`, which joins a header folded over several lines;
  - `W-RESOURCE-OLD-NAME`: any other resource names a renamed class, in the binary form, in the dotted form or
    behind the `L` of a descriptor; a resource that names none is not reported, whatever its bytes;
  - `W-MODULE-DESCRIPTOR`: a package directive of a module descriptor — `exports`, `opens` or
    `ModulePackages` — names a package a class leaves or enters. The class references of a descriptor —
    `uses`, `provides`, `ModuleMainClass` — are rewritten like any other;
  - `W-MR-MANIFEST`: the renaming changes a versioned class file, and the manifest does not say
    `Multi-Release: true`;
  - `W-UNPARSABLE-TEXT`: the manifest can not be read; it is scanned like any resource then.
- A resource reported by its own rule is not reported again by the generic one.
- `LookedUpByName.of(Linker linker, String className)` returns an `Optional<Found>`: the interface the class
  implements (`LookedUpByName.SERIALIZABLE`, `java/io/Serializable`, or `LookedUpByName.EXTERNALIZABLE`,
  `java/io/Externalizable`) and the class or interface that declares it on the way. `EditPlan` turns a
  `Found` into a `W-LOOKED-UP-BY-NAME` warning for every renamed class: a stream written before the renaming
  does not find the class after it.
- `LookedUpByName.serializable(Linker linker, String className)` is the boolean form the checks of a member
  of the class ask of it, when the stream of the class names the member.
- The ancestors are walked through the files of the space and through the classes the provider knows as one
  hierarchy; a class nobody knows ends a branch.

## Related Documentation

### Technical Details

- [Rename Pipeline Design](../../design/rename-manipulator/01-rename-pipeline.md) - the stage of `EditPlan.build` that adds these warnings

### Source Files

- src/main/java/annotate4j/classfile/manipulator/rename/ResourceWarnings.java - what the renaming leaves outside the class files
- src/main/java/annotate4j/classfile/manipulator/rename/LookedUpByName.java - whether something finds a class by its name

### Related Functions

- [Edit Plan and Constant Pool Rewriting](./04-edit-plan-and-pool-rewriting.md) - the string constants reported inside the class files
- [Request Resolution and Reports](./02-request-resolution-and-reports.md) - the codes and the `RenameReport` that carries them

## Implementation Notes

The constants of `ResourceWarnings` name what it inspects: `SERVICES` is `META-INF/services/`, `KOTLIN_MODULE`
is `.kotlin_module` (the suffix of the module files of Kotlin, which list the classes of every package of a
jar) and `MAIN_CLASS` is `Main-Class`. A module descriptor is read for its `ModuleAttribute`,
`ModulePackagesAttribute`, `Exports`, `Opens` and `PackageInfo` entries; the manifest through
`java.util.jar.Manifest` and `java.util.jar.Attributes`, from the bytes of the stored entry.

All of these are warnings: none of them blocks the application of a set. The unreadable-manifest condition
is the `RenameProblem.UNPARSABLE_RESOURCE` constant, whose code text is `W-UNPARSABLE-TEXT`.
