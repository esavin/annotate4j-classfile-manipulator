# R8 and JDK 24 Compatibility Tests

These two variant test source sets validate the manipulator against class files it did not
write itself. The R8 source root compiles and obfuscates a small fixture application with a
pinned R8 inside the test JVM and then checks what the known-class match pipeline, the
fingerprinter and the renamer recover from the result — the emitted mapping of the same run
being the truth the assertions are evaluated against. The JDK 24 source root renames the
test corpus and reads the written class files twice, once with the project's own model and
once with `java.lang.classfile`, reporting every disagreement between the two readings.
Neither root belongs to the default build: both are added as test sources by Maven profiles
that also supply what they need.

## Documents

- [R8 Fixture Generation](./test-r8-jdk24/01-r8-fixture-generation.md) - the obfuscated fixture generator, its three profiles and the DEX to jar pipeline
- [Known-Match Acceptance Runs](./test-r8-jdk24/02-known-match-acceptance.md) - end-to-end match, apply and split runs on the R8 fixtures
- [Fingerprint Survival Measurement](./test-r8-jdk24/03-fingerprint-survival.md) - what survives of a class fingerprint under obfuscation
- [Naming-Order Fixture Runner](./test-r8-jdk24/04-naming-order-fixtures.md) - the synthetic source set and the naming-order metrics of the mapping
- [JDK 24 Differential Reading](./test-r8-jdk24/05-jdk24-differential.md) - the model against `java.lang.classfile` on the renamed corpus

Design overview: [Variant Test Source Sets Design](../design/test-r8-jdk24.md)
