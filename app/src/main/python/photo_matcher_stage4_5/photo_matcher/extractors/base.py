from abc import ABC, abstractmethod
import numpy as np
from ..models import FeatureSet

class FeatureExtractor(ABC):
    @abstractmethod
    def extract(self, image: np.ndarray) -> FeatureSet:
        """画像から特徴点・特徴量を抽出する。"""
        raise NotImplementedError
