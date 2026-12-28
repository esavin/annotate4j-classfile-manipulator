# Class Member Signatures Function
## Description
Renders the declared fields and methods of a loaded `ClassFile` as Java-like declarations. `FieldWorker`
returns one declaration per `Field` in the class file, `MethodWorker` returns one declaration per
`Method`; both key the result by the model object itself so a viewer can ask for the text of a
particular member.

## Key Features
- `FieldWorker implements IdentityMapWorker<ClassFile>` — `doWork(ClassFile classFile)` returns an
  `IdentityHashMap<Object, String>` with one entry per `Field`, holding
  `accessFlag + " " + fieldType + " " + fieldName + ";"`.
- The field type is decoded from the constant-pool `Utf8Info` at the `descriptorIndex`, with `/`
  replaced by `.`, through `TypeDecoder.decodeType`.
- When the field carries a `SignatureAttribute`, the `signatureIndex` is used instead of
  `descriptorIndex`, so generic field types come from the signature rather than the erased descriptor.
- `FieldWorker.decodeAccessFlags(short flag)` names `public`, `private`, `protected`, `static`, `final`,
  `volatile` (`0x0040`) and `transient` (`0x0080`).
- `MethodWorker implements IdentityMapWorker<ClassFile>` — `doWork(ClassFile classFile)` returns an
  `IdentityHashMap<Object, String>` with one entry per `Method`, holding
  `accessFlag + " " + methodType + methodName + "(" + params + ")"`.
- Constructors are printed under the simple name of the class: for the method named `<init>` the name
  is taken from the `ClassInfo` at `classFile.getThisClassIndex()` and cut after the last `/`.
- A `SignatureAttribute` of the method again wins over the plain descriptor; the return type is the
  `TypeDecoder`-decoded tail after `)`, and `V` is rendered as an empty return type.
- Parameter names come from the `LocalVariableTableAttribute` nested in the `CodeAttribute`: each
  decoded parameter type is followed by its local variable name when the table has an entry for that
  slot, and the parameters are joined with `", "`.
- `MethodWorker.decodeAccessFlags(short flag)` names `public`, `private`, `protected`, `static`,
  `final`, `synchronized`, `native` (`0x0100`), `abstract` (`0x0400`) and `strictfp` (`0x0800`);
  the decoding does not look at the class-file version, so `0x0800` is always named `strictfp` here.

## Related Documentation
### Technical Details
- [Worker Pipeline Design](../../design/worker-pipeline/01-worker-pipeline.md) - how the identity-map renderers fit the worker contract
### Source Files
- src/main/java/annotate4j/classfile/manipulator/worker/MethodWorker.java - method declarations, parameter decoding, local variable names
- src/main/java/annotate4j/classfile/manipulator/worker/FieldWorker.java - field declarations and field access flags
### Related Functions
- [Class Metadata Rendering](./03-class-metadata-rendering.md) - the class-level texts rendered around the member lists
- [Bytecode Disassembly](./02-bytecode-disassembly.md) - the body of the method whose declaration is rendered here

## Implementation Notes
Both workers read the constant pool through `classFile.getConstantPoolList()` and index it with
`index - 1`; a constant-pool entry that is not a `Utf8Info` yields an empty string rather than an
error. The two `decodeAccessFlags` methods are separate copies: the field variant handles the field-only
bits `0x0040`/`0x0080`, the method variant the method-only bits `0x0020`/`0x0100`/`0x0400`/`0x0800`.
Parameter names are resolved by matching `LocalVariableTable.getIndex()` against a counter that starts
at 1 and grows by one per decoded parameter type.
