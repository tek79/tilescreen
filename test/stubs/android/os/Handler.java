package android.os;
/** Runs posted work only when the test asks, never on its own. Delayed work is dropped unless TS_DELAYED is set,
 *  then it runs from due() once its time has come. */
public class Handler {
    public static final java.util.List<Runnable> posted = new java.util.ArrayList<Runnable>();
    static final boolean DELAYED = System.getenv("TS_DELAYED") != null;
    static final java.util.List<Object[]> later = new java.util.ArrayList<Object[]>();
    public Handler(Looper l) {}
    public boolean post(Runnable r) { posted.add(r); return true; }
    public boolean postDelayed(Runnable r, long d) {
        if (DELAYED) synchronized (later) { later.add(new Object[] { SystemClock.uptimeMillis() + d, r }); }
        return true;
    }
    public void removeCallbacks(Runnable r) {
        synchronized (later) { for (int i = later.size() - 1; i >= 0; i--) if (later.get(i)[1] == r) later.remove(i); }
    }
    public static void drain() { while (!posted.isEmpty()) posted.remove(0).run(); }
    /** Runs the delayed work that is due. */
    public static void due() {
        long now = SystemClock.uptimeMillis();
        java.util.List<Runnable> run = new java.util.ArrayList<Runnable>();
        synchronized (later) {
            for (int i = 0; i < later.size(); i++)
                if ((Long) later.get(i)[0] <= now) { run.add((Runnable) later.remove(i)[1]); i--; }
        }
        for (Runnable r : run) r.run();
        drain();
    }
}
