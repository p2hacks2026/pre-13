import unittest
import numpy as np

from photo_matcher.models import MatchEvidence
from photo_matcher.comparators import (
    PlaceComparator, PlaceComparatorConfig,
    CompositionComparator, CompositionComparatorConfig,
)


def make_evidence(H, shift=(0.0, 0.0), sizes=((640, 480), (640, 480))):
    rng = np.random.default_rng(123)
    points = rng.uniform([80, 80], [560, 400], size=(35, 2)).astype(np.float32)
    # Corresponding points are generated from the homography.
    import cv2
    mapped = cv2.perspectiveTransform(points.reshape(-1, 1, 2), H).reshape(-1, 2)
    mapped += np.asarray(shift, dtype=np.float32)
    return MatchEvidence(
        matched_count=35, inlier_count=32, inlier_ratio=32/35,
        reference_points=points, candidate_points=mapped,
        inlier_mask=np.array([True] * 32 + [False] * 3, dtype=bool), homography=H,
        reprojection_error=0.5,
        distribution={"reference_grid_occupancy": 0.75,
                      "candidate_grid_occupancy": 0.75},
        matcher_name="synthetic",
        reference_size=sizes[0], candidate_size=sizes[1],
    )


class TestStage3Comparators(unittest.TestCase):
    def test_place_high_for_many_well_distributed_inliers(self):
        H = np.eye(3, dtype=np.float64)
        result = PlaceComparator().compare(make_evidence(H))
        self.assertGreater(result.score, 85)
        self.assertFalse(result.metrics["insufficient_data"])

    def test_place_zero_without_homography(self):
        e = MatchEvidence(
            matched_count=3, inlier_count=0, inlier_ratio=0.0,
            reference_points=np.zeros((3, 2), np.float32),
            candidate_points=np.zeros((3, 2), np.float32),
            inlier_mask=np.zeros(3, bool), homography=None,
            reprojection_error=None,
        )
        result = PlaceComparator().compare(e)
        self.assertEqual(result.score, 0)
        self.assertTrue(result.metrics["insufficient_data"])

    def test_composition_high_for_identity(self):
        result = CompositionComparator().compare(make_evidence(np.eye(3)))
        self.assertGreater(result.score, 90)
        self.assertAlmostEqual(result.metrics["overlap_iou"], 1.0, places=3)

    def test_composition_lower_for_large_translation(self):
        H = np.array([[1.0, 0.0, 180.0],
                      [0.0, 1.0, 70.0],
                      [0.0, 0.0, 1.0]], dtype=np.float64)
        result = CompositionComparator().compare(make_evidence(H))
        identity = CompositionComparator().compare(make_evidence(np.eye(3)))
        self.assertLess(result.score, identity.score)

    def test_composition_requires_sizes(self):
        e = make_evidence(np.eye(3))
        e.reference_size = None
        result = CompositionComparator().compare(e)
        self.assertEqual(result.score, 0)
        self.assertTrue(result.metrics["insufficient_data"])


if __name__ == "__main__":
    unittest.main()
