# Member Renaming and Families Function

## Description

This cluster resolves the member requests of a set — `renameMethod`, `renameField` and
`renameRecordComponent` — into the final names of the members. A member request does not name one declaration
alone: the override relation and the virtual selection of the JVM specification tie whole families of
methods together, and every member of such a family takes the one name the request gives. `Members` is the
resolution and its checks, `Families` is the closure itself, `MemberRenames` is the resulting map of final
names, and `Lambdas` reads the bootstrap methods whose call sites name a method of a renamed family.

## Key Features

- `Members.resolve(Linker linker, RenameOptions options, List<Request> requests, List<RenameProblem> problems)`
  reads every member name against the space as it is when the requests are resolved:
  - a member the space does not hold — or that the views of its class declare differently — is
    `E-UNKNOWN-TARGET`, or the `E-MR-DIVERGES` of the member, and nothing of the set is applied;
  - a constructor, a class initializer, the `values()` and the `valueOf(String)` of an enumeration, a field
    with `ACC_ENUM` and the backing field or the accessor of a record component are `E-RESERVED-NAME`;
  - a new name that is not a simple name is `E-NAME-INVALID`;
  - a new name with the descriptor of a member the class declares is `E-NAME-TAKEN`; for a method, a name
    and descriptor an ancestor or a descendant declares is `E-NAME-TAKEN-IN-HIERARCHY`;
  - a family that overrides or selects a method of a class outside the space is `E-EXTERNAL-OVERRIDE` when
    the provider knows the class and `W-EXTERNAL-UNKNOWN` when it does not — an error instead of a warning
    with `RenameOptions.strictExternal(true)`;
  - two requests that give one member two names are `E-REQUEST-CONFLICT`.
- `Families.family(Linker linker, MemberKey seed, Links links, Map<MemberKey, String> reasons)` grows the
  closure: the member itself, every method that overrides it or that it overrides — the override family of
  the specification — every method a virtual invocation of the space selects for one of them, and every
  candidate that shares a candidate set with one of them. `Families.links(Linker linker)` computes the
  selection and candidate links of a space once; `Families.Links` is the record that holds them.
- `Renamer.families()` exposes the families of a space through `Members.families(Linker linker)`: for every
  non-private instance method a file of the space declares that no listed family holds already, one family. A
  field, a static and a private method are a family of their own.
- `MemberRenames` is the map every part of the plan works with: the new name of every renamed member by its
  logical key, the new name of a member one file of a multi-release class renames by its physical key, the
  final name of every record component by the key of its component, and the name every resolution of every
  reference of the space takes.
- `Lambdas` reads the bootstrap methods of the class library: `LambdaMetafactory` with `metafactory` and
  `altMetafactory`, and `java/lang/runtime/ObjectMethods` for records. A call site of a renamed SAM follows
  the renaming; a bootstrap of the class library whose structure the mechanism does not read is
  `E-BOOTSTRAP-UNSUPPORTED` when the renaming of the members would touch what it names.

## Related Documentation

### Technical Details

- [Rename Pipeline Design](../../design/rename-manipulator/01-rename-pipeline.md) - where `Members.resolve` sits in the plan

### Source Files

- src/main/java/annotate4j/classfile/manipulator/rename/Members.java - the member requests, their checks and `families`
- src/main/java/annotate4j/classfile/manipulator/rename/Families.java - the override, selection and candidate closure
- src/main/java/annotate4j/classfile/manipulator/rename/MemberRenames.java - the final member names and the name of every reference
- src/main/java/annotate4j/classfile/manipulator/rename/Lambdas.java - the lambda and record bootstrap methods

### Related Functions

- [Edit Plan and Constant Pool Rewriting](./04-edit-plan-and-pool-rewriting.md) - how the final member names reach the sites
- [Final State Oracles](./07-final-state-oracles.md) - the selection check of the rehearsed final state

## Implementation Notes

`Members` keys a renamed member by `MemberKey` from the link module: a logical key `owner#name:descriptor`
when every file of the class is renamed and a physical key `owner@base#name:descriptor` when one file of a
multi-release class is. The names come out in the order of the members by their keys, whatever the order of
the requests.

`MemberRenames.of(Map<MemberKey, String> logical, Map<MemberKey, String> physical, Map<MemberKey, String>
components, Linker linker)` derives the name of every reference from the resolutions of
`linker.snapshot()`: the reference at one place may resolve to the member of another file of its class in
another view, so the name is stored by place and runtime. `MemberRenames.none()` is the map of a set without
member requests.

Record components are carried by `componentRenames`: the backing field carries the name and the type of the
component, its key is the key of the component, and the row of the `Record` attribute and the parameter of
the canonical constructor are named by the name the component takes. The codes `RECORD_COMPONENT_FAMILY`,
`SAME_NAME_LEFT` and `SHADOWED_FIELD` of `RenameProblem` belong to the checks of a member rename: an accessor
tied to other members of the space by the override or the selection, the methods of one name and another
descriptor a rename of the exact family leaves behind, and a field renamed to the name an ancestor or a
descendant declares where the shadowing was proved to change no target.
