from abc import ABC, abstractmethod
from typing import Any
import numpy as np

class ImageDecoder(ABC):
    """画像入力をNumPy画像へ変換するデコーダの基底クラス。"""
    """入力元に依存せずBGR uint8画像へ変換する基底クラス。"""
    @abstractmethod
    def decode(self, source: Any) -> np.ndarray:
        """画像ソースをNumPy配列へ変換する具象メソッドを定義する。"""
        raise NotImplementedError
