from dataclasses import dataclass, asdict
from typing import Any
import cv2
import numpy as np
from ..models import FeatureSet
from .base import FeatureExtractor

@dataclass(frozen=True)
class ORBConfig:
    """ORB特徴抽出器の設定。

    Parameters
    ----------
    max_features : int
        抽出する特徴点の最大数。増やすと照合材料が増える一方、処理負荷も増える。
    scale_factor : float
        画像ピラミッドの各階層で用いる縮小率（1より大きい値）。
    n_levels : int
        画像ピラミッドの階層数。スケール変化への対応範囲に影響する。
    edge_threshold : int
        画像端付近で特徴点を検出しない領域の幅（ピクセル）。
    first_level : int
        画像ピラミッドの開始階層。通常は0。
    wta_k : int
        ORB記述子を作る際に比較する点の数。2、3、4を指定する。
    patch_size : int
        特徴点周辺で記述子を計算するパッチの幅・高さ（ピクセル）。
    fast_threshold : int
        FAST検出器の明るさ差閾値。小さいほど特徴点が増えやすい。
    max_image_side : int
        特徴抽出時の画像長辺の上限（ピクセル）。超過画像は縮小する。
    """
    max_features: int = 2500      # 抽出する特徴点の最大数（多いほど精度向上の可能性あり・処理負荷は増加）
    scale_factor: float = 1.2     # ピラミッド階層間の縮小率
    n_levels: int = 8             # 画像ピラミッドの階層数（スケール変化への耐性に影響）
    edge_threshold: int = 31      # エッジ付近の特徴点を除外するしきい値
    first_level: int = 0          # ピラミッドの開始階層（通常は0で元画像から開始）
    wta_k: int = 2                # BRIEF記述子のランダムサンプリング点数（通常2。3や4にすると記述子サイズが変わる）
    patch_size: int = 31          # 特徴点まわりのパッチサイズ（ピクセル単位）
    fast_threshold: int = 12      # FASTコーナー検出の明るさ差しきい値（小さいほど多く検出、ノイズも増えやすい）
    max_image_side: int = 2560     # 入力画像のリサイズ上限サイズ（長辺がこの値を超える場合に縮小して高速化）


    def __post_init__(self):
        """ORB設定値の範囲と組み合わせを検証する。"""
        if self.max_features <= 0 or self.n_levels <= 0 or self.max_image_side <= 0:
            raise ValueError("特徴点数、レベル数、画像長辺は正の値にしてください")
        if self.scale_factor <= 1.0:
            raise ValueError("scale_factorは1.0より大きくしてください")
        if self.wta_k not in (2, 3, 4):
            raise ValueError("wta_kは2、3、4のいずれかにしてください")

class ORBFeatureExtractor(FeatureExtractor):
    """BGR/BGRA/グレースケール画像からORB特徴を抽出。"""
    def __init__(self, config: ORBConfig | None = None):
        """ORB検出器を設定値に基づいて初期化する。

        Parameters
        ----------
        config : ORBConfig or None
            ORBの各種設定。Noneの場合は標準設定を使う。
        """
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
        """入力画像をuint8のグレースケール画像へ変換する。"""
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
        """画像を必要に応じて縮小し、ORBキーポイントと記述子を抽出する。"""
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
            # ORBが検出した座標をそのまま保持する。
            # RANSACの再投影閾値も縮小画像上のピクセル単位で扱うため、
            # 元画像座標へ戻してはいけない（縮小率分だけ閾値との単位がずれる）。
            coords = np.asarray([kp.pt for kp in keypoints], dtype=np.float32)
        else:
            coords = np.empty((0, 2), dtype=np.float32)
        if descriptors is None:
            descriptors = np.empty((0, 32), dtype=np.uint8)

        cfg: dict[str, Any] = asdict(self.config)
        cfg.update({"opencv_version": cv2.__version__, "resize_scale": scale,
                    "processed_width": int(work.shape[1]), "processed_height": int(work.shape[0])})
        return FeatureSet(coords, descriptors, int(work.shape[1]), int(work.shape[0]), "ORB", cfg)
