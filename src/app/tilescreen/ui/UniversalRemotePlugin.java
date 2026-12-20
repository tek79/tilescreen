package app.tilescreen.ui;

import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import app.tilescreen.core.Json;

/**
 * Universal Remote plugin: 3-row Android TV + Kodi layout styled after Home Assistant's
 * universal-remote-card with borderless large icons, deep-dark clean touchpad,
 * muted blooming press ripples, continuous-repeat swipe, and configurable hold actions.
 */
final class UniversalRemotePlugin extends PluginKit.Plugin {
    UniversalRemotePlugin() { super("universal_remote", "0.2.0"); }

    @Override
    String[] tiles() { return new String[]{"remote"}; }

    private static final int PAD_DARK = 0xFF101114;

    private static final class PadState {
        boolean active;
        boolean moved;
        boolean holdFired;
        float anchorX, anchorY;
        long startMs;
        long releaseMs;
        long holdDurationMs;
        long lastStepMs;
        String repeatKey;
        Runnable holdTimer;
        Runnable repeatTimer;
    }

    private static final class BloomState {
        long pressMs;
        long releaseMs;
        boolean holding;
        float cx, cy;
        float maxRad;
        long durationMs;
        boolean cancelled;
        boolean fired;
        Runnable timer;
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Lit keys: blue on success, red on failure. */
    private final Map<String, long[]> flashes = new HashMap<String, long[]>();
    /** Active blooming and hold states per key. */
    private final Map<String, BloomState> blooms = new HashMap<String, BloomState>();
    /** Active touchpad drag state per tile index. */
    private final Map<Integer, PadState> pads = new HashMap<Integer, PadState>();

    private boolean sendRemoteKey(PluginKit.Ctx c, String remoteId, String key, String flashId) {
        Map<String, String> data = new LinkedHashMap<String, String>();
        data.put("entity_id", remoteId);
        data.put("command", key);
        return dispatch(c, "remote.send_command", data, flashId);
    }

    private boolean sendMediaPlayer(PluginKit.Ctx c, String service, String mediaPlayerId,
                                    String extraKey, String extraVal, String flashId) {
        Map<String, String> data = new LinkedHashMap<String, String>();
        data.put("entity_id", mediaPlayerId);
        if (extraKey != null && extraVal != null) {
            data.put(extraKey, extraVal);
        }
        return dispatch(c, service, data, flashId);
    }

    private boolean sendAdb(PluginKit.Ctx c, String adbEntity, String command, String flashId) {
        Map<String, String> data = new LinkedHashMap<String, String>();
        data.put("entity_id", adbEntity);
        data.put("command", command);
        return dispatch(c, "androidtv.adb_command", data, flashId);
    }

    private boolean runScript(PluginKit.Ctx c, String scriptService, String flashId) {
        return dispatch(c, scriptService, new LinkedHashMap<String, String>(), flashId);
    }

    private boolean dispatch(PluginKit.Ctx c, String service, Map<String, String> data, String flashId) {
        boolean ok = c.host.perform(service, data, null);
        flashes.put(c.index + ":" + flashId, new long[]{SystemClock.uptimeMillis() + (ok ? 350 : 900), ok ? 1 : 0});
        c.host.redraw(ok ? 370 : 920);
        return ok;
    }

    private int activeGround(PluginKit.Ctx c, String flashId, boolean on) {
        long[] f = flashes.get(c.index + ":" + flashId);
        if (f != null && SystemClock.uptimeMillis() < f[0]) {
            return f[1] == 1 ? Style.BLUE : Style.RED;
        }
        return on ? Style.BLUE : 0;
    }

    private int padGround(PluginKit.Ctx c, String flashId) {
        long[] f = flashes.get(c.index + ":" + flashId);
        if (f != null && SystemClock.uptimeMillis() < f[0]) {
            return f[1] == 1 ? 0xFF1A2A40 : Style.RED;
        }
        return PAD_DARK;
    }

    private boolean isLit(PluginKit.Ctx c, String flashId, boolean on) {
        long[] f = flashes.get(c.index + ":" + flashId);
        return on || (f != null && SystemClock.uptimeMillis() < f[0]);
    }

    private void drawButton(final PluginKit.Ctx c, final RectF r, String icon, final String flashId,
                            boolean on, float iconScale, final Runnable onTap, final Runnable onHold, final long holdMs) {
        final String stateKey = c.index + ":" + flashId;
        float rad = Math.min(r.width(), r.height()) * 0.28f;

        // Borderless at rest (matching Home Assistant); only draw pill fill when active/flashing
        int ground = activeGround(c, flashId, on);
        if (ground != 0) {
            c.fill.setColor(ground);
            c.c.drawRoundRect(r, rad, rad, c.fill);
        }

        // Render animated blooming press effect
        BloomState b = blooms.get(stateKey);
        if (b != null) {
            long now = SystemClock.uptimeMillis();
            long elapsed = now - b.pressMs;
            float t = Math.min(1.0f, elapsed / (float) b.durationMs);
            float ease = t * (2.0f - t);
            float currentRad = b.maxRad * ease;

            float alpha = 1.0f;
            if (!b.holding) {
                long relElapsed = now - b.releaseMs;
                float relDur = 180.0f;
                if (relElapsed >= relDur) {
                    blooms.remove(stateKey);
                    b = null;
                } else {
                    alpha = 1.0f - (relElapsed / relDur);
                }
            }

            if (b != null) {
                int mutedBlue = (Math.round(0x38 * alpha) << 24) | 0x3b82f6;
                c.fill.setColor(mutedBlue);
                Path clipPath = new Path();
                clipPath.addRoundRect(r, rad, rad, Path.Direction.CW);
                c.c.save();
                c.c.clipPath(clipPath);
                c.c.drawCircle(b.cx, b.cy, currentRad, c.fill);
                c.c.restore();
                if (!b.fired || !b.holding) {
                    c.host.redraw(20);
                }
            }
        }

        int ink = isLit(c, flashId, on) ? 0xFFFFFFFF : c.ink;
        float iconSize = Math.min(r.height(), r.width()) * iconScale;
        c.icon(icon, r.centerX(), r.centerY() + iconSize * 0.36f, iconSize, ink);

        final RectF bounds = new RectF(r);
        c.host.drag(bounds, new PluginKit.Drag() {
            public void at(float x, float y, boolean done) {
                BloomState st = blooms.get(stateKey);
                if (!done) {
                    if (st == null || !st.holding) {
                        if (st != null && st.timer != null) {
                            handler.removeCallbacks(st.timer);
                        }
                        final BloomState next = new BloomState();
                        next.pressMs = SystemClock.uptimeMillis();
                        next.holding = true;
                        next.cx = x;
                        next.cy = y;
                        next.maxRad = (float) Math.hypot(bounds.width(), bounds.height()) * 0.65f;
                        next.durationMs = onHold != null ? holdMs : 300L;
                        if (onHold != null) {
                            next.timer = new Runnable() {
                                public void run() {
                                    if (next.holding && !next.cancelled && !next.fired) {
                                        next.fired = true;
                                        onHold.run();
                                    }
                                }
                            };
                            handler.postDelayed(next.timer, holdMs);
                        }
                        blooms.put(stateKey, next);
                        c.host.redraw(20);
                    } else if (onHold != null && !st.fired && !st.cancelled && !bounds.contains(x, y)) {
                        st.cancelled = true;
                        if (st.timer != null) {
                            handler.removeCallbacks(st.timer);
                        }
                        c.host.redraw(0);
                    }
                } else {
                    if (st != null && st.holding) {
                        st.holding = false;
                        st.releaseMs = SystemClock.uptimeMillis();
                        if (st.timer != null) {
                            handler.removeCallbacks(st.timer);
                        }
                        if (onHold != null) {
                            if (!st.fired && !st.cancelled && bounds.contains(x, y)) {
                                onTap.run();
                            }
                        } else if (bounds.contains(x, y)) {
                            onTap.run();
                        }
                        c.host.redraw(20);
                    }
                }
            }
        });
    }

    @Override
    boolean drawTile(String tile, final PluginKit.Ctx c) {
        if (!tile.equals("remote")) return false;

        final String remoteId = c.option("remote_id", "remote.living_room_tv");
        final String defaultMp = c.entity != null && c.entity.startsWith("media_player.")
                ? c.entity : "media_player.living_room_tv_remote";
        final String mediaPlayerId = c.option("media_player_id", defaultMp);
        final String adbEntity = c.option("adb_entity", "media_player.living_room_living_room_tv_adb");
        final String launchKodi = c.option("launch_kodi_script", "script.living_room_launch_kodi");
        final String stopKodi = c.option("stop_kodi_script", "script.force_stop_kodi_living_room");
        final boolean volViaMediaPlayer = c.flag("volume_via_media_player", true);

        final long backHoldMs = (long) Math.max(100.0, c.number("back_hold_ms", 300.0));
        final long launchKodiHoldMs = (long) Math.max(500.0, c.number("launch_kodi_hold_ms", 10000.0));
        final long kodiMenuHoldMs = (long) Math.max(100.0, c.number("kodi_menu_hold_ms", 300.0));

        // Read live playback and mute state from the tile's media_player entity
        String state = c.data().get("state") instanceof String ? (String) c.data().get("state") : "";
        Map<String, Object> attrs = Json.obj(c.data().get("attributes"));
        final boolean isMuted = attrs != null && Boolean.TRUE.equals(attrs.get("is_volume_muted"));
        final boolean isPlaying = "playing".equals(state);

        RectF b = c.box;
        float gap = Math.max(c.u * 0.6f, 1.0f * c.mm);
        float row1H = Math.min(b.height() * 0.16f, 12.5f * c.mm);
        float row3H = row1H;
        float row2Top = b.top + row1H + gap * 1.4f;
        float row2Bottom = b.bottom - row3H - gap * 1.4f;
        float row2H = Math.max(10 * c.mm, row2Bottom - row2Top);

        // ---- Row 1: back, power, home, launch-kodi, captions-kodi, menu ----
        float colW = (b.width() - 5 * gap) / 6f;
        float rowIconScale = 0.76f;

        drawButton(c, cell(b.left, b.top, colW, row1H, 0, gap), "keyboard-backspace", "back", false, rowIconScale,
                new Runnable() { public void run() { sendRemoteKey(c, remoteId, "BACK", "back"); } },
                new Runnable() { public void run() { sendAdb(c, adbEntity, "input keyevent 111", "back"); } },
                backHoldMs);

        drawButton(c, cell(b.left, b.top, colW, row1H, 1, gap), "power", "power", false, rowIconScale,
                new Runnable() { public void run() { sendRemoteKey(c, remoteId, "POWER", "power"); } },
                null, 0);

        drawButton(c, cell(b.left, b.top, colW, row1H, 2, gap), "home", "home", false, rowIconScale,
                new Runnable() { public void run() { sendRemoteKey(c, remoteId, "HOME", "home"); } },
                null, 0);

        drawButton(c, cell(b.left, b.top, colW, row1H, 3, gap), "kodi", "launch_kodi", false, rowIconScale,
                new Runnable() { public void run() { runScript(c, launchKodi, "launch_kodi"); } },
                new Runnable() {
                    public void run() {
                        c.host.say("Force stopping Kodi");
                        runScript(c, stopKodi, "launch_kodi");
                    }
                },
                launchKodiHoldMs);

        drawButton(c, cell(b.left, b.top, colW, row1H, 4, gap), "closed-caption", "captions_kodi", false, rowIconScale,
                new Runnable() { public void run() { sendAdb(c, adbEntity, "input keyevent 48", "captions_kodi"); } },
                null, 0);

        drawButton(c, cell(b.left, b.top, colW, row1H, 5, gap), "menu", "menu", false, rowIconScale,
                new Runnable() { public void run() { sendRemoteKey(c, remoteId, "MENU", "menu"); } },
                null, 0);

        // ---- Row 2: Touchpad (left ~81%) + Volume column (right ~19%) ----
        float volW = Math.min(b.width() * 0.19f, 14 * c.mm);
        RectF padRect = new RectF(b.left, row2Top, b.right - volW - gap * 1.4f, row2Top + row2H);
        drawTouchpad(c, padRect, remoteId, adbEntity);

        float volLeft = padRect.right + gap * 1.4f;
        float volBtnH = (row2H - 2 * gap) / 3f;
        float volIconScale = 0.68f;

        drawButton(c, new RectF(volLeft, row2Top, b.right, row2Top + volBtnH), "volume-plus", "vol_up", false, volIconScale,
                new Runnable() {
                    public void run() {
                        if (volViaMediaPlayer) {
                            sendMediaPlayer(c, "media_player.volume_up", mediaPlayerId, null, null, "vol_up");
                        } else {
                            sendRemoteKey(c, remoteId, "VOLUME_UP", "vol_up");
                        }
                    }
                }, null, 0);

        drawButton(c, new RectF(volLeft, row2Top + volBtnH + gap, b.right, row2Top + 2 * volBtnH + gap),
                "volume-off", "vol_mute", isMuted, volIconScale,
                new Runnable() {
                    public void run() {
                        if (volViaMediaPlayer) {
                            sendMediaPlayer(c, "media_player.volume_mute", mediaPlayerId,
                                    "is_volume_muted", String.valueOf(!isMuted), "vol_mute");
                        } else {
                            sendRemoteKey(c, remoteId, "VOLUME_MUTE", "vol_mute");
                        }
                    }
                }, null, 0);

        drawButton(c, new RectF(volLeft, row2Top + 2 * (volBtnH + gap), b.right, row2Top + row2H),
                "volume-minus", "vol_down", false, volIconScale,
                new Runnable() {
                    public void run() {
                        if (volViaMediaPlayer) {
                            sendMediaPlayer(c, "media_player.volume_down", mediaPlayerId, null, null, "vol_down");
                        } else {
                            sendRemoteKey(c, remoteId, "VOLUME_DOWN", "vol_down");
                        }
                    }
                }, null, 0);

        // ---- Row 3: kodi-menu, rewind, previous, play_pause, next, fast_forward ----
        float row3Top = b.bottom - row3H;

        drawButton(c, cell(b.left, row3Top, colW, row3H, 0, gap), "information", "kodi_menu", false, rowIconScale,
                new Runnable() { public void run() { sendAdb(c, adbEntity, "input keyevent 41", "kodi_menu"); } },
                new Runnable() { public void run() { sendAdb(c, adbEntity, "input keyevent 61", "kodi_menu"); } },
                kodiMenuHoldMs);

        drawButton(c, cell(b.left, row3Top, colW, row3H, 1, gap), "rewind", "rewind", false, rowIconScale,
                new Runnable() { public void run() { sendRemoteKey(c, remoteId, "MEDIA_REWIND", "rewind"); } },
                null, 0);

        drawButton(c, cell(b.left, row3Top, colW, row3H, 2, gap), "skip-previous", "previous", false, rowIconScale,
                new Runnable() { public void run() { sendRemoteKey(c, remoteId, "MEDIA_PREVIOUS", "previous"); } },
                null, 0);

        drawButton(c, cell(b.left, row3Top, colW, row3H, 3, gap), "play-pause", "play_pause", isPlaying, rowIconScale,
                new Runnable() { public void run() { sendRemoteKey(c, remoteId, "MEDIA_PLAY_PAUSE", "play_pause"); } },
                null, 0);

        drawButton(c, cell(b.left, row3Top, colW, row3H, 4, gap), "skip-next", "next", false, rowIconScale,
                new Runnable() { public void run() { sendRemoteKey(c, remoteId, "MEDIA_NEXT", "next"); } },
                null, 0);

        drawButton(c, cell(b.left, row3Top, colW, row3H, 5, gap), "fast-forward", "fast_forward", false, rowIconScale,
                new Runnable() { public void run() { sendRemoteKey(c, remoteId, "MEDIA_FAST_FORWARD", "fast_forward"); } },
                null, 0);

        return true;
    }

private void drawTouchpad(final PluginKit.Ctx c, final RectF r, final String remoteId, final String adbEntity) {
        c.fill.setColor(padGround(c, "pad"));
        float rad = Math.min(r.width(), r.height()) * 0.12f;
        c.c.drawRoundRect(r, rad, rad, c.fill);

        // Render animated blooming press effect radiating from center
        PadState activePad = pads.get(c.index);
        if (activePad != null && !activePad.moved && activePad.holdDurationMs > 0
                && (activePad.active || activePad.releaseMs > 0)) {
            long now = SystemClock.uptimeMillis();
            long elapsed = (activePad.active ? now : activePad.releaseMs) - activePad.startMs;
            float t = Math.min(1.0f, Math.max(0f, elapsed) / (float) activePad.holdDurationMs);
            float ease = t * (2.0f - t);
            float currentRad = ((float) Math.hypot(r.width(), r.height()) * 0.55f) * ease;

            float alpha = 1.0f;
            boolean fading = false;
            if (!activePad.active) {
                long relElapsed = now - activePad.releaseMs;
                float relDur = 180.0f;
                if (relElapsed >= relDur) {
                    activePad.releaseMs = 0;
                    alpha = 0f;
                } else {
                    alpha = 1.0f - (relElapsed / relDur);
                    fading = true;
                }
            }

            if (alpha > 0f) {
                int mutedBlue = (Math.round(0x38 * alpha) << 24) | 0x3b82f6;
                c.fill.setColor(mutedBlue);
                Path clipPath = new Path();
                clipPath.addRoundRect(r, rad, rad, Path.Direction.CW);
                c.c.save();
                c.c.clipPath(clipPath);
                c.c.drawCircle(r.centerX(), r.centerY(), currentRad, c.fill);
                c.c.restore();
                if ((activePad.active && !activePad.holdFired) || fading) {
                    c.host.redraw(20);
                }
            }
        }

        final float stepDist = (float) Math.max(3.0, c.number("touchpad_step_mm", 7.0)) * c.mm;
        final float tapSlop = Math.min(stepDist * 0.45f, 3.0f * c.mm);
        final long minIntervalMs = (long) Math.max(50.0, c.number("touchpad_repeat_ms", 140.0));
        final long padHoldMs = (long) Math.max(200.0, c.number("touchpad_hold_ms", 500.0));
        final String padHoldAdb = c.option("touchpad_hold_adb", "input keyevent --longpress 23");

        final RectF bounds = new RectF(r);
        c.host.drag(bounds, new PluginKit.Drag() {
            public void at(float x, float y, boolean done) {
                PadState st = pads.get(c.index);
                if (st == null) {
                    st = new PadState();
                    pads.put(c.index, st);
                }
                if (!done) {
                    if (!st.active) {
                        st.active = true;
                        st.moved = false;
                        st.holdFired = false;
                        st.releaseMs = 0;
                        st.repeatKey = null;
                        st.anchorX = x;
                        st.anchorY = y;
                        st.startMs = SystemClock.uptimeMillis();
                        st.holdDurationMs = padHoldMs;
                        st.lastStepMs = 0;
                        final PadState current = st;
                        if (current.holdTimer != null) {
                            handler.removeCallbacks(current.holdTimer);
                        }
                        if (current.repeatTimer != null) {
                            handler.removeCallbacks(current.repeatTimer);
                        }
                        current.holdTimer = new Runnable() {
                            public void run() {
                                if (current.active && !current.moved && !current.holdFired) {
                                    current.holdFired = true;
                                    sendAdb(c, adbEntity, padHoldAdb, "pad");
                                }
                            }
                        };
                        handler.postDelayed(current.holdTimer, padHoldMs);
                        c.host.redraw(20);
                        return;
                    }
                    if (st.holdFired) return;

                    float dx = x - st.anchorX;
                    float dy = y - st.anchorY;
                    float dist = (float) Math.hypot(dx, dy);

                    // Any clear drag past tapSlop cancels hold and prevents accidental DPAD_CENTER on lift
                    if (!st.moved && dist >= tapSlop) {
                        st.moved = true;
                        if (st.holdTimer != null) {
                            handler.removeCallbacks(st.holdTimer);
                        }
                        c.host.redraw(0);
                    }

                    long now = SystemClock.uptimeMillis();
                    if (dist >= stepDist) {
                        String key;
                        if (Math.abs(dx) > Math.abs(dy)) {
                            key = dx > 0 ? "DPAD_RIGHT" : "DPAD_LEFT";
                        } else {
                            key = dy > 0 ? "DPAD_DOWN" : "DPAD_UP";
                        }

                        boolean directionChanged = !key.equals(st.repeatKey);
                        st.anchorX = x;
                        st.anchorY = y;
                        st.moved = true;
                        st.repeatKey = key;

                        if (directionChanged || (now - st.lastStepMs) >= minIntervalMs) {
                            sendRemoteKey(c, remoteId, key, "pad");
                            st.lastStepMs = now;
                        }

                        // Keep repeating the active direction while finger stays held down
                        final PadState current = st;
                        if (current.repeatTimer != null) {
                            handler.removeCallbacks(current.repeatTimer);
                        }
                        current.repeatTimer = new Runnable() {
                            public void run() {
                                if (current.active && current.repeatKey != null && !current.holdFired) {
                                    sendRemoteKey(c, remoteId, current.repeatKey, "pad");
                                    current.lastStepMs = SystemClock.uptimeMillis();
                                    handler.postDelayed(this, minIntervalMs);
                                }
                            }
                        };
                        handler.postDelayed(current.repeatTimer, minIntervalMs);
                    }
                } else {
                    if (!st.active) return;
                    if (st.holdTimer != null) {
                        handler.removeCallbacks(st.holdTimer);
                    }
                    if (st.repeatTimer != null) {
                        handler.removeCallbacks(st.repeatTimer);
                    }
                    st.active = false;
                    st.repeatKey = null;
                    st.releaseMs = SystemClock.uptimeMillis();
                    if (!st.moved && !st.holdFired) {
                        sendRemoteKey(c, remoteId, "DPAD_CENTER", "pad");
                    }
                    c.host.redraw(20);
                }
            }
        });
    }

    private static RectF cell(float left, float top, float w, float h, int col, float gap) {
        float x = left + col * (w + gap);
        return new RectF(x, top, x + w, top + h);
    }
}
