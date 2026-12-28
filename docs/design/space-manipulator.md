# Space Manipulator Design

The space package is the in-memory representation of a set of class-file sources as one class space: a set of
logical nodes (`ClassNode`) with their physical files (`ClassFileEntry`) and every other entry of a source
(`StoredEntry`), owned by a `ClassSpace` that reads sources all-or-nothing, tracks model changes with a
version stamp, and writes the entries back out as a jar. Its design counterpart covers the layering of node,
file and resource, the ownership contract of the models and the shape of the two jar writers.

## Documents

- [Space Architecture](./space-manipulator/01-space-architecture.md) — components, the ownership and stamp contract, and the writer design decisions
