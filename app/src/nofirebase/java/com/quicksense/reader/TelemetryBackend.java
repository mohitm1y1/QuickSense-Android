package com.quicksense.reader;

import android.content.Context;

/** Used when the app is built without a Firebase project: nothing is collected and the consent question is not shown. */
final class TelemetryBackend {
    static final boolean AVAILABLE = false;
    private TelemetryBackend() {}
    static void setCollection(Context c, boolean on) {}
    static void event(Context c, String name) {}
}
