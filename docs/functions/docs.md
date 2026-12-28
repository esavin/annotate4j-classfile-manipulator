# Project Documentation

The `docs` tree is the project's own documentation map: a fixed-layout, three-level set of markdown
files under `docs/` that describes the capabilities and the architecture of the class-file
manipulator and is maintained together with the code. It consists of a navigation hub
(`docs/README.md`), the maintenance methodology (`docs/update-documents.md`), the project-specific
rules (`docs/project-conventions.md`), a `docs/functions/` directory of capability documents and a
`docs/design/` directory of technical design documents. The checkable rules of the map are asserted
by `DocumentationTest`, so a commit whose docs break the layout, the links, the cited paths or the
runnable Java examples fails the build.

## Documents

- [Documentation Hub and Map](./docs/01-documentation-hub-and-map.md) — `docs/README.md`: the module map, the Java package map, the entry points and the navigation sections of the map
- [Documentation Maintenance Rules and Conventions](./docs/02-maintenance-rules-and-conventions.md) — `docs/update-documents.md` and `docs/project-conventions.md`: when a change requires a doc update, the templates, the quality checklist, the path style and the area tags
- [Documentation Verification](./docs/03-documentation-verification.md) — `DocumentationTest`: the layout, naming, link, path, navigation and runnable-example checks of the docs tree
- [Documented Capabilities and Designs](./docs/04-documented-capabilities-and-designs.md) — the capability documents of `docs/functions/` and the technical design documents of `docs/design/`

Design overview: [Documentation System Design](../design/docs.md)
