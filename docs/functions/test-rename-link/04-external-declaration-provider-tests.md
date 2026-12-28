# External Declaration Provider Tests

## Description

The tests of the classes the class space does not hold. They pin the platform provider that reads
the running virtual machine, the deterministic provider the other suites pass into a `Linker`, and
the composite provider that serves a platform jar in front of the machine. Two helper classes in the
same package build the fixtures these tests and the match tests share.

## Key Features

- `ExternalDeclarationProviderTest` — `ExternalDeclarationProvider.platform()` answers the classes
  and interfaces of the platform class loader of the running machine, without initializing a class
  and never through the system class path: a platform interface is read with its methods and their
  flags, the hierarchy of a platform class is read, a constructor is a member named `<init>`, a
  signature-polymorphic method of `java/lang/invoke/MethodHandle` or `java/lang/invoke/VarHandle` is
  marked so that a reference with any descriptor resolves to it, and an array type is a known class
  with the makeup of an array. A class the virtual machine does not load — for example one only the
  system class path holds — and a class whose members can not be read are unknown, and nothing
  throws. `ExternalDeclarationProvider.none()` answers nothing; an `ExternalClass` built through
  `ExternalClass.builder(binaryName)` answers what it was given; and the linker keeps the provider
  it is handed (`linker.externals()`).
- `CompositeExternalDeclarationProviderTest` — `new CompositeExternalDeclarationProvider(jar)` reads
  the classes of the jar projected whole out of their class files, with the flags, the supertypes,
  the members and the signature-polymorphic methods marked, while the classes of the JDK stay known
  through the platform of the running machine behind it. Array types are served by the fallback, a
  jar that holds no classes is a platform without classes and invents nothing, and one cache serves
  both sources so two queries of one name give one answer.
- `FixedExternals` — a deterministic `ExternalDeclarationProvider` that answers exactly the classes
  it was given and knows no other, so a resolution or access test does not depend on the classes of
  the test class path or on the JDK that runs it.
- `AndroidFixtures` — the synthetic platform of the match tests: a small stand-in of `android.jar`
  with every shape the projection and the names set need, compiled by `ClassFileFixtures` and jarred
  through `JarFixtures`, plus an application jar whose one class extends the android `View` of the
  platform jar. No test touches a real SDK.

## Related Documentation

### Technical Details
- [Rename and Link Tests Design](../../design/test-rename-link/01-test-suite-architecture.md) - the shared fixtures of the module

### Source Files
- src/test/java/annotate4j/classfile/manipulator/link/ExternalDeclarationProviderTest.java - the platform and deterministic providers
- src/test/java/annotate4j/classfile/manipulator/link/CompositeExternalDeclarationProviderTest.java - the jar in front of the platform
- src/test/java/annotate4j/classfile/manipulator/link/FixedExternals.java - the deterministic provider helper
- src/test/java/annotate4j/classfile/manipulator/link/AndroidFixtures.java - the synthetic platform jar helper

### Related Functions
- [Resolution and Runtime View Tests](./02-resolution-and-runtime-view-tests.md) - the suites that resolve ancestors through these providers

## Implementation Notes

`FixedExternals.of(ExternalClass... given)` builds the provider and `externalClass(String
binaryName)` returns an `Optional<ExternalClass>` that is empty for every name it was not given.
`AndroidFixtures.platformJar()`, `AndroidFixtures.widgetJar()` and
`AndroidFixtures.platformClasses()` build their jars once at the first touch and keep the result for
the whole run; the classes are compiled with `ClassFileFixtures.compileDirectory(..., "--release",
"8")` and jarred with `JarFixtures.jar().addAll(...)`. `ExternalClass` exposes `flags`, `interfaceType`,
`interfaces`, `superclass`, `array`, `declares(name, descriptor)` and a `builder(...)` that takes
`flags(...)`, `interfaceType()`, `interfaces(...)` and `method(...)`.
