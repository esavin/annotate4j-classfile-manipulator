# Reference Site Discovery Function

## Description

This cluster finds and classifies every place in a loaded class file where a number of the width of a
`u2` is stored. `SiteTable` holds the classification of every ordered field of the model that can
hold a constant-pool index, `InstanceWalker` walks a model instance and reports each value as a
`ReferenceSite`, and `FileSites` collects everything one file yields: its sites, the roles of every
`CONSTANT_Utf8_info` entry, the consumers of every `CONSTANT_NameAndType_info` entry, the uses of
every `CONSTANT_String_info` entry, and the problems the linker cannot see.

## Key Features

- `SiteTable` classifies the index fields of the model as rows `<declaring class>#<field>` → `SiteKind`,
  and knows which of them the specification allows to be zero.
- The table is self-checked against the type graph of the model (`TypeGraphWalker` of core over
  `ClassFile`): every index field without a row stops the linker with an exception naming the class
  and the field.
- `SiteKind` distinguishes pool-index kinds from `NOT_POOL`, and separates the type roles
  (`CLASS_NAME`, `DESCRIPTOR`, `SIGNATURE`) from the other text roles of a `Utf8` entry.
- `ReferenceSite` records the file, the kind, the owning structure or instruction, the field name,
  the element position in a list or array, the unsigned index, the instruction offset and the
  `SiteAddress`; `location()` renders the address a report quotes.
- `FileSites` reports what cannot be read: an attribute the specification does not define becomes a
  `RenameProblem.OPAQUE_ATTRIBUTE` warning, and a `code[]` the model could not decode becomes a
  `RenameProblem.UNPARSABLE_CODE` error.

## Related Documentation

### Technical Details

- [Linker Architecture Design](../../design/link-manipulator/01-linker-architecture.md) - how the walk
  feeds the resolver and the usage index

### Source Files

- src/main/java/annotate4j/classfile/manipulator/link/SiteTable.java - the classification of index fields and its self-check
- src/main/java/annotate4j/classfile/manipulator/link/SiteKind.java - the kinds a site can have
- src/main/java/annotate4j/classfile/manipulator/link/InstanceWalker.java - the walk driven by the model types and the table
- src/main/java/annotate4j/classfile/manipulator/link/FileSites.java - what one file yields
- src/main/java/annotate4j/classfile/manipulator/link/ReferenceSite.java - one site
- src/main/java/annotate4j/classfile/manipulator/link/SiteAddress.java - where a structure stands in the file

### Related Functions

- [Linker Reference Graph](./01-linker-reference-graph.md) - `Linker.file(ClassFileEntry)` returns the `FileSites` of a file
- [Usage Index and Link Snapshots](./05-usage-index-and-snapshots.md) - the sites become mentions and uses

## Implementation Notes

`SiteTable` public surface, read from `SiteTable.java`:

```java
public static SiteKind kind(String row)
public static SiteKind kind(Class<?> owner, String field)
public static boolean zeroAllowed(String row)
public static boolean zeroAllowed(Class<?> owner, String field)
public static Map<String, SiteKind> rows()
public static Set<String> scope()
public static void check()
public static void checkWithout(String... without)
```

- `ZERO_ALLOWED` names the pool indexes the specification lets be zero: `ClassFile#superClassIndex`,
  `InnerClass#outerClassInfoIndex`, `InnerClass#innerNameIndex`,
  `EnclosingMethodAttribute#methodIndex`, `ModuleAttribute#moduleVersionIndex`,
  `Requires#requiresVersionIndex`, `ExceptionTable#catchType` and `Parameter#nameIndex`.
- `SiteKind` values: `CLASS_INDEX`, `CLASS_NAME`, `DESCRIPTOR`, `SIGNATURE`, `MEMBER_NAME`,
  `ANNOTATION_ELEMENT`, `ENUM_CONSTANT`, `INNER_NAME`, `STRING`, `ANNOTATION_STRING`, `TEXT`,
  `NAT_INDEX`, `MEMBER_REF_INDEX`, `METHOD_HANDLE_INDEX`, `CONSTANT_INDEX`, `MODULE_INDEX`,
  `PACKAGE_INDEX`, `NOT_POOL`. Helpers: `isPoolIndex()`, `isTypeRole()`, `isUtf8Role()`.
- `isIndexField` accepts only non-static, non-synthetic, `@FieldOrder`-annotated fields of type
  `short`, `short[]` or `List<Short>`; a field of type `byte`, `int` or `long` is never an index.
- The kind of `ConstValueIndex#constValueIndex` depends on the instance: `SiteKind#ANNOTATION_STRING`
  when the tag of the element value is `'s'`, `SiteKind#CONSTANT_INDEX` otherwise; the walker tells
  them apart instance by instance.
- `InstanceWalker` is package-private; its `Visitor` has `entering(Object structure, SiteAddress
  address)` and `site(Object owner, java.lang.reflect.Field field, SiteKind kind, int element, int
  index, SiteAddress address)`. `FileSites.of(ClassFileEntry)` is the only caller that matters to
  users, through `Linker.file(ClassFileEntry)`.
- `ReferenceSite.NO_ELEMENT` marks the element of a scalar field and `ReferenceSite.NO_INSTRUCTION`
  marks a field of a structure rather than an instruction operand; `isInstruction()` tests the
  latter. `ReferenceSite.where(ClassFileEntry)` renders the file identity as
  `binaryName@base` or `binaryName@<version>` followed by the source location.
- `SiteTable` rows are keyed by the class that declares the field, so a row of a base class (for
  example `Attribute#attributeNameIndex`) covers every subclass.
