# Changelog

All notable package and algorithm-source changes should be recorded here.

## Unreleased

- Synchronized the standalone engine and tests with Kani's in-repository
  `:fsrs-java` module.
- Restored source and binary compatibility for the legacy
  `FsrsParameters.LATEST_DEFAULT_VALUES` field.
- Kept `FsrsEngine.nextDifficulty(...)` compatible with existing interface
  implementations by providing a default method.
- Documented that Kani CI must use the vendored in-repository module or a
  published artifact, not a sibling checkout path.
- Added documentation for a fresh Android-friendly Java package.
- Documented the target `py-fsrs` v6.3.1 21-parameter snapshot.
- Added the pure Java engine API, immutable model classes, and generated conformance tests.
- Pinned the upstream `py-fsrs` `v6.3.1` tag commit and `fsrs/scheduler.py` blob.
- Added a `py-fsrs` comparison tool for the generated reference fixture.
- Scoped the package to FSRS memory maths rather than app review policy.
- Added migration guidance for FSRS-5-style engines.

## Release Checklist

Before the first published version:

- verify Java outputs against upstream
- verify Android compile/dex in a consumer app
- choose and add a project license
