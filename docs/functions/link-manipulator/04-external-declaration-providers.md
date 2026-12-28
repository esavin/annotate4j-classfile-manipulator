# External Declaration Providers Function

## Description

The lookup of a reference has to walk the whole hierarchy of a class, and part of that hierarchy lies
outside the class space being read. An `ExternalDeclarationProvider` answers what a class or
interface outside the space declares — its flags, its supertypes and its members — so the resolver
can decide a reference whose owner or ancestor the space does not hold. Three implementations are
supplied: the platform of the running virtual machine, a platform jar such as `android.jar`, and a
composite that asks them in order.

## Key Features

- One method to implement: `externalClass(String binaryName)` returns an `Optional<ExternalClass>`;
  an empty answer means the class is unknown and the lookup treats it as such.
- `ExternalDeclarationProvider.none()` answers empty for everything; `platform()` reads the platform
  classes of the running virtual machine through `ClassLoader.getPlatformClassLoader()` without
  initializing a class, and never through the system class path.
- Array types are known whatever their component type: superclass `java/lang/Object`, interfaces
  `java/lang/Cloneable` and `java/io/Serializable`, flags public, final and abstract.
- Constructors are members too, under the name `<init>`, so a reference to a constructor resolves
  like any other method.
- `PlatformJarExternalDeclarationProvider` reads the classes of a jar through the class space of the
  project and projects them into `ExternalClass` — no class of the jar is loaded into the running
  virtual machine.
- `CompositeExternalDeclarationProvider` asks its sources in order and keeps the first answer; the
  constructor taking a `Path` puts the platform jar first and the platform of the machine behind it,
  so the classes of the JDK stay known when a platform jar is given.
- Nothing throws: a class that cannot be loaded or whose members cannot be read is unknown, and a
  jar that cannot be read is a platform without classes. Every answer is cached, including an empty
  one.

## Related Documentation

### Technical Details

- [Linker Architecture Design](../../design/link-manipulator/01-linker-architecture.md) - the resolver
  treats a provider answer as a `Type` of the hierarchy

### Source Files

- src/main/java/annotate4j/classfile/manipulator/link/ExternalDeclarationProvider.java - the interface and its `none()` / `platform()` factories
- src/main/java/annotate4j/classfile/manipulator/link/ExternalClass.java - a class outside the space, its flags, supertypes and members
- src/main/java/annotate4j/classfile/manipulator/link/ExternalMember.java - one member of such a class
- src/main/java/annotate4j/classfile/manipulator/link/PlatformExternalDeclarationProvider.java - reflection over the platform class loader
- src/main/java/annotate4j/classfile/manipulator/link/PlatformJarExternalDeclarationProvider.java - projection of a platform jar
- src/main/java/annotate4j/classfile/manipulator/link/CompositeExternalDeclarationProvider.java - the ordered composite with one cache

### Related Functions

- [Member Resolution and Selection](./03-resolution-and-selection.md) - the consumer of these declarations
- [Linker Reference Graph](./01-linker-reference-graph.md) - `Linker(ClassSpace, ExternalDeclarationProvider)` and `Linker.externals()`

## Implementation Notes

```java
public interface ExternalDeclarationProvider {
    static ExternalDeclarationProvider none() { ... }
    static ExternalDeclarationProvider platform() { ... }
    Optional<ExternalClass> externalClass(String binaryName);
}
```

The `binaryName` is either a binary name (`java/util/List`) or the descriptor of an array type
(`[I`).

`ExternalClass` is a record over `String name, int accessFlags, boolean interfaceType, boolean
array, String superclass, List<String> interfaces, List<ExternalMember> members`, with:

```java
public Optional<ExternalMember> member(String memberName, String memberDescriptor)
public Optional<ExternalMember> polymorphic(String methodName)
public boolean declares(String memberName, String memberDescriptor)
public boolean has(int flag)
public static Builder builder(String name)
```

`ExternalClass.Builder` has `flags(int)`, `interfaceType()`, `array()`, `superclass(String)`,
`interfaces(String...)`, `field(String, String, int)`, `method(String, String, int)`,
`polymorphic(String, String, int)` and `build()`. The builder is the way a deterministic provider for
tests is written.

Provider constructors:

```java
public PlatformExternalDeclarationProvider()
public PlatformExternalDeclarationProvider(ClassLoader loader)
public PlatformJarExternalDeclarationProvider(Path jar)
public CompositeExternalDeclarationProvider(Path platformJar)
public CompositeExternalDeclarationProvider(ExternalDeclarationProvider... sources)
```

- `PlatformExternalDeclarationProvider.read(Class<?>)` marks a method as signature polymorphic when
  the class is `MethodHandle` or `VarHandle` and the method is native, varargs and takes a single
  `Object[]`; it records `<init>` for every declared constructor.
- `PlatformJarExternalDeclarationProvider.externalClass` returns `Optional.empty()` for an array
  descriptor, because a jar holds no array type; the composite serves those from the platform behind
  it. It also returns empty for a module descriptor.
- `CompositeExternalDeclarationProvider` caches by name, so two queries of one name give one answer
  even when the sources behind them differ.
