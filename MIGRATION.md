# Migration

This guide is for moving from an older FSRS-5-style Java engine or generic scheduler package to this 21-parameter FSRS maths package.

## What Changes

The target snapshot uses:

- 21 parameters instead of 19
- parameterized decay from `w20`
- derived factor from decay
- updated difficulty damping
- short-term stability with `stability ** -w19`
- forget-stability capped by a short-term formula

Expect interval changes. Do not silently swap engines in a production app without an impact check.

## Keep App Policy Outside FSRS

Move only memory maths into this package:

- retrievability
- next difficulty
- next stability
- next interval

Keep these decisions in the app:

- which card is due next
- prompt type or rung movement
- learning and relearning workflow
- pass/fail streaks
- sibling suppression
- remediation queues
- import rules

## Existing Stability and Difficulty

For an app that already stores FSRS-5-style stability and difficulty, the least disruptive first migration is:

1. Keep stored stability and difficulty.
2. Start applying the new engine only on future persisted due reviews.
3. Add or record a scheduler version if the app can.
4. Run an old-vs-new interval comparison before enabling by default.

Avoid resetting every card unless the product can tolerate a major scheduling disruption.

## Recommended Impact Report

Before rollout, compare old and new intervals for representative review items:

- current stability and difficulty
- days since last review
- old retrievability
- new retrievability
- next interval for Again, Hard, Good, and Easy
- ratio of new interval to old interval

Flag cases where:

- new interval is more than `2x` the old interval
- new interval is less than `0.5x` the old interval
- young cards jump far into the future
- mature cards collapse unexpectedly

## Android Migration Notes

For Android consumers:

- keep the dependency pure Java
- avoid JNI for the default path
- avoid required JSON/reflection dependencies in core scheduling
- keep interval fuzzing disabled until deterministic behaviour is verified
- run app compile and unit-test gates before release

## From Generic Scheduler Packages

If the old dependency owns card states, due queues, or learning steps, migrate through an app adapter:

1. Map app ratings to FSRS ratings.
2. Convert stored memory state to `stability` and `difficulty`.
3. Call the FSRS engine for memory state and interval.
4. Apply app-specific policy after receiving the result.

Do not let a generic scheduler replace product-specific review selection unless that is an explicit product decision.
