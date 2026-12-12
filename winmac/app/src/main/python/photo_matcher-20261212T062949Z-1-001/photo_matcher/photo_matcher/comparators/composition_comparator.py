"""Homographyから画角・位置・大きさ・回転・重なりを評価する。"""
from dataclasses import dataclass
import math
import cv2
import numpy as np
from ..models import MatchEvidence, ComparisonResult
from .base import BasePhotoComparator


@dataclass(frozen=True)
class CompositionComparatorConfig:
    """構図一致度の重みと幾何変化の許容範囲。

    Parameters
    ----------
    overlap_weight : float
        参照画像の投影領域と候補画像の重なり（IoU）の重み。
    position_weight : float
        投影後の画像中心と候補画像中心の近さの重み。
    scale_weight : float
        画像の拡大・縮小率の近さの重み。
    rotation_weight : float
        回転角度の小ささの重み。
    perspective_weight : float
        射影歪みの小ささの重み。
    distribution_weight : float
        両画像における特徴点分布の広がりの重み。
    translation_tolerance : float
        位置ずれスコアが0になる正規化距離。
    scale_log_tolerance : float
        スケール変化スコアが0になる対数スケール偏差。
    rotation_tolerance_degrees : float
        回転スコアが0になる角度差（度）。
    perspective_tolerance : float
        遠近歪みスコアが0になる異方性の許容値。
    """
    # --- 類似度・スコア計算用の重み付け設定（合計 1.00） ---
    overlap_weight: float = 0.20        # 重なり具合（IoUなど）の重み
    position_weight: float = 0.30       # 位置（中心座標の近さ）の重み
    scale_weight: float = 0.15         # スケール（大きさ・面積比）の重み
    rotation_weight: float = 0.10       # 回転角度の近さの重み
    perspective_weight: float = 0.10    # パース（遠近感・射影歪み）の重み
    distribution_weight: float = 0.15   # 分布（特徴点や要素の広がり具合）の重み
    # --- 許容誤差（トレランス）の設定 ---
    translation_tolerance: float = 0.18       # 平行移動（位置ズレ）の許容誤差（正規化座標など）
    scale_log_tolerance: float = 0.40         # スケール変化の許容誤差（対数スケール）
    rotation_tolerance_degrees: float = 25.0  # 回転角度の許容誤差（度数法: ±25度）
    perspective_tolerance: float = 0.25       # パース（射影変換・傾き）の許容誤差

    def __post_init__(self):
        """重みが非負で、各許容誤差が正であることを検証する。"""
        weights = (self.overlap_weight, self.position_weight, self.scale_weight,
                   self.rotation_weight, self.perspective_weight, self.distribution_weight)
        if any(w < 0 for w in weights) or sum(weights) <= 0:
            raise ValueError("構図の各重みは0以上、合計は0より大きくしてください")
        if self.translation_tolerance <= 0 or self.scale_log_tolerance <= 0:
            raise ValueError("位置・スケール許容値は正の値にしてください")
        if self.rotation_tolerance_degrees <= 0 or self.perspective_tolerance <= 0:
            raise ValueError("回転・遠近許容値は正の値にしてください")


class CompositionComparator(BasePhotoComparator):
    """参照画像から候補画像へのHomographyを用いて構図を0～100で評価。"""

    def __init__(self, config: CompositionComparatorConfig | None = None):
        """構図比較器を指定設定または標準設定で初期化する。"""
        self.config = config or CompositionComparatorConfig()

    @staticmethod
    def _clamp01(x: float) -> float:
        """数値を0～1の範囲に収める。"""
        return max(0.0, min(1.0, float(x)))

    @staticmethod
    def _image_corners(width: int, height: int) -> np.ndarray:
        """画像領域の四隅を左上から時計回りに返す。"""
        return np.array([[0, 0], [width - 1, 0],
                         [width - 1, height - 1], [0, height - 1]],
                        dtype=np.float32)

    @staticmethod
    def _polygon_area(points: np.ndarray) -> float:
        """2次元多角形の面積を計算する。"""
        return abs(float(cv2.contourArea(points.astype(np.float32))))

    def _overlap_iou(self, projected: np.ndarray, cand_w: int, cand_h: int) -> float:
        """投影された参照画像と候補画像の領域のIoUを計算する。"""
        candidate_rect = self._image_corners(cand_w, cand_h)
        projected = projected.astype(np.float32)
        # 射影変換で極端に歪んだ/反転した四角形は不正扱い。
        if not np.isfinite(projected).all():
            return 0.0
        if self._polygon_area(projected) <= 1e-6:
            return 0.0
        try:
            intersection_area, _ = cv2.intersectConvexConvex(
                cv2.convexHull(projected), cv2.convexHull(candidate_rect)
            )
        except cv2.error:
            return 0.0
        area_a = self._polygon_area(projected)
        area_b = self._polygon_area(candidate_rect)
        union = area_a + area_b - float(intersection_area)
        return self._clamp01(float(intersection_area) / union) if union > 0 else 0.0

    @staticmethod
    def _homography_local_metrics(H: np.ndarray, ref_w: int, ref_h: int):
        """画像中心付近の局所変換から回転・スケール・遠近歪みを推定する。"""
        """画像中心付近の局所ヤコビアンから回転・スケール・遠近歪みを推定。"""
        cx, cy = (ref_w - 1) / 2.0, (ref_h - 1) / 2.0
        h = H.astype(np.float64)
        den = h[2, 0] * cx + h[2, 1] * cy + h[2, 2]
        if abs(den) < 1e-10:
            raise ValueError("Homographyの分母が0に近い")
        nx = h[0, 0] * cx + h[0, 1] * cy + h[0, 2]
        ny = h[1, 0] * cx + h[1, 1] * cy + h[1, 2]
        den2 = den * den
        j = np.array([
            [(h[0, 0] * den - nx * h[2, 0]) / den2,
             (h[0, 1] * den - nx * h[2, 1]) / den2],
            [(h[1, 0] * den - ny * h[2, 0]) / den2,
             (h[1, 1] * den - ny * h[2, 1]) / den2],
        ])
        if not np.isfinite(j).all():
            raise ValueError("Homographyの局所変換が不正")
       # SVDで主方向のスケールを取得
        u, singular_values, vt = np.linalg.svd(j)
       # SVDの符号の不定性を補正して回転行列を求める
        correction = np.eye(2)
        correction[1, 1] = np.linalg.det(u @ vt)
        rotation_matrix = u @ correction @ vt
        # 補正済み回転行列から回転角度を計算
        rotation = math.degrees(
            math.atan2(
                rotation_matrix[1, 0],
                rotation_matrix[0, 0]
            )
        )

        scale = float(math.sqrt(abs(np.linalg.det(j))))
        if scale <= 1e-10:
            raise ValueError("スケールが0に近い")
        anisotropy = float(abs(math.log(max(singular_values) / max(min(singular_values), 1e-10))))
        return rotation, scale, anisotropy, j

    def compare(self, evidence: MatchEvidence) -> ComparisonResult:
        """Homographyに基づき参照画像と候補画像の構図を0～100点で評価する。"""
        if (not evidence.has_homography or evidence.inlier_count < 4
                or evidence.reference_size is None or evidence.candidate_size is None):
            return ComparisonResult(0.0, {
                "insufficient_data": True,
                "reason": "Homographyまたは画像サイズが不足しています",
            })

        ref_w, ref_h = evidence.reference_size
        cand_w, cand_h = evidence.candidate_size
        H = evidence.homography
        if not np.isfinite(H).all():
            return ComparisonResult(0.0, {"insufficient_data": True,
                                          "reason": "HomographyにNaN/Infが含まれています"})

        try:
            # 参照画像の四隅が候補画像のどこへ移るかを計算。
            ref_corners = self._image_corners(ref_w, ref_h).reshape(-1, 1, 2)
            projected = cv2.perspectiveTransform(ref_corners, H).reshape(-1, 2)
            if not np.isfinite(projected).all() or np.max(np.abs(projected)) > 1e7:
                raise ValueError("変換後の画像領域が不正です")
            overlap = self._overlap_iou(projected, cand_w, cand_h)

            rotation, scale, anisotropy, jacobian = self._homography_local_metrics(H, ref_w, ref_h)

            # 射影後の画像中心と候補画像中心の距離を候補画像対角長で正規化。
            ref_center = np.array([[(ref_w - 1) / 2.0, (ref_h - 1) / 2.0]],
                                  dtype=np.float32).reshape(1, 1, 2)
            projected_center = cv2.perspectiveTransform(ref_center, H).reshape(2)
            candidate_center = np.array([(cand_w - 1) / 2.0, (cand_h - 1) / 2.0])
            diagonal = math.hypot(cand_w, cand_h)
            translation = float(np.linalg.norm(projected_center - candidate_center) / diagonal)

            # 各項目を許容値に対する線形スコアへ変換。
            c = self.config
            position_score = self._clamp01(1.0 - translation / c.translation_tolerance)
            scale_deviation = abs(math.log(scale))
            scale_score = self._clamp01(1.0 - scale_deviation / c.scale_log_tolerance)
            rotation_score = self._clamp01(
                1.0 - abs(rotation) / c.rotation_tolerance_degrees
            )
            perspective_score = self._clamp01(1.0 - anisotropy / c.perspective_tolerance)

            # インライアのグリッド占有率。両画像の小さい方を採用。
            ref_occ = float(evidence.distribution.get("reference_grid_occupancy", 0.0))
            cand_occ = float(evidence.distribution.get("candidate_grid_occupancy", 0.0))
            distribution_score = self._clamp01(min(ref_occ, cand_occ) / 0.25)

            weights = {
                "overlap": c.overlap_weight,
                "position": c.position_weight,
                "scale": c.scale_weight,
                "rotation": c.rotation_weight,
                "perspective": c.perspective_weight,
                "distribution": c.distribution_weight,
            }
            values = {
                "overlap": overlap,
                "position": position_score,
                "scale": scale_score,
                "rotation": rotation_score,
                "perspective": perspective_score,
                "distribution": distribution_score,
            }
            score = 100.0 * sum(weights[k] * values[k] for k in weights) / sum(weights.values())

            return ComparisonResult(score, {
                "insufficient_data": False,
                "overlap_iou": overlap,
                "translation_normalized": translation,
                "position_score": position_score * 100.0,
                "scale_factor": scale,
                "scale_score": scale_score * 100.0,
                "rotation_degrees": rotation,
                "rotation_score": rotation_score * 100.0,
                "perspective_anisotropy": anisotropy,
                "perspective_score": perspective_score * 100.0,
                "reference_grid_occupancy": ref_occ,
                "candidate_grid_occupancy": cand_occ,
                "distribution_score": distribution_score * 100.0,
                "projected_reference_corners": projected.tolist(),
                "local_jacobian": jacobian.tolist(),
                "weights": weights,
            })
        except (cv2.error, ValueError, np.linalg.LinAlgError, FloatingPointError) as exc:
            return ComparisonResult(0.0, {
                "insufficient_data": True,
                "reason": f"構図指標の計算に失敗しました: {exc}",
            })
