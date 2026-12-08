import sys, unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).parent))
import fetch_poi as f


class T(unittest.TestCase):
    def test_build_and_check(self):
        doc = f.build(
            [{"type": "way", "center": {"lat": 39.1, "lon": 32.1}}, {"type": "node", "lat": 39.1, "lon": 32.1}],
            [{"type": "node", "lat": 40.0, "lon": 30.0}, {"type": "node", "lat": 10.0, "lon": 30.0}],
            [{"type": "node", "lat": 39.9, "lon": 32.8, "tags": {"place": "city"}},
             {"type": "node", "lat": 39.5, "lon": 32.0, "tags": {"place": "town"}}],
        )
        self.assertEqual(doc["services"], [[39.1, 32.1]])      # tekrar eden nokta tek
        self.assertEqual(doc["fuel"], [[40.0, 30.0]])          # Turkiye disi elendi
        self.assertEqual(len(doc["cities"]), 1)
        self.assertEqual(len(doc["towns"]), 1)
        self.assertTrue(f.check(doc))                          # esiklerin altinda: yayinlanmaz


if __name__ == "__main__":
    unittest.main()
