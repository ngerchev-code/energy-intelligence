import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import fetch  # noqa: E402


class A95Test(unittest.TestCase):
    def test_parse_real_master_data(self):
        with open(os.path.join(os.path.dirname(__file__), "entsoe_a95_bg_sample.xml"), "rb") as f:
            caps = fetch.parse_a95(f.read())
        self.assertEqual(len(caps), 30)
        self.assertEqual(caps["32W001100100016N"], 1040.0)  # NPP KZL G9 (unit 5)
        self.assertEqual(caps["32W001100100042M"], 165.0)   # TPP_MI2_G2
        self.assertEqual(sum(v for k, v in caps.items() if k in ("32W0011001000935", "32W0011001000943")), 686.0)  # AES Galabovo


if __name__ == "__main__":
    unittest.main()
