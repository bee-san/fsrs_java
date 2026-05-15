# Plan: Build a Separate Java Package for the Latest FSRS Algorithm

Status: planning document
Target repository context: Kani / kanji_anki, but this document is intentionally self-contained.
Last upstream check: 2026-05-15

kani is ~/Documents/src/github/kanji_anki
## 1. Executive summary

Kani currently needs a reliable FSRS interval engine, but it should not make the whole Kani study scheduler depend on a generic card scheduler. The recommended approach is to build or fork a separate Java package that implements the latest FSRS maths, publish it as a normal JVM/Android-compatible library, and integrate it into Kani through a narrow adapter.

The package should expose pure algorithmic operations: memory state, retrievability, next difficulty, next stability, next interval, and optionally a small scheduler helper. Kani should keep its own product/state-machine logic: kanji prompt ladder, write/type/similar/rung transitions, sibling suppression, AnkiDroid import behaviour, and `realDueReviewsToMove` rules.

A practical implementation path is:

1. Clone/fork an existing FSRS implementation as reference material.
2. Use current `py-fsrs` and/or `fsrs-rs` as the source of truth for formulas and reference outputs.
3. Build a new Java package with no Android-hostile dependencies, no JNI, and no hidden scheduler opinions.
4. Add conformance tests generated from upstream reference implementations.
5. Integrate into Kani behind `KaniFsrsAdapter` or similar.
6. Validate interval changes before replacing Kani's current internal `Fsrs5Engine`.

Important caveat: do not assume a library package version equals the FSRS algorithm version. For example, `java-fsrs` version `1.0.0` is a Java library release number, not proof that the algorithm is FSRS-7.

## 2. What FSRS is

FSRS means Free Spaced Repetition Scheduler. It is a memory scheduling algorithm that models how likely a learner is to recall an item over time and chooses the next review interval to hit a target retention.

A typical FSRS card has two core memory-state values:

- Stability (`S`): roughly, how long the memory can last. Higher stability means the item can be scheduled farther into the future.
- Difficulty (`D`): roughly, how hard the item is for the learner. Higher difficulty reduces growth and affects future stability updates.

A review also has a rating:

- Again: recall failed.
- Hard: recall succeeded with serious difficulty.
- Good: recall succeeded normally.
- Easy: recall succeeded easily.

FSRS uses:

- The previous stability and difficulty.
- The review rating.
- The elapsed time since the previous review.
- A forgetting curve to estimate retrievability (`R`), the probability of recall at the time of review.
- A set of trained parameters/weights.
- Desired retention, usually around `0.9`.
- A maximum interval, commonly `36500` days.

FSRS should answer questions such as:

- What is the card's current retrievability?
- Given this review rating, what are the new stability and difficulty?
- Given the new stability and desired retention, how many days until the next review?

FSRS does not decide Kani-specific product questions such as:

- Whether the user should write a kanji or recognise it.
- Whether a card should move from `kanji_meaning` to `font_meaning`.
- Whether similar-kanji practice exists for a kanji.
- Whether a lower-context sibling should be suppressed by a mature word-reading sibling.
- Whether AnkiDroid source-card fields should create/skip Kani study items.

Those stay in Kani.

## 3. Current Kani situation

Kani currently has an internal Java FSRS engine rather than an imported FSRS dependency.

Important current files:

- `core/src/main/java/dev/bee/kanjianki/core/Fsrs5Engine.java`
- `core/src/test/java/dev/bee/kanjianki/core/Fsrs5EngineTest.java`
- `core/src/main/java/dev/bee/kanjianki/core/BridgeScheduler.java`
- `core/build.gradle.kts`
- `app/build.gradle.kts`

Current engine traits:

- Class name: `Fsrs5Engine`.
- Pure Java implementation.
- 19 weights.
- Fixed FSRS-5-style decay: `DECAY = -0.5`.
- Fixed FSRS-5-style factor: `FACTOR = 19.0 / 81.0`.
- Default FSRS-5-style weights.
- `BridgeScheduler` constructs `new Fsrs5Engine(null, context.parameters.targetRetention)` directly.

Current Kani scheduler traits that should remain Kani-owned:

- Single ladder state machine.
- Rung order:
  1. `write_kanji`
  2. `type_meaning`
  3. `similar_kanji`
  4. `kanji_meaning`
  5. `font_meaning`
  6. `word_reading`
- New cards start at `kanji_meaning`.
- The `similar_kanji` rung is conditional on available valid similar-kanji content.
- Learning/relearning repeats are practice-only and should not count towards long-term ladder movement.
- Persisted FSRS-due review attempts in review phase count towards promotion/demotion.
- `realDueReviewsToMove` controls how many due-review passes/fails move a card up/down the ladder.
- `hard`, `good`, and `easy` count as ladder passes; only `again` counts as ladder failure.
- UI may present Pass/Fail labels while the core wire format remains FSRS-style ratings.

Kani should replace the maths engine, not outsource the whole study model.

## 4. Upstream FSRS ecosystem snapshot

This section captures a May 2026 check. Re-check before implementation because FSRS versions move.

### 4.1 `py-fsrs`

Repository: `open-spaced-repetition/py-fsrs`
Latest release observed: `v6.3.1`, published 2026-03-10.

Observed current scheduler defaults from `fsrs/scheduler.py`:

```text
FSRS_DEFAULT_DECAY = 0.1542
DEFAULT_PARAMETERS = (
    0.212,
    1.2931,
    2.3065,
    8.2956,
    6.4133,
    0.8334,
    3.0194,
    0.001,
    1.8722,
    0.1666,
    0.796,
    1.4835,
    0.0614,
    0.2629,
    1.6483,
    0.6014,
    1.8729,
    0.5425,
    0.0912,
    0.0658,
    FSRS_DEFAULT_DECAY,
)
```

Key traits:

- 21 parameters.
- Decay is parameterised by parameter 20.
- Internal decay used in formulas is negative: `_DECAY = -parameters[20]`.
- Factor is derived from decay: `_FACTOR = 0.9 ** (1 / _DECAY) - 1`.
- Short-term stability includes `stability ** -w19`.
- Forgetting stability uses a short-term cap as well as a long-term formula.

### 4.2 `fsrs-rs`

Repository: `open-spaced-repetition/fsrs-rs`
Crate name observed: `fsrs`
Latest release observed: `v5.2.0`, published 2025-09-24.
Main branch `Cargo.toml` observed as package version `6.0.0`.

Important: the crate release version and algorithm label can differ. Use source and conformance tests rather than guessing from the crate version.

Observed current defaults in `src/inference.rs` match the 21-parameter FSRS-6-family defaults used by current `py-fsrs`/`fsrs4anki`:

```text
0.212, 1.2931, 2.3065, 8.2956, 6.4133,
0.8334, 3.0194, 0.001, 1.8722, 0.1666,
0.796, 1.4835, 0.0614, 0.2629, 1.6483,
0.6014, 1.8729, 0.5425, 0.0912, 0.0658,
0.1542
```

`fsrs-rs` is a good reference for a Rust implementation and optimiser behaviour, but it is not automatically a good Java dependency because using it directly from Android would mean native/JNI packaging unless someone builds a suitable binding.

### 4.3 `fsrs4anki`

Repository: `open-spaced-repetition/fsrs4anki`
Latest release observed: `v6.1.3`, published 2025-09-08.

Observed scheduler default parameters match the `py-fsrs` 21-parameter set above.

This is a useful cross-check because it is historically close to the Anki ecosystem, but Java code should be implemented from a clean source rather than directly translating an Anki script without tests.

### 4.4 `java-fsrs`

Repository: `open-spaced-repetition/java-fsrs`
Maven coordinate observed: `io.github.open-spaced-repetition:fsrs:1.0.0`
Package imports observed: `io.github.openspacedrepetition.*`
Latest release observed: `v1.0.0`, published 2025-07-30.

Observed defaults:

```text
0.2172, 1.1771, 3.2602, 16.1507, 7.0114,
0.57, 2.0966, 0.0069, 1.5261, 0.112,
1.0178, 1.849, 0.1133, 0.3127, 2.2934,
0.2191, 3.0004, 0.7536, 0.3332, 0.1437,
0.2
```

Traits:

- Pure Java package.
- Java 17.
- Uses Java records in public API.
- Uses Jackson for JSON helpers.
- 21 parameters.
- Derives decay from parameter 20.
- Newer than Kani's internal FSRS-5 engine.

Risks for Kani:

- Not clearly the latest/current FSRS algorithm.
- Package version `1.0.0` is not an algorithm version.
- Public API owns learning/review card state, which may not match Kani's ladder semantics.
- Android desugaring/D8 compatibility should be verified before using it in the app/core module.

This package may still be useful as a starting point or fork, but it should not be adopted blindly if the goal is "latest FSRS".

### 4.5 `rs-fsrs` and `rs-fsrs-java`

Repository: `open-spaced-repetition/rs-fsrs`
Binding repository: `open-spaced-repetition/rs-fsrs-java`

Observed traits of the `rs-fsrs` line:

- Older Rust scheduler-only implementation.
- 19 weights.
- Fixed `DECAY = -0.5`.
- Fixed `FACTOR = 19 / 81`.
- Looks FSRS-5-era.

Observed traits of `rs-fsrs-java`:

- JNI/native binding.
- Calls `System.loadLibrary("rs_fsrs_java")`.
- Pins `open-spaced-repetition/rs-fsrs` at a specific commit.
- Would require native `.so` builds and ABI packaging for Android.

Recommendation: do not use `rs-fsrs-java` for Kani's Java package. It does not solve the "pure Java latest FSRS" goal.

## 5. What "FSRS 7" should mean before writing code

Do not start implementation by assuming a label. First define the target algorithm precisely.

A Java package can claim "latest FSRS" only when it has:

1. A pinned upstream source of truth.
2. The exact parameter count and defaults.
3. The exact forgetting curve.
4. The exact stability/difficulty formulas.
5. The exact learning/relearning behaviour if the package includes a scheduler.
6. Reference tests showing its outputs match the upstream implementation.

Before implementation, create a short `ALGORITHM.md` in the new Java package with:

- Upstream repo and commit SHA.
- Upstream release tag.
- Algorithm name used by upstream, e.g. FSRS-6.x or FSRS-7 if upstream explicitly labels it that way.
- Default parameter array.
- Formula references.
- Known deviations, if any.

If upstream has no explicit FSRS-7 release, name the package honestly, for example:

- `fsrs-java-current`
- `fsrs-java-modern`
- `fsrs-java-21p`
- `fsrs-java-upstream`

Avoid naming a class `Fsrs7Engine` until the upstream algorithm is clearly FSRS-7. A safer Java API name is `FsrsEngine`, `FsrsParameters`, and `FsrsScheduler` with metadata describing the algorithm version.

## 6. Target Java package goals

The package should be:

- Pure Java or Java/Kotlin JVM code.
- Android-compatible.
- Deterministic by default.
- Small and dependency-light.
- Published as a normal Maven artifact, or included as a Gradle composite build/submodule while developing.
- Separate from Kani product logic.
- Heavily tested against upstream reference outputs.

Non-goals:

- Do not implement the whole Kani scheduler inside the FSRS package.
- Do not depend on JNI for the default Android path.
- Do not require Python/Rust at runtime.
- Do not require Jackson/Gson unless JSON serialisation is optional.
- Do not mutate caller-owned objects unless the API says so very clearly.
- Do not hide fuzzing/randomness in core interval maths.

## 7. Proposed repository/package structure

Option A: separate repository.

```text
fsrs-java/
  README.md
  ALGORITHM.md
  LICENSE
  build.gradle.kts
  settings.gradle.kts
  gradle/libs.versions.toml        # optional
  src/main/java/.../fsrs/
    Fsrs.java
    FsrsEngine.java
    FsrsParameters.java
    FsrsRating.java
    FsrsMemoryState.java
    FsrsReviewInput.java
    FsrsReviewOutput.java
    FsrsSchedule.java
    FsrsCard.java                  # optional higher-level card scheduler
    FsrsScheduler.java             # optional higher-level card scheduler
    Fuzzing.java                   # optional, deterministic seedable helper
  src/test/java/.../fsrs/
    FsrsEngineReferenceTest.java
    FsrsIntervalTest.java
    FsrsJsonGoldenTest.java        # optional
  testdata/
    upstream-reference-cases.json
    py-fsrs-generated-cases.json
  tools/
    generate_reference_cases.py
    compare_against_py_fsrs.py
```

Option B: initially inside Kani as a separate Gradle module, then extract.

```text
kanji_anki/
  fsrs-java/
    build.gradle.kts
    src/main/java/...
    src/test/java/...
  core/
  app/
```

Option C: fork `open-spaced-repetition/java-fsrs`.

```text
git clone https://github.com/open-spaced-repetition/java-fsrs fsrs-java
cd fsrs-java
git remote rename origin upstream
git remote add origin git@github.com:bee-san/fsrs-java.git
```

Then update formulas/defaults/API as needed.

Recommended path:

- Start with Option C only if its licence/API/test layout saves time.
- Otherwise start fresh with a tiny API and copy only ideas, not assumptions.
- Keep the Kani integration as a consumer of the Java package, not as the package's owner.

## 8. Package API design

### 8.1 Core enum

```java
public enum FsrsRating {
    AGAIN(1),
    HARD(2),
    GOOD(3),
    EASY(4);

    private final int value;

    FsrsRating(int value) {
        this.value = value;
    }

    public int value() {
        return value;
    }
}
```

### 8.2 Memory state

```java
public record FsrsMemoryState(
        double stability,
        double difficulty
) {}
```

### 8.3 Parameters

```java
public final class FsrsParameters {
    public static final int PARAMETER_COUNT = 21;

    public static FsrsParameters latestDefault() { ... }
    public static FsrsParameters of(double[] values) { ... }

    public double get(int index) { ... }
    public double decayMagnitude() { return values[20]; }
    public double decay() { return -values[20]; }
    public double factor() { return Math.pow(0.9, 1.0 / decay()) - 1.0; }
}
```

Design notes:

- Validate length exactly.
- Validate finite values.
- Validate obvious bounds, but do not over-constrain custom optimised parameters unless upstream does.
- Store a defensive copy.
- Expose immutable views only.

### 8.4 Engine input/output

```java
public record FsrsReviewInput(
        FsrsMemoryState previousState,
        FsrsRating rating,
        int elapsedDays,
        double desiredRetention,
        int maximumInterval
) {}

public record FsrsReviewOutput(
        FsrsMemoryState nextState,
        double retrievability,
        int nextIntervalDays
) {}
```

### 8.5 Engine interface

```java
public interface FsrsEngine {
    FsrsMemoryState initialState(FsrsRating firstRating);

    double retrievability(FsrsMemoryState state, int elapsedDays);

    FsrsMemoryState nextState(
            FsrsMemoryState previousState,
            FsrsRating rating,
            int elapsedDays
    );

    int nextIntervalDays(
            double stability,
            double desiredRetention,
            int maximumInterval
    );

    FsrsReviewOutput review(FsrsReviewInput input);
}
```

### 8.6 Optional high-level scheduler

A higher-level scheduler can be useful for non-Kani consumers:

```java
public record FsrsCard(
        String id,
        FsrsMemoryState memoryState,
        FsrsCardState state,
        Instant due,
        Instant lastReview
) {}
```

But for Kani, keep this optional. Kani likely needs the engine API more than a generic scheduler API.

## 9. Latest FSRS formula checklist

This section describes the May 2026 current 21-parameter formulas observed from `py-fsrs`. Treat this as an implementation checklist, but re-check upstream before coding.

Use these parameter names for readability:

```text
w0  initial stability for Again
w1  initial stability for Hard
w2  initial stability for Good
w3  initial stability for Easy
w4  initial difficulty base
w5  initial difficulty exponent coefficient
w6  difficulty change scale
w7  difficulty mean reversion weight
w8  recall stability growth exponent bias
w9  recall stability current-stability exponent
w10 recall stability retrievability exponent scale
w11 forget stability scale
w12 forget stability difficulty exponent
w13 forget stability stability exponent
w14 forget stability retrievability exponent scale
w15 hard penalty
w16 easy bonus
w17 short-term stability exponent scale
w18 short-term stability rating offset
w19 short-term stability current-stability exponent
w20 decay magnitude
```

### 9.1 Constants and derived values

```java
STABILITY_MIN = 0.001
MIN_DIFFICULTY = 1.0
MAX_DIFFICULTY = 10.0
DECAY = -w20
FACTOR = Math.pow(0.9, 1.0 / DECAY) - 1.0
```

With current defaults, `w20 = 0.1542`, so `DECAY = -0.1542`.

### 9.2 Initial stability

```java
initialStability(rating) = max(w[ratingValue - 1], STABILITY_MIN)
```

### 9.3 Initial difficulty

Current upstream shape:

```java
initialDifficulty(rating, clamp) = w4 - exp(w5 * (ratingValue - 1)) + 1
```

Then clamp to `[1, 10]` unless the formula explicitly asks for unclamped initial difficulty.

### 9.4 Retrievability / forgetting curve

```java
retrievability = Math.pow(1.0 + FACTOR * elapsedDays / stability, DECAY)
```

Notes:

- `elapsedDays` is full days since the last persisted review.
- Clamp elapsed days to non-negative.
- Stability must be at least `STABILITY_MIN`.
- If a card has never been reviewed, callers should not ask for retrievability as if it had a normal memory state.

### 9.5 Next difficulty

Current upstream shape:

```java
deltaDifficulty = -(w6 * (ratingValue - 3))
linearDamping = (10.0 - currentDifficulty) * deltaDifficulty / 9.0
arg1 = initialDifficulty(EASY, clamp = false)
arg2 = currentDifficulty + linearDamping
nextDifficulty = w7 * arg1 + (1.0 - w7) * arg2
nextDifficulty = clamp(nextDifficulty, 1.0, 10.0)
```

This differs from older FSRS-5 implementations that directly add a difficulty delta without the same damping.

### 9.6 Short-term stability

Current upstream shape:

```java
increase = exp(w17 * (ratingValue - 3 + w18)) * pow(stability, -w19)
if rating is GOOD or EASY:
    increase = max(increase, 1.0)
shortTermStability = stability * increase
shortTermStability = max(shortTermStability, STABILITY_MIN)
```

This is important for same-day/learning-step style reviews.

### 9.7 Recall stability

Current upstream shape:

```java
hardPenalty = rating == HARD ? w15 : 1.0
easyBonus = rating == EASY ? w16 : 1.0

nextRecallStability = stability * (
    1.0
    + exp(w8)
    * (11.0 - difficulty)
    * pow(stability, -w9)
    * (exp((1.0 - retrievability) * w10) - 1.0)
    * hardPenalty
    * easyBonus
)
```

Clamp final stability to at least `STABILITY_MIN`.

### 9.8 Forget stability

Current upstream shape:

```java
longTermForget =
    w11
    * pow(difficulty, -w12)
    * (pow(stability + 1.0, w13) - 1.0)
    * exp((1.0 - retrievability) * w14)

shortTermForgetCap = stability / exp(w17 * w18)

nextForgetStability = min(longTermForget, shortTermForgetCap)
nextForgetStability = max(nextForgetStability, STABILITY_MIN)
```

This short-term cap is a key difference from many older simplified ports.

### 9.9 Next state after review

For a reviewed item with previous memory state:

```java
retrievability = retrievability(previousState, elapsedDays)
nextDifficulty = nextDifficulty(previousDifficulty, rating)
if rating == AGAIN:
    nextStability = nextForgetStability(nextDifficulty, previousStability, retrievability)
else:
    nextStability = nextRecallStability(nextDifficulty, previousStability, retrievability, rating)
```

For learning/same-day repeated reviews, upstream schedulers may use short-term stability rather than the long-term review update. Kani must decide exactly where to draw that boundary because Kani has its own learning/relearning semantics.

Kani's current design says learning/relearning repeats are practice-only and should not advance promotion/demotion or long-term scheduler threshold. That does not necessarily mean they should never update short-term memory state; this must be decided explicitly.

Conservative first integration:

- Use the FSRS engine for persisted due reviews only.
- Keep Kani's existing learning/relearning timing semantics.
- Do not let learning repeats move ladder streak counters.
- If short-term stability updates are added later, test them separately.

### 9.10 Next interval

```java
nextInterval = round((stability / FACTOR) * (pow(desiredRetention, 1.0 / DECAY) - 1.0))
nextInterval = max(nextInterval, 1)
nextInterval = min(nextInterval, maximumInterval)
```

Notes:

- Disable fuzzing for deterministic engine tests and Kani core behaviour initially.
- If fuzzing is exposed, make it opt-in and seedable.
- Kani may later choose to fuzz long intervals, but it should be a Kani policy decision.

## 10. Reference test strategy

Reference tests are mandatory. FSRS ports are easy to get subtly wrong.

### 10.1 Generate golden cases from upstream

Create `tools/generate_reference_cases.py` in the Java package. It should import a pinned `py-fsrs` version or a checkout at a pinned commit, then emit JSON cases.

Each case should include:

```json
{
  "name": "review_good_after_7_days_default_params",
  "parameters": [0.212, 1.2931, ...],
  "previousState": {"stability": 5.0, "difficulty": 6.0},
  "elapsedDays": 7,
  "rating": "GOOD",
  "desiredRetention": 0.9,
  "maximumInterval": 36500,
  "expectedRetrievability": 0.8123456789,
  "expectedNextState": {"stability": 8.123456789, "difficulty": 5.987654321},
  "expectedNextIntervalDays": 9
}
```

Generate cases for:

- All four initial ratings.
- All four ratings after review.
- Elapsed days: `0`, `1`, `2`, `7`, `30`, `365`.
- Low, medium, and high stability.
- Low, medium, and high difficulty.
- Desired retention: `0.8`, `0.9`, `0.95`.
- Maximum interval clamping.
- Stability minimum clamping.
- Short-term stability cases.
- Forgetting stability cap cases.
- Boundary cases where next interval rounds down/up.

### 10.2 Tolerances

Use tight floating-point tolerances for formulas:

```text
absolute tolerance: 1e-9 for Java double vs Python float when possible
relaxed tolerance: 1e-7 if reference generator serialisation causes tiny differences
interval days: exact equality
```

### 10.3 Differential tests

Add a test that loads `testdata/upstream-reference-cases.json` and checks every field.

Add a second test that randomly generates deterministic states and compares Java output against a reference implementation snapshot. This can be done offline in generated JSON rather than invoking Python during normal Gradle tests.

### 10.4 Compatibility tests for Kani

In Kani, add tests that compare old and new scheduling on representative scenarios. These are not conformance tests; they are product impact tests.

Examples:

- New card graduated at `kanji_meaning`.
- Due review pass increments pass streak and schedules next review.
- Due review `Again` enters relearning or default lapse handling.
- Learning repeat does not promote/demote ladder rung.
- `similar_kanji` rung is skipped when no similar content exists.
- `word_reading` ceiling behaviour remains unchanged.

## 11. Build and publishing plan

### 11.1 Gradle baseline

Use Java 17 because Kani already targets Java 17.

`build.gradle.kts` sketch:

```kotlin
plugins {
    `java-library`
    `maven-publish`
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
    withSourcesJar()
    withJavadocJar()
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.3")
}

tasks.test {
    useJUnitPlatform()
}
```

If Android compatibility is a goal, avoid dependencies that complicate D8/desugaring.

### 11.2 Java records or plain classes

Java records are concise, but Android compatibility depends on desugaring/toolchain support. Kani likely can handle Java 17, but a standalone library should decide deliberately.

Safer Android-first option:

- Use final immutable classes instead of records.
- Provide explicit getters.
- Avoid reflection-heavy serialisation by default.

Developer-friendly JVM option:

- Use records for `FsrsMemoryState`, `FsrsReviewInput`, and `FsrsReviewOutput`.
- Verify Android compile/dex in Kani before release.

Recommendation for maximum compatibility: use final classes in the public API unless there is a strong reason to use records.

### 11.3 Versioning

Use semantic versioning for the Java package itself:

- `0.1.0`: initial experimental port, not production API-stable.
- `0.2.0`: conformance tests complete.
- `1.0.0`: API stable and integrated into Kani.

Expose algorithm metadata separately:

```java
public final class FsrsAlgorithmInfo {
    public static final String UPSTREAM_REPOSITORY = "open-spaced-repetition/py-fsrs";
    public static final String UPSTREAM_COMMIT = "...";
    public static final String UPSTREAM_RELEASE = "v6.3.1";
    public static final String ALGORITHM_LABEL = "FSRS-6.x"; // or FSRS-7 only if verified
    public static final int PARAMETER_COUNT = 21;
}
```

### 11.4 Publishing choices

Options:

1. Local Maven only during development:

```sh
./gradlew publishToMavenLocal
```

Kani dependency:

```kotlin
repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    implementation("dev.bee:fsrs-java:0.1.0")
}
```

2. GitHub Packages.
3. Maven Central.
4. Gradle composite build for local development:

```kotlin
includeBuild("../fsrs-java")
```

Recommended development path:

- Use composite build first.
- Then publish to Maven local for release candidate testing.
- Publish publicly only after API and conformance tests settle.

## 12. Fork/clone strategy

There are two reasonable strategies.

### Strategy A: start fresh

Pros:

- Clean API designed for Kani and Android.
- No inherited dependencies or scheduler assumptions.
- Easier to make the core engine tiny.

Cons:

- More setup work.
- Must write all tests and docs.

Suggested commands:

```sh
mkdir fsrs-java
cd fsrs-java
git init
# create Gradle Java library project
# add ALGORITHM.md and reference tests before large implementation
```

### Strategy B: fork `java-fsrs`

Pros:

- Existing Java FSRS implementation.
- Existing Maven coordinates/API examples can guide structure.
- Faster first prototype.

Cons:

- Its defaults/formulas may lag current upstream.
- It has a generic scheduler API that may not fit Kani.
- It uses Java records and Jackson.
- It may need API cleanup for Android-first use.

Suggested commands:

```sh
git clone https://github.com/open-spaced-repetition/java-fsrs fsrs-java
cd fsrs-java
git remote rename origin upstream
git remote add origin git@github.com:bee-san/fsrs-java.git
git checkout -b bee/latest-fsrs-port
```

Then:

1. Add `ALGORITHM.md` with pinned upstream source.
2. Add generated reference cases from current `py-fsrs`.
3. Run existing tests.
4. Update defaults/formulas to match upstream.
5. Remove or isolate JSON dependencies if Android compatibility matters.
6. Add an engine-only API if the existing scheduler API is too broad.

### Strategy C: port from `fsrs-rs`

Pros:

- Rust source is maintained by Open Spaced Repetition and includes optimiser/scheduler concepts.
- Good for understanding parameter training and inference.

Cons:

- Rust implementation has tensor/training code that should not be copied directly into a simple Java scheduler package.
- Direct use from Java/Android would need JNI unless rewritten.

Recommended use:

- Use `fsrs-rs` as a reference, not as runtime dependency.
- Cross-check formulas against `py-fsrs`.

## 13. Kani integration plan

### 13.1 Add an adapter boundary

Do not call the external library directly from all over `BridgeScheduler`. Add an internal Kani abstraction:

```java
interface KaniFsrsAdapter {
    KaniFsrsState initialState(CoreRating rating);

    KaniFsrsReviewResult review(
            KaniFsrsState previous,
            CoreRating rating,
            int elapsedDays,
            double targetRetention,
            int maximumInterval
    );

    double retrievability(KaniFsrsState state, int elapsedDays);
}
```

Then implement:

```java
final class LatestFsrsAdapter implements KaniFsrsAdapter {
    private final FsrsEngine engine;
}
```

Keep the old engine temporarily:

```java
final class Fsrs5Adapter implements KaniFsrsAdapter {
    private final Fsrs5Engine engine;
}
```

This allows a feature flag or staged migration.

### 13.2 Rating mapping

Kani UI may expose Pass/Fail for some rungs.

Mapping:

```text
Fail -> Again
Pass -> Good
Hard -> Hard, where shown
Easy -> Easy, where shown
```

For the `write_kanji` rung, only Pass/Fail are shown. Do not invent Hard/Easy behaviour for that rung unless the UI changes.

### 13.3 Preserve Kani ladder semantics

The FSRS package must not know about:

- `write_kanji`
- `type_meaning`
- `similar_kanji`
- `kanji_meaning`
- `font_meaning`
- `word_reading`
- `realDueReviewsToMove`
- similar-kanji conditional rung skipping
- sibling suppression/dominance
- AnkiDroid provider quirks

The FSRS package only returns memory-state and interval data. Kani decides whether the result counts towards promotion/demotion.

### 13.4 Data migration

Kani already stores stability/difficulty values from FSRS-5-style maths. Moving to a 21-parameter current FSRS engine raises a compatibility question.

Options:

1. Preserve existing stability/difficulty values and continue updating them with the new engine.
   - Pros: simple, no destructive migration.
   - Cons: intervals may shift because old values were produced by old formulas.

2. Reset memory state for all cards.
   - Pros: clean algorithm semantics.
   - Cons: terrible user experience; lots of scheduling disruption.

3. Version memory state by algorithm and migrate lazily.
   - Pros: safest long-term.
   - Cons: more schema and code complexity.

Recommended first approach:

- Preserve existing stability/difficulty.
- Add an internal scheduler version marker if not already available.
- Run impact simulations before shipping.
- Consider lazy versioning only if interval jumps are severe.

### 13.5 Simulation before rollout

Before enabling the new engine by default, run an offline comparison on a copy of real Kani study data:

For each reviewable item:

- Current stability/difficulty.
- Days since last review.
- Current old-engine retrievability.
- New-engine retrievability.
- Next interval after hypothetical Again/Hard/Good/Easy.
- Ratio of new interval to old interval.

Flag cases where:

- New interval is more than 2x old interval.
- New interval is less than 0.5x old interval.
- Very young cards get huge jumps.
- Mature cards collapse unexpectedly.

Write a migration report before enabling in production.

### 13.6 Feature flag

Add a setting or internal constant during development:

```text
fsrsEngineVersion = fsrs5 | latest21p
```

Do not expose this as a user-facing setting unless there is a real need. It is mainly for migration/testing.

## 14. Android compatibility requirements

The package must compile and dex inside Kani's Android app.

Check:

- Java 17 language feature compatibility.
- No unsupported desktop-only APIs.
- No JNI unless intentionally adding native builds.
- No reflection-heavy dependencies unless optional.
- No runtime dependency on Python/Rust.
- No filesystem/network access in core engine.
- Deterministic results on Android ART.

Kani verification commands from repo root should include at least:

```sh
ANDROID_HOME=/tmp/android-sdk ANDROID_SDK_ROOT=/tmp/android-sdk \
  gradle :core:test :app:testDebugUnitTest :app:compileDebugAndroidTestJavaWithJavac
```

If app-facing behaviour changes, also run lint/build gates as appropriate.

## 15. Optimisation and personalisation scope

FSRS can use optimised parameters trained from review logs. The first Java package does not need to implement optimisation.

Recommended scope split:

Version 1:

- Scheduling/inference only.
- Default parameters.
- Custom parameter injection.
- Reference tests.

Version 2:

- Optional optimiser module.
- Import review logs.
- Train parameters offline.
- Export optimised parameter arrays.

Do not put a heavy optimiser in the Android runtime unless absolutely necessary. Parameter optimisation can be a desktop/server/offline tool.

## 16. Handling custom parameters

The package should allow:

- Default current parameters.
- Caller-provided parameter arrays.
- Serialisation/deserialisation by caller, not necessarily built into the core.

Validation:

- Exactly 21 parameters.
- All finite.
- Stability-related values non-negative where required.
- Decay magnitude positive.

Expose the defaults as named constants, not magic arrays hidden in methods.

Example:

```java
FsrsParameters params = FsrsParameters.latestDefault();
FsrsEngine engine = FsrsEngine.create(params);
```

## 17. Fuzzing policy

Some FSRS schedulers fuzz intervals so many cards do not land on the same day. For Kani's first integration:

- Disable fuzzing in the engine.
- Make deterministic interval calculation the core behaviour.
- If fuzzing is added, expose it separately and seedably.

Example:

```java
int baseInterval = engine.nextIntervalDays(stability, desiredRetention, maximumInterval);
int fuzzedInterval = Fuzzing.withSeed(seed).fuzz(baseInterval, maximumInterval);
```

Kani can decide later whether to use fuzzing.

## 18. Edge cases to define explicitly

The Java package should document behaviour for:

- `elapsedDays < 0`: reject or clamp to `0`. Recommended: reject in low-level API, clamp in higher-level scheduler.
- `stability <= 0`: reject input states; clamp only internally after formulas.
- `difficulty` outside `[1, 10]`: reject input states or clamp? Recommended: reject external input, clamp formula outputs.
- `desiredRetention <= 0` or `>= 1`: reject. Practical range: `(0, 1)`.
- `maximumInterval < 1`: reject.
- `NaN`/infinite values: reject.
- First review/new card: use `initialState(rating)`, not `nextState` with fake previous state.
- Same-day reviews: use a clearly named short-term method if applying short-term stability.

## 19. Documentation requirements for the Java package

Write docs before integration:

- `README.md`: install, quickstart, Android note, examples.
- `ALGORITHM.md`: exact upstream source and formulas.
- `CHANGELOG.md`: package changes and algorithm-source changes.
- `MIGRATION.md`: how to move from FSRS-5/old package.
- Javadocs for all public classes.

README should include this warning:

> This package implements FSRS memory maths. It does not decide your app's review-selection policy. Applications with multiple prompt types, remediation queues, or sibling suppression should keep that logic outside FSRS and call this package only for memory-state and interval calculations.

## 20. Suggested implementation phases

### Phase 0: Confirm source of truth

Tasks:

- Pick upstream source: current `py-fsrs` release/commit, with `fsrs-rs` as cross-check.
- Record exact commit SHA.
- Record algorithm label used by upstream.
- Generate formula checklist.
- Generate first golden cases.

Exit criteria:

- `ALGORITHM.md` exists.
- `testdata/upstream-reference-cases.json` exists.
- No Java implementation yet, or only stubs.

### Phase 1: Core engine

Tasks:

- Implement `FsrsRating`.
- Implement immutable `FsrsParameters`.
- Implement immutable `FsrsMemoryState`.
- Implement retrievability.
- Implement initial stability/difficulty.
- Implement next difficulty.
- Implement short-term stability.
- Implement recall stability.
- Implement forget stability.
- Implement next interval.

Exit criteria:

- Unit tests pass for each formula.
- Golden tests pass against upstream cases.

### Phase 2: Public review API

Tasks:

- Implement `FsrsReviewInput`.
- Implement `FsrsReviewOutput`.
- Implement `review(...)` convenience method.
- Decide boundary between long-term and short-term review handling.
- Add examples.

Exit criteria:

- API can schedule a simple app's cards.
- Kani adapter can call engine without knowing formula internals.

### Phase 3: Optional scheduler API

Tasks:

- Implement generic card state only if useful.
- Include learning/relearning steps only if kept generic and optional.
- Keep engine API independent.

Exit criteria:

- Kani can ignore the scheduler API entirely.
- No generic scheduler assumptions leak into engine.

### Phase 4: Kani adapter

Tasks:

- Add dependency or composite build in Kani.
- Add `KaniFsrsAdapter`.
- Implement old and new adapters.
- Replace direct `Fsrs5Engine` construction in `BridgeScheduler`.
- Add focused scheduler tests.

Exit criteria:

- Kani core tests pass with old adapter.
- Kani core tests pass with new adapter behind flag.
- Review behaviour is deterministic.

### Phase 5: Impact simulation

Tasks:

- Create script to compare old vs new intervals on real/synthetic Kani data.
- Review interval ratio distribution.
- Decide migration/versioning policy.

Exit criteria:

- Written migration-risk report.
- No unacceptable interval cliffs.

### Phase 6: Rollout

Tasks:

- Enable latest FSRS for new installs or all installs depending on simulation.
- Keep fallback path for one release if needed.
- Update docs.
- Run local and Android gates.

Exit criteria:

- Tests pass.
- Android compile passes.
- Release notes explain scheduling change.

## 21. Concrete Kani integration sketch

### 21.1 New dependency in `core/build.gradle.kts`

If published locally:

```kotlin
repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    implementation("dev.bee:fsrs-java:0.1.0")
    testImplementation("junit:junit:4.13.2")
}
```

If using composite build:

`settings.gradle.kts`:

```kotlin
includeBuild("../fsrs-java")
```

`core/build.gradle.kts`:

```kotlin
dependencies {
    implementation("dev.bee:fsrs-java")
}
```

Exact coordinates depend on the package name.

### 21.2 Adapter call shape

Pseudo-code:

```java
FsrsReviewOutput output = fsrs.review(new FsrsReviewInput(
        new FsrsMemoryState(item.stability(), item.difficulty()),
        mapRating(kaniRating),
        elapsedDaysSincePersistedReview,
        parameters.targetRetention,
        parameters.maximumInterval
));

item.setStability(output.nextState().stability());
item.setDifficulty(output.nextState().difficulty());
item.setDue(now.plusDays(output.nextIntervalDays()));
```

Do not put ladder movement in the FSRS adapter. After receiving output, Kani separately applies:

- pass/fail streak counters,
- rung promotion/demotion,
- relearning transition,
- sibling suppression updates,
- similar-kanji rung skipping.

## 22. Risks and mitigations

### Risk: algorithm version confusion

Mitigation:

- Store upstream commit and algorithm label in `ALGORITHM.md`.
- Expose `FsrsAlgorithmInfo` in code.
- Use reference tests.

### Risk: subtly wrong formula

Mitigation:

- Golden tests generated from upstream.
- Test all ratings and edge cases.
- Keep formulas readable and close to upstream names.

### Risk: Kani interval disruption

Mitigation:

- Preserve old adapter temporarily.
- Run old-vs-new simulation.
- Consider lazy migration/versioning.

### Risk: Android incompatibility

Mitigation:

- Keep dependencies minimal.
- Avoid JNI.
- Verify D8/Android compile early.
- Prefer immutable classes over records if needed.

### Risk: package becomes too opinionated

Mitigation:

- Separate engine from scheduler.
- Keep Kani-specific logic out of the package.
- Make learning/relearning scheduler optional.

### Risk: upstream changes again before release

Mitigation:

- Pin upstream commit for each package release.
- Automate comparison against upstream.
- Treat algorithm updates as package minor/major changes, not silent patches.

## 23. Definition of done

The separate Java FSRS package is ready for Kani integration when:

- It is pure Java/JVM and Android-compatible.
- It has exact upstream commit metadata.
- It supports the current 21-parameter FSRS formulas.
- Its default parameters match the chosen upstream source.
- It passes generated golden tests.
- It has a small engine API suitable for Kani.
- It can be consumed by Kani via Maven local or composite build.
- Kani has an adapter boundary and no direct scattering of FSRS formula calls.
- Kani core scheduler tests pass with the new adapter.
- Android unit-test compilation passes.
- An interval-impact report has been reviewed.

## 24. Immediate next actions

1. Decide whether to fork `open-spaced-repetition/java-fsrs` or start fresh.
2. Re-check upstream and choose exact source of truth:
   - likely `open-spaced-repetition/py-fsrs` latest release/commit,
   - with `open-spaced-repetition/fsrs-rs` as cross-check.
3. Create the Java package repository/module.
4. Write `ALGORITHM.md` before implementation.
5. Generate reference cases from upstream.
6. Implement engine-only API.
7. Add conformance tests.
8. Add Kani adapter behind a feature flag.
9. Compare old/new intervals.
10. Only then replace `Fsrs5Engine` in production scheduling.
