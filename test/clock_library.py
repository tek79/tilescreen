"""The clock library's faces (Tessera 0.4.117, clock_library) on clock tiles of every span, pushed with Tessera's own
code and rendered. Usage: clock_library.py <port> [24]"""
import asyncio, json, sys
from datetime import timezone, timedelta
sys.path.insert(0, "/tmp/tessera-ha/screen_manager/app")
sys.path.insert(0, "/home/claude/tilescreen/test")
from aioesphomeapi import APIClient
from core import Grid, state_message, extras
from layout_migrations import migrate_legacy
from page_layout import compile_tiles
from page_delivery import Sender
from render import command

PORT = int(sys.argv[1])
FACES = ["analog", "dial", "digital", "stack", "corner", "ring", "fan", "sun", "words", "lcd", "wander", "onedot", "pride"]

async def main():
    cli = APIClient("127.0.0.1", PORT, None, client_info="Home Assistant test")
    await cli.connect(login=True)
    _, services = await cli.list_entities_services()
    msg = next(s for s in services if s.name == "screen_message")
    async def send(message):
        r = await cli.execute_service(msg, {"message": json.dumps(message, separators=(",", ":"))}, return_response=True)
        return json.loads(r.response_data)
    grid = Grid(4, 3)
    tiles = []
    # Page 1: twelve single cells; pages 2-4: wide; pages 5-8: square (2x2), two to a page; page 9: pride single + tall.
    for i, d in enumerate(FACES[:12]):
        tiles.append({"entity": "screen.clock", "name": "Clock", "slot": i, "options": {"display": d}})
    for i, d in enumerate(FACES):
        page, n = 1 + i // 6, i % 6
        tiles.append({"entity": "screen.clock", "name": "Clock", "slot": page * 12 + (n // 2) * 4 + (n % 2) * 2, "options": {"display": d, "size": "wide"}})
    for i, d in enumerate(["analog", "dial", "ring", "sun", "words", "stack"]):
        page, n = 4 + i // 2, i % 2
        tiles.append({"entity": "screen.clock", "name": "Clock", "slot": page * 12 + n * 2, "options": {"display": d, "size": "square"}})
    tiles.append({"entity": "screen.clock", "name": "Clock", "slot": 7 * 12, "options": {"display": "pride"}})
    for i, d in enumerate(["fan", "wander", "stack"]):
        tiles.append({"entity": "screen.clock", "name": "Clock", "slot": 7 * 12 + 1 + i, "options": {"display": d, "size": "tall"}})
    record = migrate_legacy({"title": "Clocks", "pages": 8, "tiles": tiles}, grid)
    compiled = compile_tiles(record["layout"], grid)
    states = {"sun.sun": {"state": "below_horizon", "attributes": {"next_rising": "2026-12-11T13:21:00+00:00", "next_setting": "2026-12-10T22:47:00+00:00"}}}
    values = []
    for i, t in enumerate(compiled):
        v = state_message(i, t, states)
        x = extras(t, states, None, timezone(timedelta(hours=-6)))
        if x: v["x"] = x
        values.append(v)
    region = {"clock_24h": len(sys.argv) > 2, "numbers": "english", "group_min": 1, "percent_space": False, "keepalive": 30}
    sender = Sender(send)
    print("sync:", await sender.synchronize("text.kitchen_fire_tile_settings", record, region, values, [[{"k": "clock"}]] * 8), sender.phase)
    await command("render p1")
    for i in range(2, int(__import__("os").environ.get("PAGES", "9"))):
        await command("tap 1232 778", wait=1.2)
        await command(f"render p{i}")
    await cli.disconnect()

asyncio.run(main())
