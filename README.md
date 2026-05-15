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

The pinned upstream tag commit is `3abe686e9c058d3f3c00bbeb92e68b71211b2b31`; the pinned `fsrs/scheduler.py` blob is `6d42ecb259bbaaa02101f13c5e1b2ec7cdc77eae`.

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

## Reference Verification

The checked-in Java tests consume `testdata/upstream-reference-cases.json`.
To compare that fixture against the pinned `py-fsrs` package:

```sh
python3 -m venv /tmp/fsrs_ref
/tmp/fsrs_ref/bin/pip install fsrs==6.3.1
/tmp/fsrs_ref/bin/python tools/compare_against_py_fsrs.py
```

## Status

Initial engine implementation with generated golden tests. The package should still be treated as pre-release until Android consumer compilation is verified.
