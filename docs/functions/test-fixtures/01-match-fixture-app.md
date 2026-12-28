# Match Fixture Application Function

## Description

`src/test/resources/match/fixture-app` is a ten-file Java application in the package
`com.example.fixture` that serves as the input of the match manipulator tests. The tests read the
sources from the class path (`/match/fixture-app/<name>`), compile them in memory for release 8
through `ClassFileFixtures.compileDirectory`, jar them through `JarFixtures` and then run the match
machinery against the result. Under the `-Pr8-fixtures` profile the same sources are additionally
compiled, jarred and obfuscated by the pinned R8 to produce the mapping that the truth tests compare
against.

Every class in the application exists for a reason: the shapes are merge candidates, the unused
types disappear under shrinking, and the control flow classes drive the sanity buckets.

## Key Features

- **Kept entry points** - `Main` (with `public static void main(String[] args)`) and the interface
  `Greeter` are the names the keep rules protect; both are documented as surviving every profile.
- **Kept singleton** - `Greeters implements Greeter` exposes `public static final Greeters INSTANCE`
  and `public String greet()`, so the only implementation of the kept interface stays alive.
- **Merge candidates** - `Circle` and `Rect` both extend the abstract `Shape` (which provides
  `describe()` and declares `abstract int area()`), and are declared to have "the same member shape",
  making them a candidate of class merging.
- **Shrinking targets** - `Strings` declares `label()` and the never-called `unusedHelper()`;
  `Unused` is never referenced by `Main` at all, so the shrinking profiles remove it.
- **Lambdas and an anonymous class** - `Lambdas.compute(int seed)` builds an `IntSupplier`, a
  `Supplier<String>` and a `Runnable` lambda; `Lambdas.order()` returns an anonymous
  `Comparator<String>`.
- **Separately bucketed control flow** - `Branches` wraps a `switch` (`grade(int score)`) and a
  `try`/`catch` of `ArithmeticException` (`safe(int dividend, int divisor)`), documented as the
  control flow that the sanity test buckets apart.
- **Single wiring point** - `Main.main` instantiates `Circle`, `Rect`, `Strings`, `Branches`, calls
  `Lambdas.compute`/`Lambdas.order`, and prints `Greeters.INSTANCE.greet()` plus every other result,
  so reachability of the whole application is decided by one method.

## Related Documentation

### Technical Details
- [Fixture Corpus Design](../../design/test-fixtures/01-fixture-corpus.md) - the three R8 profiles and the feature each fixture feeds

### Source Files
- src/test/resources/match/fixture-app/com/example/fixture/Main.java - entry point that touches every fixture class
- src/test/resources/match/fixture-app/com/example/fixture/Greeter.java - kept interface
- src/test/resources/match/fixture-app/com/example/fixture/Greeters.java - kept singleton implementation
- src/test/resources/match/fixture-app/com/example/fixture/Shape.java - abstract common base of the two shapes
- src/test/resources/match/fixture-app/com/example/fixture/Circle.java - merge candidate
- src/test/resources/match/fixture-app/com/example/fixture/Rect.java - merge candidate
- src/test/resources/match/fixture-app/com/example/fixture/Lambdas.java - lambdas and an anonymous class
- src/test/resources/match/fixture-app/com/example/fixture/Strings.java - unused static method
- src/test/resources/match/fixture-app/com/example/fixture/Branches.java - switch and catch control flow
- src/test/resources/match/fixture-app/com/example/fixture/Unused.java - class removed by the shrinking profiles

### Related Functions
- [R8 Mapping Sample](./02-mapping-sample.md) - the mapping text the match parsing tests read
- [Rename Program Sources](./03-rename-program-sources.md) - the other compiled-at-test-time fixture program

## Implementation Notes

The consuming tests enumerate the ten file names explicitly and load each one with
`getResourceAsStream("/match/fixture-app/" + name)`, so adding a fixture class requires editing those
lists. `R8Fixtures` declares the source root as `private static final String SOURCES =
"/match/fixture-app/"` and compiles with `RELEASE = "8"`; the classes named in `KEPT` are `"Main"` and
`"Greeter"`. Its `Profile` enum selects the rules used per scenario: `RENAME_ONLY("-dontshrink",
"-dontoptimize")`, `SHRINK_ONLY("-dontoptimize")` and `OPTIMIZE()`. The fixture lives in the standard
Gradle test-resources directory, so it is on the test class path without extra build configuration; it
is never placed under a variant source set, which keeps it compilable at release 8.
