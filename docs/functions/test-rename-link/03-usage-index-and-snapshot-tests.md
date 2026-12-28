# Usage Index and Snapshot Tests

## Description

The tests of the index of the uses of a class and of a member, and of the comparable state of a whole
space. They pin what `mentions` and `uses` of the linker answer for a compiled fixture, cross-check
the mentions against an independent walk of the sites with the public text utilities, and check that
a `LinkSnapshot` holds a deterministic, addressable state that can be mapped through a renaming and
built again from a space.

## Key Features

- `mentions` lists every place a class is named: a class literal of an annotation, a literal inside a
  nested annotation, and the suffix form of a signature — `Luse/Outer<TT;>.Inner;` names
  `use/Outer` although the class type is read as `use/Outer$Inner`. An independent walk of the sites
  of the fixture with `Descriptors` and `Signatures` must find the same places and no other; a class
  nobody names and an array type give nothing.
- `uses` of a method declared in an ancestor lists the references that name it through the descendant
  and the invocation sites where it is selected; the answer is the same in every view and for the
  restricted `MemberKey.of(owner, name, descriptor).in(version)` form.
- An annotation element is used with its owner — the elements `name`, `level`, `type` of two
  annotation types, and the constants of an enumeration used as an element value. An
  `EnclosingMethod` is a use of the method it names. A dynamic call site that shares its
  `NameAndType` with a method reference is not a use of the method.
- The snapshot holds physical keys with the version of the multi-release file and a deterministic
  address for every use: `linker.snapshot()` carries `versionStamp()` of the space, two calls give
  the same snapshot, the `UsageState` list agrees with `linker.uses(...)` (the same kind, member,
  address, runtime and run-time class) and is sorted, and the snapshot is mapped through a renaming
  with `snapshot.renamed(classes, memberMapper)` which leaves the rest of the state as it was.
- A file with a `code[]` array the model can not decode is opaque: the uses of its references have
  an unknown kind and the file reports `E-UNPARSABLE-CODE` at the address of the method.

## Related Documentation

### Technical Details
- [Rename and Link Tests Design](../../design/test-rename-link/01-test-suite-architecture.md) - the layered fixtures of the suites

### Source Files
- src/test/java/annotate4j/classfile/manipulator/link/UsageIndexTest.java - mentions, uses and the link snapshot

### Related Functions
- [Linker Sites and Roles Tests](./01-linker-sites-and-roles-tests.md) - the sites and roles the index is built from
- [Oracle and Rehearsal Tests](./08-oracle-and-rehearsal-tests.md) - the snapshot compared against the expected state of a renaming

## Implementation Notes

The fixture is compiled with `ClassFileFixtures` and loaded as a `ClassSpace` through `JarFixtures`;
some entries are built with `SharedPoolFixtures`. The suite reads `linker.mentions(name)` returning
`List<ReferenceSite>`, `linker.uses(MemberKey.of(owner, name, descriptor))` returning `List<Usage>`
with `view()` and `site().location()`, `linker.address(site)`, `linker.files()` and
`linker.file(entry).sites()`. The addresses in the assertions are the human-readable form the linker
gives the structures, for example `annotated #2 «method» (I)`; the address of a reference of the
multi-release snapshot starts with the file key, `use/D@base`, followed by the entry of the jar and
the constant-pool index; the snapshot states are the
`UsageState`, `ResolutionState` and `SelectionState` records, sorted by `UsageState::compareTo` and
carrying the runtime version of the view (`0` for the base view, the threshold of the versioned file
otherwise).
