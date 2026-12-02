package app.tilescreen.core;

import java.util.Map;

/**
 * Home Assistant's Assist on the screen (Tessera's voice_assist plugin 0.4.0; ESPHome's voice_assistant): a tap or the
 * wake word (WakeWord, heard on the tablet) asks, the microphone goes to Home Assistant over the API connection until
 * Home Assistant hears the end of speech, and the answer plays on the screen's media player as an announcement. This
 * class is where a question is (phase, what was heard, the answer, a failure) and nothing of Android: the app hands it
 * its microphone and its two sounds, the screen draws it (VoiceAssistPlugin).
 */
public final class Assist implements EspDevice.VoiceListener {
    public static final int IDLE = 0, LISTENING = 1, THINKING = 2, ANSWERING = 3, FAILED = 4;

    // VoiceAssistantEvent (api.proto).
    static final int ERROR = 0, RUN_START = 1, RUN_END = 2, STT_START = 3, STT_END = 4, INTENT_START = 5, INTENT_END = 6,
            TTS_START = 7, TTS_END = 8, STT_VAD_START = 11, STT_VAD_END = 12, INTENT_PROGRESS = 100;

    /** How long a reply or a failure stays on the tile after it was spoken (voice_assist.cpp REPLY_SHOWN_MS). */
    public static final long REPLY_SHOWN_MS = 20000;
    /** How long the popup stays after the answer or a failure, and after a question that came to nothing. */
    public static final long POPUP_AFTER_MS = 30000, POPUP_EMPTY_MS = 2000;
    /** The pace of the answer's words in the popup, about that of Home Assistant's voices. */
    public static final long SPOKEN_CHARS_PER_S = 15;
    /** The longest a question listens, should Home Assistant never hear its end. */
    static final long LISTEN_MOST_MS = 15000;
    /** How long after the answer went to the speaker its words start anyway, when the player never says it plays. */
    static final long HEARD_AFTER_MS = 1500;
    /** "Stop" is heard once an answer has played this long (Home Assistant Voice's activate_stop_word_once). */
    static final long STOP_AFTER_MS = 1000;
    /** A finished timer rings again this often, and stops by itself after this long (Home Assistant Voice: 15 min). */
    static final long RING_EVERY_MS = 2500, RING_MOST_MS = 15 * 60000L;
    // VoiceAssistantTimerEvent (api.proto).
    static final int TIMER_STARTED = 0, TIMER_UPDATED = 1, TIMER_CANCELLED = 2, TIMER_FINISHED = 3;

    /** A timer set by voice: Home Assistant says how long is left; the tablet counts on from there and rings it. */
    public static final class Timer {
        public final String id;
        volatile String name = "";
        volatile int total, leftAt;
        volatile long at;
        volatile boolean active;

        Timer(String id) { this.id = id; }

        public String name() { return name; }
        public boolean active() { return active; }
        public int total() { return total; }

        /** Seconds left now: counting down while it runs, standing while it is paused. */
        public int left() {
            if (!active) return leftAt;
            return (int) Math.max(0, leftAt - (now() - at) / 1000);
        }
    }

    /** The tablet's microphone, 16 kHz 16-bit mono in 20 ms parts, while a question listens. */
    public interface Microphone {
        /** Start giving parts to `sink` (on a thread of its own); false when it can't. */
        boolean start(Sink sink);
        void stop();
    }

    public interface Sink { void part(byte[] pcm); }

    /** The plugin's two sounds: when it starts to listen, and again and again while Assist thinks; and a timer's ring. */
    public interface Sounds {
        void wake();
        void thinking();
        /** One round of a finished timer's ring (again every RING_EVERY_MS while it rings). */
        void timer();
        /** A ring that sounds stops. */
        void timerStop();
    }

    private final EspDevice device;
    private final EspDevice.MediaPlayer player;
    private final ScreenSettings settings;
    private final EspDevice.Logger log;
    public volatile Microphone microphone;
    public volatile Sounds sounds;
    /** Something changed: the screen draws again. */
    public volatile Runnable changed;

    private volatile int phase = IDLE;
    private volatile boolean running, streaming, popup, continueAfter;
    private volatile String heard = "", answer = "", streamUrl = "", conversation = "";
    private volatile long answeredAt, listenedAt, speakAsked, speakFrom, closeAt, lastThinking, playedAt;
    private volatile boolean sawAnnouncing;
    private Thread ticker;
    private final java.util.List<Timer> timers = new java.util.concurrent.CopyOnWriteArrayList<Timer>();
    /** A finished timer's name while it rings ("" for one without a name), else null. */
    private volatile String ringing;
    private volatile long ringingSince, lastRing, lastSecond;

    public Assist(EspDevice device, EspDevice.MediaPlayer player, ScreenSettings settings, EspDevice.Logger log) {
        this.device = device;
        this.player = player;
        this.settings = settings;
        this.log = log;
        device.voiceListener = this;
    }

    // ----- what the screen reads -----

    public int phase() { return phase; }
    public String heard() { return heard; }
    public boolean busy() { return running || phase == LISTENING || phase == THINKING || phase == ANSWERING; }
    public boolean ready() { return device.voiceReady(); }
    public boolean popupOpen() { return popup; }
    public boolean replyFresh() { return answeredAt != 0 && now() - answeredAt < REPLY_SHOWN_MS; }
    public boolean showingFailure() { return phase == FAILED && replyFresh(); }
    public String reply() { return answer; }

    /** Timers set by voice that count now (or wait, paused), the nearest first. */
    public java.util.List<Timer> timers() {
        java.util.List<Timer> out = new java.util.ArrayList<Timer>(timers);
        java.util.Collections.sort(out, new java.util.Comparator<Timer>() {
            public int compare(Timer a, Timer b) {
                if (a.active != b.active) return a.active ? -1 : 1;
                return a.left() - b.left();
            }
        });
        return out;
    }

    public boolean ringing() { return ringing != null; }
    public String ringingName() { return ringing == null ? "" : ringing; }

    /** "9:41", "1:02:05": seconds as a timer shows them. */
    public static String clock(int seconds) {
        int h = seconds / 3600, m = seconds / 60 % 60, sec = seconds % 60;
        return h > 0 ? h + ":" + two(m) + ":" + two(sec) : m + ":" + two(sec);
    }

    private static String two(int n) { return n < 10 ? "0" + n : String.valueOf(n); }

    /** The answer as far as it is spoken: it grows at the pace of speech, whole once the speaker is done. */
    public String said() {
        String a = answer;
        if (a.isEmpty()) return "";
        if (phase == FAILED || phase == IDLE) return a;
        long from = speakFrom;
        if (from == 0) return "";
        long chars = (now() - from) * SPOKEN_CHARS_PER_S / 1000;
        if (chars >= a.length()) return a;
        int end = a.indexOf(' ', (int) chars);
        return end < 0 ? a : a.substring(0, end);
    }

    // ----- what a finger does -----

    /** A tap on the tile, the settings page's Ask now or the popup: a ring stops; else ask now, or stop what runs. */
    public void ask() {
        if (ringing != null) {
            stopRinging("a tap");
            return;
        }
        if (busy() || announcing) {
            stop();
            return;
        }
        start("");
    }

    /**
     * The wake word heard `phrase` (WakeWord), as on Home Assistant Voice: a ringing timer stops; a question that runs or
     * an announcement that plays stops (Interrupt by voice); else it asks, as a tap would, with the phrase for Home
     * Assistant.
     */
    public void wake(String phrase) {
        if (ringing != null) {
            stopRinging("the wake word");
            return;
        }
        if (busy() || announcing) {
            if (!settings.assistInterrupt()) return;
            log.log("assist: stopped by the wake word");
            stop();
            return;
        }
        if (!device.voiceReady()) return;
        start(phrase);
    }

    /** "Stop" was heard (only while stopWanted): a ring stops, or the answer that plays. */
    public void stopWord() {
        if (ringing != null) {
            stopRinging("\"stop\"");
            return;
        }
        if (!stopWanted()) return;
        log.log("assist: stopped by \"stop\"");
        stop();
    }

    /**
     * Whether "stop" should be heard now: a timer rings, or (Interrupt by voice) an answer or an announcement has played
     * a second, unless its own words say "stop", which the tablet's speaker could carry back to its microphone.
     */
    public boolean stopWanted() {
        if (ringing != null) return true;
        if (!settings.assistInterrupt()) return false;
        boolean speaking = (phase == ANSWERING || announcing) && speakAsked != 0 && speakFrom != 0 && now() - speakFrom >= STOP_AFTER_MS;
        return speaking && !saysStop(answer);
    }

    /** Whether the echo canceller helps now: something plays that the wake word or "stop" may be said over. */
    public boolean echoWanted() {
        return ringing != null || (settings.assistInterrupt() && (phase == ANSWERING || announcing) && speakAsked != 0);
    }

    static boolean saysStop(String s) {
        return s != null && s.toLowerCase(java.util.Locale.US).contains("stop");
    }

    private void start(String phrase) {
        if (!device.voiceReady()) {
            log.log("assist: no Home Assistant takes the voice assistant now");
            failed("", "Home Assistant is away");
            return;
        }
        // A question lights the screen, as a touch does, so its popup is seen (from standby, after the wake word).
        settings.wakeBy(phrase.isEmpty() ? "the voice assistant" : "the wake word");
        listening();
        running = true;
        streamUrl = "";
        continueAfter = false;
        if (!device.voiceStart(conversation, phrase)) {
            running = false;
            failed("", "Home Assistant is away");
            return;
        }
        log.log(phrase.isEmpty() ? "assist: asking" : "assist: asking after \"" + phrase + "\"");
        changed();
    }

    /**
     * Stops what runs, the answer that plays with it (ESPHome's request_stop stops the media player's announcement), and
     * an announcement.
     */
    public void stop() {
        continueAfter = false;
        if (running) device.voiceStop();
        endStream();
        running = false;
        if (speakAsked != 0 || announcing) {
            EspDevice.MediaPlayer.Listener l = player.listener;
            if (l != null) l.stopAnnouncement();
            speakAsked = 0;
        }
        if (announcing) {
            announcing = false;
            device.announceFinished(true);
        }
        if (phase == LISTENING || phase == THINKING || phase == ANSWERING) phase = IDLE;
        changed();
    }

    /** The popup went (a tap beside it, its close key): what runs stops too. */
    public void closePopup() {
        if (ringing != null) stopRinging("a tap");
        popup = false;
        closeAt = 0;
        if (busy()) stop();
        changed();
    }

    /** A tap on the popup: a ring stops; else what runs stops; once it is done, closes it. */
    public void tapPopup() {
        if (ringing != null) stopRinging("a tap");
        else if (busy() || announcing) stop();
        else closePopup();
    }

    // ----- Home Assistant (EspDevice.VoiceListener, on the connection's thread) -----

    public void subscribed(boolean on) {
        // Home Assistant went in the middle of a question: it can't be answered any more. An answer already on the
        // speaker plays on.
        if (!on && running) {
            endStream();
            running = false;
            failed("", "Home Assistant is away");
        }
        changed();
    }

    public void response(boolean error) {
        if (error) {
            running = false;
            failed("", "Home Assistant couldn't start Assist");
            return;
        }
        startStream();
    }

    public void event(int type, Map<String, String> data) {
        switch (type) {
            case RUN_START:
                // The answer's address when Home Assistant streams it as it is written (intent progress says when).
                String url = data.get("url");
                if (url != null) streamUrl = url;
                break;
            case STT_VAD_END:
                endStream();
                if (phase == LISTENING) phase = THINKING;
                break;
            case STT_END:
                endStream();
                heard = nz(data.get("text"));
                if (phase == LISTENING) phase = THINKING;
                break;
            case INTENT_START:
                endStream();
                if (phase == LISTENING) phase = THINKING;
                break;
            case INTENT_PROGRESS:
                if ("1".equals(data.get("tts_start_streaming")) && !streamUrl.isEmpty()) speaking(streamUrl);
                break;
            case INTENT_END:
                String id = data.get("conversation_id");
                if (id != null) conversation = id;
                continueAfter = "1".equals(data.get("continue_conversation"));
                break;
            case TTS_START:
                answer = nz(data.get("text"));
                answeredAt = now();
                if (phase != FAILED) phase = ANSWERING;
                break;
            case TTS_END:
                speaking(nz(data.get("url")));
                break;
            case RUN_END:
                endStream();
                running = false;
                // A question that came to nothing ends here; a spoken one once the speaker is done (tick).
                if (phase == LISTENING || phase == THINKING) phase = IDLE;
                break;
            case ERROR:
                String code = nz(data.get("code")), message = nz(data.get("message"));
                // Nothing heard is no failure: the question just came to nothing.
                if (code.equals("stt-no-text-recognized") || code.equals("no_text_recognized")) {
                    phase = IDLE;
                } else {
                    failed(code, message);
                }
                endStream();
                running = false;
                break;
            default:
                break;
        }
        changed();
    }

    public void announce(String media, String text, String preannounce, boolean startConversation) {
        // assist_satellite.announce: on the media player as an announcement, its words in the popup.
        log.log("assist: announcement");
        if (!text.isEmpty()) {
            answer = text;
            answeredAt = now();
            heard = "";
            phase = ANSWERING;
            if (settings.assistShowPopup()) popup = true;
            closeAt = 0;
        }
        String url = !media.isEmpty() ? media : preannounce;
        EspDevice.MediaPlayer.Listener l = player.listener;
        if (url.isEmpty() || l == null) {
            device.announceFinished(false);
            return;
        }
        speakAsked = now();
        speakFrom = 0;
        sawAnnouncing = false;
        announcing = true;
        // assist_satellite.start_conversation: once it was said, the tablet listens, as after a question back.
        continueAfter = startConversation;
        if (startConversation) {
            log.log("assist: a conversation starts after it");
            settings.wakeBy("the voice assistant");
        }
        l.play(url, true);
        startTicker();
        changed();
    }

    private volatile boolean announcing;

    public void timer(int type, String id, String name, int total, int left, boolean active) {
        Timer t = null;
        for (Timer x : timers) if (x.id.equals(id)) t = x;
        if (type == TIMER_CANCELLED || type == TIMER_FINISHED) {
            if (t != null) timers.remove(t);
            String called = name.isEmpty() && t != null ? t.name : name;
            log.log("assist: timer " + (called.isEmpty() ? "" : "\"" + called + "\" ") + (type == TIMER_FINISHED ? "finished" : "cancelled"));
            if (type == TIMER_FINISHED) ring(called);
        } else {
            if (t == null) {
                t = new Timer(id);
                timers.add(t);
            }
            t.name = name;
            t.total = total;
            t.leftAt = left;
            t.at = now();
            t.active = active;
            log.log("assist: timer " + (name.isEmpty() ? "" : "\"" + name + "\" ") + (type == TIMER_STARTED ? "set, " : "")
                    + clock(left) + (active ? " left" : " left, paused"));
        }
        startTicker();
        changed();
    }

    /** A finished timer: the screen wakes, the popup says so over anything, and it rings until stopped. */
    private void ring(String name) {
        ringing = name;
        ringingSince = now();
        lastRing = 0;
        settings.wakeBy("a timer");
        popup = true;
        closeAt = 0;
        startTicker();
    }

    /** A tap, the wake word, "stop" or fifteen minutes: the ring stops. */
    public void stopRinging(String by) {
        if (ringing == null) return;
        ringing = null;
        log.log("assist: the timer's ring stopped by " + by);
        Sounds s = sounds;
        if (s != null) s.timerStop();
        if (popup && !busy()) closeAt = now() + POPUP_EMPTY_MS;
        changed();
    }

    // ----- inside -----

    private void listening() {
        Sounds s = sounds;
        if (phase != LISTENING && s != null && settings.assistWakeSound()) s.wake();
        phase = LISTENING;
        heard = "";
        answer = "";
        speakAsked = speakFrom = closeAt = 0;
        sawAnnouncing = false;
        listenedAt = now();
        if (settings.assistShowPopup()) popup = true;
        startTicker();
    }

    private void startStream() {
        Microphone m = microphone;
        if (m == null || streaming) return;
        streaming = true;
        boolean ok = m.start(new Sink() {
            public void part(byte[] pcm) {
                if (streaming) device.voiceAudio(pcm, false);
            }
        });
        if (!ok) {
            streaming = false;
            device.voiceStop();
            running = false;
            failed("", "The microphone didn't open");
        }
    }

    private void endStream() {
        if (!streaming) return;
        streaming = false;
        Microphone m = microphone;
        if (m != null) m.stop();
        device.voiceAudio(null, true);
    }

    private void speaking(String url) {
        if (url.isEmpty() || speakAsked != 0) return;
        speakAsked = now();
        if (phase == LISTENING || phase == THINKING) {
            phase = ANSWERING;
            answeredAt = now();
        }
        EspDevice.MediaPlayer.Listener l = player.listener;
        if (l != null) l.play(url, true);
    }

    private void failed(String code, String message) {
        log.log("assist: failed " + code + (message.isEmpty() ? "" : " (" + message + ")"));
        answer = message.isEmpty() ? code : message;
        answeredAt = now();
        phase = FAILED;
        speakAsked = speakFrom = 0;
        if (settings.assistShowPopup()) popup = true;
        startTicker();
        changed();
    }

    /** Ten times a second while anything goes on: the sounds, the answer's words, the end of speaking, the popup's time. */
    private synchronized void startTicker() {
        if (ticker != null && ticker.isAlive()) return;
        ticker = new Thread(new Runnable() {
            public void run() {
                while (tick()) {
                    try { Thread.sleep(100); } catch (InterruptedException e) { return; }
                }
            }
        }, "assist");
        ticker.setDaemon(true);
        ticker.start();
    }

    /** One step; false once nothing goes on any more. */
    private boolean tick() {
        long t = now();
        Sounds s = sounds;
        if (ringing != null) {
            if (t - ringingSince > RING_MOST_MS) stopRinging("fifteen minutes passing");
            else if (s != null && t - lastRing >= RING_EVERY_MS) {
                lastRing = t;
                s.timer();
            }
        }
        // A timer that counts and nothing else: once a second is enough for its countdown.
        boolean active = busy() || popup || speakAsked != 0 || replyFresh() || ringing != null || announcing;
        if (!active) {
            if (timers.isEmpty()) return false;
            if (t / 1000 != lastSecond) {
                lastSecond = t / 1000;
                changed();
            }
            return true;
        }
        if (phase == THINKING && s != null && settings.assistThinkingSound() && t - lastThinking >= 900) {
            lastThinking = t;
            s.thinking();
        }
        if (phase == LISTENING && streaming && t - listenedAt > LISTEN_MOST_MS) endStream();
        // The answer is heard once the media player announces it (it buffers first), or a moment after it went there.
        boolean announcingNow = player.playerState() == EspDevice.MediaPlayer.ANNOUNCING;
        if (announcingNow) sawAnnouncing = true;
        if (speakAsked != 0 && speakFrom == 0 && (announcingNow || t - speakAsked >= HEARD_AFTER_MS)) speakFrom = t;
        // Spoken: the player is done with it (or never took it).
        if (speakAsked != 0 && !announcingNow && (sawAnnouncing || t - speakAsked > 8000) && !running) {
            speakAsked = 0;
            if (announcing) {
                announcing = false;
                device.announceFinished(true);
            }
            if (phase == ANSWERING) phase = IDLE;
            if (continueAfter) {
                // Home Assistant asked something back: it listens again, as ESPHome's voice assistant does.
                continueAfter = false;
                changed();
                ask();
                return true;
            }
        }
        if (phase == ANSWERING && speakAsked == 0 && !running && !announcing && answeredAt != 0 && t - answeredAt > 8000) phase = IDLE;
        if (popup && ringing == null && !busy() && phase != LISTENING && closeAt == 0)
            closeAt = t + (answer.isEmpty() && phase != FAILED ? POPUP_EMPTY_MS : POPUP_AFTER_MS);
        if (popup && closeAt != 0 && t >= closeAt) {
            popup = false;
            closeAt = 0;
        }
        changed();
        return busy() || popup || speakAsked != 0 || replyFresh() || ringing != null || !timers.isEmpty();
    }

    private void changed() {
        Runnable r = changed;
        if (r != null) r.run();
    }

    private static long now() { return System.nanoTime() / 1000000L; }

    private static String nz(String s) { return s == null ? "" : s; }
}
