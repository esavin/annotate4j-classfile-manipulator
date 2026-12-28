# Bytecode Disassembly Function
## Description
Decodes the raw `code` bytes of every `CodeAttribute` of a class file back into operations and renders
them as an HTML fragment, one operation per line, with the source line number of the
`LineNumberTableAttribute` in front of the operation the line starts at. `OpcodeWorker` is the worker
that turns a method body into that text.

## Key Features
- `OpcodeWorker implements IdentityMapWorker<ClassFile>` — `doWork(ClassFile classFile)` returns an
  `IdentityHashMap<Object, String>` with one entry per `CodeAttribute` (the worker stops at the first
  `CodeAttribute` of each method).
- The value is an HTML fragment: it starts with `<html>\n<br>`, appends one
  `<prefix>operation.toString()<br>` line per operation, and ends with `\n</html>`.
- The `prefix` of a line is `/* <line> */&nbsp;` when a `LineNumberTable` entry has a `startPc` equal to
  the bytecode offset of that operation, and a run of `&nbsp;` indentation otherwise.
- The bytes are decoded with `OperationListLoader` over a `ByteArrayInputStream` of the code, into an
  `OperationList`; every operation gets the class file's constant pool attached through
  `setConstantPoolList(cp)` so that operands resolve to names.
- A `FieldReadException` while decoding is logged at `Level.FINE` ("The code of the method could not be
  decoded into operations: ...") and the operations decoded so far are rendered.
- Offsets are matched through the operation index: the n-th decoded operation is paired with
  `op.getOpcodeOffset()` of the n-th loaded operation, and the line number map is keyed by `startPc`.

## Related Documentation
### Technical Details
- [Worker Pipeline Design](../../design/worker-pipeline/01-worker-pipeline.md) - the identity-map renderer family
### Source Files
- src/main/java/annotate4j/classfile/manipulator/worker/OpcodeWorker.java - the code-to-operation decode and the HTML rendering
### Related Functions
- [Class Member Signatures](./01-class-member-signatures.md) - the declaration of the method whose code is rendered
- [Method Extraction](./05-method-extraction.md) - the worker that carries a `CodeAttribute` into a new class file

## Implementation Notes
The rendering is deliberately HTML-shaped because the text is meant for a viewer that displays rich
text. Operation text comes from each `Operation`'s own `toString()`, with the constant pool set on the
operation, so a decoding failure degrades the body to the operations that could be read instead of
failing the class file. `OpcodeWorker` holds a private static `java.util.logging.Logger` named after the
class for the decode diagnostics.
