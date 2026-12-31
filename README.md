# annotate4j-classfile-manipulator

The class file manipulation layer of annotate4j: a class space and jar writer, a
reference linker, a constant pool editor, a renaming mechanism and the `RenameSweep`
acceptance tool, built over the object model of `annotate4j-classfile`.

- **Artifact:** `io.github.esavin:annotate4j-classfile-manipulator:1.0` (Maven jar, Java 21)
- **Packages:** `annotate4j.classfile.manipulator.{space,link,pool,rename,worker,handler,match}`
- **Documentation map:** [docs/PROJECT.md](docs/PROJECT.md)

The model itself — one annotated object model for class file versions 48.0–69.0 and
preview, the byte-exact loader/dumper pair, the instruction layer, the 22-rule validator
and `ImageSweep` — lives in the sibling repository
[annotate4j-classfile](https://github.com/esavin/annotate4j-classfile). No Java package
is shared between the two jars.

## Packages and capabilities

- **`annotate4j.classfile.manipulator.space`** — the class space (`ClassSpace`,
  `ClassNode`, `ClassFileEntry`, `StoredEntry`) and the jar writer (`JarWriter`,
  `JarWriteReport`): loads jars (multi-release included), directories and single class
  files, and writes them back entry by entry, keeping untouched entries byte for byte
  and dropping invalidated signature files. See
  [Class Space and Jar Writing](docs/functions/space-manipulator/01-space-loading-and-sources.md).
- **`annotate4j.classfile.manipulator.link`** — the reference linker (`Linker`,
  `SiteTable`, `FileSites`, `Resolver`, `UsageIndex`, `LinkSnapshot`): finds every place
  a class or member name is written, resolves references by §5.4.3 of the JVM
  specification in every runtime view of a multi-release jar, and records the state of
  every reference. See [Reference Linker](docs/design/link-manipulator/01-linker-architecture.md).
- **`annotate4j.classfile.manipulator.pool`** — the constant pool editor (`PoolEditor`):
  changes or adds pool entries without moving an index or rewriting a byte of `code[]`,
  with an all-or-nothing undo log. See [Pool Editor](docs/functions/handler-pool-support/05-pool-editor.md).
- **`annotate4j.classfile.manipulator.rename`** — the renaming mechanism (`Renamer`,
  `EditPlan`, `Rehearsal`, `RenameOracles`): renames classes, packages, fields, methods,
  override/selection families and record components consistently over the whole set, or
  refuses with a coded report. See [Renaming](docs/functions/rename-manipulator/04-edit-plan-and-pool-rewriting.md).
- **`annotate4j.classfile.manipulator.handler`** — the command line tools: `RenameSweep`
  (the acceptance sweep over jars), `KnownMatch` (the known-class match, below) and the
  older `ClassHandler`, `JarHandler` and `StubGenerator`.
- **`annotate4j.classfile.manipulator.worker`** — the 15 `Worker` classes that print or
  extract signatures, flags, methods, opcodes and strings from the model (used by the
  older handlers).
- **`annotate4j.classfile.manipulator.match`** — the known-class match: `Fingerprinter`
  and `Fingerprint` (the structural facts and the local tokens of a class),
  `KnownIndex` (the known bases read without a `ClassSpace`), `PlatformNames`,
  `MatchIndexes`, `AnchorResolver`, `ClassRelations`, `Matcher` (the local and
  relational passes over `ContributorRules`), `MatchOptions`, `MatchReport`,
  `MatchProblem`, `MatchResult`, `MatchTruth`, `MatchEvaluation` and `MappingFile`
  (the reader of the R8 mapping format). See
  [Known-Class Match](docs/functions/match-manipulator/04-matching-passes.md).

## Dependencies and local build order

`annotate4j-classfile-manipulator` depends on two sibling repositories and, in test
scope, on the shared fixtures of the model:

1. [annotate4j-core](https://github.com/esavin/annotate4j-core)
   (`io.github.esavin:annotate4j-core:1.0`) — transitive through the model;
2. [annotate4j-classfile](https://github.com/esavin/annotate4j-classfile)
   (`io.github.esavin:annotate4j-classfile:1.0`) — compile scope;
3. `annotate4j-classfile-testkit` (`io.github.esavin:annotate4j-classfile-testkit:1.0`, built
   from `testkit/` of `annotate4j-classfile`) plus the seven test-scoped Maven Central
   corpus jars (`lucene-core 2.9.4`, `guava r07`, `jsr305 3.0.2`, `commons-lang3 3.4`,
   `kotlin-stdlib 1.0.7`, `jackson-core 2.18.3`, `snakeyaml 2.3`) — test scope.

None of these artifacts is published to a remote Maven repository yet. Check out the
three repositories as sibling directories and install them in this exact order (the
model jar must be installed without `test-compile` before `testkit`, because `testkit`
compiles against the model jar while the model's `test-compile` needs `testkit`):

```
# 1. in annotate4j-core
mvn -B install

# 2. in annotate4j-classfile
mvn -B compile jar:jar install:install

# 3. in annotate4j-classfile
mvn -f testkit/pom.xml -B install

# 4. in annotate4j-classfile-manipulator
mvn -B verify
```

Whenever you change `annotate4j-classfile`, reinstall its jar (steps 2–3) and re-run
`mvn -B verify` here so the manipulator is tested against the new model jar. The CI jobs
`verify`, `rename-sweep` and `known-match-r8` of `.github/workflows/build.yml` run this
same bootstrap.

## The class space and renaming

The renaming mechanism loads a set of class files — a jar (multi-release included), a
directory or a single `.class` file — into one **class space**, where every class sees
every other, renames a class, a package, a method, a field, an element of an annotation
or a component of a record with one request, consistently in every file of the set that
names it, and writes the jar back. No instruction byte is rewritten and no index moves:
the renaming edits the constant pool and the index fields of the loaded structures in
place or through entries added at the end of a pool, and a file the renaming did not
touch is written from its original bytes. The mechanism refuses a renaming it cannot
make consistent and says why: the report lists every problem with a code, a severity, a
message and an address in the format of the validator. An error blocks the application
of the whole set of requests, a warning does not; `apply()` is all or nothing.

```java
import annotate4j.classfile.manipulator.rename.RenameOptions;
import annotate4j.classfile.manipulator.rename.RenameReport;
import annotate4j.classfile.manipulator.rename.Renamer;
import annotate4j.classfile.manipulator.space.ClassSpace;

import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;

public class RenameSpaceExample {

    public static String greet() {
        return "hello";
    }

    public static void main(String[] args) throws Exception {
        // a directory with one class file: the class file of this example
        Path work = Files.createTempDirectory("rename-space-example");
        Path classes = Files.createDirectories(work.resolve("classes"));
        try (InputStream in = RenameSpaceExample.class.getResourceAsStream("RenameSpaceExample.class")) {
            Files.write(classes.resolve("RenameSpaceExample.class"), in.readAllBytes());
        }

        ClassSpace space = ClassSpace.load(classes);
        Renamer renamer = new Renamer(space, RenameOptions.defaults());
        renamer.renameClass("RenameSpaceExample", "moved/Renamed");          // a class, into another package
        renamer.renameMethod("RenameSpaceExample", "greet", "()Ljava/lang/String;", "hello2");
        RenameReport report = renamer.check();                               // changes nothing
        if (report.hasErrors()) {
            throw new AssertionError("the renaming is refused: " + report.problems());
        }
        report = renamer.apply();                                            // all of it or nothing
        Path jar = work.resolve("out.jar");
        space.write(jar);

        // the renamed class with the renamed method is loaded from the jar, and from nowhere else
        URL[] urls = {jar.toUri().toURL()};
        try (URLClassLoader loader = new URLClassLoader(urls, ClassLoader.getPlatformClassLoader())) {
            Class<?> renamed = Class.forName("moved.Renamed", true, loader);
            String greeted = (String) renamed.getMethod("hello2").invoke(null);
            System.out.println(renamed.getName() + ".hello2() says " + greeted + "; "
                    + report.renames().size() + " renamings applied");
        }
    }
}
```

A non-private instance method is renamed with its **family**: every method that
overrides it or that it overrides (§5.4.5), every method a virtual invocation of the
space selects for it (§5.4.6), and the members of its candidate sets — the relations of
the specification are relations of one name, so the family is renamed with one name. A
`private` or `static` member is one declaration; a member of a multi-release class whose
files declare it identically is one logical member renamed in every file, and a request
may address one physical file of it (the `ClassFileEntry` overloads of `renameMethod`
and `renameField`) when the versions diverge. The requests of a set are resolved against
one snapshot of the space and do not cascade: a name that is taken stays taken, chains
and cycles are refused, and the plan of the set is built and checked before the first
byte changes. Before it changes anything, the plan is **rehearsed** on copies: the final
state is linked and compared with the state the renaming expects, in **every runtime
view** of a multi-release jar — an untouched reference resolves to the same declaration,
a renamed one to the expected renamed declaration, a virtual invocation selects the same
method for every runtime class — and any other outcome refuses the request
(`E-RESOLUTION-CHANGED`, `E-AMBIGUOUS-RESOLUTION`, `E-SELECTION-CHANGED`).

The jar write promises what the writer writes and nothing more: an entry the renaming
did not touch keeps its path, its order, its unpacked content, its time and its comment
(it is written from the original bytes); a class file the renaming changed keeps its
path unless the class itself was renamed, and a class file is dumped into its own buffer
first, so a failed dump leaves no partial entry. Signature files (`META-INF/*.SF`,
`*.RSA`, `*.DSA`, `*.EC`) are not carried into a jar whose class files changed, with
`W-SIGNATURES-REMOVED`: a signed jar with different content is not a sound signed jar.

**What a renaming does not keep, and says so.** Nothing outside the class files is
rewritten. A string constant that spells an old class name is data the format does not
interpret: it stays, with `W-STRING-OLD-NAME`, unless `adaptClassStrings(true)` adapts
the ordinary string constants — the name an enumeration gives its constant, the list of
component names a record's bootstrap reads, and the string values of annotations are
never adapted. The bytes of an attribute the specification does not define are opaque
and are never rewritten (`W-OPAQUE-ATTRIBUTE`); a custom attribute of a changed file may
keep anything inside it, and no guarantee is made about its contents. A native method is
bound by the binary name of its class, a serialized stream and a `META-INF/services`
file name their classes and fields, the manifest names its main class, `@kotlin.Metadata`
and `.kotlin_module` name the classes of a Kotlin module, the headers of OSGi and any
other resource may name a class by a literal — all of it is reported with the codes of
[Renaming](docs/functions/rename-manipulator.md) and none of it is rewritten. A lookup by name
at run time — `Class.forName`, reflection, the launcher — finds what it looks for only
under the new name. The package directives of a module descriptor (`exports`, `opens`,
`ModulePackages`) are not rewritten (`W-MODULE-DESCRIPTOR`; the class references of a
descriptor — `uses`, `provides`, `ModuleMainClass` — are), and running from a module
path is outside the guarantees of the first version. A constant of an enumeration is not
renamed in this version (`E-RESERVED-NAME`): the name `Enum.name()` returns is spelled
again in the initializer of the class. The accessor of a record component that belongs
to an override or selection family is refused (`E-RECORD-COMPONENT-FAMILY`); the
coordinated renaming is not of the first version. A class outside the space that
inherits a renamed member, or that a renamed class inherits from, is not rewritten and
is not known: what the provider of external declarations cannot read is
`W-EXTERNAL-UNKNOWN`, and what a descendant of the space does after the renaming is not
guaranteed by a green class-loading test.

## Running RenameSweep

`annotate4j.classfile.manipulator.handler.RenameSweep` is the command line acceptance
tool. Its `roundtrip` mode loads every jar of a source into a `ClassSpace`, writes it
back and compares the entries; its `classes`, `members` and `families` modes rename every
jar and ask the oracles of the renaming of the jar written (the validator against its
baseline, the bytes, the stale types, the references inside the jar, the expected state
of the references, the classes the virtual machine cannot initialize). Every mode ends
with `RESULT: OK` or `RESULT: FAILURES=<n>`; the exit code is 0 (sound run), 1 (failures)
or 2 (a bad command line). What a renaming refuses is diagnosed with its code and left as
it is, so the counters add up: `candidates = renamed + diagnosed rejected`.

Because `target/classes` holds only `annotate4j.classfile.manipulator.*`, the classpath
must include both `annotate4j-core-1.0.0.jar` and `annotate4j-classfile-1.0.0.jar` (from the
local Maven repository, or `target/classes` of the model checkout):

```
java -Xss16m -Xmx4g -cp target/classes:<core.jar>:<classfile.jar> annotate4j.classfile.manipulator.handler.RenameSweep roundtrip [--save-failures <dir>] [--expect-jars <n>] <source>
java -Xss16m -Xmx4g -cp target/classes:<core.jar>:<classfile.jar> annotate4j.classfile.manipulator.handler.RenameSweep classes --adapt-strings --expect-jars 7 <directory-of-jars>
java -Xss16m -Xmx4g -cp target/classes:<core.jar>:<classfile.jar> annotate4j.classfile.manipulator.handler.RenameSweep members --adapt-strings --expect-jars 7 <directory-of-jars>
java -Xss16m -Xmx4g -cp target/classes:<core.jar>:<classfile.jar> annotate4j.classfile.manipulator.handler.RenameSweep families --adapt-strings --expect-jars 7 <directory-of-jars>
```

`<source>` is a `.jar` or `.zip` file, or a directory searched recursively for `*.jar`;
the sweep is single threaded and needs `-Xss16m`. The CI job `rename-sweep` of
`.github/workflows/build.yml` runs on JDK 25 (with JDK 17 for the 51.0 corpus sources):
it collects the seven corpus jars with `dependency:copy-dependencies`, runs
`classes`, `members` and `families` with `--adapt-strings --expect-jars 7`, checks that
`src/main/java` imports no `java.lang.classfile`, and then runs the `jdk24-differential`
profile over the renamed outputs. See
[Rename Sweep](docs/functions/handler-pool-support/04-rename-sweep.md).

## Recognizing the classes of an obfuscated jar

`annotate4j.classfile.manipulator.handler.KnownMatch` matches the classes of an
obfuscated jar against a base of known libraries and application classes, and — with
the apply flags of the stage 5 — restores what the match proved: `--rename <out.jar>`
writes the jar with the proved names applied, `--mapping-out <file>` writes the mapping
of the applied class renames in the R8/ProGuard direction `restored -> obfuscated:`,
and `--split <directory>` writes the two parts `library.jar` and `rest.jar`, split by
the executable verdicts of the run (the LIBRARY classes in the library part, everything
else — the resources included — in the rest part). The run prints a summary that ends
with `RESULT: OK` and writes an eight-column report TSV, one row per class of the
input; the example builds a small library and a stand-in "obfuscated" input (the same
class compiled under another package), runs the full pipeline in a temporary directory
and checks what the run proved:

```java
import annotate4j.classfile.ClassFileFixtures;
import annotate4j.classfile.JarFixtures;
import annotate4j.classfile.manipulator.handler.KnownMatch;
import annotate4j.classfile.manipulator.match.MappingFile;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipFile;

public class KnownMatchExample {

    public static void main(String[] args) throws Exception {
        Path work = Files.createTempDirectory("known-match-example");
        // the small library the run knows: the class the match can prove, the fillers
        // that keep the shared tokens rare, one more donor beside them
        Map<String, String> lib = new LinkedHashMap<>();
        lib.put("lib/greeter/Greeter.java", source(GREETER));
        for (int i = 1; i <= 24; i++) {
            lib.put("lib/fill/F" + i + ".java", source(FILLER.formatted(i, i)));
        }
        lib.put("lib/rc/RcOne.java", source(RC_ONE));
        Path base = JarFixtures.jar()
                .addAll(JarFixtures.classFiles(ClassFileFixtures.compileDirectory(lib, "--release", "8")))
                .write(work.resolve("lib-base.jar"));

        // the input: the same classes compiled under another package — the stand-in for
        // an obfuscated build — jarred with one resource that is no class file
        Map<String, String> input = new LinkedHashMap<>();
        input.put("a/Greeter.java", source(GREETER, "lib.greeter", "a"));
        input.put("a/Base.java", source(BASE));
        input.put("a/RcLike.java", source(RC_LIKE));
        input.put("a/Stranger.java", source(STRANGER));
        Path inputJar = JarFixtures.jar()
                .addAll(JarFixtures.classFiles(ClassFileFixtures.compileDirectory(input, "--release", "8")))
                .add(JarFixtures.file("META-INF/README.txt", "not a class file".getBytes(StandardCharsets.UTF_8)))
                .write(work.resolve("input.jar"));

        // the run: match, apply the proved name, write the mapping, split the jar
        Path report = work.resolve("match-report.tsv");
        Path restored = work.resolve("restored.jar");
        Path split = Files.createDirectories(work.resolve("split"));
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        int exit = new KnownMatch().run(new String[]{
                "--known", base.toString(), "--report", report.toString(),
                "--rename", restored.toString(),
                "--mapping-out", work.resolve("mapping.txt").toString(),
                "--split", split.toString(), inputJar.toString()},
                new java.io.PrintStream(sink, true, StandardCharsets.UTF_8));
        String summary = sink.toString(StandardCharsets.UTF_8);
        if (exit != 0 || !summary.contains("RESULT: OK")) {
            throw new AssertionError("the run must be green: " + summary);
        }
        // the report proves the name of the input class: one full row with the restored name
        boolean proved = Files.readAllLines(report, StandardCharsets.UTF_8).stream()
                .anyMatch(line -> line.startsWith("a/Greeter\tLIBRARY\tfull\tlib/greeter/Greeter\t"));
        if (!proved) {
            throw new AssertionError("the match must prove a.Greeter is lib.greeter.Greeter: " + summary);
        }
        // the written jar holds the class under the restored name and under no other
        try (ZipFile jar = new ZipFile(restored.toFile())) {
            if (jar.getEntry("lib/greeter/Greeter.class") == null
                    || jar.getEntry("a/Greeter.class") != null) {
                throw new AssertionError("the restored jar must hold the class under its proved name");
            }
        }
        // the mapping file, read back by the independent consumer, links the pair: the
        // parse keys every class by the obfuscated side of its line — the direction of
        // the format — so the restored name is found among the originals of a.Greeter
        MappingFile mapping = MappingFile.parse(work.resolve("mapping.txt"));
        if (!mapping.originals("a/Greeter").contains("lib/greeter/Greeter")) {
            throw new AssertionError("the mapping must link a.Greeter to lib.greeter.Greeter");
        }
        // the split: the LIBRARY verdict class in library.jar, the resources in rest.jar
        try (ZipFile library = new ZipFile(split.resolve("library.jar").toFile());
             ZipFile rest = new ZipFile(split.resolve("rest.jar").toFile())) {
            if (library.getEntry("lib/greeter/Greeter.class") == null) {
                throw new AssertionError("the library part must hold the LIBRARY verdict class");
            }
            if (rest.getEntry("META-INF/README.txt") == null) {
                throw new AssertionError("the rest part must hold the resources");
            }
        }
        System.out.println("KnownMatchExample: a.Greeter restored to lib.greeter.Greeter;"
                + " the jar, the mapping and the split are in " + work);
    }

    /**
     * Spells a fixture source: the word {@code @class@} stands for the keyword of the
     * declarations, so the fenced block holds exactly one {@code public class} — this
     * example itself, the one the documentation test compiles.
     */
    private static String source(String template, String... replacements) {
        String out = template.replace("@class@", "class");
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            out = out.replace(replacements[i], replacements[i + 1]);
        }
        return out;
    }

    private static final String GREETER = """
            package lib.greeter;

            public @class@ Greeter {
                public String hello() {
                    return "greeter-hello";
                }

                public String bye() {
                    return "greeter-bye";
                }
            }
            """;

    private static final String FILLER = """
            package lib.fill;

            public @class@ F%d {
                public String t() {
                    return "fill-%d";
                }
            }
            """;

    private static final String RC_ONE = """
            package lib.rc;

            public @class@ RcOne {
                public String t() {
                    return "rc-one";
                }
            }
            """;

    private static final String BASE = """
            package a;

            public @class@ Base {
            }
            """;

    private static final String RC_LIKE = """
            package a;

            public @class@ RcLike {
                public String one() {
                    return "rc-one";
                }

                public String two() {
                    return "rc-two";
                }
            }
            """;

    private static final String STRANGER = """
            package a;

            public @class@ Stranger {
                public int mark() {
                    return "str-one".length();
                }
            }
            """;
}
```

The example is compiled and executed by the `DocumentationTest` of the repository, so
it stays a runnable contract of the apply flags. The thresholds behind the verdict —
which rows carry a name, what `full` means, what the wave adds — are documented in
[Known-Class Match](docs/functions/match-manipulator/04-matching-passes.md).

The fixtures behind the matcher are R8-obfuscated: the profile `r8-fixtures` of
`pom.xml` obfuscates built fixture sources with the pinned R8
(`com.android.tools:r8:9.6.0-alpha09`, resolved from `https://maven.google.com` — the
first run downloads it, and a prefetch into the local repository makes later runs
offline; `-Dr8.version=` switches to the second pinned version) and adds the test tree
`src/test/java-r8`. The CI job `known-match-r8` of `.github/workflows/build.yml` runs
the ordinary suite together with that profile behind the two package-boundary guards on
every push and pull request. The bench dataset, the truth model and the measured
shares of the matcher are described in
[Known-Class Match — Bench, Truth and Evaluation](docs/design/match-manipulator/01-match-pipeline.md).

## Building and testing

After the four-step install order above, `mvn -B verify` runs the manipulator test
suite (the space, linker, pool editor, renaming and `RenameSweep` suites, the match
tests of the known-class match, the corpus manipulation tests over
`annotate4j-classfile-testkit`, and `DocumentationTest`)
with the test classes running concurrently (surefire `parallel=classes`, 4 threads —
`threadCount=4` in `pom.xml`). A JDK 17 next to the default one provides `--release 7`
(51.0), and JDK 25 compiles `--release 22` … `25` and the preview sources.

On a JDK 24 or newer the optional profile `jdk24-differential` adds
`JdkClassFileDifferentialTest` (`src/test/java-jdk24`), which renames every corpus source
in the three modes (`classes`, `members`, `families`) and compares every written file
with the reading of `java.lang.classfile`:

```
mvn test -Djdk24-differential -Dtest=JdkClassFileDifferentialTest
```

Run the next normal build with `clean` afterwards so release-24 test classes do not
linger in `target/test-classes`. The optional profiles `r8-fixtures` and `dex2jar` add
the R8 fixture suite of the known-class match (`mvn -B verify -Pr8-fixtures`; the
prefetch of the pinned R8 for offline runs is described in the comment of `pom.xml`).

## Documentation

The project documentation map lives in [docs/PROJECT.md](docs/PROJECT.md):

- [Class Space and Jar Writing](docs/functions/space-manipulator/01-space-loading-and-sources.md) — load jars, directories and class files into one space and write them back
- [Rename Sweep](docs/functions/handler-pool-support/04-rename-sweep.md) — the command line acceptance run over jars
- [Renaming](docs/functions/rename-manipulator.md) — classes, packages, members, families and record components, with the report codes and limits
- [Known-Class Match](docs/functions/match-manipulator/04-matching-passes.md) — the `KnownMatch` command line: the known bases, the report TSV, the `RESULT:` summary and the apply flags
- Technical design documents — in [docs/design/](docs/design/match-manipulator.md): [Test Corpus](docs/design/test-corpus.md), [Class Space and Jar Writer](docs/design/space-manipulator/01-space-architecture.md), [Reference Linker](docs/design/link-manipulator/01-linker-architecture.md), [Pool Editor](docs/design/handler-pool-support.md), [Renaming](docs/design/rename-manipulator.md) and [Known-Class Match — Truth and Evaluation](docs/design/match-manipulator/01-match-pipeline.md)

The documentation is maintained together with the code: if your change adds or alters a
capability, update the docs in the same commit — see
[docs/update-documents.md](docs/update-documents.md) and
[docs/project-conventions.md](docs/project-conventions.md).
