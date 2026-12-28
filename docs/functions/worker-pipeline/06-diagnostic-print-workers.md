# Diagnostic Print Workers Function
## Description
The three `Worker<ClassFile, Void>` implementations of the package are the diagnostic end of the
pipeline: they write to standard output instead of returning a map, and they exist to inspect a loaded
class file from a handler or the command line. `PrintMethodSignatureWorker` lists the methods of a
class file, `PrintAspectClassFileWorker` prints the source file name of AspectJ aspect classes, and
`FindStringWorker` locates constant-pool strings that contain a marker text.

## Key Features
- `PrintMethodSignatureWorker.doWork(ClassFile classFile)` prints one line per `Method` of
  `classFile.getMethodList()` as `i + ": " + m.toString()`, the index counted from `0`, and returns
  `null`. The older handler `ClassHandler.processFile` instantiates it before dumping the class file
  back out.
- `PrintAspectClassFileWorker.doWork(ClassFile classFile)` walks the class attributes, looks at the
  `Annotation` entries of a `RuntimeVisibleAnnotationsAttribute` and, when an annotation type in the
  constant pool is exactly `Lorg/aspectj/lang/annotation/Aspect;`, prints the file name of the class's
  `SourceFileAttribute`; it returns `null`.
- `FindStringWorker.doWork(ClassFile classFile)` walks the constant pool, and for every `Utf8Info`
  whose `getBytesStr()` contains `"is invalid"` prints the position of that entry in the pool; it
  returns `null`.

## Related Documentation
### Technical Details
- [Worker Pipeline Design](../../design/worker-pipeline/01-worker-pipeline.md) - the worker contract shared with the renderers
### Source Files
- src/main/java/annotate4j/classfile/manipulator/worker/PrintMethodSignatureWorker.java - the method list printed to standard output
- src/main/java/annotate4j/classfile/manipulator/worker/PrintAspectClassFileWorker.java - the aspect detection and source file name printing
- src/main/java/annotate4j/classfile/manipulator/worker/FindStringWorker.java - the search for a marker text in the constant pool
- src/main/java/annotate4j/classfile/manipulator/handler/ClassHandler.java - the handler that instantiates `PrintMethodSignatureWorker`
### Related Functions
- [Class Member Signatures](./01-class-member-signatures.md) - the renderer form of the method list
- [Class Metadata Rendering](./03-class-metadata-rendering.md) - the renderer that decodes the same runtime-visible annotations

## Implementation Notes
These workers are side-effecting and return `null`, so `Worker<ClassFile, Void>` cannot be composed with
the transforming workers of the package. `PrintMethodSignatureWorker` uses the model's own
`Method.toString()`, and `PrintAspectClassFileWorker` compares the annotation type as a raw descriptor
string, so it matches the AspectJ annotation exactly and not its retention on other attributes.
