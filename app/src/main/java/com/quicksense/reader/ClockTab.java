package com.quicksense.reader;

import android.widget.LinearLayout;

/** One tab of the Clock screen. New tabs or settings go in a new class like these. */
interface ClockTab {
    /** Builds the tab's content into the box. Called again whenever the tab is shown or the screen resumes. */
    void show(ClockActivity a, LinearLayout box);

    /** Stops anything that updates the screen. */
    void hide();
}
