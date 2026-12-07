"""python -m unittest tools/bench/test_bench_patch.py (from the repo root): a set's "patch" (single config keys)."""
import json
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(__file__))
import bench  # noqa: E402

LDL = """# LambDynamicLights configuration.
# The dynamic lights mode
mode = "fastest"

# Light sources settings.
[light_sources]
\t# Enable entities light source.
\tentities = false
\tself = true
\tblock_entities = false
\tcreeper = "off"

\t[light_sources.settings]

\t\t[light_sources.settings.entities]

\t\t\t[light_sources.settings.entities.minecraft]
\t\t\t\tentities = true
"""


class PatchTest(unittest.TestCase):
    def test_json_nested_and_top_level(self):
        text = json.dumps({"enableTextureSpoofing": False, "particle_settings": {"rain_splash": True, "other": {}}})
        out = json.loads(bench.patch_text("x.json", text, {"enableTextureSpoofing": True,
                                                           "particle_settings.rain_splash": False}))
        self.assertEqual(True, out["enableTextureSpoofing"])
        self.assertEqual({"rain_splash": False, "other": {}}, out["particle_settings"])

    def test_json_adds_a_missing_key(self):
        out = json.loads(bench.patch_text("x.json", "{}", {"a.b": 3}))
        self.assertEqual({"a": {"b": 3}}, out)

    def test_toml_changes_only_the_value_in_its_table(self):
        out = bench.patch_text("lambdynlights.toml", LDL, {"mode": "fancy", "light_sources.entities": True,
                                                            "light_sources.creeper": "simple"})
        self.assertIn('\nmode = "fancy"\n', out)
        self.assertIn("\n\tentities = true\n", out)
        self.assertIn('\n\tcreeper = "simple"\n', out)
        self.assertIn("\n\t# Enable entities light source.\n", out)  # comments kept
        self.assertIn("\n\t\t\t\tentities = true\n", out)  # same key in a sub-table: untouched
        self.assertEqual(LDL.count("\n"), out.count("\n"))

    def test_toml_keeps_crlf(self):
        out = bench.patch_text("a.toml", "[t]\r\n\tk = 1\r\n", {"t.k": 2})
        self.assertEqual("[t]\r\n\tk = 2\r\n", out)

    def test_toml_missing_key_is_an_error(self):
        with self.assertRaises(ValueError):
            bench.patch_text("lambdynlights.toml", LDL, {"light_sources.nope": True})
        with self.assertRaises(ValueError):
            bench.patch_text("lambdynlights.toml", LDL, {"self": True})  # only in [light_sources], not top level

    def test_properties(self):
        out = bench.patch_text("a.properties", "# c\nmixin.x=true\n", {"mixin.x": False, "mixin.y": 2})
        self.assertEqual("# c\nmixin.x=false\nmixin.y=2\n", out)

    def test_other_formats_refused(self):
        with self.assertRaises(ValueError):
            bench.patch_text("appleskin.json5", "{}", {"a": 1})


if __name__ == "__main__":
    unittest.main()
