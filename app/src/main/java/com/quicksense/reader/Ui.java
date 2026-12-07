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
    static android.widget.LinearLayout page(android.app.Activity a, String title, String subtitle, boolean bar, boolean help) {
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
        android.widget.LinearLayout root = new android.widget.LinearLayout(a);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        root.addView(sv, new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        if (bar) root.addView(bar(a, help));
        a.setContentView(root);
        return body;
    }

    /** A fixed row at the bottom with Back, then Help as the very last item. */
    static android.widget.LinearLayout bar(final android.app.Activity a, boolean help) {
        float d = a.getResources().getDisplayMetrics().density;
        android.widget.LinearLayout row = new android.widget.LinearLayout(a);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row.setPadding(Math.round(12 * d), Math.round(4 * d), Math.round(12 * d), Math.round(8 * d));
        android.widget.Button back = Ui.bigButton(a, "Back", "Back", 0xFF455A64);
        back.setMinHeight(Math.round(60 * d));
        back.setTextSize(20);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(Math.round(4 * d), 0, Math.round(4 * d), 0);
        back.setLayoutParams(lp);
        back.setOnClickListener(new android.view.View.OnClickListener() { @Override public void onClick(android.view.View v) { a.onBackPressed(); } });
        row.addView(back);
        if (help) {
            android.widget.Button h = Ui.bigButton(a, "Help", "Help", 0xFF6A1B9A);
            h.setMinHeight(Math.round(60 * d));
            h.setTextSize(20);
            android.widget.LinearLayout.LayoutParams lp2 = new android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp2.setMargins(Math.round(4 * d), 0, Math.round(4 * d), 0);
            h.setLayoutParams(lp2);
            h.setOnClickListener(new android.view.View.OnClickListener() {
                @Override public void onClick(android.view.View v) {
                    android.content.Intent i = new android.content.Intent(a, HelpActivity.class);
                    i.putExtra("key", a.getClass().getSimpleName());
                    a.startActivity(i);
                }
            });
            row.addView(h);
        }
        return row;
    }

    static android.widget.LinearLayout page(android.app.Activity a, String title, String subtitle) {
        return page(a, title, subtitle, true, true);
    }

    /** Adds the Back and Help bar under a screen that was built without Ui.page. */
    static void attachBar(android.app.Activity a) {
        android.view.ViewGroup c = a.findViewById(android.R.id.content);
        if (c == null || c.getChildCount() == 0) return;
        android.view.View root = c.getChildAt(0);
        c.removeView(root);
        android.widget.LinearLayout w = new android.widget.LinearLayout(a);
        w.setOrientation(android.widget.LinearLayout.VERTICAL);
        w.addView(root, new android.widget.LinearLayout.LayoutParams(android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        w.addView(bar(a, true));
        c.addView(w);
    }
}
