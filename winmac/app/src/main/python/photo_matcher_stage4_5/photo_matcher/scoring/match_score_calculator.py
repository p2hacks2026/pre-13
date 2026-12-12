"""場所一致度・構図一致度を統合して最終判定する。OpenCVには依存しない。"""
from __future__ import annotations
from ..models import ComparisonResult, MatchPolicy, MatchResult, MatchStatus, MatchEvidence


class MatchScoreCalculator:
    """ComparisonResultを統合し、4種類の判定を返す。

    place_score / composition_scoreは0～100のスコアであり、確率ではない。
    min_matched_count / min_inlier_countの検査用にMatchEvidenceは任意で受け取る。
    """
    def __init__(self, policy: MatchPolicy | None = None):
        self.policy = policy or MatchPolicy()

    @staticmethod
    def _is_insufficient(result: ComparisonResult) -> bool:
        return bool(result.metrics.get("insufficient_data", False))

    def calculate(
        self,
        place: ComparisonResult,
        composition: ComparisonResult,
        evidence: MatchEvidence | None = None,
        policy: MatchPolicy | None = None,
    ) -> MatchResult:
        p = policy or self.policy
        details = {
            "place_metrics": dict(place.metrics),
            "composition_metrics": dict(composition.metrics),
            "thresholds": {
                "min_place_score": p.min_place_score,
                "min_composition_score": p.min_composition_score,
                "min_matched_count": p.min_matched_count,
                "min_inlier_count": p.min_inlier_count,
            },
        }

        # 場所比較自体が成立しない場合は判定不能。構図側の不足は後で判定する。
        if self._is_insufficient(place):
            details["reason"] = "場所比較に必要なデータが不足しています"
            return MatchResult(place.score, composition.score, None,
                               MatchStatus.INSUFFICIENT_DATA, details)

        if evidence is not None:
            details["matched_count"] = evidence.matched_count
            details["inlier_count"] = evidence.inlier_count
            if (evidence.matched_count < p.min_matched_count or
                    evidence.inlier_count < p.min_inlier_count):
                details["reason"] = "対応点数またはインライア数が判定基準に達していません"
                return MatchResult(place.score, composition.score, None,
                                   MatchStatus.INSUFFICIENT_DATA, details)
        else:
            # Comparatorのmetricsに件数が含まれている場合はそれも検査する。
            matched = place.metrics.get("matched_count")
            inliers = place.metrics.get("inlier_count")
            if ((matched is not None and matched < p.min_matched_count) or
                    (inliers is not None and inliers < p.min_inlier_count)):
                details["reason"] = "対応点数またはインライア数が判定基準に達していません"
                return MatchResult(place.score, composition.score, None,
                                   MatchStatus.INSUFFICIENT_DATA, details)

        # 場所スコアだけで不一致と判断できる場合、構図データ不足でもNOT_MATCHにできる。
        if place.score < p.min_place_score:
            details["place_threshold_passed"] = False
            details["composition_threshold_passed"] = (
                None if self._is_insufficient(composition)
                else composition.score >= p.min_composition_score
            )
            details["reason"] = "場所一致度が基準未満です"
            return MatchResult(place.score, composition.score, None,
                               MatchStatus.NOT_MATCH, details)

        if self._is_insufficient(composition):
            details["reason"] = "構図比較に必要なデータが不足しています"
            return MatchResult(place.score, composition.score, None,
                               MatchStatus.INSUFFICIENT_DATA, details)

        weight_sum = p.place_weight + p.composition_weight
        final_score = (
            p.place_weight * place.score +
            p.composition_weight * composition.score
        ) / weight_sum
        details["weights"] = {
            "place": p.place_weight,
            "composition": p.composition_weight,
        }
        details["place_threshold_passed"] = place.score >= p.min_place_score
        details["composition_threshold_passed"] = composition.score >= p.min_composition_score

        if place.score < p.min_place_score:
            status = MatchStatus.NOT_MATCH
            details["reason"] = "場所一致度が基準未満です"
        elif composition.score < p.min_composition_score:
            status = MatchStatus.SAME_PLACE_DIFFERENT_COMPOSITION
            details["reason"] = "場所は一致していますが、構図一致度が基準未満です"
        else:
            status = MatchStatus.MATCH
            details["reason"] = "場所・構図の両方が基準を満たしました"

        return MatchResult(place.score, composition.score, final_score, status, details)

    # 呼び出し側にとって自然な別名も提供。
    def calculate_score(self, place: ComparisonResult, composition: ComparisonResult,
                        evidence: MatchEvidence | None = None,
                        policy: MatchPolicy | None = None) -> MatchResult:
        return self.calculate(place, composition, evidence, policy)
