from dataclasses import dataclass, field
from typing import Any
import numpy as np

@dataclass
class FeatureSet:
    """1枚の画像から抽出した特徴点・記述子・画像情報を保持する。"""
    """抽出特徴。keypointsは処理画像（縮小後）のピクセル座標の(N, 2)。"""
    keypoints: np.ndarray
    descriptors: np.ndarray
    image_width: int
    image_height: int
    extractor_name: str
    extractor_config: dict[str, Any] = field(default_factory=dict)

    def __post_init__(self):
        """特徴点配列・記述子配列・画像サイズの整合性を検証する。"""
        self.keypoints = np.asarray(self.keypoints, dtype=np.float32)
        self.descriptors = np.asarray(self.descriptors)
        if self.keypoints.ndim != 2 or self.keypoints.shape[1] != 2:
            raise ValueError("keypointsは(N, 2)で指定してください")
        if self.descriptors.ndim != 2 or len(self.keypoints) != len(self.descriptors):
            raise ValueError("descriptorsは2次元で、特徴点数と行数が一致する必要があります")
        if self.image_width <= 0 or self.image_height <= 0:
            raise ValueError("画像サイズは正の値にしてください")
        if not self.extractor_name:
            raise ValueError("extractor_nameが必要です")

    @property
    def feature_count(self) -> int:
        """抽出された特徴点の数を返す。"""
        return int(len(self.keypoints))
