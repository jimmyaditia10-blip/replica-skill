import base64, csv, json, os, tempfile
from replica_tools_lib import contrast, parity, imgdiff, reviews, sweep, listing

def _tmp(suffix, data):
    f = tempfile.NamedTemporaryFile(delete=False, suffix=suffix)
    try:
        f.write(data.encode("utf-8") if isinstance(data, str) else data)
        f.close()
        return f.name
    except Exception:
        f.close()
        raise

def run_tool(name, arguments_json):
    a = json.loads(arguments_json or "{}")
    if name == "contrast_check":
        tokens = json.loads(a["tokens_json"])
        cols = contrast.colours(tokens)
        pairs = tokens.get("pairs") or contrast.default_pairs(cols)
        rows = contrast.check(cols, pairs)
        return json.dumps({"pairs": rows, "passed": all(("error" not in x and x.get("aa")) for x in rows), "count": len(rows)})
    if name == "parity_score":
        p = _tmp(".csv", a["features_csv"])
        try:
            result = parity.combine(parity.score(parity.load(p)), [])
            return json.dumps(result)
        finally:
            os.unlink(p)
    if name == "listing_lint":
        data = json.loads(a["listing_json"])
        issues = listing.lint(data, a.get("avoid_names"))
        return json.dumps({"issues": issues, "errors": sum(1 for x in issues if x["level"] == "error"), "warnings": sum(1 for x in issues if x["level"] == "warn"), "passed": not any(x["level"] == "error" for x in issues)})
    if name == "brand_sweep":
        files = a.get("project_files") or {}
        root = tempfile.mkdtemp(prefix="replica-sweep-")
        try:
            for rel, content in files.items():
                rel = rel.replace("\\", "/")
                if rel.startswith("/") or any(part == ".." for part in rel.split("/")):
                    raise ValueError("Unsafe project path: " + rel)
                dest = os.path.join(root, rel)
                os.makedirs(os.path.dirname(dest), exist_ok=True)
                with open(dest, "w", encoding="utf-8") as fh: fh.write(content)
            hits = sweep.sweep(root, a.get("avoid_names", []), a.get("domains", []), a.get("colors", []))
            return json.dumps({"hits": hits, "passed": not hits, "scanned_files": len(files)})
        finally:
            import shutil; shutil.rmtree(root, ignore_errors=True)
    if name == "reviews_analyze":
        csv_path = _tmp(".csv", a["reviews_csv"])
        themes_path = _tmp(".json", a.get("themes_json") or open(os.path.join(os.path.dirname(reviews.__file__), "themes.json"), encoding="utf-8").read())
        try:
            themes, req = reviews.load_themes(themes_path)
            rows, dropped, dupes = reviews.load_reviews(csv_path)
            if not rows: raise ValueError("No usable reviews: each row needs an http(s) URL and exact text.")
            result = reviews.analyse(rows, themes, req, months=int(a.get("months", 18)))
            result["dropped"] = dropped; result["duplicates"] = dupes
            return json.dumps(result, default=str)
        finally:
            os.unlink(csv_path); os.unlink(themes_path)
    if name == "screenshot_diff":
        original = base64.b64decode(a["original_png_base64"])
        clone = base64.b64decode(a["clone_png_base64"])
        pa = _tmp(".png", original); pb = _tmp(".png", clone)
        try:
            report, _ = imgdiff.compare(imgdiff.read_png(pa), imgdiff.read_png(pb), mode=a.get("mode", "layout"))
            report["files"] = {"original": "original screenshot", "clone": "clone screenshot"}
            return json.dumps(report)
        finally:
            os.unlink(pa); os.unlink(pb)
    raise ValueError("Unknown Replica Skill tool: " + name)
