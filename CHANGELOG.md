# Changelog

All notable package and algorithm-source changes should be recorded here.

## Unreleased

- Added documentation for a fresh Android-friendly Java package.
- Documented the target `py-fsrs` v6.3.1 21-parameter snapshot.
- Added the pure Java engine API, immutable model classes, and generated conformance tests.
- Documented that the exact upstream commit still needs to be pinned before release.
- Scoped the package to FSRS memory maths rather than app review policy.
- Added migration guidance for FSRS-5-style engines.

## Release Checklist

Before the first published version:

- record the exact upstream commit SHA in `ALGORITHM.md`
- generate golden reference cases from that commit
- verify Java outputs against upstream
- verify Android compile/dex in a consumer app
- choose and add a project license
