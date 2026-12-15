"""Builds assets/states.json from Tessera's translations (screen_manager/translations/*.json): Home Assistant's state
words a screen draws (screen.ha.*) and a few of the card's, per language, flattened ("climate.heat"). English is the
fallback in the app's own code, so only the words that differ are kept. Usage: lang_table.py <tessera checkout>"""
import json, pathlib, sys

src = pathlib.Path(sys.argv[1]) / "screen_manager/translations"
EXTRA = {"climate.now": ("climate", "now"), "climate.target": ("climate", "target"), "climate.fan": ("climate", "fan"),
         "climate.swing": ("climate", "swing"), "tile.tap_again": ("tile", "tap_again")}

def flat(o, prefix=""):
    for k, v in o.items():
        if isinstance(v, dict):
            yield from flat(v, f"{prefix}{k}.")
        elif isinstance(v, str):
            yield f"{prefix}{k}", v

def table(code):
    screen = json.loads((src / f"{code}.json").read_text())["screen"]
    words = dict(flat(screen["ha"]))
    for key, (group, name) in EXTRA.items():
        if isinstance(screen.get(group, {}).get(name), str):
            words[key] = screen[group][name]
    return words

english = table("en")
out = {}
for path in sorted(src.glob("*.json")):
    code = path.stem
    if code == "en":
        continue
    words = table(code)
    out[code] = {k: v for k, v in words.items() if v != english.get(k)}
dest = pathlib.Path(__file__).resolve().parent.parent / "assets/states.json"
dest.write_text(json.dumps(out, ensure_ascii=False, separators=(",", ":"), sort_keys=True))
print(dest, dest.stat().st_size, "bytes,", {k: len(v) for k, v in out.items()})
