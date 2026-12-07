package org.aimos.haomamos;

/** Pure Java event matcher; timestamps are monotonic milliseconds.
 * Time deltas are candidate preview-to-visible-text latency, NOT validated camera-to-alert latency.
 */
public final class EventCorrelator {
    public static final long TIMEOUT_MS = 8_000;
    public static final long COOLDOWN_MS = 1_000;

    public static final class Event {
        public final String source;
        public final long startMs;
        public final long endMs;
        public final String text;
        public final boolean missed;
        public Event(String source, long startMs, long endMs, String text, boolean missed) {
            this.source=source; this.startMs=startMs; this.endMs=endMs; this.text=text; this.missed=missed;
        }
        public long durationMs() { return endMs-startMs; }
    }
    private String pendingSource = null;
    private long pendingMs = -1;
    private long lastResolutionMs = -100_000;

    public synchronized boolean begin(String source, long timestampMs) {
        if (pendingSource != null || timestampMs-lastResolutionMs < COOLDOWN_MS) return false;
        pendingSource=source; pendingMs=timestampMs; return true;
    }
    public synchronized Event onPrompt(String text, long timestampMs) {
        if (pendingSource == null || timestampMs < pendingMs) return null;
        if (timestampMs-pendingMs > TIMEOUT_MS) return null;
        Event event = new Event(pendingSource,pendingMs,timestampMs,text,false);
        pendingSource=null; pendingMs=-1; lastResolutionMs=timestampMs;
        return event;
    }
    public synchronized Event tick(long timestampMs) {
        if (pendingSource == null || timestampMs-pendingMs <= TIMEOUT_MS) return null;
        Event event = new Event(pendingSource,pendingMs,timestampMs,"无匹配提示",true);
        pendingSource=null; pendingMs=-1; lastResolutionMs=timestampMs;
        return event;
    }
    public synchronized boolean hasPending() {return pendingSource!=null;}
    public synchronized String pendingSource() {return pendingSource;}
    public synchronized void reset() {pendingSource=null; pendingMs=-1; lastResolutionMs=-100_000;}
}
