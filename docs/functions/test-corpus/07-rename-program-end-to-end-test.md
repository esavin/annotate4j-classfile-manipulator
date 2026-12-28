# Rename Program End-to-End Test Function

## Description

`RenameProgramTest` proves a renaming on running code rather than on bytes: a program that spells
what the class file format has is compiled when the test runs, its output string is recorded,
every class of the program is renamed into another package, and the renamed program must return
the very same string from its own class loader. The test also shows what the option
`adaptClassStrings(true)` is for.

## Key Features

- **Compiled for four releases.** A `@DataProvider(name = "releases")` yields the releases 8, 11,
  17 and 21; the sources are compiled with
  `ClassFileFixtures.compileDirectory(sources, "--release", Integer.toString(release))`. The base
  sources are the two files of the `base` set (`App.java` and `Marker.java`, see the source files below);
  from release 17 on, `hasRecords(release)` adds the `records` set. The resources are read from
  the class path under the root `/rename/`, the set name between the root and the file path.
- **The program spells the language.** Inheritance and a call through the superclass, an
  interface with a default method, nested, inner, local and anonymous classes, generics with a
  generic method and a wildcard, a lambda and a method reference, an annotation read at run time
  with the class literals of a class, of an array and of `void`, an enumeration, an exception,
  array constants, a class looked up by its name from a string constant, and a string constant
  that shares its entry of the constant pool with the name of a class — plus records from release
  17 on.
- **The renamed program says the same.** The classes are packed into a jar with
  `JarFixtures.jar().addAll(JarFixtures.classFiles(classes))`, loaded as a `ClassSpace`, and
  renamed with `new Renamer(space, RenameOptions.defaults().adaptClassStrings(true))` and
  `renamePackage("rename", "moved")`. After `apply()` every class of the program is renamed (a
  `RenameChange.CLASS` per class file), `space.node("rename/App")` is null and
  `space.node("moved/App")` is not; the written jar is run and must return the string the
  original returned — `Assert.assertEquals(after, before)`.
- **Without the option the lookups fail and the shared entry keeps its text.** The second test
  renames the same program with `RenameOptions.defaults()`: the report has no errors, it reports
  the two constants that name a class with the code `W-STRING-OLD-NAME`, and the renamed program
  prints `no own class` where it finds no class by name, while the constant that shares its
  entry with the name of the class keeps a text without that name.

## Related Documentation

### Technical Details
- [Corpus Harness Design](../../design/test-corpus/01-corpus-harness-design.md) - the corpus package's fixtures used by this test
- [Class Renaming Corpus Test](./04-class-renaming-corpus-test.md) - the same renaming checked on bytes and oracles

### Source Files
- src/test/java/annotate4j/classfile/tests/rename/RenameProgramTest.java - the compiled program run before and after the renaming
- src/test/resources/rename/base/rename/App.java - the program that spells the class file format
- src/test/resources/rename/base/rename/Marker.java - the annotation type the program reads at run time
- src/test/resources/rename/records/rename/records/Records.java - the records of the program, compiled from release 17

### Related Functions
- [Rename Manipulator](../rename-manipulator.md) - `Renamer`, `RenameOptions` and `RenameReport` under test

## Implementation Notes

The class is annotated `@Test(groups = "focused")`, so the corpus tests that depend on the
`focused` group wait for it. `run(Path root, String className)` opens a `URLClassLoader` over a
directory or a jar with `ClassLoader.getPlatformClassLoader()` as its parent — the test class
path, where the original classes lie, never answers — and invokes the static `run()` of the
class by reflection, wrapping an `InvocationTargetException` into an `AssertionError`. The space
is always loaded inside `try (LoaderWarnings ignored = LoaderWarnings.silence())`. The name of
the renamed entry point is derived from the renamed package: the program is run as `rename/App`
before and as `moved.App` after.
