package com.quicksense.reader;

import android.content.Context;
import android.os.Bundle;

import com.google.firebase.analytics.FirebaseAnalytics;
import com.google.firebase.crashlytics.FirebaseCrashlytics;

/** Firebase Analytics and Crashlytics. Collection is off in the manifest and only switched on after consent. */
final class TelemetryBackend {
    static final boolean AVAILABLE = true;
    private TelemetryBackend() {}

    static void setCollection(Context c, boolean on) {
        try { FirebaseAnalytics.getInstance(c).setAnalyticsCollectionEnabled(on); } catch (Throwable ignored) {}
        try { FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(on); } catch (Throwable ignored) {}
    }

    static void event(Context c, String name) {
        try {
            Bundle b = new Bundle();
            b.putString("feature", name);
            FirebaseAnalytics.getInstance(c).logEvent("feature_open", b);
        } catch (Throwable ignored) {}
    }
}
