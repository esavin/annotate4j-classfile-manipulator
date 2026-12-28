# Transactional Edits and Staged Publication Design

## Overview
Two mechanisms of this module share one idea: nothing that a caller can observe changes until the
whole change is known to be safe. `PoolEditor` makes every constant-pool edit reversible and turns a
failed operation into a rollback of everything the editor did before it. `KnownMatchApply` writes the
renamed jar into a staging file beside the destination and publishes it only when a post-check over
the written file stays green.

## Architecture / Components

### The edit log of the pool editor
**File:** src/main/java/annotate4j/classfile/manipulator/pool/PoolEditor.java
**Purpose:** every mutating operation of the editor runs inside `edit`, which records the way back
before it changes anything and rolls the whole log back when the operation throws.
**API / Interface:**
```java
private <T> T edit(Supplier<T> operation) {
    try {
        return operation.get();
    } catch (RuntimeException e) {
        RuntimeException failure = rollback();
        if (failure != null) {
            e.addSuppressed(failure);
        }
        throw e;
    }
}
```
and the public way back:
```java
public void undo() {
    RuntimeException failure = rollback();
    if (failure != null) {
        throw failure;
    }
}
```

### The role bookkeeping
**File:** src/main/java/annotate4j/classfile/manipulator/pool/PoolEditor.java
**Purpose:** the editor is created with the `FileSites` of the reference linker and keeps, per `Utf8`
index, how many sites of every `SiteKind` read it. A text read in a role that is not a type can not be
changed in place, because a string constant that spells the same bytes would change with it.
**API / Interface:**
```java
public boolean canChangeInPlace(int utf8Index) {
```
The roles follow the changes: `move(SiteKind kind, int from, int to)` gives a role to the entry a
site is pointed at and takes it from the entry it left.

### The settler of the rename requests
**File:** src/main/java/annotate4j/classfile/manipulator/handler/KnownMatchApply.java
**Purpose:** a `Renamer` cannot drop requests and clears its state after `apply()`, so the settler
checks every candidate subset with a new `Renamer`: suspects first, then single requests, then a
deterministic bisection by sorted binary name, within a budget of `8 × |requests| + 64` substantive
checks.
**API / Interface:**
```java
record Requests(Map<String, String> renames, List<String> unchanged) {
}

static Requests requests(MatchResult result) {
```

### The staged write and the post-check
**File:** src/main/java/annotate4j/classfile/manipulator/handler/KnownMatchApply.java
**Purpose:** the jar is written to a sibling staging file, read again, and asked the oracles of a
renaming before the destination is touched.
**API / Interface:**
```java
private Path staged() {
    // the suffix .jar keeps the staging file a shape the loader reads again for the
    // post-check; the name is still a sibling file the destination never sees
    return destination.resolveSibling("." + destination.getFileName() + ".staging.jar");
}
```

### The failures of the sweep
**File:** src/main/java/annotate4j/classfile/manipulator/handler/SweepSupport.java
**Purpose:** the classification shared by the sweep tools: the kind of a failure is the classes of its
cause chain plus the message of its root cause with the numbers taken out, so that the same failure
met in different class files falls into one kind.
**API / Interface:**
```java
static String kindOf(Throwable failure) {
    List<Throwable> chain = causes(failure);
    String message = rootMessage(chain);
    return message == null ? chainOf(chain) : chainOf(chain) + ": " + normalize(message.replaceAll(NUMBER, "N"));
}
```

## Design Decisions
- **No index moves.** A pool change either rewrites an entry in place (when all its readers are type
  readers) or appends a copy at the end of the pool and redirects the sites. Nothing that holds a pool
  index other than a model field — a byte of `code[]`, an `attribute_length` — is rewritten, so the
  code and the attributes stay byte-identical.
- **Room is checked before the first link.** A chain such as a `NameAndType` pair and the two texts it
  needs is refused whole before any of it is added; `requireRoom(int additions)` lets the caller check
  the whole set of additions before changing anything.
- **All or nothing.** An operation that fails rolls back everything the editor did before it, so a
  sequence of edits never leaves the model in a half-edited state, and the model objects keep their
  identity through an edit, an undo and an edit again.
- **Deterministic discard, no minimality.** The settler blames suspects by the locations of the
  problems and divides by sorted binary name when blame fails; it promises a deterministic refusal, not
  a minimal one, and refuses a cross-interaction of two individually green requests as a whole.
- **Publish only after re-reading.** The destination is created or replaced only when the post-check
  of the staged file is green; on failure the staging file is deleted. The mapping out is written only
  after the destination was published, so the mapping always matches the jar that exists.
- **Nothing is silently waived.** The failures of the post-check are published verbatim in the summary
  and counted into the exit code; the owner decides.

## Source Files
- src/main/java/annotate4j/classfile/manipulator/pool/PoolEditor.java - the edit log, the indexes, the roles and the in-place rule
- src/main/java/annotate4j/classfile/manipulator/handler/KnownMatchApply.java - the settler, the staging write and the post-check
- src/main/java/annotate4j/classfile/manipulator/handler/SweepSupport.java - the failure classification and byte comparison helpers
- src/main/java/annotate4j/classfile/manipulator/handler/ProblemKinds.java - the counting of problems by kind

## Related Documentation

- [handler-pool-support Functions](../../functions/handler-pool-support.md) - what the module does from the user's side
- [handler-pool-support Design Index](../handler-pool-support.md) - the design index of the module
