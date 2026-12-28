# Worker Pipeline

The worker package holds the `Worker` implementations that read an already loaded class-file model
(`annotate4j.classfile.structure.ClassFile`) and turn parts of it into text, into stub source, or into
a smaller extracted class file. The workers split into two families: the renderers implement
`IdentityMapWorker<ClassFile>` and return an `IdentityHashMap<Object, String>` that maps model objects
(or constant-pool indexes) to their rendered text — class access flags, the this/super class name, the
interfaces, the runtime-visible annotations, the field and method declarations and the disassembled
bytecode — while the transforming workers implement `Worker<ClassFile, ClassFile>` and either collect
the members of interesting packages into generated Java source (`CollectMethodsWorker`) or rebuild a
single-method class file (`MethodExtractorWorker`). A third, small group prints diagnostics to standard
output (`PrintMethodSignatureWorker`, `PrintAspectClassFileWorker`, `FindStringWorker`). The older
handlers of `annotate4j.classfile.manipulator.handler` drive these workers: `StubGenerator` runs
`CollectMethodsWorker` over a jar, and `ClassHandler` instantiates `PrintMethodSignatureWorker`.

## Documents

- [Class Member Signatures](./worker-pipeline/01-class-member-signatures.md) — `MethodWorker` and `FieldWorker`: Java-like declarations from the constant pool, generic signatures and local variable names
- [Bytecode Disassembly](./worker-pipeline/02-bytecode-disassembly.md) — `OpcodeWorker`: the `Code` array decoded back into operations and rendered as HTML with line numbers
- [Class Metadata Rendering](./worker-pipeline/03-class-metadata-rendering.md) — `ClassAccessFlagWorker`, `ClassIndexWorker`, `ThisClassIndexWorker`, `SuperClassIndexWorker`, `InterfaceIndexWorker`, `ClassRuntimeAnnotationWorker`, `Utf8ToStringWorker`
- [Stub Source Collection](./worker-pipeline/04-stub-source-collection.md) — `CollectMethodsWorker`: collecting the classes, fields and methods of interesting packages as Java stub source
- [Method Extraction](./worker-pipeline/05-method-extraction.md) — `MethodExtractorWorker`: building a minimal class file that carries a single method's code
- [Diagnostic Print Workers](./worker-pipeline/06-diagnostic-print-workers.md) — `PrintMethodSignatureWorker`, `PrintAspectClassFileWorker`, `FindStringWorker`

Design overview: [Worker Pipeline Design](../design/worker-pipeline.md)
