# Worker Pipeline Design

The worker package is a thin layer of `Worker` implementations over the loaded class-file model: the
renderers return identity maps of model objects to text (member declarations, access flags, class
names, interfaces, annotations, disassembled bytecode), the transforming workers collect stub source
for a package prefix or rebuild a one-method class file, and the diagnostic workers print to standard
output. The design overview describes how these families share the `annotate4j.core.worker` contracts,
how the identity-keyed results are shaped, and where the workers make heuristic or fixed-position
choices.

## Documents

- [Worker Pipeline Design](./worker-pipeline/01-worker-pipeline.md) — the renderer, transforming and diagnostic worker families, their contracts and their consumers
