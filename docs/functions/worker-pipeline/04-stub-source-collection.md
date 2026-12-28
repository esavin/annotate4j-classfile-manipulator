# Stub Source Collection Function
## Description
`CollectMethodsWorker` scans the constant pool of every class file it is given and collects, for the
packages named by a prefix, the classes that are referenced together with the field and method
declarations they are used through, rendered as Java source fragments. The accumulated
`Map<String, Set<String>>` is what `StubGenerator` writes out as `.java` stub files.

## Key Features
- `CollectMethodsWorker(String packagePrefix)` — `doWork(ClassFile classFile)` returns the same
  `ClassFile` unchanged; the result is read afterwards through `getClasses()`, a
  `Map<String, Set<String>>` from class name to its collected declarations.
- Every `ClassInfo` whose name starts with the prefix becomes a key of the map.
- Every `CommonRefInfo` whose class name starts with the prefix contributes a declaration to that
  class's set: a `FieldRefInfo` a field declaration, a `MethodRefInfo` and an `InterfaceMethodRefInfo`
  a method declaration. The return type and the parameter types of a referenced method are registered
  as classes too, when they start with the prefix.
- The declaration text is built from a temporary `Field` or `Method` of the model that carries the
  constant pool list of the reference entry, so `Field.toString()` / `Method.toString()` produce the
  Java form and `$` is replaced by `.` for nested names.
- The access modifier is guessed from the bytecode of the class file being processed: the operations of
  its methods are searched for `GetfieldOperation` / `GetstaticOperation` and for
  `InvokevirtualOperation`, `InvokespecialOperation`, `InvokestaticOperation`, and the declaration is
  emitted as `public ` or `public static ` accordingly.
- `replaceToStatic(String str, Set<String> set)` reconciles the two readings: a `public static `
  declaration removes its `public ` twin from the set, and a `public ` declaration is upgraded to the
  `public static ` form when that form is already in the set.
- A method called through an interface is emitted as an abstract declaration
  (`public abstract ...;`); a class method is emitted as a full body that prints the class and method
  name and returns a default value chosen per return type — `0` for `int`, `long` and `float`, `false`
  for `boolean`, `null` for arrays and reference types, a fixed string for `java.lang.String`, nothing
  for `void` or a constructor.
- The worker fails loudly rather than guessing: an `InvokeinterfaceOperation` in a scanned body raises
  `InvokeinterfaceOperation not implemented`, an unresolvable member raises
  `Can not find the understand how the filed used: as static or not static`, and a return type with no
  rule raises `You need to implement what should be returned if the return type is ...`.

## Related Documentation
### Technical Details
- [Worker Pipeline Design](../../design/worker-pipeline/01-worker-pipeline.md) - the transforming worker family
### Source Files
- src/main/java/annotate4j/classfile/manipulator/worker/CollectMethodsWorker.java - the constant-pool scan, the declaration generation and the class map
- src/main/java/annotate4j/classfile/manipulator/handler/StubGenerator.java - the handler that runs the worker over a jar and writes the generated classes
### Related Functions
- [Method Extraction](./05-method-extraction.md) - the other transforming worker of the package
- [Class Metadata Rendering](./03-class-metadata-rendering.md) - the renderers that read the same constant pool

## Implementation Notes
The static-versus-instance decision is a heuristic: the operation search runs over all methods of the
class file that holds the reference, and the first matching invoke or field operation wins, which is why
the `replaceToStatic` reconciliation exists. The generated method body prints a line of text so that
stub classes can still be run and show which method was called. Because the worker keeps its map as an
instance field, one worker instance accumulates across all class files of a run; `StubGenerator` shares
a single instance between `addWorker` and the `getClasses()` read and flattens the nested (`$`) classes
into their outer class before writing.
