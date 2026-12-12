"""最終判定に使用する閾値を定義する。"""
from dataclasses import dataclass


@dataclass(frozen=True)
class MatchPolicy:
    """写真一致判定の設定値。

    Parameters
    ----------
    min_total_score : float, default=70.0
        場所一致度と構図一致度の合計（最大200点）に対する一致判定の下限。
    min_matched_count : int, default=8
        比較を成立させるために必要な特徴点の対応数の最小値。
    min_inlier_count : int, default=6
        RANSACで外れ値を除去した後に必要なインライア数の最小値。
    """

    min_total_score: float = 70.0
    min_matched_count: int = 8
    min_inlier_count: int = 4

    def __post_init__(self) -> None:
        """設定値が許容範囲内であることを検証する。

        Raises
        ------
        ValueError
            合計スコア閾値が0～200の範囲外、または特徴点数の閾値が負の場合。
        """
        if not 0 <= self.min_total_score <= 200:
            raise ValueError("合計スコア閾値は0～200にしてください")
        if self.min_matched_count < 0 or self.min_inlier_count < 0:
            raise ValueError("特徴点数の閾値は0以上にしてください")
