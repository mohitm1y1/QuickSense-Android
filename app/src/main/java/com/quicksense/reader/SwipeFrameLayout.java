package com.quicksense.reader;

import android.content.Context;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ScrollView;

/**
 * Page area that changes page in four independent ways, so one of them always works:
 *  1. one finger fling left/right (TalkBack off),
 *  2. two real fingers moving sideways. TalkBack hands two finger swipes to the app as ordinary
 *     two pointer touches, so this works with TalkBack on,
 *  3. accessibility scroll actions (forward/backward, left/right, page left/right/up/down), which is how
 *     TalkBack's scroll gestures and its "scroll" menu items reach the app,
 *  4. "Next page" / "Previous page" in the TalkBack actions menu.
 * Forward/backward scroll the page first when it is taller than the screen, then change page.
 */
public class SwipeFrameLayout extends FrameLayout {

    public interface PageListener {
        void onPage(boolean next);
    }

    private PageListener listener;
    private ScrollView scroller;
    private final GestureDetector detector;
    private final AccessibilityManager am;
    private final int minDist;

    // two finger tracking
    private boolean twoActive;
    private boolean twoFired;
    private float startX, startY;

    public SwipeFrameLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        am = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        float density = context.getResources().getDisplayMetrics().density;
        minDist = Math.round(70 * density);
        final int flingDist = Math.round(80 * density);
        final int minVel = ViewConfiguration.get(context).getScaledMinimumFlingVelocity() * 4;
        detector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null || listener == null || twoActive) return false;
                float dx = e2.getX() - e1.getX();
                float dy = e2.getY() - e1.getY();
                if (Math.abs(dx) > flingDist && Math.abs(dx) > Math.abs(dy) * 1.5f && Math.abs(vx) > minVel) {
                    page(dx < 0); // swipe left = next page
                    return true;
                }
                return false;
            }
        });
        setFocusable(false);
    }

    public void setPageListener(PageListener l) { listener = l; }
    public void setScroller(ScrollView s) { scroller = s; }

    private boolean touchExploring() {
        return am != null && am.isEnabled() && am.isTouchExplorationEnabled();
    }

    private void track(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                twoActive = false;
                twoFired = false;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (ev.getPointerCount() == 2) {
                    twoActive = true;
                    twoFired = false;
                    startX = (ev.getX(0) + ev.getX(1)) / 2f;
                    startY = (ev.getY(0) + ev.getY(1)) / 2f;
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (twoActive && !twoFired && ev.getPointerCount() >= 2 && listener != null) {
                    float cx = (ev.getX(0) + ev.getX(1)) / 2f;
                    float cy = (ev.getY(0) + ev.getY(1)) / 2f;
                    float dx = cx - startX;
                    float dy = cy - startY;
                    if (Math.abs(dx) > minDist && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                        twoFired = true;
                        page(dx < 0); // two fingers left = next page
                    }
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
                if (ev.getPointerCount() <= 2) twoActive = false;
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                twoActive = false;
                break;
            default:
                break;
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        track(ev);
        singleSwipe(ev);
        return super.dispatchTouchEvent(ev);
    }

    // One finger sideways swipe, judged when the finger lifts. A screen reader that simulates a swipe
    // for its two finger "next page" gesture injects exactly this kind of touch, even slowly.
    private float downX, downY;
    private boolean multi;

    private void singleSwipe(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX(); downY = ev.getY(); multi = false;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                multi = true;
                break;
            case MotionEvent.ACTION_UP:
                if (!multi && !twoFired) {
                    float dx = ev.getX() - downX, dy = ev.getY() - downY;
                    if (Math.abs(dx) > minDist && Math.abs(dx) > Math.abs(dy) * 1.5f) page(dx < 0);
                }
                break;
            default:
                break;
        }
    }

    private boolean scrollPaging;
    public void setScrollPaging(boolean on) { scrollPaging = on; }

    private boolean scrollAction(boolean next) {
        int dir = next ? 1 : -1;
        if (scroller != null && scroller.canScrollVertically(dir)) {
            scroller.smoothScrollBy(0, dir * Math.max(1, Math.round(scroller.getHeight() * 0.85f)));
            return true;
        }
        // At the border of the page: only an explicit opt-in turns this into a page change, and never
        // within 2.5 s of the last page change.
        if (android.os.SystemClock.uptimeMillis() - lastChange < 2500) return true;
        return page(next);
    }

    private long lastChange;

    /** Page change from any gesture or accessibility action. Ignores repeats within 900 ms, so a screen
     *  reader cannot run through pages by itself. */
    private boolean page(boolean next) {
        if (listener == null) return false;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastChange < 900) return true;
        lastChange = now;
        listener.onPage(next);
        return true;
    }

    /**
     * Shared by the page area, its scroll container and every text line. It only ADDS the horizontal
     * scroll actions and the custom Next/Previous page actions. It never claims SCROLL_FORWARD or
     * SCROLL_BACKWARD (screen readers send those on their own while moving focus or reading on), so those
     * only scroll a tall page and never change page.
     */
    public final View.AccessibilityDelegate pageDelegate = new View.AccessibilityDelegate() {
        @Override
        public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(host, info);
            if (scrollPaging) {
                info.setScrollable(true);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            }
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT);
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(R.id.action_next_page, "Next page"));
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(R.id.action_prev_page, "Previous page"));
        }

        @Override
        public boolean performAccessibilityAction(View host, int action, Bundle args) {
            if (action == R.id.action_next_page) return page(true);
            if (action == R.id.action_prev_page) return page(false);
            if (scrollPaging && action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) return scrollAction(true);
            if (scrollPaging && action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return scrollAction(false);
            if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.getId()
                    || action == AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_RIGHT.getId()) return page(true);
            if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.getId()
                    || action == AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_LEFT.getId()) return page(false);
            return super.performAccessibilityAction(host, action, args);
        }
    };

    /** Heading delegate for Document view lines. */
    public final View.AccessibilityDelegate headingDelegate = new View.AccessibilityDelegate() {
        @Override
        public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
            pageDelegate.onInitializeAccessibilityNodeInfo(host, info);
            info.setHeading(true);
        }
        @Override
        public boolean performAccessibilityAction(View host, int action, Bundle args) {
            return pageDelegate.performAccessibilityAction(host, action, args);
        }
    };

    public void changePage(boolean next) { page(next); }
}
