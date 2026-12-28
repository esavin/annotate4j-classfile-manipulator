# Rename Pipeline Design

## Overview

A renaming is one set of requests made against one state of a `ClassSpace`. The set is resolved into final
class names and final member names, the whole effect of the set is planned as a list of per-file edits, the
plan is checked from several independent directions, and only a plan without errors is applied — all of it
or nothing. Nothing is mutated while the plan is built, so `check()` and `apply()` ask the same object and
answer the same questions.

## Architecture / Components

### `Renamer` — the facade

**File:** src/main/java/annotate4j/classfile/manipulator/rename/Renamer.java
**Purpose:** holds the requests of a set, remembers the version stamp of the space they were made against,
builds the plan once per stamp, and applies it.

**API / Interface:**

```java
public Renamer(ClassSpace space, RenameOptions options)
public Renamer(ClassSpace space, RenameOptions options, ExternalDeclarationProvider externals)
public Renamer renameClass(String oldName, String newName)
public Renamer renamePackage(String oldPackage, String newPackage)
public Renamer renameMethod(String owner, String name, String descriptor, String newName)
public Renamer renameField(annotate4j.classfile.manipulator.space.ClassFileEntry entry, String name, String descriptor,
                            String newName)
public Renamer renameRecordComponent(String owner, String name, String descriptor, String newName)
public RenameReport check()
public RenameReport apply()
```

A request that changes nothing (`oldName.equals(newName)`) is not recorded. The first recorded request fixes
`stamp = space.versionStamp()`; a later request, or a call to `check()`/`apply()` at another stamp, throws
`IllegalStateException` ("the class space changed since the requests were made"). A successful `apply()`
clears the requests, the plan and the stamp, so the next requests are made against the new state.

### `EditPlan` — the plan of a set

**File:** src/main/java/annotate4j/classfile/manipulator/rename/EditPlan.java
**Purpose:** builds and holds every effect of a set; `build` is the single entry point.

**API / Interface:**

```java
static EditPlan build(Linker linker, RenameOptions options, List<Request> requests)
```

The stages of `build`, each skipped once an error is present:

1. `Requests.resolve` yields the final class names (`ClassRenames`); independent of the order of the
   requests, they come out in the order of the nodes of the space.
2. `Members.resolve` yields the final member names (`MemberRenames`), with the family closure of `Families`.
3. `LookedUpByName.of` adds `W-LOOKED-UP-BY-NAME` for a renamed class something finds by its name.
4. `PackageChange.check` adds the access, override, nest, sealed-class and method-handle problems of a move.
5. `planFile` plans every file of the linker; a file whose plan is changed gets a `FilePlan`.
   `checkPools` refuses a pool that can not hold the additions (`E-POOL-OVERFLOW`), `checkOutputPaths`
   refuses colliding output paths, `ResourceWarnings.check` reports what stays outside the class files.
6. `Rehearsal.of` links a staged copy of the final state and compares it with the expected state; a
   difference is `E-RESOLUTION-CHANGED`, `E-AMBIGUOUS-RESOLUTION` or `E-SELECTION-CHANGED`.

### `FilePlan`, `VirtualPool` and `Texts` — one file

**File:** src/main/java/annotate4j/classfile/manipulator/rename/FilePlan.java
**Purpose:** the changes of one class file, named by position among the sites of the file rather than by
model objects, so the same plan applies to the model of the space and to a copy of it.

**API / Interface:**

```java
private enum How {
    REDIRECT,
    CLASS_NAME,
    STRING,
    STRING_COPY,
    NAME_AND_TYPE_COPY
}
```

A `Texts.Wish` says what one type site wants the text to be. `VirtualPool` holds the constant pool as the
plan leaves it — the final text of every `Utf8` entry plus the entries the plan adds. An entry is changed in
place only when every reader of it wants the same text and nothing else reads it
(`sites.editableInPlace`); otherwise the sites are pointed at the entry of the wanted text, and the wanted
text is interned into the virtual pool so that the additions, their indexes and the pool-room check are all
decided before the first byte changes. `StringConstants.plan` adapts or reports string constants that spell
an old name; `InnerNames.simpleName` gives the `InnerClasses` row of a renamed class its new inner name.

### Application and the undo log

**File:** src/main/java/annotate4j/classfile/manipulator/rename/Renamer.java
**Purpose:** performs exactly what the plan checked, through the pool editor of every changed file.

For each `FilePlan` the renamer creates a `PoolEditor` over `file.entry().classFile()` and applies the plan
(`file.apply(editor, linker.file(file.entry()))`). Every editor is kept; if any step throws, `takeBack` calls
`undo()` on the editors from the last file to the first and the failure is rethrown with the undo failures
suppressed. Only when every file is changed does the renamer call `space.markChanged(file.entry())` and
`space.renameNode(old, current.names().of(old))`, so a failed application leaves the stamp of the space and
the changed flag of every entry as they were. The package-private `Hook` seam (`afterFile(ClassFileEntry)`)
lets the tests inject a failure between two files.

## Design Decisions

- **Requests are resolved against one state and never cascade.** A request `A → B` is never applied to the
  result of a request `B → C`, and a name taken in the space stays taken for every request, whatever becomes
  of its owner — a chain or a cycle of names is refused with `E-NAME-TAKEN` rather than sequenced.
- **Not one index moves.** A text read as a type and as nothing else is changed in place; every other text is
  left alone and the sites that read it as a type are redirected to the entry of the new text. No byte of a
  `code[]` array and no `attribute_length` changes.
- **Order independence.** The plan, the indexes of the new entries and the report follow the order of the
  entries of the space and of the sites of a file, never the order in which the requests were made.
- **A separate rehearsal before the first mutation.** The expected state of every reference is computed from
  the plan, and the real linker is asked what the bytes the application would write mean. The oracle is
  independent of the checks that precede it and is the backstop of the relations the plan computes.
- **`strictExternal` turns unknowable relations into errors.** A class outside the space that the
  `ExternalDeclarationProvider` does not know is `W-EXTERNAL-UNKNOWN` by default and an error with
  `RenameOptions.strictExternal(true)`.

## Source Files

- src/main/java/annotate4j/classfile/manipulator/rename/Renamer.java - the facade, plan cache, application and undo log
- src/main/java/annotate4j/classfile/manipulator/rename/EditPlan.java - the build stages of a set
- src/main/java/annotate4j/classfile/manipulator/rename/FilePlan.java - the edits of one class file
- src/main/java/annotate4j/classfile/manipulator/rename/VirtualPool.java - the pool as the plan leaves it
- src/main/java/annotate4j/classfile/manipulator/rename/Texts.java - what a type site wants its text to be
- src/main/java/annotate4j/classfile/manipulator/rename/Rehearsal.java - the rehearsal of the final state

## Related Documentation

- [rename-manipulator Functions](../../functions/rename-manipulator.md) - what the module does from the user's side
- [rename-manipulator Design Index](../rename-manipulator.md) - the design index of the module
