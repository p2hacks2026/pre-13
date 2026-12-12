from abc import ABC, abstractmethod
from ..models import MatchEvidence, ComparisonResult

class BasePhotoComparator(ABC):
    @abstractmethod
    def compare(self, evidence: MatchEvidence) -> ComparisonResult:
        """照合済みMatchEvidenceのみを使って評価する。"""
        raise NotImplementedError
