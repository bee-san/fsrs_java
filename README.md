# fsrs-java

[![Discord](https://img.shields.io/discord/754001738184392704?logo=discord&label=Discord)](https://characterdictionary.tokyo/discord)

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

- records are used for small immutable data carriers and are verified through Kani's Android toolchain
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

The checked-in Java tests cover pinned representative values. To compare the full generated fixture in `testdata/upstream-reference-cases.json` against the pinned `py-fsrs` package:

```sh
python3 -m venv /tmp/fsrs_ref
/tmp/fsrs_ref/bin/pip install fsrs==6.3.1
/tmp/fsrs_ref/bin/python tools/compare_against_py_fsrs.py
```

## Updating To The Latest FSRS

Do not rename this package or classes to `Fsrs7` unless upstream explicitly labels the algorithm FSRS 7. Package releases and algorithm labels are separate.

1. Check the latest upstream release:

   ```sh
   gh api repos/open-spaced-repetition/py-fsrs/releases/latest \
     --jq '{tag_name,published_at,target_commitish}'
   ```

2. Pin the exact upstream source:

   ```sh
   TAG=v6.3.1
   PYPI_VERSION=${TAG#v}
   gh api repos/open-spaced-repetition/py-fsrs/git/ref/tags/$TAG
   gh api repos/open-spaced-repetition/py-fsrs/contents/fsrs/scheduler.py?ref=$TAG --jq .sha
   ```

3. Update the pinned metadata in:

   - `ALGORITHM.md`
   - `src/main/java/dev/bee/fsrs/FsrsAlgorithmInfo.java`
   - `tools/generate_reference_cases.py`
   - `README.md`
   - `CHANGELOG.md`

4. Re-check upstream formulas and defaults in `fsrs/scheduler.py`. Update `FsrsParameters`, `DefaultFsrsEngine`, and the generator if any parameter count, default, forgetting curve, difficulty formula, stability formula, interval formula, or validation bound changed.

5. Regenerate and compare reference fixtures:

   ```sh
   python3 tools/generate_reference_cases.py
   python3 -m venv /tmp/fsrs_ref
   /tmp/fsrs_ref/bin/pip install fsrs==$PYPI_VERSION
   /tmp/fsrs_ref/bin/python tools/compare_against_py_fsrs.py
   ```

   Example:

   ```sh
   /tmp/fsrs_ref/bin/pip install fsrs==6.3.1
   ```

6. Run the package gate:

   ```sh
   gradle check
   ```

7. Verify the Android consumer through Kani. Kani should vendor this package as
   an in-repository `:fsrs-java` module or consume a published artifact. Do not
   wire Kani CI to a sibling checkout path; GitHub Actions checks out Kani by
   itself, so sibling composite builds are not CI-safe.

   ```sh
   ANDROID_HOME=/tmp/android-sdk ANDROID_SDK_ROOT=/tmp/android-sdk \
     ./gradlew :fsrs-java:test :core:test :app:testDebugUnitTest \
       :app:compileDebugAndroidTestJavaWithJavac
   ```

8. Review interval impact before rollout. The Kani adapter should stay behind an internal flag until an old-vs-new interval report over representative study data has been reviewed.

## Status

Initial engine implementation with generated golden tests. Android consumer compilation is verified through Kani; keep rollout behind an interval-impact review before changing live scheduling behavior.
