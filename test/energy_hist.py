"""The energy history (Tessera 0.4.114, docs/ENERGY_HISTORY.md): the energy card, Used today and Solar today, and every
question the screen asks answered with the add-on's own energy_history.message from made-up statistics.
Usage: energy_history.py <port> [command ...]"""
import asyncio, json, math, sys, time
from datetime import datetime, timezone, timedelta
sys.path.insert(0, "/tmp/tessera-ha/screen_manager/app")
sys.path.insert(0, "/home/claude/tilescreen/test")
from aioesphomeapi import APIClient
from core import Grid, state_message
from layout_migrations import migrate_legacy
from page_layout import compile_tiles
from page_delivery import Sender
import energy_flow, energy_history as eh
from render import command

PORT = int(sys.argv[1])
TZ = timezone(timedelta(hours=-6))
W = lambda v, u="W": {"state": str(v), "attributes": {"unit_of_measurement": u, "device_class": "power"}}
PREFS = {"energy_sources": [
    {"type": "grid", "stat_energy_from": "sensor.grid_in", "stat_energy_to": "sensor.grid_out", "stat_rate": "sensor.grid"},
    {"type": "solar", "stat_energy_from": "sensor.solar_e", "stat_rate": "sensor.solar"},
    {"type": "battery", "stat_energy_from": "sensor.bat_out", "stat_energy_to": "sensor.bat_in", "stat_soc": "sensor.soc",
     "stat_rate": "sensor.battery", "capacity": 13.5, "name": "Powerwall"}],
    "device_consumption": [{"stat_consumption": "sensor.e1", "stat_rate": "sensor.car", "name": "Car"},
                           {"stat_consumption": "sensor.e2", "stat_rate": "sensor.heat_pump", "name": "Heat pump"},
                           {"stat_consumption": "sensor.e3", "stat_rate": "sensor.fridge", "name": "Fridge"},
                           {"stat_consumption": "sensor.e4", "stat_rate": "sensor.tv", "name": "TV"},
                           {"stat_consumption": "sensor.e5", "stat_rate": "sensor.dryer", "name": "Dryer"},
                           {"stat_consumption": "sensor.e6", "name": "Kitchen", "included_in_stat": "sensor.e2"}]}
STATES = {"sensor.grid": W(-0.8, "kW"), "sensor.solar": W(4.2, "kW"), "sensor.battery": W(-900), "sensor.soc": {"state": "64", "attributes": {}},
          "sensor.car": W(1100), "sensor.heat_pump": W(650), "sensor.fridge": W(90), "sensor.tv": W(120), "sensor.dryer": W(300)}
SRC = eh.sources(PREFS)

def data_for(w):
    n, out = len(w.starts), {}
    for i, start in enumerate(w.starts):
        if w.now_index >= 0 and i > w.now_index:
            continue
        hour = datetime.fromtimestamp(start, TZ).hour if w.span == "day" else 12
        scale = 1 if w.span == "day" else 24 if w.span in ("week", "month") else 720
        sun = max(0.0, math.sin((hour - 6) / 12 * math.pi)) * 3.2 if w.span == "day" else 14 + 6 * math.sin(i)
        use = (0.6 + 0.9 * (hour in (7, 8, 18, 19, 20))) if w.span == "day" else 22 + 5 * math.cos(i)
        vals = {"sensor.solar_e": sun * (1 if w.span == "day" else scale / 24), "sensor.grid_in": max(0, use - sun * 0.6) * (1 if w.span == "day" else scale / 24),
                "sensor.grid_out": max(0, sun * 0.3) * (1 if w.span == "day" else scale / 24), "sensor.bat_in": (0.5 if 10 <= hour <= 14 else 0) * (1 if w.span == "day" else scale / 24),
                "sensor.bat_out": (0.4 if 18 <= hour <= 22 else 0) * (1 if w.span == "day" else scale / 24),
                "sensor.e1": (1.2 if hour in (1, 2, 3) else 0) * (1 if w.span == "day" else scale / 24), "sensor.e2": 0.35 * (1 if w.span == "day" else scale / 24),
                "sensor.e3": 0.05 * (1 if w.span == "day" else scale / 24), "sensor.e4": (0.1 if hour > 18 else 0) * (1 if w.span == "day" else scale / 24),
                "sensor.e5": (0.8 if hour == 15 else 0) * (1 if w.span == "day" else scale / 24), "sensor.e6": 0.12 * (1 if w.span == "day" else scale / 24)}
        for k, v in vals.items():
            out.setdefault(k, [None] * n)[i] = v
    return out

def answer(body):
    asked = eh.request(body)
    if not asked:
        return None
    w = eh.window(asked["span"], asked["back"], datetime.now(timezone.utc), TZ)
    data = data_for(w)
    stat = eh.device_for(PREFS, asked["id"]) or asked["id"] if asked["id"] else ""
    charge = {"sensor.soc": [40 + 30 * math.sin(i / 4) if (w.now_index < 0 or i <= w.now_index) else None for i in range(len(w.starts))]}
    now = eh.charge_now(SRC, STATES, energy_flow.power_w if hasattr(energy_flow, "power_w") else None)
    now["at"] = time.time()
    fc = [max(0.0, math.sin((datetime.fromtimestamp(s, TZ).hour - 6) / 12 * math.pi)) * 3.0 if i > w.now_index else None
          for i, s in enumerate(w.starts)] if asked["view"] == "solar" and w.now_index >= 0 else None
    if fc: fc = [v or 0.0 for v in fc]
    return eh.message(asked["view"], w, SRC, data, device=stat if asked["view"] == "device" else "",
                      group=stat if asked["view"] == "devices" else "", page=asked["page"], per=asked["per"], fc=fc, charge=charge, now=now)

async def main():
    cli = APIClient("127.0.0.1", PORT, None, client_info="Home Assistant test")
    await cli.connect(login=True)
    _, services = await cli.list_entities_services()
    msg = next(s for s in services if s.name == "screen_message")
    async def send(message):
        r = await cli.execute_service(msg, {"message": json.dumps(message, separators=(",", ":"))}, return_response=True)
        return json.loads(r.response_data)
    sender = Sender(send)
    pending = []
    def heard(c):
        if c.service == "esphome.screen_energy":
            pending.append(dict(c.data))
    cli.subscribe_service_calls(heard)
    grid = Grid(4, 3)
    record = migrate_legacy({"title": "Energy", "pages": 1, "tiles": [
        {"entity": "screen.energy", "name": "Energy", "slot": 0, "options": {"size": "square"}},
        {"entity": "screen.energy_today", "name": "Used today", "slot": 2, "options": {"size": "wide"}},
        {"entity": "screen.solar_today", "name": "Solar today", "slot": 6, "options": {"size": "wide"}},
        {"entity": "screen.solar_today", "name": "Solar", "slot": 10}]}, grid)
    compiled = compile_tiles(record["layout"], grid)
    today = answer({"what": "usage", "span": "day", "back": 0})
    solar = answer({"what": "solar", "span": "day", "back": 0})
    values = []
    for i, t in enumerate(compiled):
        v = state_message(i, t, {})
        if t["entity"] == "screen.energy":
            v["x"] = energy_flow.payload(PREFS, STATES, None, "Home")
        elif t["entity"] == "screen.energy_today":
            v["x"] = {"et": eh.tile(today)}
        elif t["entity"] == "screen.solar_today":
            v["x"] = {"et": eh.tile(solar)}
        values.append(v)
    region = {"clock_24h": True, "numbers": "english", "group_min": 1, "percent_space": False, "keepalive": 30}
    print("sync:", await sender.synchronize("text.kitchen_fire_tile_settings", record, region, values, [[{"k": "clock"}]]), sender.phase)
    async def serve():
        while True:
            await asyncio.sleep(0.1)
            while pending:
                body = pending.pop(0)
                m = answer(body)
                print("asked:", body.get("what"), body.get("span"), body.get("back"), body.get("id"), body.get("page"), body.get("per"),
                      "->", (m or {}).get("n"), "error" if m and m.get("error") else "")
                if m:
                    await sender.auxiliary(m, session=sender.session, revision=sender.confirmed)
    server = asyncio.ensure_future(serve())
    for line in sys.argv[2:]:
        await command(line, wait=1.5)
    server.cancel()
    await cli.disconnect()

asyncio.run(main())
