# Documentation System Design

The `docs` module is the documentation system of annotate4j-classfile-manipulator: the fixed
three-level layout of the `docs/` tree (hub, function documents, design documents), the two rule
files that govern how the map is updated, and the `DocumentationTest` suite that turns the
machine-checkable part of those rules into a build failure.

## Documents

- [Documentation System Design](./docs/01-documentation-system.md) — the three levels, the fixed docs-root layout, the rule files and the test that enforces the checkable rules
