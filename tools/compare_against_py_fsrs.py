#!/usr/bin/env python3
"""Compare generated Java golden cases against py-fsrs.

Run this from the repository root with py-fsrs installed, for example:

    python3 -m venv /tmp/fsrs_ref
    /tmp/fsrs_ref/bin/pip install fsrs==6.3.1
    /tmp/fsrs_ref/bin/python tools/compare_against_py_fsrs.py
"""

from __future__ import annotations

import json
import math
from pathlib import Path
from typing import Any

from fsrs import Rating, Scheduler


TOLERANCE = 1e-9
REFERENCE_CASES = Path("testdata/upstream-reference-cases.json")


def rating(name: str) -> Rating:
    return {
        "AGAIN": Rating.Again,
        "HARD": Rating.Hard,
        "GOOD": Rating.Good,
        "EASY": Rating.Easy,
    }[name]


def assert_close(name: str, field: str, expected: float, actual: float) -> None:
    if not math.isclose(expected, actual, rel_tol=0.0, abs_tol=TOLERANCE):
        raise AssertionError(f"{name} {field}: expected {expected}, got {actual}")


def retrievability(scheduler: Scheduler, stability: float, elapsed_days: int) -> float:
    return (1.0 + scheduler._FACTOR * elapsed_days / stability) ** scheduler._DECAY


def scheduler_for(case: dict[str, Any]) -> Scheduler:
    return Scheduler(
        parameters=case["parameters"],
        desired_retention=case.get("desiredRetention", 0.9),
        maximum_interval=case.get("maximumInterval", 36500),
        enable_fuzzing=False,
    )


def compare_initial(case: dict[str, Any]) -> None:
    scheduler = scheduler_for(case)
    fsrs_rating = rating(case["rating"])
    expected = case["expectedInitialState"]
    assert_close(case["name"], "initial stability", expected["stability"], scheduler._initial_stability(rating=fsrs_rating))
    assert_close(case["name"], "initial difficulty", expected["difficulty"], scheduler._initial_difficulty(rating=fsrs_rating, clamp=True))


def compare_review(case: dict[str, Any]) -> None:
    scheduler = scheduler_for(case)
    previous = case["previousState"]
    fsrs_rating = rating(case["rating"])
    actual_retrievability = retrievability(scheduler, previous["stability"], case["elapsedDays"])
    next_difficulty = scheduler._next_difficulty(difficulty=previous["difficulty"], rating=fsrs_rating)
    next_stability = scheduler._next_stability(
        difficulty=next_difficulty,
        stability=previous["stability"],
        retrievability=actual_retrievability,
        rating=fsrs_rating,
    )
    assert_close(case["name"], "retrievability", case["expectedRetrievability"], actual_retrievability)
    assert_close(case["name"], "next stability", case["expectedNextState"]["stability"], next_stability)
    assert_close(case["name"], "next difficulty", case["expectedNextState"]["difficulty"], next_difficulty)
    actual_interval = scheduler._next_interval(stability=next_stability)
    if case["expectedNextIntervalDays"] != actual_interval:
        raise AssertionError(f"{case['name']} interval: expected {case['expectedNextIntervalDays']}, got {actual_interval}")


def compare_interval(case: dict[str, Any]) -> None:
    scheduler = scheduler_for(case)
    actual = scheduler._next_interval(stability=case["stability"])
    if case["expectedNextIntervalDays"] != actual:
        raise AssertionError(f"{case['name']} interval: expected {case['expectedNextIntervalDays']}, got {actual}")


def compare_short_term(case: dict[str, Any]) -> None:
    scheduler = scheduler_for(case)
    actual = scheduler._short_term_stability(stability=case["stability"], rating=rating(case["rating"]))
    assert_close(case["name"], "short-term stability", case["expectedShortTermStability"], actual)


def main() -> None:
    payload = json.loads(REFERENCE_CASES.read_text())
    compared = 0
    for case in payload["cases"]:
        kind = case["kind"]
        if kind == "initial":
            compare_initial(case)
        elif kind == "review":
            compare_review(case)
        elif kind == "interval":
            compare_interval(case)
        elif kind == "shortTerm":
            compare_short_term(case)
        elif kind == "validation":
            continue
        else:
            raise AssertionError(f"Unknown case kind: {kind}")
        compared += 1
    print(f"Compared {compared} generated cases against py-fsrs.")


if __name__ == "__main__":
    main()
