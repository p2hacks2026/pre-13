"""対応点の強さ・広がり・幾何学的一貫性から同一場所らしさを評価する。"""
from dataclasses import dataclass
from ..models import MatchEvidence, ComparisonResult
from .base import BasePhotoComparator


@dataclass(frozen=True)
class PlaceComparatorConfig:
    """場所一致度の重みと正規化基準。初期値は実データで調整する仮値。"""
    inlier_count_saturation: int = 40
    min_reliable_inliers: int = 8
    count_weight: float = 0.30
    ratio_weight: float = 0.30
    distribution_weight: float = 0.20
    geometry_weight: float = 0.20
    target_inlier_ratio: float = 0.75
    target_grid_occupancy: float = 0.25
    ideal_reprojection_error: float = 1.5
    max_reprojection_error: float = 8.0

    def __post_init__(self):
        weights = (self.count_weight, self.ratio_weight,
                   self.distribution_weight, self.geometry_weight)
        if any(w < 0 for w in weights) or sum(weights) <= 0:
            raise ValueError("各重みは0以上、合計は0より大きくしてください")
        if self.inlier_count_saturation <= 0 or self.min_reliable_inliers < 4:
            raise ValueError("インライア数の設定が不正です")
        if not 0 < self.target_inlier_ratio <= 1:
            raise ValueError("target_inlier_ratioは0より大きく1以下にしてください")
        if not 0 < self.target_grid_occupancy <= 1:
            raise ValueError("target_grid_occupancyは0より大きく1以下にしてください")
        if self.ideal_reprojection_error < 0 or self.max_reprojection_error <= self.ideal_reprojection_error:
            raise ValueError("再投影誤差の設定が不正です")


class PlaceComparator(BasePhotoComparator):
    """同じ建物・景観が写っている可能性を0～100で評価する。"""

    def __init__(self, config: PlaceComparatorConfig | None = None):
        self.config = config or PlaceComparatorConfig()

    @staticmethod
    def _clamp01(value: float) -> float:
        return max(0.0, min(1.0, float(value)))

    def compare(self, evidence: MatchEvidence) -> ComparisonResult:
        c = self.config
        if evidence.inlier_count < 4 or not evidence.has_homography:
            return ComparisonResult(0.0, {
                "insufficient_data": True,
                "reason": "Homography推定に必要なインライアが不足しています",
                "inlier_count": evidence.inlier_count,
                "matched_count": evidence.matched_count,
            })

        # 点数が飽和値に達したら、それ以上は点数面の加点を抑える。
        count_score = self._clamp01(evidence.inlier_count / c.inlier_count_saturation)

        ratio_score = self._clamp01(evidence.inlier_ratio / c.target_inlier_ratio)

        ref_occ = float(evidence.distribution.get("reference_grid_occupancy", 0.0))
        cand_occ = float(evidence.distribution.get("candidate_grid_occupancy", 0.0))
        # 両画像のうち、分布が狭い側を採用する。
        distribution_score = self._clamp01(min(ref_occ, cand_occ) / c.target_grid_occupancy)

        error = evidence.reprojection_error
        if error is None:
            geometry_score = 0.0
        else:
            geometry_score = self._clamp01(
                (c.max_reprojection_error - error) /
                (c.max_reprojection_error - c.ideal_reprojection_error)
            )

        weights = {
            "inlier_count": c.count_weight,
            "inlier_ratio": c.ratio_weight,
            "distribution": c.distribution_weight,
            "geometry": c.geometry_weight,
        }
        values = {
            "inlier_count": count_score,
            "inlier_ratio": ratio_score,
            "distribution": distribution_score,
            "geometry": geometry_score,
        }
        weight_sum = sum(weights.values())
        score = 100.0 * sum(weights[k] * values[k] for k in weights) / weight_sum

        # 数が極端に少ない場合に高得点だけで誤判定しないための安全弁。
        if evidence.inlier_count < c.min_reliable_inliers:
            score = min(score, 49.0)

        return ComparisonResult(score, {
            "insufficient_data": False,
            "matched_count": evidence.matched_count,
            "inlier_count": evidence.inlier_count,
            "inlier_count_score": count_score * 100.0,
            "inlier_ratio_score": ratio_score * 100.0,
            "distribution_score": distribution_score * 100.0,
            "geometry_score": geometry_score * 100.0,
            "reference_grid_occupancy": ref_occ,
            "candidate_grid_occupancy": cand_occ,
            "reprojection_error": error,
            "weights": weights,
        })
