from dataclasses import dataclass, asdict
from typing import Any
import cv2
import numpy as np
from ..models import FeatureSet
from .base import FeatureExtractor

@dataclass(frozen=True)
class ORBConfig:
    max_features: int = 800 #特徴点の最大数
    scale_factor: float = 1.2
    n_levels: int = 8
    edge_threshold: int = 31
    first_level: int = 0
    wta_k: int = 2
    patch_size: int = 31
    fast_threshold: int = 20
    max_image_side: int = 800

    def __post_init__(self):
        if self.max_features <= 0 or self.n_levels <= 0 or self.max_image_side <= 0:
            raise ValueError("特徴点数、レベル数、画像長辺は正の値にしてください")
        if self.scale_factor <= 1.0:
            raise ValueError("scale_factorは1.0より大きくしてください")
        if self.wta_k not in (2, 3, 4):
            raise ValueError("wta_kは2、3、4のいずれかにしてください")

class ORBFeatureExtractor(FeatureExtractor):
    """BGR/BGRA/グレースケール画像からORB特徴を抽出。"""
    def __init__(self, config: ORBConfig | None = None):
        self.config = config or ORBConfig()
        c = self.config
        self._orb = cv2.ORB_create(
            nfeatures=c.max_features, scaleFactor=c.scale_factor,
            nlevels=c.n_levels, edgeThreshold=c.edge_threshold,
            firstLevel=c.first_level, WTA_K=c.wta_k,
            scoreType=cv2.ORB_HARRIS_SCORE, patchSize=c.patch_size,
            fastThreshold=c.fast_threshold,
        )

    @staticmethod
    def _to_gray(image: np.ndarray) -> np.ndarray:
        if not isinstance(image, np.ndarray) or image.size == 0:
            raise ValueError("空でないNumPy画像を指定してください")
        if image.dtype != np.uint8:
            raise TypeError("画像dtypeはuint8にしてください")
        if image.ndim == 2:
            return image
        if image.ndim == 3 and image.shape[2] == 3:
            return cv2.cvtColor(image, cv2.COLOR_BGR2GRAY)
        if image.ndim == 3 and image.shape[2] == 4:
            return cv2.cvtColor(image, cv2.COLOR_BGRA2GRAY)
        raise ValueError("画像はグレースケール、BGR、BGRAのいずれかにしてください")

    def extract(self, image: np.ndarray) -> FeatureSet:
        gray = self._to_gray(image)
        h, w = gray.shape[:2]
        scale = min(1.0, self.config.max_image_side / float(max(w, h)))
        if scale < 1.0:
            size = (max(1, round(w * scale)), max(1, round(h * scale)))
            work = cv2.resize(gray, size, interpolation=cv2.INTER_AREA)
        else:
            work = gray

        keypoints, descriptors = self._orb.detectAndCompute(work, None)
        if keypoints:
            coords = np.asarray([kp.pt for kp in keypoints], dtype=np.float32)
            if scale < 1.0:
                coords /= scale  # 元画像座標へ戻す
        else:
            coords = np.empty((0, 2), dtype=np.float32)
        if descriptors is None:
            descriptors = np.empty((0, 32), dtype=np.uint8)

        cfg: dict[str, Any] = asdict(self.config)
        cfg.update({"opencv_version": cv2.__version__, "resize_scale": scale,
                    "processed_width": int(work.shape[1]), "processed_height": int(work.shape[0])})
        return FeatureSet(coords, descriptors, w, h, "ORB", cfg)
