import base64
import json
import os
import tempfile
import unittest

from replica_tools import run_tool
from replica_tools_lib import imgdiff


class AndroidToolBridgeTests(unittest.TestCase):
    def test_contrast_check(self):
        result = json.loads(run_tool("contrast_check", json.dumps({
            "tokens_json": json.dumps({
                "colors": {"text": "#000000", "background": "#ffffff"},
                "pairs": [["text", "background"]]
            })
        })))
        self.assertTrue(result["passed"])
        self.assertEqual(result["count"], 1)

    def test_parity_score(self):
        csv_text = "feature,area,priority,original,clone,notes\nLogin,Auth,must,yes,yes,\n"
        result = json.loads(run_tool("parity_score", json.dumps({"features_csv": csv_text})))
        self.assertEqual(result["feature_score"], 100.0)
        self.assertEqual(result["must_have_done"], 1)

    def test_listing_lint(self):
        listing = {
            "app_store": {"name":"Replica", "subtitle":"AI helper", "promotional_text":"Plan work",
                "description":"A clean-room app builder.", "keywords":"build,design", "whats_new":"First release"},
            "google_play": {"title":"Replica", "short_description":"AI helper", "full_description":"A clean-room app builder."}
        }
        result = json.loads(run_tool("listing_lint", json.dumps({"listing_json":json.dumps(listing)})))
        self.assertTrue(result["passed"])

    def test_brand_sweep(self):
        args = {"project_files":{"src/app.py":"print('Hello new app')"},
                "avoid_names":["Original Product"],"domains":["original.example"],"colors":["#ffffff"]}
        result = json.loads(run_tool("brand_sweep", json.dumps(args)))
        self.assertTrue(result["passed"])
        args["project_files"]["src/app.py"] = "OriginalProduct = True"
        result = json.loads(run_tool("brand_sweep", json.dumps(args)))
        self.assertFalse(result["passed"])

    def test_reviews_analyze(self):
        csv_text = 'source,url,date,rating,text\napp-store,https://example.com/review/1,2026-10-01,1,"The app crashes every time."\n'
        themes = {"themes":[{"id":"crash","label":"Crashes","kind":"complaint","patterns":["\\bcrash"]}],"request_patterns":[]}
        result = json.loads(run_tool("reviews_analyze", json.dumps({
            "reviews_csv":csv_text,"themes_json":json.dumps(themes)
        })))
        self.assertEqual(result["reviews"], 1)
        self.assertEqual(result["themes"][0]["count"], 1)

    def test_screenshot_diff(self):
        with tempfile.NamedTemporaryFile(suffix=".png", delete=False) as f:
            path = f.name
        try:
            imgdiff.write_png(path, 20, 20, [[(255,255,255) for _ in range(20)] for _ in range(20)])
            with open(path,"rb") as f:
                encoded = base64.b64encode(f.read()).decode("ascii")
            result = json.loads(run_tool("screenshot_diff", json.dumps({
                "original_png_base64":encoded,"clone_png_base64":encoded,"mode":"layout"
            })))
            self.assertEqual(result["score"], 100.0)
        finally:
            os.unlink(path)


if __name__ == "__main__":
    unittest.main()
