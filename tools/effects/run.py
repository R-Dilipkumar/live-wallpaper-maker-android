"""python run.py <id>      test one effect: sheets/<id>.png, sheets/<id>-dials.png, loop, border and dial checks
python run.py studio    join everything into studio.html
python run.py app       write the same shaders into the Android app (engine/src/main/assets/effects)"""
import base64, http.server, json, re, subprocess, sys, tempfile, threading
from pathlib import Path

HERE = Path(__file__).resolve().parent
APP = ["flow", "lightning", "flame", "wave", "hover", "petals"]  # what the app shows; the rest stays here in the studio
ORDER = ["flame", "wave", "hover", "aura", "lightning", "rain", "flow", "swirl", "ribbon", "smoke", "sparks", "dust", "petals", "rays", "rings"]
EDGE = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"


def load(effect_id):
    src = (HERE / f"{effect_id}.glsl").read_text(encoding="utf-8")
    first = src.split("\n", 1)[0].strip()
    if not first.startswith("//{"):
        sys.exit(f"{effect_id}.glsl: the first line must be the //{{...}} JSON comment")
    meta = json.loads(first[2:])
    if meta["id"] != effect_id:
        sys.exit(f"{effect_id}.glsl: id in the first line is {meta['id']}")
    dials, styles = meta.get("dials", []), meta.get("styles", [])
    if not 1 <= len(dials) <= 7 or not 3 <= len(styles) <= 5 or len(meta.get("colors", [])) != 3:
        sys.exit(f"{effect_id}.glsl: needs 1-7 dials, 3-5 styles and exactly 3 colors (core, middle, edge)")
    if not any(d["name"] == "Speed" and d["min"] >= 1 and d.get("step") == 1 for d in dials):
        sys.exit(f"{effect_id}.glsl: every effect needs a Speed dial in whole steps")
    for style in styles:
        if len(style["dials"]) != len(dials) or len(style["colors"]) != 3:
            sys.exit(f"{effect_id}.glsl: style {style['name']} needs {len(dials)} dial values and 3 colours")
        for d, v in zip(dials, style["dials"]):
            if not d["min"] <= v <= d["max"]:
                sys.exit(f"{effect_id}.glsl: style {style['name']}: {d['name']}={v} is outside {d['min']}..{d['max']}")
    return {"id": effect_id, "meta": meta, "src": src}


def inline(effects):
    js = lambda v: json.dumps(v).replace("</", "<\\/")
    noise = (HERE / "psrdnoise2.glsl").read_text(encoding="utf-8")
    pic = "data:image/jpeg;base64," + base64.b64encode((HERE / "test-picture.jpg").read_bytes()).decode()
    return (f"const EFFECTS={js(effects)};\nconst NOISE={js(noise)};\nconst PICTURE={js(pic)};\n"
            + (HERE / "engine.js").read_text(encoding="utf-8") + (HERE / "hero.js").read_text(encoding="utf-8"))


def in_edge(page, timeout=240):
    done, box = threading.Event(), {}

    class Handler(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            body = page.encode() if self.path == "/" else b""
            self.send_response(200 if body else 404)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def do_POST(self):
            box.update(json.loads(self.rfile.read(int(self.headers["Content-Length"]))))
            self.send_response(204)
            self.end_headers()
            done.set()

        def log_message(self, *args):
            pass

    server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as profile:
        edge = subprocess.Popen([EDGE, "--headless=new", "--no-first-run", "--disable-extensions", f"--user-data-dir={profile}",
                                 "--window-size=1850,1600", f"http://127.0.0.1:{server.server_address[1]}/"],
                                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        ok = done.wait(timeout)
        edge.terminate()
        edge.wait(20)
    server.shutdown()
    if not ok:
        sys.exit(f"No answer from the browser in {timeout} s (shader too slow, or it crashed)")
    return box


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    name = sys.argv[1]
    if name == "studio":
        effects = [load(i) for i in ORDER if (HERE / f"{i}.glsl").exists()]
        html = (HERE / "studio.src.html").read_text(encoding="utf-8").replace("/*INLINE*/", inline(effects))
        (HERE / "studio.html").write_text(html, encoding="utf-8")
        print("studio.html:", len(html) // 1024, "KB,", ", ".join(e["id"] for e in effects))
        return
    if name == "app":
        out = HERE.parents[1] / "engine" / "src" / "main" / "assets" / "effects"
        out.mkdir(parents=True, exist_ok=True)
        data = {"effects": [load(i) for i in APP], "noise": (HERE / "psrdnoise2.glsl").read_text(encoding="utf-8"), "out": str(out)}
        subprocess.run(["node", str(HERE / "export_app.js")], input=json.dumps(data).encode(), check=True)
        return
    page = (HERE / "bench.html").read_text(encoding="utf-8").replace("/*INLINE*/", inline([load(name)])).replace("FX_ID", json.dumps(name))
    result = in_edge(page)
    print("\n".join(result["log"]))
    if not result.get("png"):
        sys.exit(1)
    out = HERE / "sheets" / f"{name}.png"
    out.parent.mkdir(exist_ok=True)
    out.write_bytes(base64.b64decode(result["png"].split(",", 1)[1]))
    print("sheet:", out)
    dials_out = HERE / "sheets" / f"{name}-dials.png"
    dials_out.write_bytes(base64.b64decode(result["dials"].split(",", 1)[1]))
    print("dials (top row lowest, bottom row highest) and styles:", dials_out)


if __name__ == "__main__":
    main()
