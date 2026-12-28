package com.quicksense.reader;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * The sleep timer: when reading should stop, and what happens to reading while it runs.
 *
 * It owns the clock and the two states that are easy to confuse. A pause the person made himself is
 * separate from the timer, so the timer can keep counting while nothing starts reading again. And
 * reading that the timer started is remembered, so cancelling the timer leaves the reading going
 * instead of silently stopping it at the end of the page.
 *
 * It never touches the screen and never speaks by itself: everything it wants said, read or turned
 * goes through its host.
 */
final class SleepTimerManager {
    interface Host {
        void announce(String message);
        boolean isSpeaking();
        /** Starts reading the page. False when it could not start. */
        boolean startReading();
        void stopReading();
        int pageIndex();
        boolean hasNextPage();
        void nextPage();
        boolean pageHasText();
        /** True while the Listen screen is playing. */
        boolean isListening();
        /** The Listen screen, if it is open, should show the new state. */
        void onTimerChanged();
    }

    private final Host host;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean on;
    private boolean continueAfterPage;
    /** True when he pressed Pause himself. The timer keeps counting, but nothing starts again. */
    private boolean manualPause;
    /** True while reading aloud was started by the timer, so it carries on when the timer is cancelled. */
    private boolean autoReading;
    private int skips;
    private long endAt;

    private final Runnable end = new Runnable() {
        @Override public void run() { finished("Sleep timer ended. Reading stopped."); }
    };
    private final Runnable oneMinute = new Runnable() {
        @Override public void run() { if (on) host.announce("One minute left on the sleep timer."); }
    };

    SleepTimerManager(Host host) { this.host = host; }

    boolean isOn() { return on; }
    boolean autoOn() { return !manualPause && (on || autoReading || host.isListening()); }
    boolean readingWanted() { return autoReading; }
    long millisLeft() { return Math.max(0, endAt - SystemClock.uptimeMillis()); }

    void setReadingWanted(boolean wanted) { autoReading = wanted; }
    void setManualPause(boolean paused) { manualPause = paused; }
    boolean isManualPause() { return manualPause; }
    /** A page turn he made himself carries on reading, so the next page is read from the top. */
    void continueAfterPageTurn() { if (host.isListening()) continueAfterPage = true; }
    void clearContinueAfterPage() { continueAfterPage = false; }
    void postDelayed(Runnable r, long ms) { handler.postDelayed(r, ms); }

    void start(int minutes) {
        handler.removeCallbacks(end);
        handler.removeCallbacks(oneMinute);
        on = true;
        skips = 0;
        endAt = SystemClock.uptimeMillis() + minutes * 60000L;
        handler.postDelayed(end, minutes * 60000L);
        if (minutes > 1) handler.postDelayed(oneMinute, (minutes - 1) * 60000L);
        host.announce("Sleep timer started for " + minutesText(minutes) + ". Reading aloud starts now and will stop when the time ends.");
        autoReading = true;
        host.onTimerChanged();
        if (!host.isSpeaking()) {
            final int pg = host.pageIndex();
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (on && !host.isSpeaking() && !manualPause && host.pageIndex() == pg) {
                        if (!host.startReading()) autoReading = false;
                    }
                }
            }, 2500);
        }
    }

    /**
     * Cancelling stops the timer and nothing else. Reading aloud carries on and the pages still turn,
     * so the announcement says exactly that, with no hidden stop at the end of the page.
     */
    void cancel() {
        handler.removeCallbacks(end);
        handler.removeCallbacks(oneMinute);
        on = false;
        continueAfterPage = false;
        boolean continues = !manualPause && (host.isSpeaking() || autoReading || host.isListening());
        if (!continues) autoReading = false;
        host.announce(continues
                ? "Sleep timer cancelled. Reading will continue."
                : "Sleep timer cancelled. Nothing was being read aloud.");
    }

    void finished(String message) {
        handler.removeCallbacks(end);
        handler.removeCallbacks(oneMinute);
        on = false;
        continueAfterPage = false;
        autoReading = false;
        host.stopReading();
        host.onTimerChanged();
        host.announce(message);
    }

    /** The page has been read to the end while the timer runs: turn to the next page. */
    void advance() {
        if (!autoOn()) return;
        if (on && SystemClock.uptimeMillis() >= endAt) { finished("Sleep timer ended. Reading stopped."); return; }
        if (!host.hasNextPage()) {
            if (on) finished("End of the document. Sleep timer stopped.");
            else { host.onTimerChanged(); host.announce("End of the document."); }
            return;
        }
        continueAfterPage = true;
        host.nextPage();
    }

    /** After a page turn made for reading: start reading it, or skip a page with no text. */
    void maybeAutoRead() {
        if (!autoOn() || !continueAfterPage) return;
        continueAfterPage = false;
        final int pg = host.pageIndex();
        if (!host.pageHasText()) {
            if (++skips > 5) { finished("Several pages in a row have no text. Reading stopped."); return; }
            handler.postDelayed(new Runnable() {
                @Override public void run() { if (autoOn() && host.pageIndex() == pg) advance(); }
            }, 600);
            return;
        }
        skips = 0;
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (autoOn() && host.pageIndex() == pg && !host.isSpeaking() && !manualPause) host.startReading();
            }
        }, 1500);
    }

    /** Stops everything: used when the screen goes away. */
    void stopAll() {
        on = false;
        continueAfterPage = false;
        autoReading = false;
        handler.removeCallbacksAndMessages(null);
    }

    static String minutesText(int minutes) {
        if (minutes < 60) return minutes + (minutes == 1 ? " minute" : " minutes");
        int h = minutes / 60, m = minutes % 60;
        String out = h + (h == 1 ? " hour" : " hours");
        if (m > 0) out += " and " + m + (m == 1 ? " minute" : " minutes");
        return out;
    }
}
