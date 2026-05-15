# fsrs-java

Small Java package for current 21-parameter FSRS memory maths.

This repository is intended to be a pure Java, Android-friendly FSRS engine:

- no JNI or native runtime dependency
- no Python or Rust runtime dependency
- deterministic interval calculation by default
- caller-owned app policy, review selection, and card workflow
- custom parameter arrays for trained FSRS parameters

This package implements FSRS memory maths. It does not decide your app's review-selection policy. Applications with multiple prompt types, remediation queues, or sibling suppression should keep that logic outside FSRS and call this package only for memory-state and interval calculations.

## Algorithm Snapshot

The target source is the `py-fsrs` v6.3.1 21-parameter scheduler snapshot described in [ALGORITHM.md](ALGORITHM.md).

Important honesty note: the latest release was checked on 2026-05-15, but the docs do not yet pin an upstream commit SHA. Before publishing code, record the exact upstream commit used for reference generation and regenerate reference cases from that commit.

## Planned API Shape

The core package should expose a small engine API:

```java
FsrsParameters parameters = FsrsParameters.latestDefault();
FsrsEngine engine = FsrsEngine.create(parameters);

FsrsMemoryState previous = new FsrsMemoryState(5.0, 6.0);
FsrsReviewOutput output = engine.review(new FsrsReviewInput(
        previous,
        FsrsRating.GOOD,
        7,
        0.9,
        36500
));
```

The output should contain:

- next stability and difficulty
- retrievability at review time
- next interval in whole days

## Android Notes

Keep the public API conservative for Android consumers:

- prefer immutable final classes over records unless Android desugaring has been verified
- avoid reflection-heavy JSON dependencies in the core module
- keep fuzzing opt-in and seedable
- reject invalid caller input instead of silently producing `NaN` schedules
- verify with an Android consumer before release

Recommended consumer check:

```sh
ANDROID_HOME=/tmp/android-sdk ANDROID_SDK_ROOT=/tmp/android-sdk \
  gradle :core:test :app:testDebugUnitTest :app:compileDebugAndroidTestJavaWithJavac
```

## Status

Initial engine implementation with generated golden tests. The package should still be treated as pre-release until the reference cases are regenerated directly from a pinned upstream commit and Android consumer compilation is verified.
