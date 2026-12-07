package com.quicksense.reader;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** The World clock tab: search any city or time zone, pin the ones you want, hear their time. Works offline. */
final class WorldClockTab implements ClockTab {
    private static final String[][] ALIASES = {
        {"Delhi", "Asia/Kolkata"}, {"New Delhi", "Asia/Kolkata"}, {"Mumbai", "Asia/Kolkata"}, {"Bangalore", "Asia/Kolkata"}, {"Hyderabad", "Asia/Kolkata"},
        {"Chennai", "Asia/Kolkata"}, {"Lucknow", "Asia/Kolkata"}, {"Pune", "Asia/Kolkata"}, {"India", "Asia/Kolkata"}, {"London", "Europe/London"},
        {"New York", "America/New_York"}, {"San Francisco", "America/Los_Angeles"}, {"Washington", "America/New_York"}, {"Beijing", "Asia/Shanghai"},
        {"Mecca", "Asia/Riyadh"}, {"Abu Dhabi", "Asia/Dubai"}, {"Islamabad", "Asia/Karachi"}, {"Dhaka", "Asia/Dhaka"}, {"Kathmandu", "Asia/Kathmandu"},
        {"Colombo", "Asia/Colombo"}, {"Sydney", "Australia/Sydney"}, {"Tokyo", "Asia/Tokyo"}, {"Moscow", "Europe/Moscow"}, {"Singapore", "Asia/Singapore"}};
    private static List<String[]> all;
    private LinearLayout box, results, pinnedBox;
    private ClockActivity act;

    private static synchronized List<String[]> all() {
        if (all != null) return all;
        List<String[]> l = new ArrayList<>();
        for (String[] a : ALIASES) l.add(new String[] {a[0], a[1]});
        String[] ids = TimeZone.getAvailableIDs();
        java.util.Arrays.sort(ids);
        for (String id : ids) {
            if (!id.contains("/") || id.startsWith("Etc/") || id.startsWith("SystemV/") || id.startsWith("US/") || id.startsWith("Brazil/") || id.startsWith("Canada/")
                    || id.startsWith("Chile/") || id.startsWith("Mexico/")) continue;
            String city = id.substring(id.lastIndexOf('/') + 1).replace('_', ' ');
            l.add(new String[] {city, id});
        }
        all = l;
        return l;
    }

    private static List<String> pins(Context c) {
        List<String> l = new ArrayList<>();
        String s = c.getSharedPreferences("worldclock", Context.MODE_PRIVATE).getString("pins", "");
        for (String p : s.split(";")) if (!p.isEmpty() && p.contains("|")) l.add(p);
        return l;
    }

    private static void savePins(Context c, List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String p : l) sb.append(p).append(';');
        c.getSharedPreferences("worldclock", Context.MODE_PRIVATE).edit().putString("pins", sb.toString()).apply();
    }

    static String describe(String city, String id) {
        TimeZone tz = TimeZone.getTimeZone(id);
        long now = System.currentTimeMillis();
        SimpleDateFormat f = new SimpleDateFormat("EEEE h:mm a", Locale.US);
        f.setTimeZone(tz);
        int diff = (tz.getOffset(now) - TimeZone.getDefault().getOffset(now)) / 60000;
        String rel;
        if (diff == 0) rel = "same time as you";
        else {
            int m = Math.abs(diff);
            String d = (m / 60 > 0 ? m / 60 + (m / 60 == 1 ? " hour" : " hours") : "") + (m % 60 > 0 ? (m / 60 > 0 ? " " : "") + m % 60 + " minutes" : "");
            rel = d + (diff > 0 ? " ahead of you" : " behind you");
        }
        return city + ", " + f.format(new Date(now)) + ", " + rel;
    }

    @Override
    public void show(final ClockActivity a, LinearLayout b) {
        act = a;
        box = b;
        pinnedBox = new LinearLayout(a);
        pinnedBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(pinnedBox);
        box.addView(Ui.text(a, "Search city or time zone", 20, true));
        final EditText q = new EditText(a);
        q.setHint("Search city");
        q.setContentDescription("Search city");
        q.setTextSize(22);
        q.setSingleLine(true);
        box.addView(q);
        results = new LinearLayout(a);
        results.setOrientation(LinearLayout.VERTICAL);
        box.addView(results);
        q.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) {}
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) {}
            @Override public void afterTextChanged(Editable s) { search(s.toString()); }
        });
        drawPinned();
        search("");
    }

    private void drawPinned() {
        pinnedBox.removeAllViews();
        List<String> p = pins(act);
        android.widget.TextView hd = Ui.text(act, p.isEmpty() ? "No saved cities yet. Search below and press a city to save it." : "Saved cities", 24, true);
        hd.setTypeface(null, android.graphics.Typeface.BOLD);
        hd.setAccessibilityHeading(true);
        pinnedBox.addView(hd);
        for (String s : p) {
            final String city = s.substring(0, s.indexOf('|')), id = s.substring(s.indexOf('|') + 1);
            android.widget.TextView t = Ui.text(act, describe(city, id), 20, true);
            pinnedBox.addView(t);
            Button rm = Ui.bigButton(act, "Remove " + city, "Remove " + city, 0xFF455A64);
            rm.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    List<String> l = pins(act);
                    l.remove(city + "|" + id);
                    savePins(act, l);
                    act.say(city + " removed.");
                    drawPinned();
                }
            });
            pinnedBox.addView(rm);
        }
    }

    private void search(String text) {
        results.removeAllViews();
        String q = text.trim().toLowerCase(Locale.US).replace('_', ' ');
        int n = 0;
        for (String[] e : all()) {
            if (!q.isEmpty() && !e[0].toLowerCase(Locale.US).contains(q) && !e[1].toLowerCase(Locale.US).replace('_', ' ').contains(q)) continue;
            if (q.isEmpty() && n >= 8) break;
            if (n >= 30) break;
            n++;
            final String city = e[0], id = e[1];
            String label = describe(city, id);
            Button bt = Ui.bigButton(act, city + "\n" + label.substring(city.length() + 2), "Save " + label, 0xFF1565C0);
            bt.setTextSize(18);
            bt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    List<String> l = pins(act);
                    String key = city + "|" + id;
                    if (l.contains(key)) { act.say(city + " is already saved."); return; }
                    l.add(key);
                    savePins(act, l);
                    act.say(city + " saved. " + describe(city, id) + ".");
                    drawPinned();
                }
            });
            results.addView(bt);
        }
        if (n == 0) results.addView(Ui.text(act, "No city found. Try another spelling.", 18, true));
    }

    @Override public void hide() {}
}
