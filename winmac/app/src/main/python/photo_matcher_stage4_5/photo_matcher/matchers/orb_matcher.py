from dataclasses import dataclass
from typing import Any
import cv2
import numpy as np
from ..models import FeatureSet, MatchEvidence
from .base import FeatureMatcher

@dataclass(frozen=True)
class ORBMatcherConfig:
    ratio_threshold: float = 0.75
    ransac_reprojection_threshold: float = 5.0
    confidence: float = 0.995
    max_iterations: int = 2000
    grid_rows: int = 4
    grid_cols: int = 4

    def __post_init__(self):
        if not 0 < self.ratio_threshold < 1:
            raise ValueError("ratio_thresholdは0～1の範囲（端点を除く）にしてください")
        if self.ransac_reprojection_threshold <= 0 or self.max_iterations <= 0:
            raise ValueError("RANSAC設定は正の値にしてください")
        if not 0 < self.confidence < 1 or self.grid_rows <= 0 or self.grid_cols <= 0:
            raise ValueError("confidenceとグリッド設定が不正です")

class ORBFeatureMatcher(FeatureMatcher):
    """BFMatcher(Hamming) + KNN(k=2) + Ratio Test + Homography(RANSAC)。"""
    def __init__(self, config: ORBMatcherConfig | None = None):
        self.config = config or ORBMatcherConfig()

    @staticmethod
    def _occupancy(points: np.ndarray, width: int, height: int, rows: int, cols: int) -> float:
        if len(points) == 0:
            return 0.0
        gx = np.clip((points[:, 0] / width * cols).astype(int), 0, cols - 1)
        gy = np.clip((points[:, 1] / height * rows).astype(int), 0, rows - 1)
        return float(np.unique(gy * cols + gx).size / (rows * cols))

    def _distribution(self, rp, cp, ref, cand) -> dict[str, Any]:
        r, c = self.config.grid_rows, self.config.grid_cols
        return {
            "grid_rows": r, "grid_cols": c,
            "reference_grid_occupancy": self._occupancy(rp, ref.image_width, ref.image_height, r, c),
            "candidate_grid_occupancy": self._occupancy(cp, cand.image_width, cand.image_height, r, c),
        }

    @staticmethod
    def _empty(n=0, rp=None, cp=None, distribution=None,
               reference_size=None, candidate_size=None) -> MatchEvidence:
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
