# Handler and Pool Support Design

The design of the handler and pool-support module: the two mechanisms the module is built around are
the reversible pool edit and the staged publication of a derived jar. Both make a change observable
only once it is known to be safe — an edit that fails rolls the whole model back, and a jar is
published only when a post-check of the staged file stays green.

## Documents

- [Transactional Edits and Staged Publication](./handler-pool-support/01-transactional-edits-and-staged-publication.md) — the edit log, the role bookkeeping, the settler, the staging write and the failure classification

Function overview: [Handler and Pool Support](../functions/handler-pool-support.md)
