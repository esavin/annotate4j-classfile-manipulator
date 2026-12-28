# Rename Manipulator

The rename manipulation subsystem turns a set of rename requests made against a `ClassSpace` into a
consistent rewriting of the class files of that space. Its entry point is `Renamer`: the caller requests
that a class, a package, a method, a field or a record component be renamed, then asks for a `RenameReport`
from `check()` (nothing changes) and from `apply()` (everything or nothing). Before the first byte of any
model changes, the subsystem resolves the requests into final class and member names (`Requests`,
`Members`), builds an `EditPlan` of every text and site it would rewrite, checks what a renaming could
break — package moves (`PackageChange`), outside references (`ResourceWarnings`, `LookedUpByName`), the
expected state of every reference (`Rehearsal`) — and only then performs the planned redirections of the
constant pools through `PoolEditor`, taking every change back if one file fails. `RenameOracles` carries the
independent checks of a finished renaming that the corpus tests and the command-line sweep share.

## Documents

- [Renamer API](./rename-manipulator/01-renamer-api.md) — the `Renamer` facade, its request methods, `check()`, `apply()` and their all-or-nothing semantics
- [Request Resolution and Reports](./rename-manipulator/02-request-resolution-and-reports.md) — `Request` records, `Requests`, `ClassRenames`, `BinaryNames`, `RenameReport`, `RenameProblem`, `RenameChange`, `RenameOptions`
- [Member Renaming and Families](./rename-manipulator/03-member-renaming-and-families.md) — `Members`, `Families`, `MemberRenames`, `Lambdas`: override and selection closures, reserved names, record components, lambda call sites
- [Edit Plan and Constant Pool Rewriting](./rename-manipulator/04-edit-plan-and-pool-rewriting.md) — `EditPlan`, `FilePlan`, `VirtualPool`, `Texts`, `StringConstants`: in-place text change, redirection, pool growth, string adaptation
- [Package Change Checks](./rename-manipulator/05-package-change-checks.md) — `PackageChange` and `Hierarchy`: access, nests, sealed classes and default-access overriding across a move
- [Resource and External Warnings](./rename-manipulator/06-resource-and-external-warnings.md) — `ResourceWarnings`, `LookedUpByName`: service files, manifests, resources, module descriptors, serialized classes
- [Final State Oracles](./rename-manipulator/07-final-state-oracles.md) — `Rehearsal` and `RenameOracles`: the rehearsed final state and the independent checks of a written result

Design overview: [Rename Manipulator Design](../design/rename-manipulator.md)
