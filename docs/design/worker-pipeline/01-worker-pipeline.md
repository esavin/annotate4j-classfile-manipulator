# Worker Pipeline Design
## Overview
The `annotate4j.classfile.manipulator.worker` package is a flat collection of `Worker`
implementations over the loaded class-file model (`annotate4j.classfile.structure.ClassFile`). None of
them parse bytes: they read a model that was already loaded and either render parts of it to text, or
build a new model object out of it. The workers are grouped by the contract they implement — the
renderers return an identity map of model objects to text, the transforming workers return a class
file, the diagnostic workers print and return nothing — and every one of them is driven from outside
the package (the older handlers instantiate them directly).

## Architecture / Components
### The renderer family (`IdentityMapWorker<ClassFile>`)
**Files:** src/main/java/annotate4j/classfile/manipulator/worker/MethodWorker.java,
src/main/java/annotate4j/classfile/manipulator/worker/FieldWorker.java,
src/main/java/annotate4j/classfile/manipulator/worker/OpcodeWorker.java,
src/main/java/annotate4j/classfile/manipulator/worker/ClassAccessFlagWorker.java,
src/main/java/annotate4j/classfile/manipulator/worker/ClassIndexWorker.java,
src/main/java/annotate4j/classfile/manipulator/worker/ThisClassIndexWorker.java,
src/main/java/annotate4j/classfile/manipulator/worker/SuperClassIndexWorker.java,
src/main/java/annotate4j/classfile/manipulator/worker/InterfaceIndexWorker.java,
src/main/java/annotate4j/classfile/manipulator/worker/ClassRuntimeAnnotationWorker.java

**Purpose:** each renderer returns an `IdentityHashMap<Object, String>` that holds the rendered text of
the model objects it knows how to describe, keyed by the object itself. A viewer that walks the model
can therefore ask for a text per node without the renderer knowing the viewer.

**API / Interface:**
```java
public class MethodWorker implements IdentityMapWorker<ClassFile> {

    @Override
    public IdentityHashMap<Object, String> doWork(ClassFile classFile) {
```
```java
public abstract class ClassIndexWorker implements IdentityMapWorker<ClassFile> {
    ...
    public abstract Short getClassIndex(ClassFile classFile);
```
The this class and the super class names share the abstract `ClassIndexWorker`, which performs the
constant-pool walk once and leaves the choice of index to the subclass:
```java
public class ThisClassIndexWorker extends ClassIndexWorker{

    @Override
    public Short getClassIndex(ClassFile classFile) {
        return classFile.getThisClassIndex();
    }
}
```
Some renderers also store an aggregate text under a list object, so that a viewer can display either a
single entry or the whole of a collection (`InterfaceIndexWorker` and `ClassRuntimeAnnotationWorker` put
the joined text under the interface index list and the annotation list respectively).

### The transforming workers (`Worker<ClassFile, ClassFile>`)
**Files:** src/main/java/annotate4j/classfile/manipulator/worker/CollectMethodsWorker.java,
src/main/java/annotate4j/classfile/manipulator/worker/MethodExtractorWorker.java

**Purpose:** turn one loaded class file into something else. `CollectMethodsWorker` accumulates stub
declarations across many class files and is read through its own accessor after the run;
`MethodExtractorWorker` returns a new `ClassFile` with a fresh constant pool holding one method.

**API / Interface:**
```java
public class CollectMethodsWorker implements Worker<ClassFile, ClassFile> {

    private final String packagePrefix;


    private Map<String, Set<String>> classes = new HashMap<>();
```
```java
    public CollectMethodsWorker(String packagePrefix) {
        this.packagePrefix = packagePrefix;
    }


    public Map<String, Set<String>> getClasses() {
        return classes;
    }
```

### The diagnostic workers (`Worker<ClassFile, Void>`)
**Files:** src/main/java/annotate4j/classfile/manipulator/worker/PrintMethodSignatureWorker.java,
src/main/java/annotate4j/classfile/manipulator/worker/PrintAspectClassFileWorker.java,
src/main/java/annotate4j/classfile/manipulator/worker/FindStringWorker.java

**Purpose:** print a fact about the class file to standard output and return `null`.

**API / Interface:**
```java
public class FindStringWorker implements Worker<ClassFile, Void> {

    @Override
    public Void doWork(ClassFile classFile) {
```

### The string worker (`ToStringWorker<Utf8Info>`)
**File:** src/main/java/annotate4j/classfile/manipulator/worker/Utf8ToStringWorker.java

**Purpose:** the one implementation of the core library's `ToStringWorker` in the package: it decodes a
`Utf8Info` entry's bytes into a string.

**API / Interface:**
```java
public class Utf8ToStringWorker implements ToStringWorker<Utf8Info> {

    @Override
    public String doWork(Utf8Info utf8Info) {
        byte b[] = utf8Info.getBytes();
        return new String(b);
    }
}
```

### The consumers in this repository
**Files:** src/main/java/annotate4j/classfile/manipulator/handler/StubGenerator.java,
src/main/java/annotate4j/classfile/manipulator/handler/ClassHandler.java

**Purpose:** the handlers are the entry points that instantiate workers. `StubGenerator` creates
`new CollectMethodsWorker(args[1])`, registers it with `addWorker`, runs it over a jar and writes the
collected map out as `.java` files; `ClassHandler.processFile` instantiates
`new PrintMethodSignatureWorker()` before dumping the class file.

## Design Decisions
- **Identity-keyed results.** The renderers key their map by the model object (`IdentityHashMap`) so
  the text is looked up with the very node the viewer is displaying, and no name or path has to be
  reconstructed. Where the model has no node to key on (the class access flag, a constant-pool index),
  the key falls back to the raw value or the index.
- **Text produced by the worker, not by the model.** The declaration texts of `MethodWorker` and
  `FieldWorker`, the access-flag words and the HTML of `OpcodeWorker` live in the workers; the model
  keeps its own `toString()` for the structures. The two access-flag decoders are separate copies, so
  the field-only and method-only bits are handled by separate code.
- **The worker contract from the core library.** `Worker`, `IdentityMapWorker` and `ToStringWorker`
  come from `annotate4j.core.worker` and are not part of this repository, so the workers can be
  registered with any handler that accepts a `Worker` (`JarHandler.addWorker`) and composed without a
  shared base class in this package. The only shared base here is the abstract `ClassIndexWorker`.
- **Formatting by operation heuristics in the collectors.** `CollectMethodsWorker` derives the static
  and instance form of a declaration from the invoke and field operations it finds in the bodies of the
  class file that makes the reference, and reconciles the two readings through `replaceToStatic`. The
  approach is best effort: unsupported shapes raise `RuntimeException` with a message, so a run fails
  visibly instead of writing a wrong stub.
- **Fixed position in the extraction worker.** `MethodExtractorWorker` takes the method by position
  (`extractMethod(cp, c, 17)`) and the `SourceFileAttribute` from index `0` of the attribute list, and
  builds a constant pool from scratch with new one-based indexes; both choices are marked `todo` in the
  source.

## Source Files
- src/main/java/annotate4j/classfile/manipulator/worker/MethodWorker.java - method declarations, generic signatures, local variable names
- src/main/java/annotate4j/classfile/manipulator/worker/FieldWorker.java - field declarations and field access flags
- src/main/java/annotate4j/classfile/manipulator/worker/OpcodeWorker.java - code bytes decoded to operations and rendered as HTML
- src/main/java/annotate4j/classfile/manipulator/worker/ClassAccessFlagWorker.java - class access flags and the class/interface keyword
- src/main/java/annotate4j/classfile/manipulator/worker/ClassIndexWorker.java - abstract index-to-class-name resolution
- src/main/java/annotate4j/classfile/manipulator/worker/ThisClassIndexWorker.java - the this class name
- src/main/java/annotate4j/classfile/manipulator/worker/SuperClassIndexWorker.java - the super class name
- src/main/java/annotate4j/classfile/manipulator/worker/InterfaceIndexWorker.java - the interface names, one by one and joined
- src/main/java/annotate4j/classfile/manipulator/worker/ClassRuntimeAnnotationWorker.java - the runtime-visible annotations
- src/main/java/annotate4j/classfile/manipulator/worker/Utf8ToStringWorker.java - a `Utf8Info` entry as a string
- src/main/java/annotate4j/classfile/manipulator/worker/CollectMethodsWorker.java - the package-filtered stub collector
- src/main/java/annotate4j/classfile/manipulator/worker/MethodExtractorWorker.java - the one-method class file builder
- src/main/java/annotate4j/classfile/manipulator/worker/PrintMethodSignatureWorker.java - the method list printed to standard output
- src/main/java/annotate4j/classfile/manipulator/worker/PrintAspectClassFileWorker.java - the source file name of aspect classes
- src/main/java/annotate4j/classfile/manipulator/worker/FindStringWorker.java - the constant-pool marker search
- src/main/java/annotate4j/classfile/manipulator/handler/StubGenerator.java - the handler that runs `CollectMethodsWorker` over a jar
- src/main/java/annotate4j/classfile/manipulator/handler/ClassHandler.java - the handler that runs `PrintMethodSignatureWorker`

## Related Documentation

- [worker-pipeline Functions](../../functions/worker-pipeline.md) - what the module does from the user's side
- [worker-pipeline Design Index](../worker-pipeline.md) - the design index of the module
