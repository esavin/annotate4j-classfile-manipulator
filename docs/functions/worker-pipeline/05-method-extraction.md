# Method Extraction Function
## Description
`MethodExtractorWorker` rebuilds a minimal class file out of a loaded `ClassFile`: it writes a fresh
constant pool that holds only the this and super class names, one `Utf8Info` pair per method name and
descriptor, and a `SourceFileAttribute`, and it carries a single method plus its `Code` bytes into the
new file. The result is a small class file that keeps the chosen method's code and drops the
interfaces, the fields and every other method.

## Key Features
- `MethodExtractorWorker implements Worker<ClassFile, ClassFile>` — `doWork(ClassFile c)` returns the
  new `ClassFile`; the input class file is not modified.
- The header is copied: `magic`, `minorVersion`, `majorVersion` and `accessFlag`.
- The new constant pool is built from scratch: `copyClassInfo` adds a fresh `ClassInfo` and its
  `Utf8Info` for this and for super, `copyUtf8Info` copies a `Utf8Info` and returns its new one-based
  index.
- `interfacesCount` and `fieldsCount` are set to `0` with empty lists; `methodsCount` is set to `1`.
- The kept method is taken by position — `extractMethod(cp, c, 17)` — its access flags are copied as
  they are, and its name and descriptor are copied into new constant-pool slots.
- The method carries one attribute: a `CodeAttribute` with the copied `maxStack`, `maxLocals`,
  `codeLength` and the raw `code` bytes; the nested attributes of the original code (exception table,
  line numbers, local variable tables) are not copied.
- The new class file gets one `SourceFileAttribute` whose name and file name are copied from the first
  attribute of the input's attribute list, cast to `SourceFileAttribute`.

## Related Documentation
### Technical Details
- [Worker Pipeline Design](../../design/worker-pipeline/01-worker-pipeline.md) - the transforming worker family
### Source Files
- src/main/java/annotate4j/classfile/manipulator/worker/MethodExtractorWorker.java - the rebuilt class file and the method extraction
### Related Functions
- [Bytecode Disassembly](./02-bytecode-disassembly.md) - the renderer for the code bytes carried over here
- [Stub Source Collection](./04-stub-source-collection.md) - the other transforming worker of the package

## Implementation Notes
The new class file and its constant pool are instance fields (`nc`, `ncp`), so one worker instance
describes one extraction; calling `doWork` twice on the same instance keeps appending to the same pool.
The source carries two `todo` markers that describe the current state of the extraction: the method
index is a fixed position in the input's method list, and the `SourceFileAttribute` is taken from index
`0` of the attribute list on the assumption that it is the source file attribute.
