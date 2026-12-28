# Link Manipulator Design

The link manipulation subsystem answers questions about the references of a class space without
changing it. Its layers run from the classification of the index fields of the class-file model,
through the walk that turns a loaded file into reference sites, through resolution and virtual
selection in a runtime view of a multi-release layout, up to the usage index and the comparable
snapshot of a whole space. The design documents describe those layers and the invariants that hold
them together.

## Documents

- [Linker Architecture](./link-manipulator/01-linker-architecture.md) — the layer stack, the caches of `Linker`, and the invariants on ordering and self-checks
