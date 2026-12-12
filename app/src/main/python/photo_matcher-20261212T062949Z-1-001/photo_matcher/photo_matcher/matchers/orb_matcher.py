from dataclasses import dataclass
from typing import Any
import cv2
import numpy as np
from ..models import FeatureSet, MatchEvidence
from .base import FeatureMatcher

@dataclass(frozen=True)
class ORBMatcherConfig:
    """ORB特徴点照合とHomography推定の設定。

    Parameters
    ----------
    ratio_threshold : float
        LoweのRatio Testの比率閾値。小さいほど曖昧な対応点を除外する。
    ransac_reprojection_threshold : float
        RANSACでインライアとみなす再投影誤差の上限（ピクセル）。
    confidence : float
        RANSACで正しい変換を得る目標信頼度（0～1）。
    max_iterations : int
        RANSACの最大試行回数。
    grid_rows : int
        特徴点分布を測る画像グリッドの縦分割数。
    grid_cols : int
        特徴点分布を測る画像グリッドの横分割数。
    """
    ratio_threshold: float = 0.85              # 特徴点マッチング（Loweの比率テスト）の閾値（小さいほど厳格に絞り込む）
    ransac_reprojection_threshold: float = 7.0 # RANSACにおける外れ値判定の許容再投影誤差（ピクセル単位）
    confidence: float = 0.995                  # RANSACで正しい変換行列が求められる信頼度（確率）
    max_iterations: int = 2000                 # RANSACの最大反復（試行）回数
    grid_rows: int = 4                         # 画像を分割するグリッドの行数（縦の分割数）
    grid_cols: int = 6                         # 画像を分割するグリッドの列数（横の分割数）


    def __post_init__(self):
        """マッチング設定値が有効な範囲であることを検証する。"""
        if not 0 < self.ratio_threshold < 1:
            raise ValueError("ratio_thresholdは0～1の範囲（端点を除く）にしてください")
        if self.ransac_reprojection_threshold <= 0 or self.max_iterations <= 0:
            raise ValueError("RANSAC設定は正の値にしてください")
        if not 0 < self.confidence < 1 or self.grid_rows <= 0 or self.grid_cols <= 0:
            raise ValueError("confidenceとグリッド設定が不正です")

class ORBFeatureMatcher(FeatureMatcher):
    """BFMatcher(Hamming) + KNN(k=2) + Ratio Test + Homography(RANSAC)。"""
    def __init__(self, config: ORBMatcherConfig | None = None):
        """ORB特徴点マッチャーを初期化する。

        Parameters
        ----------
        config : ORBMatcherConfig or None
            マッチングとRANSACの設定。Noneの場合は標準設定を使う。
        """
        self.config = config or ORBMatcherConfig()

    @staticmethod
    def _occupancy(points: np.ndarray, width: int, height: int, rows: int, cols: int) -> float:
        """画像を分割したグリッドのうち、特徴点が存在する領域の割合を返す。"""
        if len(points) == 0:
            return 0.0
        gx = np.clip((points[:, 0] / width * cols).astype(int), 0, cols - 1)
        gy = np.clip((points[:, 1] / height * rows).astype(int), 0, rows - 1)
        return float(np.unique(gy * cols + gx).size / (rows * cols))

    def _distribution(self, rp, cp, ref, cand) -> dict[str, Any]:
        """参照画像と候補画像それぞれの特徴点分布を計算する。"""
        r, c = self.config.grid_rows, self.config.grid_cols
        return {
            "grid_rows": r, "grid_cols": c,
            "reference_grid_occupancy": self._occupancy(rp, ref.image_width, ref.image_height, r, c),
            "candidate_grid_occupancy": self._occupancy(cp, cand.image_width, cand.image_height, r, c),
        }

    @staticmethod
    def _empty(n=0, rp=None, cp=None, distribution=None,
               reference_size=None, candidate_size=None) -> MatchEvidence:
        """Homographyを推定できない場合の空または部分的な照合結果を作る。"""
        rp = np.empty((0, 2), np.float32) if rp is None else rp
        cp = np.empty((0, 2), np.float32) if cp is None else cp
        return MatchEvidence(
            matched_count=n, inlier_count=0, inlier_ratio=0.0,
            reference_points=rp, candidate_points=cp,
            inlier_mask=np.zeros(n, dtype=bool), homography=None,
            reprojection_error=None, distribution=distribution or {},
            matcher_name="ORB_BF_HAMMING",
            reference_size=reference_size,
            candidate_size=candidate_size,
        )

    def match(self, reference: FeatureSet, candidate: FeatureSet) -> MatchEvidence:
        """BFMatcher、Ratio Test、RANSACで2画像の特徴点を対応付ける。"""
        if reference.extractor_name != "ORB" or candidate.extractor_name != "ORB":
            raise ValueError("ORBのFeatureSetのみ照合できます")
        if reference.descriptors.dtype != np.uint8 or candidate.descriptors.dtype != np.uint8:
            raise TypeError("ORB特徴量はuint8である必要があります")
        if reference.descriptors.shape[1] != candidate.descriptors.shape[1]:
            raise ValueError("特徴量の次元が一致しません")
        sizes = ((reference.image_width, reference.image_height),
                 (candidate.image_width, candidate.image_height))
        if reference.feature_count < 2 or candidate.feature_count < 2:
            return self._empty(reference_size=sizes[0], candidate_size=sizes[1])

        wta1 = int(reference.extractor_config.get("wta_k", 2))
        wta2 = int(candidate.extractor_config.get("wta_k", 2))
        if wta1 != wta2:
            raise ValueError("両画像のORB WTA_K設定が異なります")
        norm = cv2.NORM_HAMMING2 if wta1 in (3, 4) else cv2.NORM_HAMMING
        bf = cv2.BFMatcher(norm, crossCheck=False)
        try:
            pairs = bf.knnMatch(reference.descriptors, candidate.descriptors, k=2)
        except cv2.error:
            return self._empty(reference_size=sizes[0], candidate_size=sizes[1])

        # Lowe's Ratio Test
        good = [p[0] for p in pairs if len(p) == 2 and
                p[0].distance < self.config.ratio_threshold * p[1].distance]
        if not good:
            return self._empty(reference_size=sizes[0], candidate_size=sizes[1])

        rp = np.asarray([reference.keypoints[m.queryIdx] for m in good], np.float32)
        cp = np.asarray([candidate.keypoints[m.trainIdx] for m in good], np.float32)
        n = len(good)
        distribution = self._distribution(rp, cp, reference, candidate)
        if n < 4:
            return self._empty(n, rp, cp, distribution, sizes[0], sizes[1])

        try:
            H, mask = cv2.findHomography(
                rp, cp, cv2.RANSAC, self.config.ransac_reprojection_threshold,
                maxIters=self.config.max_iterations, confidence=self.config.confidence
            )
        except cv2.error:
            H, mask = None, None
        if H is None or mask is None:
            return self._empty(n, rp, cp, distribution, sizes[0], sizes[1])

        inliers = mask.reshape(-1).astype(bool)
        count = int(inliers.sum())
        ratio = float(count / n)
        error = None
        if count:
            try:
                projected = cv2.perspectiveTransform(rp[inliers].reshape(-1, 1, 2), H).reshape(-1, 2)
                error = float(np.mean(np.linalg.norm(projected - cp[inliers], axis=1)))
            except cv2.error:
                pass
        # 分布はRANSACで残った点についても記録する。
        distribution = self._distribution(rp[inliers], cp[inliers], reference, candidate)
        return MatchEvidence(
            matched_count=n, inlier_count=count, inlier_ratio=ratio,
            reference_points=rp, candidate_points=cp, inlier_mask=inliers,
            homography=H, reprojection_error=error, distribution=distribution,
            matcher_name="ORB_BF_HAMMING",
            reference_size=sizes[0],
            candidate_size=sizes[1],
        )
