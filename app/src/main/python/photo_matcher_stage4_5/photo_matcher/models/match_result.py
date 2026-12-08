from dataclasses import dataclass, field
from enum import Enum
from typing import Any

class MatchStatus(str, Enum):
    NOT_MATCH = "NOT_MATCH"
    SAME_PLACE_DIFFERENT_COMPOSITION = "SAME_PLACE_DIFFERENT_COMPOSITION"
    MATCH = "MATCH"
    INSUFFICIENT_DATA = "INSUFFICIENT_DATA"

@dataclass
class ComparisonResult:
    score: float
    metrics: dict[str, Any] = field(default_factory=dict)

    def __post_init__(self):
        if not 0 <= self.score <= 100:
            raise ValueError("scoreは0～100にしてください")

@dataclass
class MatchResult:
    place_score: float | None
    composition_score: float | None
    final_score: float | None
    status: MatchStatus
    details: dict[str, Any] = field(default_factory=dict)
