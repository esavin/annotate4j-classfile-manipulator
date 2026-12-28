# Link Manipulator

The link manipulation subsystem builds a read-only model of the references inside a class space:
where every constant-pool index is stored in a loaded class file, what each of those indexes
addresses, what every symbolic member reference means in every runtime view of a multi-release
layout, and what every virtual invocation would select on every run-time class. Its entry point is
`Linker`, which is constructed over a `ClassSpace` (from the space module) and answers questions about
sites, resolutions, selections, mentions, uses and snapshots without changing any model. The
subsystem also classifies the index fields of the class-file model through `SiteTable`, reads classes
outside the space through the `ExternalDeclarationProvider` family, and expresses the state of a whole
space as a `LinkSnapshot` that a renaming can map forward and compare against a freshly built linker.

## Documents

- [Linker Reference Graph](./link-manipulator/01-linker-reference-graph.md) — the `Linker` facade: files, views, supertypes, problems, snapshot access
- [Reference Site Discovery](./link-manipulator/02-reference-site-discovery.md) — `SiteTable`, `InstanceWalker`, `FileSites`, `ReferenceSite` and `SiteKind`
- [Member Resolution and Selection](./link-manipulator/03-resolution-and-selection.md) — JVM lookup, virtual dispatch and the override rule in a runtime view
- [External Declaration Providers](./link-manipulator/04-external-declaration-providers.md) — reading classes outside the space, from the platform, a platform jar or a composite
- [Usage Index and Link Snapshots](./link-manipulator/05-usage-index-and-snapshots.md) — mentions, uses, and the comparable state of a whole space
- [Member Identity and Multi-Release Consistency](./link-manipulator/06-member-identity-and-multirelease.md) — logical and physical member keys, declarations and divergence

Design overview: [Link Manipulator Design](../design/link-manipulator.md)
