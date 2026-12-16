# Tile Screen user guide

Tile Screen makes an Android tablet show up in Home Assistant as a Tessera touch screen. Tessera
(github.com/MaxGramser/homeassistant_espscreen) normally drives ESP32 panels. This app speaks the
same protocol, so you lay out pages and tiles in Tessera's editor and they appear on the tablet.

It is built for low-memory tablets such as the 5th-gen Fire 7 running LineageOS. There is no web
view and no Home Assistant app inside it: a small native app draws the tiles itself. It should run
on Android 4.2 and later.

This guide covers version 0.30.1.

## 1. Install it on the tablet

You need to sideload the APK once per tablet. Pick whichever way is easier.

**Without a computer**
1. Get `TileScreen.apk` onto the tablet: email it to yourself, put it on a USB stick, or download it.
2. On LineageOS, open Settings → Security and turn on **Unknown sources**. On newer versions,
   Android asks when you open the file and lets you allow your file manager.
3. Open the APK in the Files app and tap **Install**. On Android 6, the file browser in Settings → Storage may say
   it can't open the file; open it from the tablet maker's own file manager instead.
   On Android 14 and later with Google Play, Play Protect may warn about an app from outside the store; choose to
   install it anyway (under **More details** on some versions). Before 0.30.1 the app couldn't be installed on Android
   14 or 15 at all.

**With a computer (adb)**
1. On the tablet, open Settings → About tablet and tap **Build number** seven times. Then open
   Settings → Developer options and turn on **USB debugging** (or **ADB over network**).
2. On the computer, install Android's platform tools and run:
   `adb install -r TileScreen.apk`
   (or over Wi-Fi: `adb connect <tablet-ip>:5555` first). `-r` lets you install over an older build.

Open **Tile Screen**. The first time you press the Home button, Android asks which home app to
use. Choose Tile Screen and **Always** to make it a kiosk that starts at boot. It also starts by
itself after a reboot; on Android 10 and later only as the home app, since Android no longer lets an app open itself in
the background. On a device that won't let you change the home app (some desk phones), open it by hand after a reboot.

On Android 6 and later the app asks, the first time it opens after an install or update, for the microphone, the camera
and location (location only for the Bluetooth proxy's scans; the app never reads where the tablet is), each only where
the tablet has that hardware. Tap **Allow** for what you use; whatever you don't allow stays off. To allow it later, use
Android's Settings → Apps → Tile Screen → Permissions and restart the app. On Android 5.1 and older Android grants them
at install. The README's **Other Android permissions** says what each is for. One of them is the microphone, for Talk, calls and the voice assistant. With the assistant's wake word on, other
apps on the tablet may not be able to record: see **Sharing the microphone** below.

## 2. Add it to Home Assistant

1. Home Assistant should discover the tablet under Settings → Devices & services as an ESPHome
   device with the name shown on the tablet. Click **Add** and confirm. There is no encryption
   key to enter: Home Assistant sets one by itself right after adding the screen, and every connection after
   that is encrypted.
   - If it isn't discovered, choose **Add integration → ESPHome** and type the address shown on
     the tablet, port `6053`.
2. Open the new device's ESPHome entry, click **Configure** (the gear), and turn on **Allow the
   device to perform Home Assistant actions**. Without it, taps on tiles do nothing.

## 3. Design it in Tessera

Open Tessera (the ESP Screen Manager add-on). The tablet appears as a screen. Add pages and
tiles, and save. They show up on the tablet within a few seconds, and the tablet keeps the last
layout through restarts.

## Using it

- **Tap** a tile to toggle it, run it, or open its card, as on a Tessera panel.
  **Long-press** any tile for its card (sliders, modes, buttons).
- **Swipe** left or right to change pages, or use the Previous and Next keys in the bar at the bottom.
  The house icon at top left goes back to the home page (on every page that has a Home control, Home included).
  **Hold it** for half a second and the screen goes to standby at once, with its screensaver, also with Auto
  standby off (Tessera 0.4.104).
- **Long-press the title** at top left, or **swipe down from the top edge** (with Swipe between pages on), for the
  screen's settings page, as on a Tessera panel: Brightness, Night, Screen and This screen. A `screen.settings` tile
  and Home Assistant's `esphome.<name>_open_settings` open it too (its `page` as on Tessera's screens: the tablet has
  its settings on one page, so any page opens it, and a negative page closes it and goes back to page 1).
- **This screen → Tablet settings** opens this app's own settings: name, grid size, orientation, the screen shape
  reported to Tessera, the encryption key, a log, and a way out to Android's settings.
- Tessera's alerts (`esphome.<name>_show_alert` and `_show_alert_choice`) and `_show_page` work.
  So does `esphome.screen_alert` when an alert is answered. `_show_page` takes a page's **id** as well as its number
  (Tessera 0.4.111): the sixteen characters of `page_list` in the screen's layout sensor, or the editor's **Id for
  automations**. An id stays with its page when you reorder or remove pages; an id that is no page of the tablet opens
  nothing. (An automation that gave a number keeps working.)
- **Home Assistant's logbook** says where something was changed from: *"operated on Kitchen tablet, page Living room,
  tile Lamp"* beside the change itself (Tessera 0.4.108). Repeats within five seconds, a slider's steps, give one line.
- **Emoji** in names and texts (a 🎂 in a birthday's title, a tile called "☕ Coffee") show as emoji on Android 4.4 and
  later. Since Tessera 0.4.111 the add-on sends a screen the icon that stands for an emoji it knows (about 200 of them)
  and leaves every other emoji out; the tablet turns each such icon back into an emoji. Before Android 4.4, which has no
  emoji, they are left out. Letters Tessera's screens don't carry (Greek, Chinese and the like) are left out by the
  add-on for every screen, the tablet included.

## Language

**Language** (the settings page, and its select in Home Assistant, so every tablet can be set from there) chooses the
language of the states on tiles and cards (On, Heat, Partly cloudy, Locked, a door's Open and Closed), a thermostat's
modes, fan and swing, the alarm's and the lock's keys, and the dates and day names: one of Tessera's languages (Deutsch,
English, English (UK), Español, Français, Magyar, Italiano, Nederlands, Polski, Português, Русский), or **Automatic**, the
tablet's own Android language. The words are Tessera's own translations, the ones its screens draw.

The tablet tells Tessera its language (the "Screen language" sensor), and the words Tessera sends come in it too: Home
Assistant's word for a sensor's or a select's state, a player's and a vacuum's states, durations, subtitles and alerts.
Choose the language set in Tessera (Settings, Language & region, which follows Home Assistant's): a tablet in another
language makes Tessera offer it a language update, as it does for its own screens. The rest of the app's own words
(the settings page, the card's buttons) stay English.

## Rolling text

A tile's name or second line too long for its tile **rolls by** (Tessera 0.4.111): it waits two seconds at its start,
then scrolls past slowly, round and round, and fades out at its ends instead of ending in "…".

- **Per tile:** Tessera's tile settings, under Second line, have a switch for the name and one for the second line.
- **Per tablet:** **Rolling text** (the settings page, under Screen, and its switch in Home Assistant) turns it off on
  this tablet, for every tile: the lines end in "…" again.
- It rolls only on the page itself: under a card, a popup, the settings or an alert the lines stand cut, and in standby
  or under a screensaver they stand still at their start.
- **What it costs:** only the rolling words are drawn again, about 25 times a second, on a layer of their own over the
  tiles; the page itself is not. A page whose names all fit costs nothing. On a slow tablet, if the page stutters while
  something rolls, switch Rolling text off there.
- **A card's top bar** (Tessera 0.4.117, since 0.30.0): a long name, and the state under it, stop before the keys at the
  right (close, and the effects, lamps or library key) and roll by there, as long as Rolling text is on.
- **A button's name** too long for its key rolls by too (Tessera 0.4.119, since 0.30.0).

## Icon toggles

Tile Screen's own setting **Icon toggles, tap opens controls** (on the settings page under Screen, or the switch of
that name on the screen's device in Home Assistant) changes how a tile takes a tap:

- **The round icon** does what a tap did: switches a light, switch or fan on and off, turns a TV or receiver on and off, plays or pauses a speaker (or turns
  it on), opens or closes a blind, starts or pauses a robot or a timer, plays a favourite.
- **Anywhere else on the tile** opens its card, with the sliders and keys, without a long press.

Scenes, scripts, buttons, page tiles and tiles with an action of their own work as before. Off is Tessera's way.

## Screen settings, standby and the screensaver

These are the same settings a Tessera ESP32 screen has, with the same entities on the screen's ESPHome
device. Change them in Tessera (open the screen, then **Settings**) or from Home Assistant:

- **Normal brightness**, and **Dark mode** (off gives Tessera's light look)
- **Auto standby** and **Standby after**: after that long without a touch the screen dims to **Standby
  brightness** and shows the screensaver Tessera's **Screensaver** card picks (the music that plays, a
  camera, photos, or the clock), or the dimmed tiles when none is picked. A touch wakes it, and that
  first touch does nothing else.
- **Night mode**, **Night starts**, **Night ends**, **Night brightness**: standby in the night hours dims
  to the night brightness instead. 0 turns the glass dark. As on a Tessera panel, night brightness is a standby level
  only: the lit screen keeps Brightness at night. With **Android brightness** on and the tablet charging, standby
  takes Android's level instead, so night brightness then applies only off the charger.
- **Back to page 1** and **Back to page 1 after**, and **Back to page 1 on standby**
- **Swipe between pages**, **Page buttons** (the Previous and Next bar), **Show home button**, **Rotation**
  (0° or 180°)
- **Loop pages** (on by default): after the last page comes the first, and before the first the last, by swipe and by
  the Previous and Next keys

The **Wake**, **Sleep** and **Motion** buttons are for automations. Wake lights a dimmed screen, and on a lit one
the standby time starts again from then. Sleep sends the screen to standby now, with its screensaver as every standby
has it, even with Auto standby off, and closes an alert that is up; it holds until a tap, Wake or an alert.
**Motion** wakes as Wake does, but after a standby by hand (Sleep, or the house icon held) it waits until a minute has
passed without motion, so someone walking away from the screen doesn't light it again; an automation on a motion
sensor should press Motion instead of Wake. The camera's motion (Screen camera) and Lift to wake follow the same rule.
An alert always wakes the screen.

The clock on the screensaver has Tessera's faces: Digital, **Glass**, **Classic** and **Bauhaus**, and since 0.29.0
the faces of Tessera 0.4.117's clock library over the whole glass: **Dots**, **Stack**, **Ring**, **Fan**, **Sun** (the
day's light from Home Assistant's sun along the edge), **Words** (a word clock, in Dutch on a Dutch tablet; since 0.30.0 its letters fill the glass or card and the corner dots
for the minutes past the five are gone, as in Tessera 0.4.119), **LCD**,
**Wandering hour**, **One dot** and **Pride**. The look (dark, light, or following Dark mode), the numbers on Glass, the
seconds hand and the **Minute hand** (off: the hour hand alone, and no seconds hand; a library face is then drawn for its
ten minutes) are chosen in Tessera's **Screensaver** card.

The faces stand still in the middle of the glass, as on Tessera since 0.4.117 (Bauhaus still changes one square every
minute and the whole picture every ten). **Shift the screensaver** (the settings page, under Standby, and its switch in
Home Assistant; off by default) moves the clock faces and the flip clock a millimetre along a slow circle every minute,
as before 0.29.0. The LCD screens of tablets don't burn in the way OLED screens can; some older LCD panels can keep a
faint ghost of a picture that stood for many hours, which goes away again. Turn it on if you see that.

### Android brightness

Turn on **Android brightness** (on the screen's settings page or its switch in Home Assistant) and the app leaves the
brightness to Android: its slider, or auto-brightness on a tablet with a light sensor (Display → Adaptive brightness).
Tessera's **Brightness** is then not used. Awake, the brightness is always Android's, also with **Use Android
screensaver** on (since 0.27.0; before, Tessera's Brightness went in while awake then); in standby it is Android's while
the tablet is on its charger (the screensaver dims itself in a dark room), and the standby brightness on battery. With
Use Android screensaver, standby is Android's own screensaver, which sets its brightness itself.

### Screen off in standby on battery

For a tablet you carry around: with **Screen off in standby on battery** on, standby off the charger is always a dark
screen with the backlight off, whatever the brightness settings say, and no screensaver is drawn. Put it on the charger
and standby shows the screensaver again; the change takes effect at once, also in standby. With Lift to wake, picking it
up still wakes it.

### Lift to wake

Turn on **Lift to wake** and picking the tablet up, tilting it or knocking it wakes it from standby, as a touch does. The
accelerometer is read only while the screen is in standby.

### Use Android screensaver

This switch is the app's own (Tessera's settings panel doesn't show it; find it on the device's page in Home
Assistant, under Configuration). Turn it on to let Android handle sleep instead of Tessera's standby:

- The app stops keeping the screen on, and Tessera's Auto standby no longer dims it. Android's **Screen
  timeout** and **Daydream / Screen saver** (Settings → Display) take over. Set the timeout, pick the
  screensaver (the Clock app's, say), and set **When to start** to *Either* or *While charging*.
- **Sleep** starts Android's screensaver right away. If it can't, the app tries again through root, and
  without a screensaver it turns the screen off.
- **Wake** and every alert turn the glass on, end Android's screensaver, and bring the tiles back.
- Normal brightness still sets the brightness while the screen is on, unless **Android brightness** is on, and Back
  to page 1 still works.
- The app keeps the tablet's processor and Wi-Fi awake, so Home Assistant can still reach it and wake it
  while Android has the screen off.

Turn the switch off to get Tessera's standby and screensaver back.

A new screen starts from Tessera's defaults (standby after 10 minutes at 20%, night 22:00 to 07:00 at
10%), except that Dark mode and Swipe between pages start on, as this app always had them.

## What works and what doesn't yet

**On Android 4.2–4.4** everything works, with three differences. Android only shares the next alarm from Android 5, so
the **Next alarm** sensor stays unknown. Before Android 4.4 the navigation bar can't be hidden for good: the app hides
the status bar and dims the navigation bar instead. And landscape and portrait turn with the tablet even when
Auto-rotate is off, since Android 4.2 has no setting to tell the app otherwise. Old tablets are slow too, so live
camera tiles may update less often.

Since 0.29.0 a tile's card has Tessera's capsule top bar (the icon, the name and its state, and round keys, in one rounded
bar), and a sensor's graph on a tile is a smooth trend over one light tone that fades in and out at its sides.

Drawn: lights (with their colour, white shade and effects page: effect, palette, preset, speed and the like, and their presets; a light group's lamps on a page of their own behind the lamps key), switches, fans, input booleans, scenes, scripts and buttons (with when they last ran: "Last 14:05", "Yesterday 9:15 PM", "Never run", and "Running…" while a script runs), automations (a tap switches one on or off and a hold runs its actions, the other way round when the tile is set to run them), covers
(open/stop/close, position, tilt), climate (−/+, the big two-row setpoint, the card's calmer setpoint since 0.29.0: large digits with round − and + beside
them and Target under them, the mode bar, and Fan and Swing on the card for a device that has them, by Home Assistant's own features; its line *Cool · 19° · Now 22.5°*, or the parts chosen under the tile's Second line: Mode, Action, Set to and Now; the power key only where the device can be switched off and on), humidifiers (their modes where Home Assistant says it has them; on every −/+ the number moves at once with each tap and one value goes to Home Assistant once the taps rest for 0.7 s, as Tessera does),
calendars (every view of the tile, the full screen with Up next, Day, Week and Month, Free or busy, and a room's sign with its booking keys), sensors with the meter display (ring, tape, bar), sensors and binary sensors (their card shows the history of the last hour, day or week, a line for numbers and a timeline for states), numbers and selects, media players (volume and mute, playback keys,
power and input in the card, the title, artist and album with the track's bar to drag to another moment, shuffle and repeat, its library behind the key at the top right), favourite tiles (a tap plays or pauses what the favourite holds), locks (a tap locks; a locked one unlocks on a second tap within five seconds, and the card's Unlock and Open door ask for theirs too, "Really open?"; a tile set to lock only never unlocks), robot vacuums (the keys the robot has on its tile, or on a tile two rows high Tessera 0.4.111's calmer tile: a line at the bottom with the robot, its battery, its state and its keys, no Dock key while it is docked, and over it the map, the rooms as round icons, the routines as a list, or the map with the rooms, with how far a run is on the seam between; "By area" beside a map opens the card on its rooms; its card with the map, cleaning by area, routines, and suction and mop, where the cleaning mode now is), template tiles, alarm panels, timers, people, the sun (its rise and set, and the sun's path on a wide tile), weather (the forecast on a wide tile: the days beside the weather now, or on a taller one the week with its temperature through the hours; with Display **Hourly forecast** the coming hours instead; the card with Daily and Hourly, starting on the hours for an hourly tile), the
clock tile (since 0.29.0 the faces of Tessera 0.4.117's clock library, which use the whole card: Rim, Round dial, Dots,
Stack, Corner, Ring, Fan, Sun, Words, LCD, Wandering hour, One dot and Pride; and the flip clock), button tiles (Tessera
0.4.117: a key in its own colour, soft or bold, pure white or black, or neutral, with its icon, name and second line in the
middle or to the left or the right, and a photo of its own; since 0.30.0 as flat as the cards round it, as Tessera 0.4.119
draws it: a thin line around it, a half-millimetre edge of its own colour that a finger pushes it into, no shadow, and
the name's **Text size** (Auto, S, M, L, and XL on a tablet of 7 inches or more); a tap and
a hold each run something in Home Assistant, go back, home, to standby, the settings or a page, and **Ask first** wants
a second tap within four seconds, its line saying "Tap again" meanwhile), the energy card (live power from Home Assistant's Energy settings, moving dots or calm lines), the energy history
(Tessera 0.4.114, since 0.29.0: a tap on the energy card opens it, a circle its own part of it: the house and the grid
Usage, the sun Solar, the battery Storage, a device what it took, Other and Untracked the devices. A day, a week, a month or
a year at a time with ‹ and › for the period before or after, the tabs the house has (Usage, Solar, Storage, Devices), a
finger on the bars for one hour or day, and on a tablet 160 mm wide or more a panel beside the graph with where the energy
came from and the devices that used it; a sensor that is a device in the Energy settings opens its own history too), Used
today and Solar today tiles (the day's number and today's hours; a tap opens the history), "go to page" tiles, camera tiles set to **Live picture** (streaming when set to Live), players set to **Album cover** (a cover tile at least 100 by 55 mm and two rows tall, as Tessera 0.4.113 draws it: the
cover bright, the speaker at the top left, the volume at the top right, the track large at the bottom left, the keys at the
bottom right and the track's bar along the foot),
people set to **Map**, a camera full size in its card, pastel tile colors, top bar items, multiple
pages, hidden detail pages, custom tap actions, alerts, the doorbell, the screensaver (with a player's play and volume keys over its cover), and Tessera's screen settings.

Plugins: the ones listed under **Plugins** below. A tile of any other plugin shows its icon, its name and "Plugin missing".

Other limits:

- Pictures need **Allow the device to perform Home Assistant actions**, since the screen asks for
  them with an event.
- The tablet reports firmware 0.58.0, the version whose features it draws. Tessera may offer a newer firmware
  update for the screen; ignore it, there is no ESP32 to flash, and Tessera stops at "no profile" anyway.
- The tablet reports itself to Tessera as one of five boards with every Tessera feature, one per screen shape, so the
  editor's preview fits and Tessera offers everything (plugins that need a speaker too). On its first start the app
  picks the shape nearest the tablet's screen and keeps it; **Tablet settings → Screen shape** changes it (the shape
  found is marked *this tablet's shape*):

  | Shape | Board | For |
  |---|---|---|
  | Square, 720 x 720 (1:1) | `wavesharep4` | square panels (480 x 480 or 720 x 720, such as the Sonoff NSPanel Pro) |
  | 1280 x 800 (16:10) | `jc8012p4a1` | 16:10 tablets, 1920 x 1200 too, and 4:3 ones |
  | 800 x 480 (5:3) | `jc4880p443` | 5:3 tablets |
  | 1024 x 600 (1.71) | `jc1060p470v2` | most 7-inch tablets, and anything wider than 16:9 (the Echo Show 5) |
  | 1280 x 720 (16:9) | `tab5` | 16:9 tablets |

  The shape only sets the editor's preview and what Tessera offers: the tablet draws at its own size, so the editor's
  text can look larger or smaller than on the tablet. Changing the shape doesn't change the grid. Tessera offers
  Screen camera only for the shapes whose board has a camera (all but the square one), and may offer plugins for
  hardware a tablet lacks; added, they show as not running. Voice assistant, Bluetooth proxy and Screen camera are ones
  Tile Screen carries, on a tablet with a microphone, Bluetooth LE or a camera (see **The voice assistant**, **The
  Bluetooth proxy** and **Screen camera**).
- A square screen has one grid whichever way it hangs, as Tessera's square boards, and starts at Tessera's 2×3.
- The grid defaults to 4×3 in landscape (3×4 in portrait). Choose it in Tessera's editor (the screen's Settings → Grid, from 1×1 to 8×8, and Landscape or Portrait), as for an ESP32 screen; the tablet takes it when you save. The tablet's own settings set the landscape grid too.
- **Deleting the screen from Home Assistant:** the tablet keeps its encryption key. To add it again,
  long-press the title, then **This screen → Tablet settings → Forget encryption key**. The settings also show the key, in case you
  add the screen by hand.

## Plugins

Tessera's plugins are code built into an ESP32 screen's firmware, so Tile Screen carries its own versions of the ones
below, each drawing what the plugin draws. Add a plugin to the tablet as to any screen: in Tessera's **Plugins** page,
choose the plugin and tick the tablet. Tessera builds nothing for a tablet (it has no firmware profile of it); it records
the plugin as on and reads from the tablet's hello that it runs it. Then place its tiles from the library's Plugins
group, or pick its face in the Screensaver card.

| Plugin | Version | What you get |
|---|---|---|
| Flip clock | 0.2.0 | A face of the screensaver's clock on flip cards, with the date and the outside temperature under them. Its options: **Size** (Small, Large or Whole screen), **Style** (Classic, Split-flap, whose halves turn over in two steps at each new minute, or Digits only), **Seconds** (a blinking dot) or **Seconds on a card** (a third card), **Under the clock** (date and temperature, date, or nothing) and **Dim at night** (only soft digits while the tablet's night hours hold). Pick it under Face in the Clock's drawer of the Screensaver card. |
| Tap sound | 0.2.1 | A soft tick for every tap, a softer one for each step of a dragged slider or a held key, on Android's system volume. Switch it off with **Tap sound** (the screen's settings page, or its switch in Home Assistant). Tessera offers it only to a screen whose board has a speaker, which every board the tablet reports has. |
| Waste collection | 1.0.7 | A tile with the next collection ("Paper", "Tomorrow"), a card with four weeks of collections (a tap on the tile, or a calendar tile whose tap is set to it), and a top bar item ("Tomorrow: Paper") with **Waste in top bar** and **Waste days ahead**. The top bar reads the calendar of the first Next collection tile of the layout. |
| Thermo dial | 0.4.0 | A climate tile with the target large, "Now" and the state's icon under it (amber while heating, blue while cooling), and - / mode / + keys; two cells wide and one high, - and + at the sides; one cell wide and two high, - and + at the bottom. A card with a dial to drag; the target goes to Home Assistant when you let go (the keys after 600 ms). The chart key at the card's top right shows the last 24 hours: the temperature and the target as stepped lines, and with the tile's option **Heating signal** (a switch, binary sensor or input boolean that is on while the heating runs) the hours it ran as shaded bands. The chart reads Home Assistant's history and logbook, which Tessera asks you to allow when you update the plugin. |
| AV wall panel controls | 0.1.2 | Five tiles of keys: transport, D-pad, volume or channel, a number pad and a selector grid. Each key runs the action typed for it in the editor, such as `remote.send_command command=UP`. Eject shows its icon. |
| Select buttons | 0.1.1 | A key for each option of an input select or a select, up to six, the current one lit; a tap chooses it (a ring until Home Assistant has it). Options: **Show name**, **Show labels**, **Tap twice to switch** (the first tap asks "Tap again"), and an icon for each key over, beside or instead of its words. |
| Creality | 0.1.1 | A Creality printer through Home Assistant's Creality integration: the tile's entity is its Print Status sensor. The state as a coloured dot with the percent, the file, a bar, the time left and when it is done, the nozzle, bed and chamber temperatures and the layer, each where it fits; a small tile the percent large. A tap opens a card with keys for pause or resume, stop (tap twice) and the light, each where its entity is chosen in the tile's options. |
| 3D Printer Monitor | 0.2.0 | Any printer whose integration has a status sensor (Bambu Lab, OctoPrint, Moonraker, PrusaLink): pick the status, progress, file, time left, layer and layers, bed, up to four tools and the chamber in the tile's options. The status and percent, a bar, the details, then each temperature over a bar from 0 to 300 °C. The plugin's camera card (a tap on its camera) is not in Tile Screen; put the camera on a tile of its own. |
| Custom card | 0.9.1 | A tile you put together yourself: the values of up to six sensors picked under **Value 1** to **Value 6** (their shared words head the card; **Traffic lights** turns the card yellow or red while CO2, humidity or a battery is off), or the parts a template sensor's `elements` attribute lists: `value`, `bar`, `text`, `row` (rows make a table), `ring`, and `image` (shown as its mark). Options: **Show the name**, **Values in their colour**, **Values in a row**. A tap opens the parts large on a card. |
| Bluetooth proxy | 0.2.0 | ESPHome's Bluetooth proxy on the tablet; see **The Bluetooth proxy**. Only on a tablet with Bluetooth LE (Android 4.3 and later). |
| Screen camera | 0.7.5 | The tablet's camera as a camera in Home Assistant, with **Light level** and **Motion**, and with its part **Video** live video with sound; see **Screen camera**. A viewer that went away without closing its connection (Home Assistant does that when it gives a stream up) no longer keeps one of the three places: its place comes free when nothing was heard from it for 75 seconds, or its connection took nothing for 15. Only on a tablet with a camera. |
| Voice assistant | 0.6.0 | Home Assistant's Assist on the tablet: the **Assistant** tile, its top bar item, the popup, the wake word heard on the tablet itself, and timers by voice. At rest the tile shows a microphone in a pale blue disc and how to ask; during a question the disc is blue while it listens and answers and amber while it thinks. While a timer runs, a ring empties around the time left with the timer's name and when it is done beside it, and other timers stand in rows on a larger tile (a badge counts them on a small one); a timer that went off turns the tile blue. Only on a tablet with a microphone; see **The voice assistant**. |

When Tessera's editor offers a plugin update for the tablet, accept it once the tablet runs the Tile Screen version that
carries it (the table above): the editor then reads the new version from the tablet's hello. Accepting an update the
app does not carry yet changes nothing on the tablet.

A plugin's tiles use the tablet's permission to perform Home Assistant actions, as every control does.

## Alarm panels and locks with a code

An alarm panel's card has a key for each mode the panel supports (Home, Away, Night, Vacation, Custom, and Disarm),
the current one lit in the state's colour. A mode that asks for a code opens a keypad, as in Home Assistant's own
dialog: only where the panel has a code format, and not when Home Assistant keeps a default code for it. The keypad's
keys are as large as the card allows, up to a phone keypad's size; **Delete** takes back the last digit and **OK**
sends the code. The code goes to Home Assistant as the action's `code` and is wiped from the screen at once; it is never
logged or kept. After three wrong codes the keypad locks for 30 seconds, then twice as long after each further one, up
to 15 minutes. A lock with a code gets the same keypad for Lock, Unlock and Open. A code counts as wrong when Home
Assistant refuses it or nothing changes within ten seconds; with Alarmo, which says why it did nothing, the keypad says
**Wrong code** at once, and when Alarmo will not arm because a door or window is open, it says **Open** with what is
open, and that never counts as a wrong code (Tessera 0.4.113).

When the alarm runs its entry delay (pending: the countdown after a door opens while armed) or goes off (triggered), the tablet wakes with the keypad open on red and
the time left, so you can disarm at once. No automation is needed. In Tessera's **Events → Alarm** tab you can:

- choose which screens open the keypad by themselves. A tablet that is left out stays quiet, but its tile still opens
  the card;
- have the code send itself after 4 to 8 digits, so there is no OK key and the keypad shows exactly that many dots.
  Choose this only when every code of that alarm has that many digits.

A tablet only opens the keypad for an alarm that is on one of its pages.

## Sound: the speaker, Talk and calls

**Media player.** The screen's device in Home Assistant has a **Media Player**, as a Tessera ESP32-P4 screen does. Send
it text to speech, a chime, a radio stream or a file (`media_player.play_media`, `tts.speak`, or an announcement) and the
tablet plays it with Android's own player. An announcement pauses the music, which carries on after it. Its volume is the
tablet's media volume, so the tablet's own keys and Home Assistant's slider move the same thing.

**Talk to the doorbell.** When Home Assistant offers two-way audio for the doorbell's camera (Settings, Labs, Two-way
audio, 2026.11 and later) and the tablet has a microphone, the doorbell's view has a **Talk** key. A tap turns it on and a
tap turns it off. It turns blue while it connects and says **Talking** with the level of your voice; it stops when the
view closes or after a minute without a voice. Some doorbells play the voice a few seconds late; that delay is the
camera's.

**Calls between screens.** A **Call** tile (from the library's built-in tiles) opens the list of screens that take calls,
tablets and ESP32-P4 screens alike, or calls one chosen screen at once. A call coming in rings, wakes the screen and shows
who calls, with Answer and Decline. In a call:

- **Mute** turns your microphone off and on, and **Hang up** ends the call.
- Two small keys at the top right are voice switching (one person speaks at a time, so the voice doesn't echo back) and
  echo cancelling. Either one changes it for both screens.
- **Video calls.** When both screens have a camera with video (Tessera's Screen camera plugin with its part Video; on a
  tablet, see **Screen camera**), the call has pictures both ways: the other's beside the keys, and this tablet's
  camera to the other screen (the add-on reads it from the tablet's video, as it reads a Tessera screen's). The cameras
  start while it rings, so the picture is there at the answer, and the green dot shows meanwhile. **Camera** turns
  this tablet's camera off and on for the other side; when the other side turns theirs off, its name shows with
  *camera off*. The list of screens offers video where both ends can, sound only elsewhere.

The screen's switches **Call ringtone** (off: a call lights the screen up without a sound), **Call voice switching** and
**Do not disturb** (calls to it are refused, and the list says so) are on its settings page and in Home Assistant. Home
Assistant gets the add-on's events `esp_screens_call_started`, `_answered`, `_missed` and `_ended`.

The microphone is open only while Talk or a call is on, a question to the voice assistant listens, the wake word is
on (see **The voice assistant**), or someone watches the camera's video with its sound. For Talk and calls, Android's own echo canceller and noise suppressor are used where
the tablet has them, and the tablet tells Tessera whether it has a microphone and an echo canceller. A call or Talk takes
the microphone from the wake word and gives it back when it ends.

## The sounds you choose

Tessera's **Events** page (add-on 0.4.100 and later) chooses the sounds a screen with a speaker plays, and the tablets
play them too:

- **Calls**: the ringtone, played back to back while a call rings, on Android's ring volume. **Call ringtone** off on the
  tablet still rings silently.
- **Doorbell**: the chime, once per ring, on the notification volume.
- **Alerts**: a sound when an alert comes up, on the notification volume. Alerts stay silent until you choose one.

Each can be one of Tessera's six sounds, one you cut in its audio editor, or **No sound**, for every screen or per screen,
and the **Test** key there plays it on the tablet. The **Volume** slider sets how loud the sound is in the file itself;
Tessera starts the ringtone and the alert's sound at -20 dB because its own small speakers distort above that. A tablet's
speaker usually doesn't, so if a ringtone is too quiet on the tablets, raise its Volume in Tessera (or the tablet's ring
volume).

The tablet downloads a sound the first time it is named and keeps it, so it plays at once after that, also after a
restart. If a sound isn't there within 1.5 seconds, a ring and a chime play the tablet's own sound instead, and an alert
shows without one, as on a Tessera screen.

## The voice assistant

On a tablet with a microphone, Home Assistant's **Assist** works as Tessera's **Voice assistant** plugin does on an
ESP32-P4 screen: by a tap, or by a wake word the tablet hears itself. Add the plugin to the tablet on Tessera's
**Plugins** page (it records it, nothing is built), then place its **Assistant** tile and, if you like, its item in the
top bar.

- **Ask** by saying the wake phrase (with **Wake word** on), with a tap on the tile, or with **Ask the assistant** on the
  settings page. The tablet listens until Home Assistant hears the end of what you said, then thinks and answers on the
  tablet's speaker. A tap while it runs stops it, the answer that plays included.
- **A popup** comes over the screen while it listens, thinks and answers, with what it heard and the answer word by word
  as it is spoken. It stays 30 seconds after the answer; a tap beside it or its close key closes it sooner.
- **Settings**, on the settings page (under Screen) and in Home Assistant: **Wake word**, **Wake phrase**, **Wake
  sound** (a short sound when it starts to listen), **Thinking sound** (a soft sound while Home Assistant works out the
  answer), **Show popup**, **Interrupt by voice** and **Wake word sensitivity** (below).
- In Home Assistant the tablet is a voice assistant device. Choose its **Assist pipeline** on its device page; speech
  to text, the conversation and text to speech are whatever that pipeline uses. When Home Assistant asks something
  back, the tablet listens again. `assist_satellite.announce` plays on it too, and `assist_satellite.start_conversation`
  says its message and then listens for your answer.

A tablet without a working microphone doesn't offer the assistant.

### Timers

Say *"set a timer for 10 minutes"* or *"set an 8 minute timer called pasta"* (a name goes after the time; Home
Assistant doesn't take *"set a pasta timer for 8 minutes"*): Home Assistant sets timers on the tablet
that heard you, as on Home Assistant Voice. (Before 0.26.0 the tablet didn't claim timers, and Home Assistant answered
that it can't set one there; a Tessera screen still does.) Ask *"how much time is left"*, pause, add time or cancel by
voice too.

- **Where it shows:** a timer has no entity in Home Assistant, so there is no tile to place for it. While one counts,
  the **Assistant** tile and its top bar item show the countdown (the nearest timer; *+1* for each other), and the
  popup lists up to three while it is open.
- **When it finishes:** the screen wakes, a card says *Pasta timer is done* over everything, and a chime rings again
  every few seconds on Android's **alarm** volume (so it sounds with the media volume down) until you tap the card or
  its **Stop**, say **"stop"**, or say the wake phrase (with Wake word on). After 15 minutes it stops by itself.
- Timers live in Home Assistant and on the tablet together: a tablet that restarts while one counts loses the
  countdown, but still rings when Home Assistant says it finished.

### Interrupt by voice

As on Home Assistant Voice: with **Interrupt by voice** on,

- **the wake phrase stops** whatever the assistant is doing: listening, thinking, an answer as it is spoken, or an
  announcement. It doesn't start a new question; say it again for that.
- **"stop" stops an answer or an announcement** once it has played a second. It isn't heard while the assistant
  thinks (the wake phrase is for that), only while something plays.
- A **ringing timer** stops by "stop" or the wake phrase whether Interrupt by voice is on or not: its chime is no
  speech, so it can't stop itself.

Both need **Wake word** on, as they are heard by the same recording.

**Its default comes from the tablet.** A tablet hears its own answer from its own speaker; one that has no echo
cancelling could hear a "stop" in its answer and cut itself off. So the first time the wake word listens, the tablet
tries Android's echo canceller on its recording: where it takes, Interrupt by voice starts **on** and the canceller
runs while something plays; where it doesn't, it starts **off**. The log says which (*voice: echo canceller attached* /
*not available*, *voice: Interrupt by voice starts on*). Either way you can switch it.

- **An answer that says "stop" itself** never listens for "stop": the tablet knows the words before they play. The wake
  phrase still interrupts it.
- On a tablet where answers cut themselves off, or where the wake phrase over an answer is hardly ever heard, switch it
  off; a tap still stops.

### Wake word sensitivity

**Slightly sensitive** (the default) uses each wake word model's own setting, as before. **Moderately** and **Very
sensitive** hear the phrase more readily, from further away or said more softly, at the price of more false wakes.
Hey Jarvis's and Hey Mycroft's levels are Home Assistant Voice's for the same models; Okay Nabu's are the app's own, as
Home Assistant Voice carries a newer Okay Nabu model than Tessera does.

### The wake word

Turn on **Wake word** and the tablet listens for its **Wake phrase**: **Okay Nabu**, **Hey Jarvis** or **Hey Mycroft**,
the three Tessera's plugin carries. The tile then says *Say "Okay Nabu"*.

Home Assistant also shows its own **Wake word** and **Wake word 2** choices on the voice assistant device, as for any
ESPHome voice device (a Tessera screen has them too). Choosing a phrase in Home Assistant's **Wake word** changes **Wake
phrase** on the tablet, but not the other way round: the ESPHome protocol has no message to tell Home Assistant, so after
you change Wake phrase, Home Assistant's Wake word shows the old phrase until it reconnects. The tablet listens for one
phrase at a time, so leave **Wake word 2** on *No wake word*.

- **It is heard on the tablet.** The tablet runs ESPHome's microWakeWord models itself, the same models and the same
  rules an ESP32 screen uses, so it hears the phrase as well as one does. Nothing leaves the tablet until it hears the
  phrase; then what you say goes to Home Assistant, as after a tap. A second model listens for a voice, so a sound
  that only resembles the phrase is left alone.
- **It is off at first.** Tessera's plugin starts with it on; here you switch it on per tablet, so an update never
  leaves every tablet listening.
- **When it listens:** while Wake word is on, Home Assistant is connected, and the tiles are on the glass, also dimmed
  in Tessera's standby, under its screensaver, or under Android's screensaver (**Use Android screensaver**). A phrase
  heard under Android's screensaver ends it, on a rooted tablet (Android lets only a key press end its screensaver;
  without root the question still runs, with the screensaver up). It rests while another app is in front, while
  Android has turned the screen off, and while a call or the doorbell's Talk has the microphone.
- **How much it costs:** about 150 KB in the app and a little processor time, all the time it listens. The log says how
  much once, a minute after it starts listening (*wake: hearing takes 2.0% of one core*). On a slow old tablet, if that
  is too much, leave Wake word off there; a tap still asks.
- **The log** (Tablet settings → Log) shows *wake: listening for "Okay Nabu"*, each phrase it heard with how sure it was,
  and why it rests.

### The Microphone switch

On a tablet with a microphone, **Microphone** (on the settings page and in Home Assistant, on to start, as on Tessera's
screens with audio) turns all listening off: the wake word rests, and a question, Talk, a call and the camera's video
hear silence until it is on again. The tablet keeps the setting through a restart.

### Sharing the microphone

**Android before version 10 lets only one recording use the microphone at a time.** While the wake word listens, the
tablet holds the microphone the whole time, so on Android 9 and older:

- **other apps can't record**: another voice assistant (the Home Assistant app's Assist, Google's), a voice recorder, a
  video call app. They fail to start or record silence;
- **the wake word gives way inside Tile Screen**: calls and the doorbell's Talk take the microphone from it and give it
  back when they end, and a question uses the wake word's own recording;
- **the camera's video shares it**: while someone watches the video (Screen camera), its sound comes from the wake
  word's recording when that runs. When it doesn't (Wake word off), the video records itself and the wake word waits
  until nobody watches; a question you start by tap uses the video's recording. Calls and Talk take the microphone
  from the video too, and its sound has a gap until they end;
- **another app in front gets it**: the wake word rests whenever another app is in front, so an app you open on the
  tablet can record. It listens again when the tiles come back. Android's screensaver doesn't count: the wake word
  listens on under it.
- **a desk phone's calls come first**: on a Grandstream desk phone (GXV3275 and its kin) the wake word lets go of the
  microphone the moment the receiver is lifted, and while the phone's handset, speaker or headset is in use, and
  listens again when the phone is done (the log: *phone: in use …* / *phone: done …*). Letting go a moment later, as
  for another app in front, put a handset call on the phone's speaker microphone.

On Android 10 and later two apps can record at once and Android gives the sound to the one in front: while the tiles
are on the glass, an app recording in the background gets silence.

If you use another voice assistant on the same tablet, or an app that records in the background, leave **Wake word**
off on that tablet. Tapping the Assistant tile still works.

## The Bluetooth proxy

On a tablet with Bluetooth LE (Android 4.3 and later), Tile Screen is an ESPHome **Bluetooth proxy**, as Tessera's
**Bluetooth proxy** plugin makes an ESP32-P4 screen one. Home Assistant hears Bluetooth devices near the tablet
(thermometers, plant sensors, tags for presence with Bermuda) and can connect to up to three at a time through it (a
lock, a light), with pairing.

- **Turn it on** with **Bluetooth proxy** on the settings page (under Screen) or its switch in Home Assistant. It is off
  until you do, unlike Tessera's plugin. The tablet then drops its connection to Home Assistant for a second, so Home
  Assistant connects again and sees the proxy; it appears in Home Assistant's Bluetooth settings like any ESPHome proxy.
  Add the plugin to the tablet on Tessera's **Plugins** page too if you like (it records it, nothing is built).
- **Bluetooth status** (the settings page, and a diagnostic sensor in Home Assistant) says *Listening*, *Off*,
  *Starting*, *Waiting for Home Assistant*, or what stops it: *Bluetooth is off*, *Location is off*, *Location isn't allowed for Tile Screen* (allow it under the app's permissions in Android's settings, then restart the app).
- **Bluetooth** comes on by itself when you turn the proxy on.
- **Location must be on** (Android 6 and later). Android hears no Bluetooth devices while Location is off, whatever the
  app's permissions; that is Android's rule. On a rooted tablet the app turns Location on itself, in battery saving mode
  (no GPS). Without root, turn it on in Android's settings.
- **It listens while the screen is on**, also dimmed in standby. Android 8.1 and later stop a Bluetooth scan without
  filters while the screen is off, so with **Use Android screensaver** the proxy may hear nothing while Android has the
  screen off.
- **Differences from an ESP32 proxy:** Android always scans actively, so Home Assistant's passive mode isn't available.
  Before Android 14 Android doesn't say whether a device's address is public or random; the tablet connects by address
  either way.
- **Connections** depend on the tablet's Bluetooth. Advertisements work on almost any tablet; connecting to devices
  is less dependable on old Android versions, which may fail now and then with error 133 (Android's catch-all GATT
  error). The log (Tablet settings → Log) shows each connection with *bluetooth:* lines.
- **Bluetooth scan** (the settings page and Home Assistant) sets how much of the time it listens: **Balanced** (a
  quarter of the time, the default), **Fast** (all the time: devices are heard more often, which suits presence with
  Bermuda, at the cost of Wi-Fi and some processor) or **Low power** (a tenth). Android 4.3 and 4.4 have one speed only.
- **Wi-Fi:** many tablets use one chip for Wi-Fi and Bluetooth. If camera streams stutter, choose Low power or turn the
  proxy off on that tablet.

## Screen camera

On a tablet with a camera, Tile Screen is a camera of its own device in Home Assistant, as Tessera's **Screen camera**
plugin makes an ESP32-P4 screen one: a picture on a dashboard (a Picture entity or Picture glance card), a stream when
you open it, and anything Home Assistant does with a camera (a snapshot in an automation, a recording).

- **Set up:** in Tessera's **Plugins** page choose **Screen camera** and tick the tablet. Nothing is built; the camera
  is there as **Camera** on the tablet's device in Home Assistant whether or not you add the plugin. For live video,
  keep the plugin's part **Video** ticked (see **Video** below).
- **Which camera:** the front one, looking into the room. On a tablet with a camera on each side, **Camera side** (the
  settings page and Home Assistant; Tile Screen's own, not Tessera's) chooses the back one instead.
- **It stands upright by itself**, however the tablet hangs; on a tablet mounted the other way round, switch on
  **Camera upside down**. The picture isn't mirrored: Home Assistant sees the room as a camera on the wall would.
- **Camera field of view:** **Full** (to start) is everything the camera sees; **Sharp** is the middle of it, half as
  wide and high, at the camera's own resolution, so a face across the room shows more detail.
- **The camera runs only while it's used:** while Home Assistant asks for pictures (a dashboard asks every ten seconds;
  the camera stays on twelve seconds after a picture, so it doesn't start and stop between them) and while **Light
  level and motion** is on. Pictures come from the camera's preview, at up to 1280 x 720 and five a second: no shutter
  sound, and nothing is kept on the tablet.
- **The dot:** a small green dot in the top right corner, over everything, shows while the camera is in use: solid while
  Home Assistant watches, a ring while the camera only senses. No setting hides it. (Android 12 and later show their
  own green dot in the corner too.)
- **Your own camera on a tile:** a camera tile of the tablet's own **Video** camera, set to Live, shows the camera
  straight from the tablet (Tessera's own camera tiles): no stream through the add-on, five pictures a second, the
  dot solid while it shows. A mirror by the door, or a check that the camera sees what it should.
- **Light level and motion** (off to start; **Camera light level and motion** on the settings page or in Home
  Assistant; off, Light level reads unknown and Motion off): **Motion** turns on when part of the picture changes and stays on for **Camera motion timeout** after
  the last movement (10 seconds to start, 5 seconds to 10 minutes). A light switched on or off isn't motion: motion
  isn't judged for three seconds after it. **Light level** updates every ten seconds, and at once when a light goes on
  or off. On a tablet with a light sensor it is that sensor's reading in real lux (the log's first *camera:* line says
  which the tablet uses). On
  one without, it's worked out from the picture's brightness, a rough guess: the camera's automatic exposure evens much
  of the room's light out, so it tells dark from light but little between. Pick automation thresholds by watching what
  it reads in your room. No picture leaves the tablet for these, only the two values.
- **Camera motion wakes the screen** (off to start): someone moving in front of the tablet wakes it from standby and
  keeps it awake, as a touch does. It turns Light level and motion on with it; turning that off turns this off too, as
  in Tessera. With **Use Android screensaver** it wakes a tablet whose screen is off or under Android's screensaver,
  and never pulls the app in front of another one.
- **Privacy:** pictures go only to Home Assistant, and only while it asks. Everyone who can open the tablet's device
  or a dashboard with its camera can see through it. To stop that for a while, disable the Camera entity in Home
  Assistant; to stop it for good, turn the app's Camera permission off in Android's settings (Android 6 and later).
- **Video:** with the plugin's part **Video** (on when you add the plugin; the plugin's details on the tablet's Plugins
  tab in Tessera), the tablet is live video with sound in Home Assistant, as Tessera's screens are. Once for your whole
  home, open **Settings, Video in Home Assistant** in Tessera, press **Install in Home Assistant**, then **Restart Home
  Assistant**. Tessera then adds a camera **Video** to the tablet's device by itself, and nobody types a password: both
  sides work it out from the tablet's encryption key. It plays in Home Assistant's browser page and app like any camera
  (through go2rtc, as WebRTC), and gives stills too.
  - What travels: H.264 from the tablet's own video encoder at 15 frames a second, a key frame every second, about a
    megabit a second at 1280 x 720; RTSP on port 8554. **Camera field of view** and **Camera upside down** apply to it
    too, and a tablet standing up gives an upright video.
  - The sound is the microphone as G.711 (telephone quality, 8 kHz), not Tessera's Opus, which Android can make only
    from version 10. go2rtc passes it to the browser as it is. Home Assistant's own stream (its HLS fallback and
    recordings) leaves this sound out; the live view through go2rtc has it.
  - The camera, its encoder and the microphone run only while someone watches (and the dot is solid then); see
    **Sharing the microphone** for how the video shares the microphone with the wake word.
  - Unlike a Tessera screen, the tablet keeps its **Camera** beside **Video**: Tile Screen can't tell whether the part
    is ticked. Use either.
  - The video needs the tablet's encryption key, which Home Assistant sets when you add the tablet: without one it
    serves nothing.
  - A tablet whose video encoder can't take the camera's frames (some older or cut-down systems) refuses the video at
    once (RTSP 503) rather than start the camera for nothing, so the dot rests; pictures, light level and motion still
    work. The log says so once, with the encoders the tablet has and the colour formats each takes (*video: no H.264
    encoder takes the camera's frames; encoders and their colour formats: …*), worth sending with a report.
  - The log names each viewer's address (*video: a viewer at 192.168.1.20 plays*, or *refused a viewer at …*). A dot
    that stays solid means something keeps watching the video: a dashboard left open on a camera card, Home
    Assistant's **Preload stream** for that camera (on its settings page), a recorder such as Frigate, or go2rtc's own
    stream list, or the Tessera add-on itself, which reads a screen's video during a video call. Each reconnects
    whenever it drops.
  - Encoding takes a fair share of an old tablet's processor. The log says once a minute how it keeps up (*video:* …
    fps).
- **Another app with the camera:** Android lets one app use a camera at a time. If another app has it, the log says
  *camera: couldn't start* and the tablet tries again every ten seconds.

## Live cameras

A camera tile streams when its **Refresh** is set to **Live** in Tessera's editor (a refresh of 5 s or more keeps a still
that comes again at that pace). A tablet streams **2** camera tiles at once by default; the others on the page show a
still every 15 seconds. Change it under **Tablet settings → Live camera tiles at once** (0 to 8). The add-on allows eight
streams across all screens together, and only cameras on the glass count: a camera on another page streams nothing.
A camera opened full screen (a tap on its tile) streams too, at up to eight pictures a second.

The pictures come as JPEG, about a tenth of the bytes they took before.

## The doorbell

Tessera's **Events** page has a wizard for a doorbell automation (it fires `esp_screens_doorbell` with the doorbell's
camera). When it rings, the tablet wakes, comes to the front (from the widget page or another app too), plays a two-note
chime on the notification volume and opens the camera live, full screen:

- the first touch **answers** the ring, and Tessera closes it on the other screens; the ✕ closes it;
- nobody touched it: it closes after the automation's timeout, and the top bar keeps the **missed ring** (the doorbell
  icon and "2 min ago" in orange) until someone taps it, which opens the camera again;
- with a lock or a door action in the automation, a **Door** key stands beside the picture: tap once ("Tap again to
  open"), then again within five seconds. It shows the lock's state, and "Unlocking" until the lock answers.

The view has the keys this ring and this tablet can use, as on a P4 screen: **Door** (above), **Talk** with Home
Assistant's two-way audio (see **Sound: the speaker, Talk and calls**), and **Sound**:

- **Sound** plays the doorbell camera's own sound on the tablet's speaker, at the media volume. It is on when the view
  opens, unless the automation says `sound: false` (Tessera's wizard asks); a tap turns it off and on.
- The picture and the sound come in one stream, the one Tessera makes for the tablet as the ring comes, so the view
  opens live at once.
- While you talk (Talk on and your voice heard), the doorbell's sound waits, so it doesn't echo back to the door.
- The sound comes only when the camera's stream in Home Assistant has it. Without a stream from Tessera (no address for
  it on the tablet's network), the view shows the camera's pictures as before, with no Sound key.

## Light presets

Choose **Presets** (or **Brightness slider and presets** on a tile two rows high) under the light's controls in Tessera's
editor. The tile shows up to four round keys, each a white shade or a colour with a brightness, a brightness alone, or
an effect (its first two letters). The one the light shows now has a ring; one tapped shows a spinner until Home
Assistant reports it. The light's card has them too, in a row, or in a column at its right on a wide screen.

## Template tiles

Add **Template** from the screen's own cards in Tessera's library and write Home Assistant templates with a little
markup (`#` headings, `-` bullets, `**bold**`, `:good[...]`, `:alert[...]`, `:accent[...]`, tables). Home Assistant fills it
in and the tile follows every change. A template that comes out empty hides the tile. A tap on it does nothing.

## Calendar events

A tap on an event in a calendar's full screen opens its sheet at once, and the tablet asks for the whole title, place and
notes, which follow a moment later. (Tessera now sends events short, so a busy week fits.)

## Robot vacuums

A vacuum tile shows the keys the robot has: Play or Pause, Stop and Dock. A tap opens its card, as on a Tessera screen:

- its state and battery, and its **map** when the robot's integration has one (Roborock, Ecovacs, Neato, Tuya and
  others), redrawn by Tessera in the screen's colours; while it cleans, the room, how far it is and the area done;
- **Clean** (or Pause, Resume, Stop) and **Dock**, and **Locate**;
- **By area**: tap rooms in the order you want them cleaned, then **Clean (2)** cleans just those. This uses Home
  Assistant's *clean by area* (2026.3 or later) and needs the robot's segments linked to your areas once: in Home
  Assistant open the vacuum's entity settings and choose **Map vacuum segments to areas**;
- **Suction & mop** (the fan key at the top): the cleaning mode, the suction and the water, where the robot has them;
- **Routines**: the robot's own (Roborock's from its app, an Ecovacs station's actions), one tap each.

What the card has no room for gets a key that opens its own page; the round key at the top left goes back.

On a tile two rows high (2×2 or larger), choose **Map**, **Rooms to pick**, **Routines** or **Map and rooms** under the
tile's controls in Tessera's editor. The tile then shows the robot's state and battery at the top, that view in a frame,
and the cleaning mode and its keys at the bottom. Tap rooms in the order you want them, then the play key, which shows
how many it will clean. "+N" opens the card for the rest; a tap anywhere else opens the card too.

## The widget page, Android's apps and its launcher

Turn on **Widget page** in the tablet's settings (long-press the title, **This screen → Tablet settings**). A swipe right
from page 1 (with **Swipe between pages** on) then opens a page of Android widgets on the same grid as the tiles:

- **+ Widget** adds one from the apps on the tablet, such as the Clock app's. The first time, Android asks to let Tile
  Screen add widgets; on a rooted tablet the app grants itself that once instead. A widget with a setup screen shows it.
- **Long-press** a widget to make it wider, narrower, taller or shorter, move it first, or remove it.
- **Apps** opens any app; **Launcher** opens Android's own home screen (Trebuchet, say). Home comes back to Tile Screen.
- **Tiles**, a swipe left, or Back return to the tiles. **Back to page 1** returns from the widget page too.

Tile Screen stays the tablet's home app, so Home Assistant keeps control. The screen's **Showing** select says what is
on the glass (Tiles, Widgets or Android, for any other app) and switches it; `show_page` brings the tiles back. When
another app or an alarm comes to the front, the backlight goes back to Android's brightness, so an alarm at night
brightness 0 doesn't ring on a dark screen.

## The battery

A tablet with a battery has three diagnostic sensors on its device in Home Assistant, as the Home Assistant app has:
**Battery level** (%), **Battery state** (charging, discharging, full, not_charging) and **Charger type** (ac, usb,
wireless, none). Tessera also learns that the tablet has a battery, so its top bar offers the battery item.

## Sending alerts from Home Assistant

The tablet's `show_alert` and `show_alert_choice` actions are ESPHome actions, and Home Assistant makes every field of
an ESPHome action required, as on a Tessera screen: fill in each one (an empty text, `timeout: 0`, `flash: false`).
Easier is Tessera's own event, which needs only a title and finds the screens by name:

```yaml
- event: esp_screens_show_alert
  event_data:
    title: Laundry is done
    screen: portable-tablet
```

`screen_message` is the channel Tessera's add-on talks to the screen through, not an action to call yourself.

## The next alarm

The screen's device in Home Assistant has a **Next alarm** sensor, a timestamp like the Home Assistant app's
`next_alarm`, from the tablet's alarm clock (any alarm app that sets Android's alarm clock), and a **Next alarm app**
diagnostic with the app that set it. With no alarm set, it is unknown. Android only shares the next alarm from
Android 5 on, so on Android 4 it stays unknown.

## Back up and restore

**This screen → Tablet settings → Back up or restore settings** saves everything the tablet keeps of its own to a file,
and puts such a file back:

- **Export** asks where to save it (Android's file picker: the tablet, an SD card, Google Drive). Android 4.2 and 4.3
  have no picker; there it goes to the Download folder as `tilescreen-<name>.json`.
- The file holds the tablet's own settings (name, grid, screen shape, live camera tiles, the widget page, open at
  boot), its **encryption key** and MAC, and the screen's Tessera settings (brightness, standby, night, Back to page 1,
  the assistant's, the Bluetooth proxy's). Not the layout: Tessera sends that again by itself.
- **Import** reads such a file, says which screen it came from and when, and after you confirm replaces this tablet's
  settings with it and starts the screen again. With the key and MAC back, Home Assistant knows it as the same screen,
  so a reinstalled tablet comes back without being added again.
- The file has the encryption key in it: keep it as you would a password. Imported on another tablet, that tablet
  becomes the same screen in Home Assistant; don't run both at once.

## If something goes wrong

Long-press the title, then **This screen → Tablet settings → Log**: it shows connections, layouts received, refusals and
discovery. Over adb, `adb logcat -s tilescreen` shows the same.

## Building it yourself

The app uses only the Android framework. `build.sh` builds `build/TileScreen.apk` with the AOSP
tools that Ubuntu packages:
`apt install aapt apksigner zipalign android-sdk-platform-23 dalvik-exchange openjdk-17-jdk`.

The protocol code (`src/app/tilescreen/core`) is plain Java. `test/` holds harnesses that run it
on a desktop JVM against the real clients:
- `test/drive.py` speaks to it with `aioesphomeapi`, the library Home Assistant uses, and with
  the Tessera add-on's own `page_delivery.Sender`.
- `test/encryption.py` runs Home Assistant's key provisioning against it; `test/CryptoTest.java` checks
  X25519 and ChaCha20-Poly1305 against RFC 7748 and RFC 8439.
- `test/faces.py` renders each clock face from the add-on's own saver messages; `test/android_saver.py`
  drives the Use Android screensaver switch.
- `test/settings.py` checks the settings entities against Tessera's own tables and drives standby,
  night, Sleep and Wake.
- `test/pictures.py` answers its picture requests through the add-on's own validators and sender.
- `test/render.py` with `RenderMain` runs the real tile renderer on Java2D stand-ins for Android's
  drawing classes. It renders frames and replays touches.
- `test/alarm_test.py`, `test/call_test.py` and `test/assist_test.py` drive the alarm keypad, calls between screens and
  the voice assistant with the add-on's code and `aioesphomeapi`.
- `test/doorbell_sound_test.py` rings with a stream of pictures and sound and drives the Sound key.
- `test/emoji_table.py` writes core/Emoji.java's table from the add-on's own emoji list.
- `test/voice_extras.py` (with `VOICE=1 PLAYER=<seconds>`) sends timer events and announcements, one that starts a
  conversation, and replays "stop" and the wake phrase (`heard stop`, `heard wake`); `WakeMain stop` runs recordings
  through the stop word.
- `test/weather.py` (forecast tiles, the week and the card's Daily and Hourly), `test/runs.py` (a lock's second tap,
  automations, last-run lines), `test/media_card.py` (title, seek bar, shuffle and repeat), `test/lamps.py` (a light
  group's lamps, a climate card's Fan and Swing), `test/sun.py` (the sun path) and `test/thermo_tiles.py` (the dial's
  tile shapes) send the add-on's own messages and extras, built with its own code.
- `test/RtspMain.java` serves an H.264 file and a tone through the video's server, for `ffmpeg` and `go2rtc` (as Home
  Assistant plays it) to play: both tracks, the password, a still.
- `test/camera_test.py` drives Screen camera as Home Assistant does (the entities, a picture, a stream, the settings),
  against a stand-in camera in `RenderMain`; `test/SensingMain.java` runs motion and light level on made-up frames.
- `test/ble_test.py` drives the Bluetooth proxy as Home Assistant does (`aioesphomeapi`'s Bluetooth calls), against a
  stand-in radio in `RenderMain`.
- `test/wake_test.py` drives the wake word end to end (Home Assistant's wake word choice, Wake word and Wake phrase, a
  question the phrase starts). `test/WakeMain.java` checks the wake word's sums against the originals: the audio front
  end against TensorFlow Lite Micro's C code, every value, and the models against TensorFlow Lite Micro's own
  interpreter, every output. `test/wake_tables.py` makes `core/MicroTables.java` from the C code's tables.

## Credits and license

The Tessera receiver (`core/Tessera.java`) is a port of `pkg/tessera` from libcountertop
(github.com/ygelfand/libcountertop) by ygelfand, the author of EchoLocal and LANovo. It follows
the screen protocol of Tessera by MaxGramser. Both are AGPL-3.0, and so is this app (see
`LICENSE`). Icons are Material Design Icons by Pictogrammers, under the Pictogrammers Free
License (see `assets/MDI-LICENSE`). The plugins under **Plugins** are redrawn in Java from their authors' MIT-licensed code
(Screen camera's from its GPL-3.0 code); `NOTICE` names each one and its author.
