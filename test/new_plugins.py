"""Plugins (docs/PLUGINS.md): the hello as page_delivery.plugins_of reads it, plugin tiles in Plugins.tile_message's shape,
a plugin's question (esphome.screen_plugin) answered as Plugins.answer does, its bar item, and the flip clock's face.
Usage: plugins_test.py <port> [command ...]"""
import asyncio, json, sys, time
sys.path.insert(0, "/tmp/tessera-ha/screen_manager/app")
sys.path.insert(0, "/home/claude/tilescreen/test")
from aioesphomeapi import APIClient
from core import Grid
from layout_migrations import migrate_legacy
from page_layout import compile_tiles
from page_delivery import Sender, plugins_of
from render import command

PORT = int(sys.argv[1])
NOW = int(time.time())
TOMORROW = NOW + 86400

def x_of(entity, state, attributes):
    return {"state": state, "name": entity.split(".")[1].title(), "attributes": attributes}

def message(i, t):
    o = {k: t["options"][k] for k in ("size",) if k in t["options"]}
    if t["options"].get("plugin"): o["plugin"] = t["options"]["plugin"]
    pe = t["options"].get("plugin_entity", "")
    if pe and pe != "simple": o["pe"] = pe
    x = DATA.get(pe) or (DATA["simple"] if t["name"] == "Simple" else None)
    m = {"v": 1, "op": "state", "i": i, "entity": t["entity"], "name": t["name"], "state": "ok", "a": {}, "o": o}
    if x: m["x"] = x
    return m

def E(state, name, **a): return {"state": str(state), "name": name, "attributes": a}
P = "sensor.k1_print_status"
DATA = {
    "input_select.activity": x_of("input_select.activity", "Watch TV", {"options": ["Off", "Watch TV", "Blu-ray", "Music", "Games", "Radio"]}),
    "select.mode": x_of("select.mode", "Eco", {"options": ["Eco", "Comfort", "Boost"]}),
    P: {"state": "printing", "name": "K1 Max", "attributes": {"file": "/usr/data/printer_data/gcodes/Benchy_PLA_0.2mm.gcode",
        "progress": 42, "left_time_s": 3840, "error_code": 0},
        "entities": {"nozzle": E(210, "Nozzle"), "bed": E(60, "Bed"), "chamber": E(35, "Chamber"), "layer": E(126, "Layer"),
                     "total_layers": E(300, "Layers"), "light": E("on", "Light"), "pause": E("unknown", "Pause"),
                     "resume": E("unknown", "Resume"), "stop": E("unknown", "Stop")}},
    "camera.bambu": {"state": "idle", "name": "Bambu cam", "attributes": {},
        "entities": {"status": E("RUNNING", "Status"), "progress": E(67.4, "Progress", unit_of_measurement="%"),
                     "file": E("Phone stand v3", "File"), "remaining": E(52, "Left", unit_of_measurement="min"),
                     "bed": E(55, "Bed", unit_of_measurement="°C"), "tool_1": E(220, "Nozzle", unit_of_measurement="°C"),
                     "chamber": E(31, "Chamber", unit_of_measurement="°C"), "layer": E(88, "Layer"), "layers": E(240, "Layers")}},
    "sensor.climate_card": {"state": "21.4", "name": "Living room card", "attributes": {"elements": [
        "value|21.4|°C|Temperature|blue|thermometer", "value|52|%|Humidity|green|water-percent",
        "bar|820|ppm|CO2|yellow|molecule-co2|400|2000"]}},
    "sensor.rooms_card": {"state": "1", "name": "Rooms", "attributes": {"elements": [
        "row|20.8|°C|Kitchen", "row|19.5|°C|Bedroom", "row|22.1|°C|Bath", "row|4|min|Main station|blue|#16", "row|7|%|Remote|red|battery-low"]}},
    "sensor.rings_card": {"state": "1", "name": "Air", "attributes": {"elements": [
        "ring|820|ppm|CO2|yellow|molecule-co2|400|2000", "ring|46|%|Humidity|green|water-percent|0|100",
        "ring|21|°C|Temp|blue|thermometer|10|30"]}},
    "": None,
}
SIMPLE = {"state": "", "name": "", "attributes": {}, "entities": {
    "value_1": E("21.37", "Living room Temperature", unit_of_measurement="°C", device_class="temperature"),
    "value_2": E("1250", "Living room CO2", unit_of_measurement="ppm", device_class="carbon_dioxide"),
    "value_3": E("38", "Humidity living room", unit_of_measurement="%", device_class="humidity")}}
DATA["simple"] = SIMPLE
def T(entity, name, slot, pe, size=None, plugin=None):
    o = {"plugin": plugin or {}}
    if pe != "simple": o["plugin_entity"] = pe
    if size: o["size"] = size
    return {"entity": entity, "name": name, "slot": slot, "options": o}
TILES = [
    T("plugin:select_buttons.buttons", "Activity", 0, "input_select.activity", "wide", {"icon_1": "power", "icon_2": "television", "icon_3": "record-player", "icon_4": "music"}),
    T("plugin:select_buttons.buttons", "Mode", 2, "select.mode", None, {"confirm": True}),
    T("plugin:creality.printer", "", 3, P, "tall", {"light": "light.k1", "pause": "button.p", "resume": "button.r", "stop": "button.s"}),
    T("plugin:printer_monitor.printer", "Bambu", 4, "camera.bambu", "square", {k: "sensor." + k for k in ("status", "progress", "file", "remaining", "bed", "tool_1", "chamber", "layer", "layers")}),
    T("plugin:custom_card.card", "", 6, "sensor.climate_card", "square"),
    T("plugin:custom_card.card", "", 8, "sensor.rooms_card", "tall"),
    T("plugin:custom_card.card", "", 15, "sensor.rings_card", "wide"),
    T("plugin:custom_card.card", "Simple", 17, "simple", None, {"traffic_lights": True}),
]
async def main():
    cli = APIClient("127.0.0.1", PORT, None, client_info="Home Assistant test")
    await cli.connect(login=True)
    _, services = await cli.list_entities_services()
    msg = next(s for s in services if s.name == "screen_message")
    async def send(m):
        r = await cli.execute_service(msg, {"message": json.dumps(m, separators=(",", ":"))}, return_response=True)
        return json.loads(r.response_data)
    sender = Sender(send)
    events, actions = [], []
    def call(c):
        if c.is_event and c.service == "esphome.screen_plugin": events.append(dict(c.data))
        elif not c.is_event: actions.append((c.service, dict(c.data)))
    cli.subscribe_service_calls(call)
    grid = Grid(6, 4)
    record = migrate_legacy({"title": "Plugins", "pages": 1, "tiles": TILES}, grid)
    compiled = compile_tiles(record["layout"], grid)
    values = [message(i, t) for i, t in enumerate(compiled)]
    region = {"clock_24h": False, "numbers": "english", "group_min": 1, "percent_space": False, "keepalive": 30}
    bar = [[{"k": "plugin", "t": "plugin:waste_collection.soon"}, {"k": "clock"}]]
    print("sync:", await sender.synchronize("text.x", record, region, values, bar), sender.phase)
    print("hello plugins:", "plugins" in sender.features, plugins_of({"plugin_api": sender.plugin_api, "plugins": sender.plugins}))
    async def aux(m): return await sender.auxiliary(m, session=sender.session, revision=sender.confirmed)

    async def answer():
        events.clear()
        return
        while events:
            e = events.pop(0)
            body = json.loads(e["body"])
            print("  ASK", e["plugin"], body)
            cal = body["data"]["entity_id"]
            day = lambda d: time.strftime("%Y-%m-%d", time.localtime(NOW + d * 86400))
            result = {cal: {"events": [{"start": day(1), "summary": "Paper"}, {"start": day(4), "summary": "GFT"},
                                       {"start": day(8), "summary": "Plastic"}, {"start": day(11), "summary": "Glass"}]}}
            print("  ANSWER", await aux({"op": "plugin", "p": e["plugin"], "m": {"re": body["re"], "ok": True, "result": result}}))

    for line in sys.argv[2:]:
        if line.startswith("flip "):
            o = json.loads(line[5:])
            pf = {"p": "plugin:flip_clock.flip", "o": o, "x": {"temperature": "12°", "items": []}}
            print("saver:", await aux({"op": "saver", "k": "clock", "pf": pf}))
            continue
        if line == "saverop":
            pf = {"p": "plugin:flip_clock.flip", "o": {"seconds": True}, "x": {"temperature": "12°", "items": []}}
            print("saver:", await aux({"op": "saver", "k": "clock", "pf": pf}))
            continue
        await command(line, wait=0.8)
        await answer()
    await asyncio.sleep(0.5)
    for a in actions: print("  HA action:", a)
    await cli.disconnect()

asyncio.run(main())
