package com.quicksense.reader;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;

/** From Android 15 apps draw behind the status and navigation bars. This keeps every screen's content clear of them. */
public class QsApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Telemetry.init(this);
        // One line per failure, by kind only: the diagnostic report can then say what has been going
        // wrong without carrying a document, a note or a path into it.
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                try { ErrorLog.record(QsApp.this, e == null ? "Unknown" : e.getClass().getSimpleName()); } catch (Throwable ignored) { }
                if (previous != null) previous.uncaughtException(t, e);
            }
        });
        if (Build.VERSION.SDK_INT < 35) return;
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivityStarted(Activity a) {
                final View content = a.findViewById(android.R.id.content);
                if (content == null || content.getTag(R.id.qs_insets) != null) return;
                content.setTag(R.id.qs_insets, Boolean.TRUE);
                content.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                    @Override
                    public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                        android.graphics.Insets bars = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                        android.graphics.Insets ime = in.getInsets(WindowInsets.Type.ime());
                        v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
                        return WindowInsets.CONSUMED;
                    }
                });
                content.requestApplyInsets();
            }
            @Override public void onActivityResumed(Activity a) {}
            @Override public void onActivityPaused(Activity a) {}
            @Override public void onActivityStopped(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(Activity a) {}
        });
    }
}
