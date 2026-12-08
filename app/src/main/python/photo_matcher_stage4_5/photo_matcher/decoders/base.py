from abc import ABC, abstractmethod
from typing import Any
import numpy as np

class ImageDecoder(ABC):
    """入力元に依存せずBGR uint8画像へ変換する基底クラス。"""
    @abstractmethod
    def decode(self, source: Any) -> np.ndarray:
        raise NotImplementedError
