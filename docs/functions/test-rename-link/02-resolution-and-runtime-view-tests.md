# Resolution and Runtime View Tests

## Description

The tests that pin what a symbolic reference means: the lookup of a member reference by the JVM
specification section 5.4.3 and the selection of a method for an invocation by section 5.4.6, and the
global runtime views a multi-release layout gives to those questions. The classes outside the space
are a deterministic `ExternalDeclarationProvider`, so the answers depend on the fixture and on the
JDK nothing.

## Key Features

- `ResolutionTest` — selection and lookup over a fixture of interfaces and classes:
  - `C extends Base implements I`: `invokeinterface I.m` resolves to the default `I.m` and selects
    `Base.m` on a `C`; unrelated interfaces give a candidate set and no selection — two abstract
    methods, or two defaults, a class the compiler refuses to emit and the test builds through the
    model; a default next to an abstract method selects the default and a more specific default
    wins.
  - The rules of the interface method lookup: a private or a static method of a superinterface is
    not found; a public non-static method of `Object` is the fallback, a protected one is not; a
    signature-polymorphic method of `MethodHandle` is found under any descriptor; a method reference
    to an interface and an interface method reference to a class are unresolved.
  - A field is looked up in the superinterfaces before the superclass; an internal class that
    extends `ArrayList` finds a method of the JDK in the ancestor that declares it; a reference to
    an array type resolves through `Object`; nothing throws on a reference that leads nowhere.
  - The invocations of a file are known with their operand, and `linker.resolutions(entry)` covers
    every reference of a file.
- `RuntimeViewTest` — the views are the base view and one per multi-release threshold of the space:
  a view selects the newest file of a class not above its runtime, a gap selects the former version,
  a base caller sees a versioned callee on a later runtime and `A/9` sees `B/17`. A superclass or
  an interface that differs between the versions is a divergence (`E-MR-DIVERGES`), a member whose
  flags differ between the versions is a divergence too, while a member whose declarations agree
  across the versions is one logical member. A declaration is found in a file and the supertypes are
  read from that file.

## Related Documentation

### Technical Details
- [Rename and Link Tests Design](../../design/test-rename-link/01-test-suite-architecture.md) - fixtures and assertions of the suites

### Source Files
- src/test/java/annotate4j/classfile/manipulator/link/ResolutionTest.java - lookup and selection
- src/test/java/annotate4j/classfile/manipulator/link/RuntimeViewTest.java - the multi-release views and logical members

### Related Functions
- [Linker Sites and Roles Tests](./01-linker-sites-and-roles-tests.md) - the sites these resolutions consume
- [External Declaration Provider Tests](./04-external-declaration-provider-tests.md) - the deterministic provider the answers rest on

## Implementation Notes

The linker is built with `new Linker(space, externals())` and read through `linker.views()` (a
`RuntimeView` per threshold, the base view at index 0), `linker.resolve(view, refs, index)`,
`linker.selection(view, site)` returning a `Selection` with `externalPossible()`,
`linker.invocations(entry)`, `linker.supertypes(file)` (`superclass()`, `interfaces()`,
`interfaceType()`), `linker.declaration(file, name, descriptor)` returning an `Optional` and
`linker.member(binaryName, name, descriptor)` returning a `LogicalMember` whose `status()` is
`LogicalMember.Status.NOT_FOUND` when the member is absent. Physical member keys in the assertions
read `res/Base@base#m:()I`: the binary name, the multi-release version of the file and the
name-and-descriptor.
