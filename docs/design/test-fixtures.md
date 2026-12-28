# Test Fixtures Design

The `test-fixtures` module is a corpus of resource files: a Java sample application, a committed R8
mapping sample and the sources of a renaming program. Each piece of the corpus exists to make one
class of behaviour observable in the test suites that consume it, and each is consumed only through
the class path, so nothing here is compiled by the production build.

## Documents

- [Fixture Corpus Design](./test-fixtures/01-fixture-corpus.md) - what each fixture provides and which test scenarios it feeds
