from dataclasses import dataclass, field
from typing import Any
import numpy as np


@dataclass
class MatchEvidence:
    """特徴点の対応結果、RANSAC結果、Homographyなどを保持する。"""
    """Ratio Test通過点とRANSAC検証結果。座標は元画像ピクセル基準。"""
    matched_count: int
    inlier_count: int
    inlier_ratio: float
    reference_points: np.ndarray
    candidate_points: np.ndarray
    inlier_mask: np.ndarray
    homography: np.ndarray | None
    reprojection_error: float | None
    distribution: dict[str, Any] = field(default_factory=dict)
    matcher_name: str = ""
    # 構図比較で画像領域を評価するために必要。値の順序は(width, height)。
    reference_size: tuple[int, int] | None = None
    candidate_size: tuple[int, int] | None = None

    def __post_init__(self):
        """対応点数や配列形状などの整合性を検証する。"""
        self.reference_points = np.asarray(self.reference_points, dtype=np.float32)
        self.candidate_points = np.asarray(self.candidate_points, dtype=np.float32)
        self.inlier_mask = np.asarray(self.inlier_mask, dtype=bool)
        n = self.matched_count
        if n < 0:
            raise ValueError("matched_countは0以上にしてください")
        if self.reference_points.shape != (n, 2) or self.candidate_points.shape != (n, 2):
            raise ValueError("対応点配列の形状がmatched_countと一致しません")
        if self.inlier_mask.shape != (n,):
            raise ValueError("inlier_maskの要素数が一致しません")
        if not 0 <= self.inlier_count <= n:
            raise ValueError("inlier_countが不正です")
        if not 0.0 <= self.inlier_ratio <= 1.0:
            raise ValueError("inlier_ratioは0～1にしてください")
        if int(self.inlier_mask.sum()) != self.inlier_count:
            raise ValueError("inlier_maskのTrue数とinlier_countが一致しません")
        if self.homography is not None:
            self.homography = np.asarray(self.homography, dtype=np.float64)
            if self.homography.shape != (3, 3):
                raise ValueError("homographyは3×3行列にしてください")
        for size_name in ("reference_size", "candidate_size"):
            size = getattr(self, size_name)
            if size is not None:
                if len(size) != 2 or int(size[0]) <= 0 or int(size[1]) <= 0:
                    raise ValueError(f"{size_name}は正の(width, height)で指定してください")
                setattr(self, size_name, (int(size[0]), int(size[1])))

    @property
    def has_homography(self) -> bool:
        """有効なHomography行列を保持しているか返す。"""
        return self.homography is not None
