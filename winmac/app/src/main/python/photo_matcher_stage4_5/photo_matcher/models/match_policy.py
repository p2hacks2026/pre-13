from dataclasses import dataclass

@dataclass(frozen=True)
class MatchPolicy:
    place_weight: float = 0.6
    composition_weight: float = 0.4
    min_place_score: float = 60.0
    min_composition_score: float = 50.0
    min_matched_count: int = 8
    min_inlier_count: int = 6

    def __post_init__(self):
        if self.place_weight < 0 or self.composition_weight < 0 or self.place_weight + self.composition_weight <= 0:
            raise ValueError("重みは0以上、合計は0より大きくしてください")
        if not 0 <= self.min_place_score <= 100 or not 0 <= self.min_composition_score <= 100:
            raise ValueError("スコア閾値は0～100にしてください")
        if self.min_matched_count < 0 or self.min_inlier_count < 0:
            raise ValueError("特徴点数の閾値は0以上にしてください")
