# Rename Program Sources Function

## Description

`src/test/resources/rename` holds the sources of a compiled program that the rename tests rename
wholesale into another package and then run again. `RenameProgramTest` loads `src/test/resources/rename/base/rename/App.java` and
`src/test/resources/rename/base/rename/Marker.java`, loads
`src/test/resources/rename/records/rename/records/Records.java` for the releases that support
records, compiles the set with `ClassFileFixtures.compileDirectory`
for releases 8, 11, 17 and 21, jars it with `JarFixtures`, renames every class with
`Renamer.renamePackage("rename", "moved")` and asserts that `App.run()` returns exactly the same
string from the renamed program as from the original.

The program is built so that one output string covers everything a class-file format can spell, and
so that it names classes by simple name only — the string contains no binary name, which means a
package rename must not change what the program prints.

## Key Features

- **Inheritance and calls** - `App.Shape` (abstract, with `describe()`), `App.Circle` (implements
  `Named`), `App.Square` (overloads `area(double scale)`); the superclass call and the overridden
  method are both exercised.
- **Interface with a default method** - `App.Named` declares `name()` and the default `label()`.
- **Nested, inner, local and anonymous classes** - `App.Outer<T>` with its inner `Inner` and static
  nested `Nested`, `App.Sub extends Outer<String>` holding an `Outer<String>.Inner`, a local
  `Local` class and an anonymous `Object` inside `run()`.
- **Generics** - the generic class `App.Box<T>`, the generic method `App.of(T value)` and a
  `Box<? extends Number>` wildcard.
- **Lambdas and a method reference** - `App.Calc` with an anonymous implementation, a lambda and the
  method reference `App::square` (with `square(int a, int ignored)`).
- **Runtime-retained annotation** - `Marker` (`@Retention(RetentionPolicy.RUNTIME)`, targeting
  `TYPE`, `FIELD`, `METHOD`, `PARAMETER`) with `String value()`, `Class<?> type()` defaulting to
  `Object.class` and `int[] numbers()`, read at run time from the class, a field, a method and a
  parameter, including class literals of a class, of an array (`Circle[].class`) and of `void`.
- **Enum and exception** - `App.Color` (`RED`, `GREEN`, `valueOf`, `values`) and
  `App.Boom extends Exception`.
- **Array constants** - `Circle[].class`, `Color[][].class`, `int[][].class` and `new Circle[0]`.
- **Class looked up by a string constant** - `OWN_NAME = "rename.App"` is passed to
  `Class.forName`, so the lookup follows the renaming only when class strings are adapted.
- **String constant sharing a constant-pool entry with a type name** -
  `MARKER_AS_BINARY_NAME = "rename/Marker"` is compared at run time with
  `Marker.class.getName().replace('.', '/')`.
- **Records** - `src/test/resources/rename/records/rename/records/Records.java` declares `Point`, `Line` and the generic
  `Holder<T>` plus `feature()`, and `App.run()` reaches the class reflectively through
  `Class.forName("rename.records.Records")`, printing `"no records"` when the sources were not
  compiled.

## Related Documentation

### Technical Details
- [Fixture Corpus Design](../../design/test-fixtures/01-fixture-corpus.md) - how the base and records source roots are combined per release

### Source Files
- src/test/resources/rename/base/rename/App.java - the program renamed end-to-end, with `run()` producing the comparison string
- src/test/resources/rename/base/rename/Marker.java - the runtime-retained annotation read by the program
- src/test/resources/rename/records/rename/records/Records.java - the record declarations compiled for the releases that support them

### Related Functions
- [Match Fixture Application](./01-match-fixture-app.md) - the other compiled-at-test-time fixture program
- [R8 Mapping Sample](./02-mapping-sample.md) - the committed mapping text of the match tests

## Implementation Notes

`RenameProgramTest` fixes the resource root as `ROOT = "/rename/"` and keeps the two base sources and
the single record source in two name lists; the record source is added only when the release has
records, and the expected string ends with `App;record Point[x=1,
label=one] true true 4 2 one held Record` for those releases and `App;no records` otherwise. The
second test in the class checks the same program without the class-string adaptation option: the
reflective lookup fails and the constant that shares its constant-pool entry keeps its original text.
Because both layers live in the same `rename` package hierarchy, `renamePackage("rename", "moved")`
must cover the base classes and the record classes together.
