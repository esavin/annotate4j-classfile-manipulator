# Rename and Link Manipulator Tests

The TestNG suites of the link manipulator and the rename manipulator, living in
`src/test/java/annotate4j/classfile/manipulator/link` and
`src/test/java/annotate4j/classfile/manipulator/rename`. Every test class is annotated
`@Test(groups = "focused")` and compiles its own fixture with `ClassFileFixtures`, packs it into a
jar with `JarFixtures` and loads it as a `ClassSpace`, so the assertions rest on real class files
and never on the machine's class path or on a shared dataset. The link tests pin the read-only side
of the pipeline — the site table of the model, the reference sites of one file, the roles of the
constant pool, member resolution and selection, the runtime views of a multi-release layout, the
usage index and the link snapshot, and the external declaration providers. The rename tests pin the
writing side — the frame of a `Renamer` and its `EditPlan`, the application of class, member,
record, annotation and package renames, the name rules and warnings, the package-change checks, the
rehearsal of the final state and the independent oracles over a written jar. Helper classes beside
the tests (`RenameFixtures`, `FixedExternals`, `AndroidFixtures`) build the spaces, the deterministic
external providers and the synthetic platform jars the suites share.

## Documents

- [Linker Sites and Roles Tests](./test-rename-link/01-linker-sites-and-roles-tests.md) — `SiteTable`, the reference sites of a file and the roles of the constant-pool entries
- [Resolution and Runtime View Tests](./test-rename-link/02-resolution-and-runtime-view-tests.md) — JVM member lookup, virtual selection, the multi-release views and logical members
- [Usage Index and Snapshot Tests](./test-rename-link/03-usage-index-and-snapshot-tests.md) — mentions, uses and the comparable link snapshot
- [External Declaration Provider Tests](./test-rename-link/04-external-declaration-provider-tests.md) — the platform, deterministic and composite providers and the fixtures they use
- [Renamer and Edit Plan Tests](./test-rename-link/05-renamer-and-edit-plan-tests.md) — the request frame, the all-or-nothing application and the planned pool rewrites
- [Class, Member and Package Rename Tests](./test-rename-link/06-class-member-and-package-rename-tests.md) — the application of renames to classes, members, records, annotations and packages
- [Name Rules, Warnings and Package Change Tests](./test-rename-link/07-name-rules-warnings-and-package-change-tests.md) — name validation, string adaptation, resource warnings and the access checks of a move
- [Oracle and Rehearsal Tests](./test-rename-link/08-oracle-and-rehearsal-tests.md) — the rehearsed final state and the independent oracles over a written jar

Design overview: [Rename and Link Tests Design](../design/test-rename-link.md)
