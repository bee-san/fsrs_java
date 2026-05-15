#!/usr/bin/env python3
"""Generate deterministic FSRS reference cases for the planned Java API.

The formulas here are the 21-parameter snapshot documented in
latest-fsrs-java-package-plan.md from the 2026-05-15 upstream check. The
normal Java test suite should consume the emitted JSON directly and should not
depend on Python, Rust, or network access at test time.
"""

from __future__ import annotations

import json
import math
from dataclasses import dataclass
from pathlib import Path
from typing import Any


DEFAULT_PARAMETERS = [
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
    0.1542,
]

STABILITY_MIN = 0.001
MIN_DIFFICULTY = 1.0
MAX_DIFFICULTY = 10.0
RATINGS = {
    "AGAIN": 1,
    "HARD": 2,
    "GOOD": 3,
    "EASY": 4,
}


@dataclass(frozen=True)
class MemoryState:
    stability: float
    difficulty: float


def clamp(value: float, minimum: float, maximum: float) -> float:
    return min(maximum, max(minimum, value))


def decay(parameters: list[float]) -> float:
    return -parameters[20]


def factor(parameters: list[float]) -> float:
    return math.pow(0.9, 1.0 / decay(parameters)) - 1.0


def initial_stability(parameters: list[float], rating: str) -> float:
    return max(parameters[RATINGS[rating] - 1], STABILITY_MIN)


def initial_difficulty(
    parameters: list[float],
    rating: str,
    *,
    should_clamp: bool = True,
) -> float:
    raw = parameters[4] - math.exp(parameters[5] * (RATINGS[rating] - 1)) + 1.0
    if should_clamp:
        return clamp(raw, MIN_DIFFICULTY, MAX_DIFFICULTY)
    return raw


def initial_state(parameters: list[float], rating: str) -> MemoryState:
    return MemoryState(
        stability=initial_stability(parameters, rating),
        difficulty=initial_difficulty(parameters, rating),
    )


def retrievability(parameters: list[float], state: MemoryState, elapsed_days: int) -> float:
    elapsed = max(elapsed_days, 0)
    stability = max(state.stability, STABILITY_MIN)
    return math.pow(1.0 + factor(parameters) * elapsed / stability, decay(parameters))


def next_difficulty(parameters: list[float], current_difficulty: float, rating: str) -> float:
    delta_difficulty = -(parameters[6] * (RATINGS[rating] - 3))
    linear_damping = (10.0 - current_difficulty) * delta_difficulty / 9.0
    easy_initial = initial_difficulty(parameters, "EASY", should_clamp=False)
    next_value = parameters[7] * easy_initial + (1.0 - parameters[7]) * (
        current_difficulty + linear_damping
    )
    return clamp(next_value, MIN_DIFFICULTY, MAX_DIFFICULTY)


def short_term_stability(parameters: list[float], stability: float, rating: str) -> float:
    increase = math.exp(parameters[17] * (RATINGS[rating] - 3 + parameters[18])) * math.pow(
        max(stability, STABILITY_MIN),
        -parameters[19],
    )
    if rating in {"GOOD", "EASY"}:
        increase = max(increase, 1.0)
    return max(stability * increase, STABILITY_MIN)


def next_recall_stability(
    parameters: list[float],
    difficulty: float,
    stability: float,
    recall_probability: float,
    rating: str,
) -> float:
    hard_penalty = parameters[15] if rating == "HARD" else 1.0
    easy_bonus = parameters[16] if rating == "EASY" else 1.0
    next_value = stability * (
        1.0
        + math.exp(parameters[8])
        * (11.0 - difficulty)
        * math.pow(stability, -parameters[9])
        * (math.exp((1.0 - recall_probability) * parameters[10]) - 1.0)
        * hard_penalty
        * easy_bonus
    )
    return max(next_value, STABILITY_MIN)


def next_forget_stability(
    parameters: list[float],
    difficulty: float,
    stability: float,
    recall_probability: float,
) -> float:
    long_term_forget = (
        parameters[11]
        * math.pow(difficulty, -parameters[12])
        * (math.pow(stability + 1.0, parameters[13]) - 1.0)
        * math.exp((1.0 - recall_probability) * parameters[14])
    )
    short_term_forget_cap = stability / math.exp(parameters[17] * parameters[18])
    return max(min(long_term_forget, short_term_forget_cap), STABILITY_MIN)


def next_state(
    parameters: list[float],
    previous_state: MemoryState,
    rating: str,
    elapsed_days: int,
) -> MemoryState:
    recall_probability = retrievability(parameters, previous_state, elapsed_days)
    difficulty = next_difficulty(parameters, previous_state.difficulty, rating)
    if rating == "AGAIN":
        stability = next_forget_stability(
            parameters,
            difficulty,
            previous_state.stability,
            recall_probability,
        )
    else:
        stability = next_recall_stability(
            parameters,
            difficulty,
            previous_state.stability,
            recall_probability,
            rating,
        )
    return MemoryState(stability=stability, difficulty=difficulty)


def next_interval_days(
    parameters: list[float],
    stability: float,
    desired_retention: float,
    maximum_interval: int,
) -> int:
    interval = round(
        (stability / factor(parameters))
        * (math.pow(desired_retention, 1.0 / decay(parameters)) - 1.0)
    )
    return min(max(interval, 1), maximum_interval)


def state_json(state: MemoryState) -> dict[str, float]:
    return {
        "stability": round(state.stability, 12),
        "difficulty": round(state.difficulty, 12),
    }


def base_case(name: str, kind: str) -> dict[str, Any]:
    return {
        "name": name,
        "kind": kind,
        "parameters": DEFAULT_PARAMETERS,
    }


def initial_case(rating: str) -> dict[str, Any]:
    case = base_case(f"initial_{rating.lower()}_default_params", "initial")
    case["rating"] = rating
    case["expectedInitialState"] = state_json(initial_state(DEFAULT_PARAMETERS, rating))
    return case


def review_case(
    name: str,
    previous_state: MemoryState,
    rating: str,
    elapsed_days: int,
    desired_retention: float = 0.9,
    maximum_interval: int = 36500,
) -> dict[str, Any]:
    recall_probability = retrievability(DEFAULT_PARAMETERS, previous_state, elapsed_days)
    state = next_state(DEFAULT_PARAMETERS, previous_state, rating, elapsed_days)
    case = base_case(name, "review")
    case.update(
        {
            "previousState": state_json(previous_state),
            "rating": rating,
            "elapsedDays": elapsed_days,
            "desiredRetention": desired_retention,
            "maximumInterval": maximum_interval,
            "expectedRetrievability": round(recall_probability, 12),
            "expectedNextState": state_json(state),
            "expectedNextIntervalDays": next_interval_days(
                DEFAULT_PARAMETERS,
                state.stability,
                desired_retention,
                maximum_interval,
            ),
        }
    )
    return case


def interval_case(
    name: str,
    stability: float,
    desired_retention: float,
    maximum_interval: int,
) -> dict[str, Any]:
    case = base_case(name, "interval")
    case.update(
        {
            "stability": stability,
            "desiredRetention": desired_retention,
            "maximumInterval": maximum_interval,
            "expectedNextIntervalDays": next_interval_days(
                DEFAULT_PARAMETERS,
                stability,
                desired_retention,
                maximum_interval,
            ),
        }
    )
    return case


def short_term_case(name: str, stability: float, rating: str) -> dict[str, Any]:
    case = base_case(name, "shortTerm")
    case.update(
        {
            "stability": stability,
            "rating": rating,
            "expectedShortTermStability": round(
                short_term_stability(DEFAULT_PARAMETERS, stability, rating),
                12,
            ),
        }
    )
    return case


def validation_case(name: str, target: str, payload: dict[str, Any]) -> dict[str, Any]:
    case = base_case(name, "validation")
    case.update({"target": target, "payload": payload, "expectedError": True})
    return case


def generate_cases() -> list[dict[str, Any]]:
    cases: list[dict[str, Any]] = []
    cases.extend(initial_case(rating) for rating in RATINGS)

    for rating in RATINGS:
        cases.append(
            review_case(
                f"review_{rating.lower()}_after_7_days_medium_state",
                MemoryState(stability=5.0, difficulty=6.0),
                rating,
                7,
            )
        )

    for elapsed_days in [0, 1, 2, 7, 30, 365]:
        cases.append(
            review_case(
                f"review_good_after_{elapsed_days}_days_medium_state",
                MemoryState(stability=5.0, difficulty=6.0),
                "GOOD",
                elapsed_days,
            )
        )

    for label, previous_state in [
        ("low_state", MemoryState(stability=0.05, difficulty=2.0)),
        ("medium_state", MemoryState(stability=5.0, difficulty=6.0)),
        ("high_state", MemoryState(stability=120.0, difficulty=9.0)),
    ]:
        cases.append(review_case(f"review_easy_after_30_days_{label}", previous_state, "EASY", 30))
        cases.append(review_case(f"review_again_after_30_days_{label}", previous_state, "AGAIN", 30))

    for retention in [0.8, 0.9, 0.95]:
        cases.append(
            review_case(
                f"review_good_after_30_days_retention_{str(retention).replace('.', '_')}",
                MemoryState(stability=12.5, difficulty=4.25),
                "GOOD",
                30,
                desired_retention=retention,
            )
        )

    cases.extend(
        [
            interval_case("interval_clamps_to_one_day_for_tiny_stability", 0.001, 0.9, 36500),
            interval_case("interval_clamps_to_maximum_interval", 50000.0, 0.9, 365),
            interval_case("interval_rounding_boundary_down", 2.49, 0.9, 36500),
            interval_case("interval_rounding_boundary_up", 2.51, 0.9, 36500),
            short_term_case("short_term_again_low_stability", 0.05, "AGAIN"),
            short_term_case("short_term_hard_medium_stability", 5.0, "HARD"),
            short_term_case("short_term_good_medium_stability", 5.0, "GOOD"),
            short_term_case("short_term_easy_high_stability", 120.0, "EASY"),
            validation_case(
                "parameters_reject_wrong_length",
                "FsrsParameters.of",
                {"parameters": DEFAULT_PARAMETERS[:-1]},
            ),
            validation_case(
                "parameters_reject_nan",
                "FsrsParameters.of",
                {"parameters": ["NaN"] + DEFAULT_PARAMETERS[1:]},
            ),
            validation_case(
                "review_reject_negative_elapsed_days",
                "FsrsEngine.nextState",
                {"previousState": state_json(MemoryState(5.0, 6.0)), "rating": "GOOD", "elapsedDays": -1},
            ),
            validation_case(
                "state_reject_non_positive_stability",
                "FsrsMemoryState",
                {"stability": 0.0, "difficulty": 6.0},
            ),
            validation_case(
                "state_reject_difficulty_below_minimum",
                "FsrsMemoryState",
                {"stability": 5.0, "difficulty": 0.5},
            ),
            validation_case(
                "interval_reject_bad_desired_retention",
                "FsrsEngine.nextIntervalDays",
                {"stability": 5.0, "desiredRetention": 1.0, "maximumInterval": 36500},
            ),
            validation_case(
                "interval_reject_bad_maximum_interval",
                "FsrsEngine.nextIntervalDays",
                {"stability": 5.0, "desiredRetention": 0.9, "maximumInterval": 0},
            ),
        ]
    )
    return cases


def main() -> None:
    output_path = Path(__file__).resolve().parents[1] / "testdata" / "upstream-reference-cases.json"
    payload = {
        "schemaVersion": 1,
        "generatedBy": "tools/generate_reference_cases.py",
        "reference": {
            "source": "open-spaced-repetition/py-fsrs",
            "observedRelease": "v6.3.1",
            "upstreamCommit": "3abe686e9c058d3f3c00bbeb92e68b71211b2b31",
            "schedulerBlob": "6d42ecb259bbaaa02101f13c5e1b2ec7cdc77eae",
            "observedDate": "2026-05-15",
            "algorithmLabel": "FSRS-6-family 21-parameter snapshot",
            "notes": [
                "Generated from the formula snapshot in latest-fsrs-java-package-plan.md.",
                "No Python or Rust runtime dependency is required by Java tests.",
            ],
        },
        "constants": {
            "stabilityMin": STABILITY_MIN,
            "minDifficulty": MIN_DIFFICULTY,
            "maxDifficulty": MAX_DIFFICULTY,
            "decay": round(decay(DEFAULT_PARAMETERS), 12),
            "factor": round(factor(DEFAULT_PARAMETERS), 12),
        },
        "cases": generate_cases(),
    }
    output_path.write_text(json.dumps(payload, indent=2, sort_keys=True, allow_nan=False) + "\n")


if __name__ == "__main__":
    main()
