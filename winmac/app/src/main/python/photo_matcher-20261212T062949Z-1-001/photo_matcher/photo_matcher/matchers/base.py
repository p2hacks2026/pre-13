from abc import ABC, abstractmethod
from ..models import FeatureSet, MatchEvidence

class FeatureMatcher(ABC):
    @abstractmethod
    def match(self, reference: FeatureSet, candidate: FeatureSet) -> MatchEvidence:
        """2つのFeatureSetを照合しMatchEvidenceを返す。"""
        raise NotImplementedError
