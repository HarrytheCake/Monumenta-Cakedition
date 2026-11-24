"""python -m unittest tools/bench/test_sparkprofile.py (from the repo root): sparkprofile's --by-class rules."""
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(__file__))
import sparkprofile as sp  # noqa: E402


def node(cls, method, time, refs=()):
    return {"class": cls, "method": method, "desc": "", "times": [time], "refs": list(refs), "time": time}


class ByClassTest(unittest.TestCase):
    # tick (100) -> render (90) -> drawGlyph (40) -> GL nglDraw (30, a library)
    #                           -> fastutil (10, a library, called straight from render)
    def thread(self):
        nodes = [node("net.minecraft.class_1", "method_1", 100, [1]),
                 node("net.minecraft.class_2", "method_2", 90, [2, 4]),
                 node("net.minecraft.class_327", "method_1710", 40, [3]),
                 node("org.lwjgl.opengl.GL11C", "nglDraw", 30),
                 node("it.unimi.dsi.fastutil.ints.IntArrayList", "add", 10)]
        return {"name": "Render thread", "nodes": nodes, "roots": [0], "times": [100]}

    def test_library_time_goes_to_the_caller(self):
        total, mods, methods, classes = sp.breakdown(self.thread(), {}, {}, None, charge_libraries=True)
        self.assertEqual(100, total)
        self.assertEqual(40, classes["net.minecraft.class_327"])  # 10 own + 30 of GL under it
        self.assertEqual(50, classes["net.minecraft.class_2"])  # 40 own + 10 of fastutil
        self.assertNotIn("org.lwjgl.opengl.GL11C", classes)
        self.assertEqual({"minecraft/java": 100}, mods)

    def test_kept_apart(self):
        _, _, _, classes = sp.breakdown(self.thread(), {}, {}, None, charge_libraries=False)
        self.assertEqual(30, classes["org.lwjgl.opengl.GL11C"])
        self.assertEqual(10, classes["net.minecraft.class_327"])

    def test_yarn_names(self):
        tiny = ("tiny\t2\t0\tofficial\tintermediary\tnamed\n"
                "c\tekx\tnet/minecraft/class_327\tnet/minecraft/client/font/TextRenderer\n"
                "\tm\t(I)V\ta\tmethod_1710\tdrawGlyph\n")
        with tempfile.NamedTemporaryFile("w", suffix=".tiny", delete=False, encoding="utf-8") as f:
            f.write(tiny)
        try:
            rename = sp.renamer(sp.load_mappings(f.name))
        finally:
            os.unlink(f.name)
        self.assertEqual(("net.minecraft.client.font.TextRenderer", "drawGlyph"), rename("net.minecraft.class_327", "method_1710"))
        self.assertEqual(("net.minecraft.client.font.TextRenderer$Drawer", "x"), rename("net.minecraft.class_327$Drawer", "x"))
        self.assertEqual(("com.example.Mod", "tick"), rename("com.example.Mod", "tick"))
        _, _, methods, classes = sp.breakdown(self.thread(), {}, {}, rename, charge_libraries=True)
        self.assertEqual(40, methods["net.minecraft.client.font.TextRenderer.drawGlyph"])


if __name__ == "__main__":
    unittest.main()
