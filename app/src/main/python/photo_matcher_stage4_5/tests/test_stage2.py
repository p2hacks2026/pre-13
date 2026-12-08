import unittest
import numpy as np
import cv2
from photo_matcher.extractors import ORBConfig, ORBFeatureExtractor
from photo_matcher.matchers import ORBFeatureMatcher
from photo_matcher.models import FeatureSet

class TestORBStage2(unittest.TestCase):
    def setUp(self):
        rng = np.random.default_rng(7)
        self.image = rng.integers(0, 256, (900, 1200, 3), dtype=np.uint8)

    def test_extract_and_resize(self):
        f = ORBFeatureExtractor(ORBConfig(max_features=500, max_image_side=640)).extract(self.image)
        self.assertEqual((f.image_width, f.image_height), (1200, 900))
        self.assertLessEqual(f.extractor_config["processed_width"], 640)
        self.assertLessEqual(f.feature_count, 500)
        self.assertEqual(f.descriptors.dtype, np.uint8)

    def test_grayscale(self):
        gray = cv2.cvtColor(self.image, cv2.COLOR_BGR2GRAY)
        self.assertGreater(ORBFeatureExtractor().extract(gray).feature_count, 0)

    def test_same_image_match(self):
        ex = ORBFeatureExtractor()
        a, b = ex.extract(self.image), ex.extract(self.image.copy())
        ev = ORBFeatureMatcher().match(a, b)
        self.assertGreater(ev.matched_count, 0)
        self.assertGreaterEqual(ev.inlier_count, 4)
        self.assertIsNotNone(ev.homography)
        self.assertGreater(ev.inlier_ratio, 0.5)

    def test_empty_features_safe(self):
        empty = FeatureSet(np.empty((0,2), np.float32), np.empty((0,32), np.uint8),
                           100, 100, "ORB", {"wta_k": 2})
        ev = ORBFeatureMatcher().match(empty, empty)
        self.assertEqual(ev.matched_count, 0)
        self.assertIsNone(ev.homography)

if __name__ == "__main__":
    unittest.main()
