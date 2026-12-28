# Test Suite Architecture Design

## Overview

The module is the TestNG suite of the class space, the jar writers, the handler command lines and
the constant-pool editor. Its 19 files live in three packages under
`src/test/java/annotate4j/classfile/manipulator/`: `space` (10 files: the space tests, the writer
tests and the writer fault and signature tests), `handler` (5 files: the `KnownMatch` family and
`RenameSweep`) and `pool` (4 files: `PoolEditorTest`, `PoolEditorLimitTest`, `PoolEditorUndoTest`
and the `FullPool` fixture). Every test class is `@Test(groups = "focused")` and builds its own
inputs at run time: sources are compiled, class files are laid out byte by byte, jars are packed
and loaded, and the result is compared by reloading or dumping it.

## Architecture / Components

### Package layout

| Package | Files | What it pins |
| --- | --- | --- |
| `src/test/java/annotate4j/classfile/manipulator/space` | `ClassSpaceTest`, `ClassSpaceJarTest`, `ClassSpaceRefusalTest`, `ClassSpaceVersionedModelTest`, `JarWriterTest`, `JarWriterChangeTest`, `JarWriterFaultTest`, `JarWriterPreflightTest`, `JarWriterSignatureTest`, `EntryJarWriterTest` | `ClassSpace` reading and refusals; `JarWriter` and `EntryJarWriter` writing |
| `src/test/java/annotate4j/classfile/manipulator/handler` | `KnownMatchTest`, `KnownMatchApplyTest`, `KnownMatchSplitTest`, `KnownMatchMappingTest`, `RenameSweepTest` | the `KnownMatch` and `RenameSweep` command lines end to end |
| `src/test/java/annotate4j/classfile/manipulator/pool` | `PoolEditorTest`, `PoolEditorLimitTest`, `PoolEditorUndoTest`, `FullPool` | the operations, the limits and the undo log of `PoolEditor` |

### Compiled-fixture practice

**Purpose:** no class file, jar or producer output is committed; every input is produced inside
the test from sources or from raw bytes, so a fixture is always a legal class file for the
current toolchain and never drifts from what the code under test reads.

The fixture API comes from the `annotate4j-classfile-testkit` dependency: `ClassFileFixtures`
(`compile`, `compileDirectory`, `load`, `u2`, and the `ClassFileBuilder` for hand-built files),
`JarFixtures` (packing), `JarComparison`, `SharedPoolFixtures` (classes with one pool entry that
plays several roles) and, from the test tree of the corpus module,
`annotate4j.classfile.tests.corpus.LoaderWarnings` to silence loader warnings.

```java
    /** The class files compiled from the sources, loaded into one space; the class is found by its binary name. */
    static Fixture fixture(Map<String, String> sources, String className, String... options) throws Exception {
        Path classes = ClassFileFixtures.compileDirectory(sources, options);
        return fixture(ClassSpace.load(classes), className);
    }
```

Two fixtures bypass the compiler because no compiler emits what they test:

- `ClassFileBuilder` writes a class file from a script of pool and structure entries (used for a
  file carrying an attribute the specification does not define, so `FileSites.hasOpaqueAttributes()`
  is true).
- `FullPool` (`src/test/java/annotate4j/classfile/manipulator/pool/FullPool.java`) builds a
  `DataOutputStream` byte stream with 65 534 constant-pool entries and reads it through
  `ClassFileFixtures.load`, giving the limit tests a pool that is genuinely full.

Reading and writing go through the project itself: `ClassSpace.load` of a compiled directory or
of a packed jar, `EntrySizeDumpBuilder.dump(model)` for the bytes a model produces, and
`ClassFileFixtures.load` to read those bytes back.

### Hand-built producers and the hook seams

**Purpose:** fail the pipeline at a chosen point from the outside, without a mocking framework
and without changing the production class.

The production classes expose a fluent `hook(...)` method taking a functional interface, and the
tests install an anonymous implementation that observes the state at the seam and throws:

- `JarWriter.Hook` (`src/main/java/annotate4j/classfile/manipulator/space/JarWriter.java`):
  `afterEntry(StoredEntry entry)` throws `IOException` or a `RuntimeException` in the middle of
  the entries, `moveIntoPlace(Path temporary, Path destination)` and
  `atomicMove(Path temporary, Path destination)` refuse the final move — the fault tests assert
  that the temporary file is complete when it is moved and that the destination is untouched.
- `EntryJarWriter.Hook` (`src/main/java/annotate4j/classfile/manipulator/space/EntryJarWriter.java`):
  `moveIntoPlace(Path temporary, Path destination)` throws `IOException`.
- `KnownMatchApply.Hook` (`src/main/java/annotate4j/classfile/manipulator/handler/KnownMatchApply.java`):
  `afterApply(ClassSpace applied, Map<String, String> done)` receives the applied renames and
  then corrupts a class (`KnownMatchApplyTest.corruptThisClass`), so the post-check of the apply
  pipeline can be tested on a broken output.
- `RenameSweep.Hook` (`src/main/java/annotate4j/classfile/manipulator/handler/RenameSweep.java`):
  `afterRenaming(ClassSpace space, Map<String, String> classes)` edits the renamed classes with a
  `PoolEditor` and calls `space.markChanged(...)`, or sets an access flag, to drive the
  verification of the sweep into a refusal.

```java
        writer.hook(new JarWriter.Hook() {
            @Override
            public void afterEntry(StoredEntry entry) throws IOException {
                written.add(entry.outputPath());
                if (written.size() == 3) {
                    throw new IOException("the disk is full");
                }
            }
        });
```

The pool tests need no hook: `PoolEditor` is asked directly for an operation that cannot
succeed (a text longer than 65 535 bytes, an index with no entry, a stale or mis-typed site, an
immutable list of indexes) and the undo log is checked after the refusal.

## Design Decisions

- **Every test compiles or builds its own input.** Fixtures are described as Java sources in the
  test class (a `Map` of source paths to source text, for example the `pkg/Callee` and
  `pkg/Caller` classes of the pool tests) and compiled with `--release 8` or the version under
  test; nothing depends on a pre-built artifact in the repository.
- **Helpers of a package live in the first test class.** `PoolEditorTest` holds the static
  helpers `fixture`, `pool`, `entry`, `text`, `indexOfUtf8`, `indexOfNameAndType`, `indexOfString`,
  `indexOfClass`, `dump`, `codeOf`, `sites`, `the` and `assertUtf8` that the other pool tests
  reuse; `ClassSpaceJarTest` and its siblings likewise share their jar fixtures.
- **Oracles are independent of the code under test.** Indexes are found by walking the pool with
  `ModifiedUtf8.encode` and byte comparison (not with an editor index), and the state before an
  edit is captured as written bytes plus the identity of every entry, so a restored model is
  compared object by object.
- **A class file is validated by round-tripping it.** The result of an edit is dumped with
  `EntrySizeDumpBuilder` and read back; the reloaded file is checked again rather than trusting
  the model in memory.
- **Faults are injected through hooks, never by mocking.** The `hook(...)` seams of `JarWriter`,
  `EntryJarWriter`, `KnownMatchApply` and `RenameSweep` exist so that the tests exercise the real
  cleanup and rollback paths of the production code.

## Source Files

- src/test/java/annotate4j/classfile/manipulator/space/ClassSpaceJarTest.java - the jar fixtures shared by the writer tests
- src/test/java/annotate4j/classfile/manipulator/space/JarWriterFaultTest.java - faults injected through `JarWriter.Hook`
- src/test/java/annotate4j/classfile/manipulator/handler/KnownMatchApplyTest.java - `KnownMatchApply.Hook` and the corruption helper
- src/test/java/annotate4j/classfile/manipulator/pool/PoolEditorTest.java - the fixture helpers of the pool package
- src/test/java/annotate4j/classfile/manipulator/pool/FullPool.java - the byte-built class file with a full constant pool
- src/test/java/annotate4j/classfile/manipulator/pool/PoolEditorUndoTest.java - the state snapshot asserted against a restored model

## Related Documentation

- [test-space-handler-pool Functions](../../functions/test-space-handler-pool.md) - what the module does from the user's side
- [test-space-handler-pool Design Index](../test-space-handler-pool.md) - the design index of the module
