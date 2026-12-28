# Match Manipulator Design

The match manipulation subsystem decides what an obfuscated class of the input is: a class of a known
library, a class of the application, a merged class explained by several sources, or nothing that can
be proven. The design splits the work into a base index over the known sources, a name-independent
fingerprint of every class on both sides, a multi-pass matcher that grows an anchor map of bound
original names, a contributor analysis for merged classes, a report with a fired-rule record per row,
and an evaluation against the mapping of the bench.

## Documents

- [Match Pipeline Design](./match-manipulator/01-match-pipeline.md) — the components of the package, the pass structure, the scoring and the design decisions behind them
