"""NumPy画像・ファイルパス・画像bytesをBGR uint8へ変換する。"""
from __future__ import annotations
from pathlib import Path
from typing import Any
import cv2
import numpy as np
from .base import ImageDecoder


class OpenCVImageDecoder(ImageDecoder):
    def decode(self, source: Any) -> np.ndarray:
        if isinstance(source, np.ndarray):
            image = source
        elif isinstance(source, (str, Path)):
            encoded = np.fromfile(str(source), dtype=np.uint8)
            image = cv2.imread(str(source), cv2.IMREAD_UNCHANGED)
        elif isinstance(source, (bytes, bytearray, memoryview)):
            encoded = np.frombuffer(source, dtype=np.uint8)
            image = cv2.imdecode(encoded, cv2.IMREAD_UNCHANGED)
        else:
            raise TypeError("画像はNumPy配列、ファイルパス、または画像bytesで指定してください")

        if image is None or not isinstance(image, np.ndarray) or image.size == 0:
            raise ValueError("画像を読み込めませんでした")
        if image.dtype != np.uint8:
            raise TypeError("画像dtypeはuint8にしてください")
        if image.ndim == 2:
            return cv2.cvtColor(image, cv2.COLOR_GRAY2BGR)
        if image.ndim != 3 or image.shape[2] not in (3, 4):
            raise ValueError("画像はグレースケール、BGR、BGRAのいずれかにしてください")
        if image.shape[2] == 4:
            return cv2.cvtColor(image, cv2.COLOR_BGRA2BGR)
        return np.ascontiguousarray(image)
