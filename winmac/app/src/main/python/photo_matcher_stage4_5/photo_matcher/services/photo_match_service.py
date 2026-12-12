"""参照特徴量の登録と、候補写真の一連の照合処理をまとめる。"""
from __future__ import annotations
from typing import Any
from ..decoders import ImageDecoder, OpenCVImageDecoder
from ..extractors import FeatureExtractor, ORBFeatureExtractor
from ..matchers import FeatureMatcher, ORBFeatureMatcher
from ..comparators import PlaceComparator, CompositionComparator
from ..models import MatchPolicy, MatchResult
from ..scoring import MatchScoreCalculator
from ..storage import ReferenceFeatureStore


class PhotoMatchService:
    def __init__(
        self,
        store: ReferenceFeatureStore,
        decoder: ImageDecoder | None = None,
        extractor: FeatureExtractor | None = None,
        matcher: FeatureMatcher | None = None,
        place_comparator: PlaceComparator | None = None,
        composition_comparator: CompositionComparator | None = None,
        score_calculator: MatchScoreCalculator | None = None,
        policy: MatchPolicy | None = None,
    ):
        self.store = store
        self.decoder = decoder or OpenCVImageDecoder()
        self.extractor = extractor or ORBFeatureExtractor()
        self.matcher = matcher or ORBFeatureMatcher()
        self.place_comparator = place_comparator or PlaceComparator()
        self.composition_comparator = composition_comparator or CompositionComparator()
        self.policy = policy or MatchPolicy()
        self.score_calculator = score_calculator or MatchScoreCalculator(self.policy)

    def register_reference(self, reference_id: str, reference_image: Any, overwrite: bool = False):
        """参照画像を特徴抽出して保存。既存IDはoverwrite=Trueの場合のみ上書き。"""
        if self.store.exists(reference_id) and not overwrite:
            raise FileExistsError(f"参照IDは既に登録されています: {reference_id}")
        image = self.decoder.decode(reference_image)
        features = self.extractor.extract(image)
        if features.feature_count < 4:
            raise ValueError("参照画像から特徴点を4点以上抽出できませんでした")
        return self.store.save(reference_id, features)

    def compare(self, reference_id: str, candidate_image: Any) -> MatchResult:
        """保存済み参照特徴量と候補画像を照合し、最終MatchResultを返す。"""
        reference_features = self.store.load(reference_id)
        candidate = self.decoder.decode(candidate_image)
        candidate_features = self.extractor.extract(candidate)
        if candidate_features.feature_count < 2:
            # Matcherの通常経路で空Evidenceを作り、比較器に安全に処理させる。
            evidence = self.matcher.match(reference_features, candidate_features)
        else:
            evidence = self.matcher.match(reference_features, candidate_features)
        place_result = self.place_comparator.compare(evidence)
        composition_result = self.composition_comparator.compare(evidence)
        result = self.score_calculator.calculate(
            place_result, composition_result, evidence=evidence, policy=self.policy
        )
        result.details.update({
            "reference_id": str(reference_id),
            "reference_feature_count": reference_features.feature_count,
            "candidate_feature_count": candidate_features.feature_count,
            "matched_count": evidence.matched_count,
            "inlier_count": evidence.inlier_count,
            "inlier_ratio": evidence.inlier_ratio,
            "reprojection_error": evidence.reprojection_error,
            "matcher_name": evidence.matcher_name,
        })
        return result

    def remove_reference(self, reference_id: str) -> bool:
        return self.store.delete(reference_id)

    def list_references(self) -> list[str]:
        return self.store.list_ids()
