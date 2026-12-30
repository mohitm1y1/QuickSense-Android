package com.quicksense.reader;

/**
 * What an utterance id says about a piece of a page, kept apart from the engine so it can be tested
 * on its own. An id looks like "s3-p7-2", and the last piece of a page ends in "-last".
 */
final class SpeechIds {
    private SpeechIds() {}

    /** The reading session an utterance belongs to, or -1 when the id is not one of ours. */
    static int session(String id) {
        if (id == null || !id.startsWith("s")) return -1;
        int dash = id.indexOf('-');
        if (dash <= 1) return -1;
        try { return Integer.parseInt(id.substring(1, dash)); } catch (Exception e) { return -1; }
    }

    /** The piece number inside an utterance id, or -1 when it cannot be read. */
    static int chunk(String id, int chunkCount) {
        if (id == null) return -1;
        if (id.endsWith("-last")) return Math.max(0, chunkCount - 1);
        try { return Integer.parseInt(id.substring(id.lastIndexOf('-') + 1)); } catch (Exception e) { return -1; }
    }

    /**
     * True when this id ends what was actually queued. The marked last piece always does. When the
     * engine refused the rest of the page, the last piece it did accept is the end instead, so a page
     * whose queue was cut short still finishes instead of leaving the screen saying it is reading.
     */
    static boolean isEnd(String id, int chunkCount, int lastQueued) {
        if (id == null) return false;
        if (id.endsWith("-last")) return true;
        int at = chunk(id, chunkCount);
        return at >= 0 && at == lastQueued;
    }
}
