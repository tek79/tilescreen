"""Camera, cover and screensaver pictures, with the add-on's own request validators and sender."""
import asyncio, http.server, json, os, sys, threading
from pathlib import Path
sys.path.insert(0, "/tmp/tessera-ha/screen_manager/app")
from aioesphomeapi import APIClient
from PIL import Image, ImageDraw, ImageFont
from core import Grid, state_message, media_extras
from layout_migrations import migrate_legacy
from page_layout import compile_tiles
from page_delivery import Sender
import picture_question, picture_paint, io

PORT, W, H = int(sys.argv[1]), 1280, 800
CMD, PICS = Path("/tmp/ts-cmd"), Path("/tmp/ts-pics")
PICS.mkdir(exist_ok=True)
class Quiet(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *a, **k): super().__init__(*a, directory=str(PICS), **k)
    def log_message(self, *a): pass
server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Quiet)
threading.Thread(target=server.serve_forever, daemon=True).start()
BASE = f"http://127.0.0.1:{server.server_address[1]}"
FONT = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 34)

def scene(w, h, hue, label):
    im = Image.new("RGB", (w, h))
    d = ImageDraw.Draw(im)
    for y in range(h):
        t = y / max(1, h - 1)
        d.line([(0, y), (w, y)], fill=(int(40 + 60 * t + hue), int(70 + 80 * (1 - t)), int(110 + 90 * t)))
    d.ellipse([w * 0.6, h * 0.15, w * 0.6 + h * 0.3, h * 0.45], fill=(250, 220, 120))
    d.rectangle([0, h * 0.72, w, h], fill=(40, 60, 40))
    d.text((20, 20), label, font=FONT, fill=(255, 255, 255))
    return im

async def command(line, wait=0.6):
    while CMD.exists(): await asyncio.sleep(0.05)
    CMD.write_text(line)
    await asyncio.sleep(wait)

async def main():
    cli = APIClient("127.0.0.1", PORT, None, client_info="Home Assistant test")
    await cli.connect(login=True)
    entities, services = await cli.list_entities_services()
    msg = next(s for s in services if s.name == "screen_message")
    async def send(message):
        r = await cli.execute_service(msg, {"message": json.dumps(message, separators=(",", ":"))}, return_response=True)
        return json.loads(r.response_data)
    sender = Sender(send)
    answers = []
    def on_call(c):
        if c.service == "esphome.screen_camera" and c.is_event:
            answers.append(dict(c.data))
    cli.subscribe_service_calls(on_call)

    grid = Grid(4, 3)
    record = migrate_legacy({"title": "Pictures", "pages": 1, "tiles": [
        {"entity": "media_player.kitchen", "name": "Kitchen", "slot": 0, "options": {"size": "3x2", "display": "cover", "controls": "volume_playback"}},
        {"entity": "light.desk", "name": "Desk", "slot": 3},
    ]}, grid)
    player = {"state": "playing", "attributes": {"media_title": "Hejira", "media_artist": "Joni Mitchell", "media_album_name": "Hejira",
              "entity_picture": "/api/media_player_proxy/media_player.kitchen?token=x&cache=abc", "volume_level": 0.4, "supported_features": 0x1FFFFF}}
    ha = {"camera.porch": {"state": "idle", "attributes": {}}, "camera.garage": {"state": "idle", "attributes": {}},
          "media_player.kitchen": player, "light.desk": {"state": "on", "attributes": {"brightness": 200}}}
    tiles = compile_tiles(record["layout"], grid)
    values = [state_message(i, t, ha) for i, t in enumerate(tiles)]
    for v in values:
        if v["entity"] == "media_player.kitchen": v["x"] = media_extras(player["attributes"])
    region = {"clock_24h": False, "numbers": "english", "group_min": 1, "percent_space": False, "keepalive": 30}
    print("sync:", await sender.synchronize("text.kitchen_fire_tile_settings", record, region, values, [[{"k": "clock"}]]), sender.phase)

    async def serve(rounds):
        for _ in range(rounds * 10):
            await asyncio.sleep(0.1)
            while answers:
                req = answers.pop(0)
                if "q" not in req: continue
                q = picture_question.parse(req["q"], int(req["n"]), (W, H))
                if q is None: print("  NOT READ", req["q"]); continue
                buf = io.BytesIO(); scene(800, 800, 30, "COVER").save(buf, "PNG")
                data = picture_paint.paint(q, [buf.getvalue()] * len(q.places))
                name = f"q{req['n']}.bin"; (PICS / name).write_bytes(data)
                print("  question", q.owner.kind, q.box, [p.shade for p in q.places])
                reply = {**picture_question.answer(q, f"{BASE}/{name}"), "view": int(req["view"])}
                print("    answered:", await sender.auxiliary(reply, session=req.get("session"), revision=req.get("rev")))

    await command("wait 3", 0.2); await serve(3)
    await command("wait 3", 0.2); await serve(2)
    await command("render large")
    await cli.disconnect()

asyncio.run(main())
