"""Tessera 0.4.105-0.4.111 on the tablet (0.27.0): hourly weather tiles (display "hourly"), a thermostat's line
(Automatic, chosen parts, -/+), a device without a temperature to set, and emoji in names (text_icons)."""
import asyncio
import time, json, sys
from datetime import datetime, timedelta, timezone
sys.path.insert(0, "/tmp/tessera-ha/screen_manager/app")
sys.path.insert(0, "/home/claude/tilescreen/test")
from aioesphomeapi import APIClient
from core import Grid, state_message, extras
import drawn_text
from layout_migrations import migrate_legacy
from page_layout import compile_tiles
from page_delivery import Sender
from render import command

PORT = int(sys.argv[1])
TZ = timezone(timedelta(hours=-6))
now = datetime.now(TZ)
midnight = now.replace(hour=0, minute=0, second=0, microsecond=0)
conds = ["sunny", "partlycloudy", "rainy", "cloudy", "pouring", "sunny", "snowy"]
def daily(start):
    return [{"datetime": (midnight + timedelta(days=start + i, hours=12)).isoformat(), "condition": conds[i],
             "temperature": 8 + i * 3 - (i == 4) * 9, "templow": 1 + i, "precipitation_probability": [0, 10, 80, 20, 95, 0, 40][i],
             "precipitation": [0, 0, 6.5, 0.2, 14, 0, 2][i]} for i in range(7)]
hourly = [{"datetime": (midnight + timedelta(hours=now.hour + h)).isoformat(), "condition": "rainy" if 5 < h < 10 else "cloudy",
           "temperature": 6 + 5 * __import__("math").sin((now.hour + h - 9) / 24 * 6.283), "precipitation": 1.2 if 5 < h < 10 else 0} for h in range(48)]
STATE = {"state": "partlycloudy", "attributes": {"temperature": 9.4, "temperature_unit": "°C", "humidity": 71, "wind_speed": 14.4,
         "wind_speed_unit": "km/h", "pressure": 1012, "pressure_unit": "hPa", "apparent_temperature": 7, "friendly_name": "Home", "supported_features": 3}}

async def main():
    cli = APIClient("127.0.0.1", PORT, None, client_info="Home Assistant test")
    await cli.connect(login=True)
    _, services = await cli.list_entities_services()
    msg = next(s for s in services if s.name == "screen_message")
    async def send(message):
        r = await cli.execute_service(msg, {"message": json.dumps(message, separators=(",", ":"))}, return_response=True)
        return json.loads(r.response_data)
    sender = Sender(send)
    grid = Grid(4, 3)
    record = migrate_legacy({"title": "Parity", "pages": 1, "tiles": [
        {"entity": "weather.home", "name": "Home", "slot": 0, "options": {"size": "wide", "display": "hourly"}},
        {"entity": "climate.living", "name": "Living room", "slot": 2},
        {"entity": "climate.office", "name": "Office", "slot": 3, "options": {"sub": "show:mode,action,now"}},
        {"entity": "weather.home", "name": "Hours", "slot": 4, "options": {"size": "square", "display": "hourly"}},
        {"entity": "climate.bed", "name": "Bedroom", "slot": 6, "options": {"size": "wide", "controls": "setpoint"}},
        {"entity": "climate.coil", "name": "Fan coil", "slot": 10},
        {"entity": "switch.coffee", "name": "\u2615 Coffee", "slot": 11}]}, grid)
    compiled = compile_tiles(record["layout"], grid)
    clim = lambda st, act, cur, tgt, feats, modes: {"state": st, "attributes": {"hvac_action": act, "current_temperature": cur,
        **({"temperature": tgt} if tgt is not None else {}), "supported_features": feats, "hvac_modes": modes,
        "fan_modes": ["auto", "low", "high"], "fan_mode": "auto", "min_temp": 10, "max_temp": 30, "target_temp_step": 0.1}}
    states = {"weather.home": STATE,
              "climate.living": clim("cool", "cooling", 22.5, 19, 1 | 8 | 128 | 256, ["off", "cool", "heat"]),
              "climate.office": clim("heat", "idle", 20.5, 21, 1 | 128, ["off", "heat"]),
              "climate.bed": clim("heat", "heating", 18.5, 20, 1 | 128 | 256, ["off", "heat"]),
              "climate.coil": clim("fan_only", "fan", 23.0, None, 8, ["fan_only", "cool"]),
              "switch.coffee": {"state": "on", "attributes": {"friendly_name": "\u2615 Coffee \U0001F382"}}}
    values = []
    with drawn_text.drawing({}, True):
        for i, t in enumerate(compiled):
            v = state_message(i, t, states)
            if t["entity"].startswith("weather."):
                v["x"] = extras(t, states, daily(0), TZ, hourly, now=now, week=True)
            values.append(v)
    print("names:", [v["name"].encode("unicode_escape") for v in values])
    region = {"clock_24h": True, "numbers": "english", "group_min": 1, "percent_space": False, "keepalive": 30}
    print("sync:", await sender.synchronize("text.kitchen_fire_tile_settings", record, region, values, [[{"k": "clock"}]]), sender.phase)
    calls = []
    cli.subscribe_service_calls(lambda c: calls.append((round(time.monotonic(), 2), c.service, dict(c.data))))
    for line in sys.argv[2:]:
        # "fast tap x y": the next command follows in 0.15 s, as quick taps do.
        if line.startswith("fast "):
            await command(line[5:], wait=0.15)
        else:
            await command(line, wait=1.0)
    for c in calls:
        print("  call:", c)
    await cli.disconnect()

asyncio.run(main())
