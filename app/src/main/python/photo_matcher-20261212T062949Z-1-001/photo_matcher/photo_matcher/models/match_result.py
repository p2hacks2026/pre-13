from dataclasses import dataclass, field
from enum import Enum
from typing import Any

class MatchStatus(str, Enum):
    """写真照合の最終状態。"""
    NOT_MATCH = "NOT_MATCH"
    SAME_PLACE_DIFFERENT_COMPOSITION = "SAME_PLACE_DIFFERENT_COMPOSITION"
    MATCH = "MATCH"
    INSUFFICIENT_DATA = "INSUFFICIENT_DATA"

@dataclass
class ComparisonResult:
    """場所または構図の比較スコアと評価指標を保持する。"""
    score: float
    metrics: dict[str, Any] = field(default_factory=dict)

    def __post_init__(self):
        """比較スコアが0～100点の範囲であることを検証する。"""
        if not 0 <= self.score <= 100:
            raise ValueError("scoreは0～100にしてください")

@dataclass
class MatchResult:
    """場所点・構図点・合計点・判定状態・詳細情報を保持する。

    Notes
    -----
    ``final_score`` は場所点と構図点の合計であり、最大200点。
    比較不能の場合は ``None`` になる。
    """
    place_score: float | None
    composition_score: float | None
    final_score: float | None
    status: MatchStatus
    details: dict[str, Any] = field(default_factory=dict)
