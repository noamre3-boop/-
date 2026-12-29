"""Small, deterministic helpers used by the model quiz benchmark."""

import re
from collections.abc import Callable, Sequence
from typing import TypeVar

T = TypeVar("T")


def collect_exact(fetch_rows: Callable[[int], Sequence[T]], n: int, chunk_size: int = 6) -> list[T]:
    """Fetch exactly *n* rows, or fail instead of reporting a partial sample."""
    if n < 0:
        raise ValueError("n must be non-negative")
    if chunk_size <= 0:
        raise ValueError("chunk_size must be positive")

    out: list[T] = []
    while len(out) < n:
        requested = min(chunk_size, n - len(out))
        batch = list(fetch_rows(requested))
        if len(batch) != requested:
            raise RuntimeError(f"dataset returned {len(batch)} rows; requested {requested}")
        out.extend(batch)
    return out


_ANSWER_LABEL = re.compile(
    r"(?im)^[ \t]*(?:(?:final[ \t]+)?answer|תשובה)[ \t]*(?::|[-–—])[ \t]*[\[(]?([A-J])(?:[\]).:]|\b)"
)
_BARE_FINAL_CHOICE = re.compile(r"^[\[(]?([A-J])[\]).:]?$", re.IGNORECASE)


def final_answer(text: str) -> str:
    """Read a labeled multiple-choice answer, never an arbitrary reasoning token."""
    matches = list(_ANSWER_LABEL.finditer(text))
    if matches:
        return matches[-1].group(1).upper()

    final_line = next((line.strip() for line in reversed(text.splitlines()) if line.strip()), "")
    match = _BARE_FINAL_CHOICE.fullmatch(final_line)
    return match.group(1).upper() if match else ""
