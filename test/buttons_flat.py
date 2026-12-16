"""Button tiles (Tessera 0.4.117, screen.button): every colour kind, alignment and span, pushed with Tessera's own code,
rendered, then a tap on each kind of press. Usage: buttons.py <port> [command ...]"""
import asyncio, json, sys
sys.path.insert(0, "/tmp/tessera-ha/screen_manager/app")
sys.path.insert(0, "/home/claude/tilescreen/test")
from aioesphomeapi import APIClient
from core import Grid, state_message
from layout_migrations import migrate_legacy
from page_layout import compile_tiles
from page_delivery import Sender
from render import command

PORT = int(sys.argv[1])

def b(slot, name, button, icon=None, sub=None, size=None):
    o = {"button": button}
    if icon: o["icon"] = icon
    if sub: o["sub"] = "text:" + sub
    if size: o["size"] = size
    return {"entity": "screen.button", "name": name, "slot": slot, "options": o}

async def main():
    cli = APIClient("127.0.0.1", PORT, None, client_info="Home Assistant test")
    await cli.connect(login=True)
    _, services = await cli.list_entities_services()
    msg = next(s for s in services if s.name == "screen_message")
    events = []
    cli.subscribe_service_calls(lambda c: events.append((c.service, dict(c.data))))
    async def send(message):
        r = await cli.execute_service(msg, {"message": json.dumps(message, separators=(",", ":"))}, return_response=True)
        return json.loads(r.response_data)
    grid = Grid(4, 3)
    tiles = [
        b(0, "Home", {"tap": {"local": "home"}, "size": "l"}, "home"),
        b(1, "Movie", {"tap": {"action": "scene.turn_on", "target": "scene.movie", "page": 2}, "color": "deep-orange", "bold": True, "align": "left"}, "movie-open", "Scene and media"),
        b(3, "Garage", {"tap": {"action": "cover.toggle", "target": "cover.garage"}, "ask": True, "color": "light-green"}, "garage", "Door"),
        b(4, "Front porch light and garden", {"tap": {"page": 2}, "color": "white", "size": "m"}, "lightbulb"),
        b(5, "Night", {"tap": {"page": 2}, "color": "black", "size": "xl"}, None),
        b(6, "Yellow", {"tap": {"page": 2}, "color": "yellow", "bold": True}, "white-balance-sunny"),
        b(7, "Lights", {"tap": {"action": "light.toggle", "target": "light.living"}, "hold": {"local": "settings"}, "color": "blue"}, "lightbulb-group", "Living room", "tall"),
        b(8, "", {"tap": {"local": "standby"}, "color": "red"}, "power"),
        b(9, "Purple wide, right", {"tap": {"page": 2}, "color": "purple", "align": "right"}, "sofa", "Second line", "wide"),
        b(12, "Back", {"tap": {"local": "back"}}, "arrow-left"),
    ]
    record = migrate_legacy({"title": "Buttons", "pages": 2, "tiles": tiles}, grid)
    compiled = compile_tiles(record["layout"], grid)
    values = [state_message(i, t, {}) for i, t in enumerate(compiled)]
    print("button wire:", values[1].get("o"))
    region = {"clock_24h": True, "numbers": "english", "group_min": 1, "percent_space": False, "keepalive": 30}
    sender = Sender(send)
    print("sync:", await sender.synchronize("text.kitchen_fire_tile_settings", record, region, values, [[{"k": "clock"}]] * 2), sender.phase)
    for line in sys.argv[2:]:
        await command(line, wait=1.0)
    await asyncio.sleep(0.5)
    for e in events:
        print("  call:", e)
    await cli.disconnect()

asyncio.run(main())
