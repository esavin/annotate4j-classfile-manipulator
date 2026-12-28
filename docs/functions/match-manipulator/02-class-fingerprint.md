# Class Fingerprinting Function
## Description
Reduces one class file to the facts the matcher compares: an immutable `Fingerprint` holding the
structural counters and a multiset of local tokens, and — beside it — a `ClassRelations` holding the
internal references the tokens deliberately never spell. `Fingerprinter` is the reader; `PlatformNames`
supplies the set of member names no program may rename, which decides which member names may stand in
a token.

## Key Features
- `Fingerprinter.fingerprint(ClassFile file, Set<String> inputNames)` reads the structural facts and
  the local tokens `S`, `N`, `C`, `F`, `D`, `V`: string constants verbatim (`S:label-42`), integer
  and fractional constants by value or bits (`N:i:100000`, `N:f:1069547520`), external classes by
  binary name (`C:java/util/ArrayList`), external members by owner, name and whole descriptor
  (`F:` followed by the owner, a dot, the member name and the full descriptor), declared methods by
  the shape of the descriptor
  (`D:<init>:(I)V`), declared fields by the shape of the descriptor (`V:[I`).
- A token never spells an internal class name: `inputNames` (the binary names, slash form, of every
  class of the input) decides what counts as external, so a fingerprint survives a renaming of the
  input and of every class it names.
- A `D` token keeps a method name only for `<init>`, `<clinit>` or a name in the platform set;
  every other declared method contributes the descriptor shape alone.
- `Fingerprinter.read(ClassFile file, Set<String> inputNames)` returns a `Read(Fingerprint
  fingerprint, ClassRelations relations)` record — both from one walk of every `code[]` array;
  `Fingerprinter.relations(ClassFile file, Set<String> inputNames)` reads the relational facts
  alone.
- `ClassRelations` holds `internalSupertypes()` (internal superclass first, then interfaces),
  `classRefs()` (`ClassRef(String name, String kind)` of the creating and casting opcodes) and
  `memberRefs()` (`MemberRef(String owner, String name, String descriptor)` whose owner is a class
  of the input).
- `Fingerprint` exposes `kind()` (`Kind` CLASS, INTERFACE, ANNOTATION, ENUM), `superCategory()`
  (`SuperCategory` NONE, OBJECT, INTERNAL, EXTERNAL), `interfaceCount()`, `fieldCount()`,
  `methodCount()`, `constructorCount()`, `tokens()`, `count(String token)` and `classSources()`
  (token → the kinds that produced it: `new`, `anewarray`, `multianewarray`, `checkcast`,
  `instanceof`, `ldc`, `super`, `interface`, `exceptions`).
- `PlatformNames.of(Path platformJar)` reads the plain names of every method of the platform jar that
  is neither static nor private and is not an initializer — the names a class of the application may
  override, inherit or implement.

## Related Documentation
### Technical Details
- [Match Pipeline Design](../../design/match-manipulator/01-match-pipeline.md) - the renaming invariant behind the token design
### Source Files
- src/main/java/annotate4j/classfile/manipulator/match/Fingerprinter.java - the reader of fingerprints and relational reads
- src/main/java/annotate4j/classfile/manipulator/match/Fingerprint.java - the immutable fingerprint, `Kind`, `SuperCategory`, `IncompleteCode`
- src/main/java/annotate4j/classfile/manipulator/match/ClassRelations.java - the relational read of one class
- src/main/java/annotate4j/classfile/manipulator/match/PlatformNames.java - the overridable platform member names
### Related Functions
- [Known Base Index](./01-known-base-index.md) - the base whose variants carry these fingerprints
- [Matching Passes and Verdicts](./04-matching-passes.md) - the tokens and counters the rules compare

## Implementation Notes
The package never imports `annotate4j.classfile.structure.operation`: operands are read out of the
raw `code[]` array at the offsets `InstructionWalker.walk(byte[])` gives, and the constant pool is
read through the model itself. When the walk cannot decode a `code[]` array to its end, the tokens of
the instructions before `Walk.getProblemOffset()` are kept and one `Fingerprint.IncompleteCode` fact
(member, offset, problem) per method is recorded; `fullyDecoded()` and `incompleteCode()` report it
instead of silently truncating. The counters are the compatibility filter the matcher applies as a
veto, never as a proof.
