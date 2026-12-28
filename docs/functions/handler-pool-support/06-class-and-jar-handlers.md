# Class and Jar Handlers Function

## Description
The three thin wrappers that drive the model through a `Worker` chain and write the result back.
`ClassHandler` handles a single class file, `JarHandler` handles every `.class` entry of a jar and
copies the remaining entries through unchanged, and `StubGenerator` extends `JarHandler` to emit
Java stub sources for the classes it collected.

## Key Features
- `ClassHandler.processFile(String inputFileName, String outputFileName)` loads one class file through
  `EntrySizeSupportLoader`, runs a worker over the model and dumps it with `EntrySizeDumpBuilder`. Its
  `main(String[] args)` expects the input and the output file names as the two operands and prints
  `please specify the input and output file names` when they are missing.
- The worker of `ClassHandler` is a `PrintMethodSignatureWorker`.
- `JarHandler.processJar(String inputJar, String outputJar)` walks the entries of the input jar, loads
  every entry whose name ends with `.class` through `EntrySizeSupportLoader`, runs each registered
  `Worker` over the model and dumps it with `EntrySizeDumpBuilder`; entries that are not directories
  and not class files are copied byte for byte. Its `main` reads the input jar and writes it to the
  file `<input>.res`.
- `JarHandler.addWorker(Worker worker)` registers a worker in the chain; the workers run in the order
  they were added.
- `StubGenerator.main(String[] args)` expects the input jar, a package prefix and a target folder. It
  adds a `CollectMethodsWorker` of that prefix, collects the classes it found through
  `worker.getClasses()`, folds the inner classes (names containing `$`) into the class of their
  prefix, and writes one `.java` file per class under the target folder.
- Generated stubs are turned into interfaces when they contain `public abstract `, and a stub
  declaring `class System` gets its `System.out` qualified to `java.lang.System.out`.

## Related Documentation
### Source Files
- src/main/java/annotate4j/classfile/manipulator/handler/ClassHandler.java - the single-class load, worker and dump wrapper
- src/main/java/annotate4j/classfile/manipulator/handler/JarHandler.java - the jar-wide load, worker chain and dump wrapper
- src/main/java/annotate4j/classfile/manipulator/handler/StubGenerator.java - the stub source writer built on `JarHandler`
### Related Functions
- [Known Match Command](./01-known-match-cli.md) - the newer command-line handler of the same package

## Implementation Notes
The classes of this cluster are the `Worker`-driven shape of the manipulator: a `Loader`
(`EntrySizeSupportLoader`) reads a model, `Worker.doWork` transforms it, and a `DumpBuilder`
(`EntrySizeDumpBuilder`) writes it. `JarHandler` keeps its workers in a package-visible
`List<Worker> workers` and a `BUFFER_SIZE` of `1024` bytes for the copy of non-class entries; the
output stream is flushed and closed in a `finally` block. `StubGenerator` extends `JarHandler` and
carries its own `writeContent` helper. The output file of `JarHandler.main` and `StubGenerator.main`
is derived from the input name, `<input jar>.res`.
