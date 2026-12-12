import tempfile
import unittest
from pathlib import Path
import cv2
import numpy as np

from photo_matcher import (
    ComparisonResult, MatchPolicy, MatchStatus, MatchScoreCalculator,
    FeatureSet, ORBFeatureExtractor, PhotoMatchService, ReferenceFeatureStore,
)


class TestMatchScoreCalculator(unittest.TestCase):
    def setUp(self):
        self.calc = MatchScoreCalculator(MatchPolicy())

    def test_match(self):
        r = self.calc.calculate(ComparisonResult(90), ComparisonResult(90))
        self.assertEqual(r.status, MatchStatus.MATCH)
        self.assertGreaterEqual(r.final_score, 90)

    def test_not_match_when_place_below_threshold(self):
        r = self.calc.calculate(ComparisonResult(40), ComparisonResult(99))
        self.assertEqual(r.status, MatchStatus.NOT_MATCH)

    def test_same_place_different_composition(self):
        r = self.calc.calculate(ComparisonResult(90), ComparisonResult(30))
        self.assertEqual(r.status, MatchStatus.SAME_PLACE_DIFFERENT_COMPOSITION)

    def test_insufficient_data(self):
        r = self.calc.calculate(ComparisonResult(90, {"insufficient_data": True}), ComparisonResult(90))
        self.assertEqual(r.status, MatchStatus.INSUFFICIENT_DATA)
        self.assertIsNone(r.final_score)

    def test_place_gate_can_reject_even_if_composition_is_insufficient(self):
        r = self.calc.calculate(ComparisonResult(20),
                                ComparisonResult(0, {"insufficient_data": True}))
        self.assertEqual(r.status, MatchStatus.NOT_MATCH)

    def test_evidence_count_guard(self):
        ev = type("Evidence", (), {"matched_count": 3, "inlier_count": 2})()
        r = self.calc.calculate(ComparisonResult(99), ComparisonResult(99), evidence=ev)
        self.assertEqual(r.status, MatchStatus.INSUFFICIENT_DATA)

    def test_custom_weights(self):
        policy = MatchPolicy(place_weight=1, composition_weight=3)
        r = MatchScoreCalculator(policy).calculate(ComparisonResult(80), ComparisonResult(100))
        self.assertAlmostEqual(r.final_score, 95)


class TestReferenceFeatureStore(unittest.TestCase):
    def test_round_trip_without_pickle(self):
        with tempfile.TemporaryDirectory() as td:
            store = ReferenceFeatureStore(td)
            features = FeatureSet(
                np.array([[1, 2], [3, 4]], np.float32),
                np.arange(64, dtype=np.uint8).reshape(2, 32),
                640, 480, "ORB", {"wta_k": 2, "max_features": 800},
            )
            store.save("spot_01", features)
            loaded = store.load("spot_01")
            np.testing.assert_array_equal(loaded.keypoints, features.keypoints)
            np.testing.assert_array_equal(loaded.descriptors, features.descriptors)
            self.assertEqual(loaded.extractor_config, features.extractor_config)
            self.assertEqual(store.list_ids(), ["spot_01"])
            self.assertTrue(store.delete("spot_01"))
            self.assertFalse(store.exists("spot_01"))

    def test_reject_path_traversal(self):
        with tempfile.TemporaryDirectory() as td:
            store = ReferenceFeatureStore(td)
            with self.assertRaises(ValueError):
                store.exists("../escape")


class TestPhotoMatchService(unittest.TestCase):
    def test_register_and_compare_same_image(self):
        rng = np.random.default_rng(55)
        image = rng.integers(0, 256, (480, 640, 3), dtype=np.uint8)
        with tempfile.TemporaryDirectory() as td:
            service = PhotoMatchService(ReferenceFeatureStore(td))
            service.register_reference("test_place", image)
            result = service.compare("test_place", image.copy())
            self.assertEqual(result.status, MatchStatus.MATCH)
            self.assertGreater(result.place_score, 80)
            self.assertGreater(result.composition_score, 80)
            self.assertEqual(result.details["reference_id"], "test_place")

    def test_duplicate_registration_requires_overwrite(self):
        rng = np.random.default_rng(56)
        image = rng.integers(0, 256, (480, 640, 3), dtype=np.uint8)
        with tempfile.TemporaryDirectory() as td:
            service = PhotoMatchService(ReferenceFeatureStore(td))
            service.register_reference("place", image)
            with self.assertRaises(FileExistsError):
                service.register_reference("place", image)


if __name__ == "__main__":
    unittest.main()
