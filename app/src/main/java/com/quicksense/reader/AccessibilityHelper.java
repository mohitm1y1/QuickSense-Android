package com.quicksense.reader;

import android.view.View;

/**
 * Everything that speaks to the person outside the page itself: announcements, and moving the focus
 * where the next thing to do is. One place, so a message cannot be said on the wrong screen and a
 * message can never be said twice.
 */
final class AccessibilityHelper {
    interface Host {
        /** True while the Listen screen is open: its own status line carries the messages. */
        boolean listening();
        void setListenStatus(String message);
        /** Where to announce when the Listen screen is not open. */
        View announceView();
    }

    private final Host host;

    AccessibilityHelper(Host host) { this.host = host; }

    /** Says a message that states what actually happened. */
    void announce(String message) {
        if (message == null || message.isEmpty()) return;
        if (host.listening()) {
            host.setListenStatus(message);
            return;
        }
        View v = host.announceView();
        if (v != null) v.announceForAccessibility(message);
    }

    /** Puts the reading cursor on the control the person should use next. */
    void focus(View v) {
        if (v == null) return;
        v.setFocusable(true);
        v.requestFocus();
        v.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
    }
}
