# Algorithm

Target source: `open-spaced-repetition/py-fsrs`

Observed release: `v6.3.1`

Observed release date: 2026-03-10

Upstream commit: not pinned yet. Before publishing, record the exact commit SHA used to generate reference cases.

Algorithm label: current 21-parameter FSRS 6-family snapshot as observed from `py-fsrs` v6.3.1. Do not call this FSRS-7 unless upstream explicitly does.

## Defaults

The default parameter array has 21 values:

```text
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
0.1542
```

`w20` is the decay magnitude. The internal decay is negative:

```text
DECAY = -w20
FACTOR = 0.9 ** (1 / DECAY) - 1
```

With the defaults, `DECAY = -0.1542`.

## Constants

```text
STABILITY_MIN = 0.001
MIN_DIFFICULTY = 1.0
MAX_DIFFICULTY = 10.0
```

## Rating Values

```text
Again = 1
Hard  = 2
Good  = 3
Easy  = 4
```

## Initial State

```text
initialStability(rating) = max(w[ratingValue - 1], STABILITY_MIN)
initialDifficulty(rating) = clamp(w4 - exp(w5 * (ratingValue - 1)) + 1, 1, 10)
```

Some formulas use the unclamped Easy initial difficulty for mean reversion.

## Retrievability

```text
R = (1 + FACTOR * elapsedDays / stability) ** DECAY
```

Caller input should use non-negative full elapsed days and positive stability.

## Next Difficulty

```text
deltaDifficulty = -(w6 * (ratingValue - 3))
linearDamping = (10 - currentDifficulty) * deltaDifficulty / 9
easyDifficulty = initialDifficulty(Easy, unclamped)
nextDifficulty = w7 * easyDifficulty + (1 - w7) * (currentDifficulty + linearDamping)
nextDifficulty = clamp(nextDifficulty, 1, 10)
```

## Short-Term Stability

```text
increase = exp(w17 * (ratingValue - 3 + w18)) * stability ** -w19
if rating is Good or Easy:
    increase = max(increase, 1)
shortTermStability = max(stability * increase, STABILITY_MIN)
```

Same-day and learning-step use must be explicit. App-specific learning policy should stay outside the engine.

## Recall Stability

For Hard, Good, and Easy:

```text
hardPenalty = rating == Hard ? w15 : 1
easyBonus = rating == Easy ? w16 : 1

nextRecallStability = stability * (
    1
    + exp(w8)
    * (11 - difficulty)
    * stability ** -w9
    * (exp((1 - R) * w10) - 1)
    * hardPenalty
    * easyBonus
)
```

Clamp final stability to at least `STABILITY_MIN`.

## Forget Stability

For Again:

```text
longTermForget =
    w11
    * difficulty ** -w12
    * ((stability + 1) ** w13 - 1)
    * exp((1 - R) * w14)

shortTermForgetCap = stability / exp(w17 * w18)
nextForgetStability = max(min(longTermForget, shortTermForgetCap), STABILITY_MIN)
```

The short-term cap is required for this snapshot.

## Next Interval

```text
nextInterval = round((stability / FACTOR) * (desiredRetention ** (1 / DECAY) - 1))
nextInterval = max(nextInterval, 1)
nextInterval = min(nextInterval, maximumInterval)
```

Core interval calculation should be deterministic. Fuzzing, if added, should be opt-in and seedable.

## Validation Policy

Recommended public API validation:

- parameter count must be exactly 21
- all parameters and state values must be finite
- external stability must be positive
- external difficulty must be within `[1, 10]`
- desired retention must be between `0` and `1`, exclusive
- maximum interval must be at least `1`
- first review should use initial state, not a fake previous state

## Conformance

Implementation is not complete until generated golden cases from the pinned upstream commit verify:

- all four first-review ratings
- all four review ratings
- elapsed days `0`, `1`, `2`, `7`, `30`, and `365`
- low, medium, and high stability/difficulty
- desired retention `0.8`, `0.9`, and `0.95`
- maximum interval clamping
- stability minimum clamping
- short-term stability
- forget-stability short-term cap
