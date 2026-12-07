package com.quicksense.reader;

/** Small shared helpers for the simple screens. */
final class Ui {
    private Ui() {}

    static android.widget.Button bigButton(android.content.Context c, String label, String desc, int color) {
        android.widget.Button b = new android.widget.Button(c);
        float d = c.getResources().getDisplayMetrics().density;
        b.setText(label);
        b.setContentDescription(desc);
        b.setTextSize(22);
        b.setTypeface(null, android.graphics.Typeface.BOLD);
        b.setTextColor(0xFFFFFFFF);
        b.setAllCaps(false);
        b.setMinHeight(Math.round(76 * d));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(18 * d);
        b.setBackground(g);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Math.round(10 * d), 0, Math.round(4 * d));
        b.setLayoutParams(lp);
        return b;
    }

    static android.widget.TextView text(android.content.Context c, String t, int sp, boolean focusable) {
        android.widget.TextView v = new android.widget.TextView(c);
        v.setText(t);
        v.setTextSize(sp);
        v.setFocusable(focusable);
        return v;
    }

    /** Vertical page in a scroll view, with a coloured banner at the top. Returns the content column. */
    static android.widget.LinearLayout page(android.app.Activity a, String title, String subtitle) {
        float d = a.getResources().getDisplayMetrics().density;
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        android.widget.LinearLayout col = new android.widget.LinearLayout(a);
        col.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = Math.round(20 * d);
        android.widget.LinearLayout banner = new android.widget.LinearLayout(a);
        banner.setOrientation(android.widget.LinearLayout.VERTICAL);
        banner.setPadding(pad, Math.round(36 * d), pad, pad);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[] {0xFF4527A0, 0xFF1565C0});
        g.setCornerRadii(new float[] {0, 0, 0, 0, 28 * d, 28 * d, 28 * d, 28 * d});
        banner.setBackground(g);
        android.widget.TextView t = text(a, title, 34, true);
        t.setTextColor(0xFFFFFFFF);
        t.setAccessibilityHeading(true);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        banner.addView(t);
        if (subtitle != null) {
            android.widget.TextView s = text(a, subtitle, 16, true);
            s.setTextColor(0xFFFFFFFF);
            s.setContentDescription(subtitle);
            banner.addView(s);
        }
        col.addView(banner);
        android.widget.LinearLayout body = new android.widget.LinearLayout(a);
        body.setOrientation(android.widget.LinearLayout.VERTICAL);
        body.setPadding(pad, pad, pad, pad);
        col.addView(body);
        sv.addView(col);
        a.setContentView(sv);
        return body;
    }
}
