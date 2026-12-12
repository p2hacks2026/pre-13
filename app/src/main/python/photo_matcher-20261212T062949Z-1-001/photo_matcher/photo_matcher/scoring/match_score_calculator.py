"""場所一致度と構図一致度を合計し、最終判定を行う。"""
from __future__ import annotations

from ..models import ComparisonResult, MatchPolicy, MatchResult, MatchStatus, MatchEvidence


class MatchScoreCalculator:
    """2種類の比較スコアを合計200点満点で統合する。

    場所一致度と構図一致度はそれぞれ0～100点であり、確率ではない。
    合計が ``MatchPolicy.min_total_score`` 以上ならMATCHと判定する。
    """

    def __init__(self, policy: MatchPolicy | None = None):
        """スコア計算器を初期化する。

        Parameters
        ----------
        policy : MatchPolicy or None, default=None
            判定閾値と最低対応点数の設定。Noneの場合は標準設定を使う。
        """
        self.policy = policy or MatchPolicy()

    @staticmethod
    def _is_insufficient(result: ComparisonResult) -> bool:
        """比較結果がデータ不足を示しているか確認する。

        Parameters
        ----------
        result : ComparisonResult
            場所または構図の比較結果。

        Returns
        -------
        bool
            ``insufficient_data`` が真ならTrue。
        """
        return bool(result.metrics.get("insufficient_data", False))

    def calculate(
        self,
        place: ComparisonResult,
        composition: ComparisonResult,
        evidence: MatchEvidence | None = None,
        policy: MatchPolicy | None = None,
    ) -> MatchResult:
        """場所・構図スコアを合計し、一致／不一致を判定する。

        Parameters
        ----------
        place : ComparisonResult
            場所一致度の比較結果（0～100点）。
        composition : ComparisonResult
            構図一致度の比較結果（0～100点）。
        evidence : MatchEvidence or None, default=None
            特徴点の対応数・インライア数を確認するための照合情報。
        policy : MatchPolicy or None, default=None
            この呼び出しだけに適用する判定設定。Noneの場合は初期設定を使う。

        Returns
        -------
        MatchResult
            場所スコア、構図スコア、合計（0～200点）、判定状態、詳細情報。

        Notes
        -----
        場所または構図の比較が成立しない場合や、最低対応点数に満たない場合は
        ``INSUFFICIENT_DATA`` を返す。十分なデータがある場合は両スコアを単純加算し、
        合計が閾値以上なら ``MATCH``、未満なら ``NOT_MATCH`` とする。
        """
        p = policy or self.policy
        details = {
            "place_metrics": dict(place.metrics),
            "composition_metrics": dict(composition.metrics),
            "thresholds": {
                "min_total_score": p.min_total_score,
                "min_matched_count": p.min_matched_count,
                "min_inlier_count": p.min_inlier_count,
            },
        }

        if self._is_insufficient(place) or self._is_insufficient(composition):
            details["reason"] = "場所比較または構図比較に必要なデータが不足しています"
            return MatchResult(place.score, composition.score, None,
                               MatchStatus.INSUFFICIENT_DATA, details)

        if evidence is not None:
            matched_count = evidence.matched_count
            inlier_count = evidence.inlier_count
        else:
            matched_count = place.metrics.get("matched_count")
            inlier_count = place.metrics.get("inlier_count")

        if matched_count is not None:
            details["matched_count"] = matched_count
        if inlier_count is not None:
            details["inlier_count"] = inlier_count
        if ((matched_count is not None and matched_count < p.min_matched_count) or
                (inlier_count is not None and inlier_count < p.min_inlier_count)):
            details["reason"] = "対応点数またはインライア数が判定基準に達していません"
            return MatchResult(place.score, composition.score, None,
                               MatchStatus.INSUFFICIENT_DATA, details)

        # 各スコアは0～100点なので、単純加算した合計は0～200点。
        total_score = float(place.score + composition.score)
        details["total_score"] = total_score
        details["max_total_score"] = 200.0
        details["score_formula"] = "place_score + composition_score"
        details["threshold_passed"] = total_score >= p.min_total_score

        if total_score >= p.min_total_score:
            status = MatchStatus.MATCH
            details["reason"] = "場所・構図スコアの合計が判定基準を満たしました"
        else:
            status = MatchStatus.NOT_MATCH
            details["reason"] = "場所・構図スコアの合計が判定基準未満です"

        return MatchResult(place.score, composition.score, total_score, status, details)

    def calculate_score(
        self,
        place: ComparisonResult,
        composition: ComparisonResult,
        evidence: MatchEvidence | None = None,
        policy: MatchPolicy | None = None,
    ) -> MatchResult:
        """``calculate`` と同じ処理を行う互換用メソッド。

        Parameters
        ----------
        place : ComparisonResult
            場所一致度の比較結果。
        composition : ComparisonResult
            構図一致度の比較結果。
        evidence : MatchEvidence or None, default=None
            特徴点の照合情報。
        policy : MatchPolicy or None, default=None
            呼び出し単位の判定設定。

        Returns
        -------
        MatchResult
            合計スコアと最終判定。
        """
        return self.calculate(place, composition, evidence, policy)
