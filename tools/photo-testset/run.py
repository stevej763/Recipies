"""The real-photo test for photo import (build plan, milestone 11): Claude Sonnet as the reader.

Runs every photo in photos/ through the app as the browser does: upload, then read with no boxes, with
the ingredients box and with both boxes. It compares what was read with the truth file beside each
photo, and writes the results to docs/photo-import-test-sonnet.md, beside milestone 10's RapidOCR
numbers (results/rapidocr.json) for comparison.

    python3 tools/photo-testset/run.py    # app on http://localhost:8080, with a real ANTHROPIC_API_KEY

Every read is sent to Anthropic and costs money: about 2 cents, so roughly $1 for 14 photos read three
ways. The app's monthly AI limit still applies; the run stops if it is reached. The full set needs about
40 reads, over the app's 30 an hour per account, so start the app with RECIPES_LIMITS_PHOTO_READS_PER_HOUR=100.

Each photo, such as photos/curry.jpg, needs photos/curry.json:

    {"ingredients": ["2 tbsp oil", "1 onion, chopped", "½ tsp salt"],
     "method": "Heat the oil. Fry the onion for 10 minutes ...",
     "boxes": {"ingredients": [0.05, 0.30, 0.42, 0.45], "method": [0.52, 0.30, 0.43, 0.55]}}

Boxes are x, y, width and height in fractions of the photo once upright; "method" is optional, and so
is "boxes". It only talks to the app; the app sends each photo to Anthropic, and nothing else goes anywhere.
"""

import difflib
import http.cookiejar
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from pathlib import Path

HERE = Path(__file__).resolve().parent
PHOTOS = Path(os.environ.get("TESTSET_PHOTOS", HERE / "photos"))
RESULTS = Path(os.environ.get("TESTSET_RESULTS", HERE / "results"))
REPORT = Path(os.environ.get("TESTSET_REPORT", HERE.parent.parent / "docs" / "photo-import-test-sonnet.md"))
APP = os.environ.get("APP_URL", "http://localhost:8080")
FRACTION = re.compile(r"[\u00BC-\u00BE\u2150-\u215E]|\d\s*/\s*\d")


class App:
    def __init__(self):
        # Sign-in cookies are Secure. Browsers send them to http://localhost, so this does too, there only.
        local = urllib.parse.urlparse(APP).hostname in ("localhost", "127.0.0.1")
        policy = http.cookiejar.DefaultCookiePolicy(secure_protocols=("https", "wss", "http") if local else ("https", "wss"))
        self.jar = http.cookiejar.CookieJar(policy)
        self.http = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))

    def token(self):
        for c in self.jar:
            if c.name == "XSRF-TOKEN":
                return urllib.request.unquote(c.value)
        self.http.open(APP + "/api/health").read()
        return self.token()

    def send(self, method, path, body=None, content_type="application/json"):
        data = body if isinstance(body, bytes) or body is None else json.dumps(body).encode()
        req = urllib.request.Request(APP + path, data=data, method=method)
        if data is not None:
            req.add_header("Content-Type", content_type)
        if method != "GET":
            req.add_header("X-XSRF-TOKEN", self.token())
        with self.http.open(req, timeout=120) as r:
            raw = r.read()
            return json.loads(raw) if r.headers.get_content_type() == "application/json" and raw else raw

    def upload(self, jpeg):
        boundary = "----testset" + uuid.uuid4().hex
        body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"page.jpg\"\r\n"
                "Content-Type: image/jpeg\r\n\r\n").encode() + jpeg + f"\r\n--{boundary}--\r\n".encode()
        return self.send("POST", "/api/imports/photo", body, f"multipart/form-data; boundary={boundary}")


def as_jpeg(path):
    """What the browser sends: a JPEG at most 2048 pixels on its longer side. macOS's sips does the
    shrinking and turns iPhone HEIC photos into JPEG; the server turns them upright from their EXIF."""
    if not shutil.which("sips"):
        raise SystemExit("This needs macOS's sips to shrink the photos as the browser does")
    with tempfile.TemporaryDirectory() as tmp:
        out = Path(tmp) / "page.jpg"
        subprocess.run(["sips", "-s", "format", "jpeg", "-Z", "2048", str(path), "--out", str(out)],
                       check=True, capture_output=True)
        return out.read_bytes()


def tidy(text):
    """For comparing: spacing, and marks that look alike on the page, don't count."""
    text = text.replace("’", "'").replace("‘", "'").replace("×", "x").replace("″", '"').replace("“", '"').replace("”", '"')
    return re.sub(r"\s+", " ", text).strip()


def best(text, candidates):
    scored = [(difflib.SequenceMatcher(None, tidy(text), tidy(c)).ratio(), c) for c in candidates]
    return max(scored, default=(0.0, None))


def score(truth, lines):
    """How the read ingredient lines compare with the true ones."""
    read = [l["text"] for l in lines]
    exact = sum(1 for t in truth if tidy(t) in map(tidy, read))
    similarity = [best(t, read)[0] for t in truth]
    fractions = [t for t in truth if FRACTION.search(t)]
    unmarked_fractions = []
    for t in fractions:
        ratio, match = best(t, read)
        line = next((l for l in lines if l["text"] == match), None)
        if line is None or not line["needsCheck"]:
            unmarked_fractions.append({"truth": t, "read": match})
    wrong = [l for l in lines if tidy(l["text"]) not in map(tidy, truth)]
    right = [l for l in lines if tidy(l["text"]) in map(tidy, truth)]
    return {
        "expected": len(truth),
        "found": len(read),
        "exact": exact,
        "similarity": round(sum(similarity) / len(similarity), 3) if similarity else 0,
        "fractions": len(fractions),
        "unmarkedFractions": unmarked_fractions,
        "wrongMarked": sum(1 for l in wrong if l["needsCheck"]),
        "wrong": len(wrong),
        "rightMarked": sum(1 for l in right if l["needsCheck"]),
        "right": len(right),
        "misreads": [{"read": l["text"], "truth": best(l["text"], truth)[1], "marked": l["needsCheck"]} for l in wrong],
    }


def main():
    photos = sorted(p for p in PHOTOS.iterdir() if p.suffix.lower() in (".jpg", ".jpeg", ".png", ".webp", ".heic"))
    if not photos:
        raise SystemExit(f"No photos in {PHOTOS}")
    app = App()
    app.send("POST", "/api/auth/signup", {"email": f"testset-{uuid.uuid4().hex[:8]}@example.com", "password": "correct horse battery"})
    status = app.send("GET", "/api/ai")
    if not status["on"]:
        raise SystemExit("AI is off in the app: start it with ANTHROPIC_API_KEY set (and RECIPES_AI_FAKE not true)")
    if status["limitReached"]:
        raise SystemExit("This month's AI allowance is used up in the app")
    RESULTS.mkdir(exist_ok=True)
    results = []
    for path in photos:
        truth_file = path.with_suffix(".json")
        if not truth_file.exists():
            print(f"skipping {path.name}: no {truth_file.name}")
            continue
        truth = json.loads(truth_file.read_text())
        draft = app.upload(as_jpeg(path))
        did = draft["id"]
        modes = {"whole photo": {}}
        boxes = truth.get("boxes") or {}
        to_box = lambda b: {"x": b[0], "y": b[1], "width": b[2], "height": b[3]}
        if "ingredients" in boxes:
            modes["ingredients box"] = {"ingredients": to_box(boxes["ingredients"])}
            if "method" in boxes:
                modes["both boxes"] = {"ingredients": to_box(boxes["ingredients"]), "method": to_box(boxes["method"])}
        row = {"photo": path.name, "modes": {}}
        for mode, body in modes.items():
            started = time.monotonic()
            try:
                read = app.send("POST", f"/api/imports/{did}/read", body)
            except urllib.error.HTTPError as e:
                problem = json.loads(e.read() or b"{}")
                if e.code == 409:
                    raise SystemExit(f"Stopped: {problem.get('detail')}")
                if e.code == 429:
                    raise SystemExit("Stopped by the app's limit on photo reads: start it with "
                                     "RECIPES_LIMITS_PHOTO_READS_PER_HOUR=100")
                row["modes"][mode] = {"failed": problem.get("detail") or str(e.code), "expected": len(truth["ingredients"])}
                continue
            row["modes"][mode] = {
                **score(truth["ingredients"], read["recipe"]["ingredients"]),
                "seconds": round(time.monotonic() - started, 1),
                "readBadly": read["recipe"].get("readBadly"),
                "title": read["recipe"].get("title"),
                "titleRight": tidy(read["recipe"].get("title") or "").casefold() == tidy(truth.get("title", "")).casefold(),
                "steps": len(read["recipe"]["steps"]),
                "method": round(difflib.SequenceMatcher(None, tidy(" ".join(read["recipe"]["steps"])),
                                                        tidy(truth.get("method", ""))).ratio(), 2),
            }
        app.send("DELETE", f"/api/imports/{did}")
        results.append(row)
        print(f"{path.name}: " + ", ".join(f"{m} {cell(r)}" for m, r in row["modes"].items()))
    (RESULTS / "sonnet.json").write_text(json.dumps({"photos": results}, indent=2, ensure_ascii=False))
    write_report(results)
    print(f"Wrote {REPORT}")


def cell(mode):
    if mode is None:
        return "–"
    if "failed" in mode:
        return "failed"
    return f"{mode['exact']}/{mode['expected']}"


def most_boxed(row):
    modes = row["modes"]
    return modes.get("both boxes") or modes.get("ingredients box") or modes["whole photo"]


def method_score(row):
    """From the most boxed reading that read the method: an ingredients box on its own leaves it out."""
    for m in ("both boxes", "whole photo"):
        mode = row["modes"].get(m)
        if mode and "failed" not in mode:
            return mode["method"]
    return "–"


def write_report(results):
    earlier_file = RESULTS / "rapidocr.json"
    earlier = {p["photo"]: p for p in json.loads(earlier_file.read_text())["photos"]} if earlier_file.exists() else {}
    out = ["# Photo import: the real-photo test with Claude Sonnet", "",
           f"Run on {time.strftime('%d %B %Y')} with `tools/photo-testset/run.py`: {len(results)} photos of real cookbook "
           "pages, read by Claude Sonnet through the app. The photos themselves are not in git. Milestone 10's "
           "RapidOCR results are in `docs/photo-import-test.md`; its numbers are in brackets here.", "",
           "## Ingredient lines read exactly", "",
           "Lines read exactly, out of the lines on the page, for each way of marking the photo. Then, for the most "
           "boxed reading: how many lines with a fraction were marked to check, how many wrong lines were marked, "
           "whether the name came out right, how alike the method is to the page (1 is the same; from the whole photo when only an ingredients box was drawn), whether the app "
           "said the photo read badly, and how long the read took.", "",
           "| Photo | Whole photo | Ingredients box | Both boxes | Fractions marked | Wrong lines marked | Name | Method | Read badly | Seconds |",
           "| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |"]
    totals = {}
    for r in results:
        before = earlier.get(r["photo"], {}).get("modes", {})
        def both(m):
            now = cell(r["modes"].get(m))
            then = cell(before.get(m)) if m in before else None
            got = r["modes"].get(m)
            if got and "failed" not in got:
                t = totals.setdefault(m, [0, 0])
                t[0] += got["exact"]
                t[1] += got["expected"]
            return now + (f" ({then})" if then else "")
        main_mode = most_boxed(r)
        if "failed" in main_mode:
            out.append(f"| {r['photo']} | {both('whole photo')} | {both('ingredients box')} | {both('both boxes')} | "
                       f"– | – | – | – | – | – |")
            continue
        fr = f"{main_mode['fractions'] - len(main_mode['unmarkedFractions'])}/{main_mode['fractions']}"
        out.append(f"| {r['photo']} | {both('whole photo')} | {both('ingredients box')} | {both('both boxes')} | {fr} | "
                   f"{main_mode['wrongMarked']}/{main_mode['wrong']} | "
                   f"{'right' if main_mode['titleRight'] else main_mode['title'] or 'none'} | {method_score(r)} | "
                   f"{'yes' if main_mode['readBadly'] else 'no'} | {main_mode['seconds']} |")
    out += ["", "Across all photos: " + "; ".join(
        f"{m} {t[0]}/{t[1]} ({round(100 * t[0] / t[1]) if t[1] else 0}%)" for m, t in totals.items()) + "."]
    out += ["", "## Misread lines", "", "From the most boxed reading of each photo. Marked means it showed “Check this one”.", ""]
    for r in results:
        m = most_boxed(r)
        if "failed" in m:
            out.append(f"- {r['photo']}: not read: {m['failed']}")
            continue
        for x in m["misreads"]:
            out.append(f"- {r['photo']}: “{x['read']}” for “{x['truth']}”{'' if x['marked'] else ' (not marked)'}")
        for x in m["unmarkedFractions"]:
            out.append(f"- {r['photo']}: fraction line “{x['truth']}” not marked (read as “{x['read']}”)")
    if out[-1] == "":
        out.append("None.")
    REPORT.write_text("\n".join(out) + "\n")


if __name__ == "__main__":
    main()
