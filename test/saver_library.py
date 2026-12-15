"""The clock library's faces on the screensaver (Tessera 0.4.117): the add-on's own saver message, library on, rendered."""
import asyncio, sys
sys.path.insert(0, "/home/claude/tilescreen/test")
import render
import screen_saver
from datetime import timezone, timedelta

async def run():
    cli, calls, command, sender, record, region, values, bars = await render.main()
    states = {"sun.sun": {"state": "below_horizon", "attributes": {"next_rising": "2026-12-11T13:21:00+00:00", "next_setting": "2026-12-10T22:47:00+00:00"}}}
    short = lambda t, n: t[:n]
    import os
    faces = os.environ.get("FACES", "").split() or list(screen_saver.LIBRARY_FACES)
    for name in faces:
        look = "light" if name.endswith("-light") else "dark"
        face = name.replace("-light", "")
        c = dict(screen_saver.DEFAULT, show=True, order=["clock"], face=face, look=look)
        m = screen_saver.message(c, states, {}, short, lambda a: {}, faces=True, library=True, zone=timezone(timedelta(hours=-6)))
        print(name, m.get("cf"))
        print(" ->", await sender.auxiliary(m, session=sender.session, revision=sender.confirmed))
        await command("saver saver-" + name, wait=3)
    await cli.disconnect()

asyncio.run(run())
