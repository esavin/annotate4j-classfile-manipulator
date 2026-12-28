# Variant Test Source Sets Design

This module documents the design of the two optional variant test source sets of the
project: the R8 source root whose tests obfuscate the fixture application with a pinned R8
and assert what the match pipeline recovers from it, and the JDK 24 source root whose test
compares the project's class file reading with `java.lang.classfile`. The design doc
describes how the Maven profiles gate those roots, how the fixtures are generated, and why
the measured numbers are pinned rather than thresholded.

## Documents

- [Variant Test Harness Design](./test-r8-jdk24/01-variant-test-harness.md) - profile gating, fixture generation and the differential reading
