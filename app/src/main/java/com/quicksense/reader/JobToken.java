package com.quicksense.reader;

/**
 * Which conversion job is the live one, kept apart from the screen so the rule can be tested.
 *
 * A job that was cancelled, or that a newer job has replaced, is over: its background thread may
 * finish its work but must never publish a file or change what the screen says.
 */
final class JobToken {
    private int seq;
    private boolean cancelled;

    /** Starts a new job and returns its number. */
    synchronized int start() {
        cancelled = false;
        return ++seq;
    }

    synchronized void cancel() { cancelled = true; }

    synchronized boolean isCancelled() { return cancelled; }

    /** True when the job with this number must not touch anything any more. */
    synchronized boolean over(int mine) { return cancelled || mine != seq; }
}
