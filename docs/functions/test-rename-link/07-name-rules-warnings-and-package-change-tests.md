# Name Rules, Warnings and Package Change Tests

## Description

The tests of what a renaming refuses, warns about and leaves alone: the checks of the name a class
may take, the warnings about everything outside the class files that names a renamed class, and the
access and override checks of a class that changes package.

## Key Features

- `ClassNameRulesTest` — a new name that is not a binary name a class file can spell, a name under
  `java`, and a name of more than 65 535 bytes are `E-NAME-INVALID`; a module descriptor is never the
  target of a request (`E-RESERVED-NAME`); a class that implements `Serializable` or `Externalizable`
  — itself, through an ancestor of the space or through one the provider knows — is renamed with
  `W-LOOKED-UP-BY-NAME`, and a class that is not serializable is renamed without the warning.
- `WarningsTest` — a string constant that spells the old name of a renamed class is left as it is and
  reported with `W-STRING-OLD-NAME`, or — with `adaptClassStrings(true)` — replaced in the form it
  was written in, binary or dotted; a string that shares its entry with the name of the class is
  adapted through a copy. The name an enumeration gives its constants and the list of the names of
  the components of a record are never adapted, and a record that shares one entry between a literal
  and its bootstrap method gets a copy for the bootstrap method. Service files, the manifest,
  resources, a module descriptor and a multi-release layout without its attribute are reported for
  the name and for the content and nothing of them is rewritten: a service file reports its name and
  its content, the manifest is read and its class names are reported by their attribute, the service
  and provider directives of a module descriptor follow their classes while a package directive that
  names a moving class is reported, a resource that names a class is reported and not rewritten, a
  binary resource that names no class is not reported, and versioned entries behind a manifest
  without the attribute are reported when they change. A manifest that can not be read is an
  unparsable text and is scanned like any resource.
- `PackageChangeTest` — a package-private member of a class that stays behind is not accessible from
  a class that moves away, whether the owner of the reference, the declaring class or the referring
  class is the one that moves; a protected member is reachable from a subclass in another package
  only while the JVM rule holds, which the mechanism can prove only when the class the reference
  names is the referring class or a subclass of it — a call through the superclass is refused, a call
  through the subclass itself is kept, and a static protected method needs no package. The
  constraints on a method handle are checked on their own. A member of a nest must stay in the
  run-time package of its host and a whole nest that moves keeps its private access. An override
  relation between methods with default access appears and disappears with the packages of their
  classes (`E-OVERRIDE-CHANGED`), while a public method keeps its relation and a prefix applied to
  every package changes none. A class with default access must stay in the run-time package of the
  sealed class it extends, a sealed class and its subclass move together, a public subclass of a
  sealed class moves on its own. What the space can not see outside it is a warning — a nest member
  or a superclass outside the space — and an error with `strictExternal(true)`.

## Related Documentation

### Technical Details
- [Rename and Link Tests Design](../../design/test-rename-link/01-test-suite-architecture.md) - how the suites build and inspect the spaces

### Source Files
- src/test/java/annotate4j/classfile/manipulator/rename/ClassNameRulesTest.java - the checks of the new name
- src/test/java/annotate4j/classfile/manipulator/rename/WarningsTest.java - string adaptation and the warnings about resources
- src/test/java/annotate4j/classfile/manipulator/rename/PackageChangeTest.java - access, nests, sealed classes and override relations of a move

### Related Functions
- [Class, Member and Package Rename Tests](./06-class-member-and-package-rename-tests.md) - the renames these rules guard
- [Oracle and Rehearsal Tests](./08-oracle-and-rehearsal-tests.md) - the last check before the models change

## Implementation Notes

The suites build their spaces with `RenameFixtures.space(sources, "--release", "8")` and read the
report through `RenameFixtures.codes(report)`, `RenameFixtures.problems(report, code)` and
`RenameFixtures.theMessage(report, code)`. `WarningsTest` inspects the adapted strings through
`StringInfo`, `Utf8Info`, `BootstrapMethod` and `LdcOperation` of the model, and
`PackageChangeTest` drives the package moves through `Renamer` and verifies the result both through
the linker (`Linker`, `ReferenceSite`, `SiteKind`) and by loading the written jar through a
`URLClassLoader` and invoking the moved methods reflectively. The multi-release fixtures of both
suites are jars written with `JarFixtures` whose `META-INF/versions/...` entries and manifest
attributes the tests place themselves.
