package com.quicksense.reader;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Clock: alarms stored in a private preference and scheduled with the alarm service. Offline. */
final class ClockStore {
    private ClockStore() {}

    static final int TONES = 12;
    static final int SNOOZE_MINUTES = 10;
    static final String[] REPEAT_NAMES = {"Every day", "Only today", "Choose date", "Monday to Friday", "Monday to Saturday",
        "Only Monday", "Only Tuesday", "Only Wednesday", "Only Thursday", "Only Friday", "Only Saturday", "Only Sunday"};

    static final class Alarm {
        int id;
        boolean pm;
        int hour12 = 7;
        int minute;
        int mode; // index in REPEAT_NAMES
        long date; // midnight of the chosen day, when mode is Choose date
        String tone = "raw:1"; // "raw:N" for a bundled tone, "uri:..." for the phone's own, "" for the default alarm sound
        boolean enabled = true;
        int snoozes; // how many times the alarm may be snoozed: 0 is off, up to 5
    }

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("clock", Context.MODE_PRIVATE); }

    // ---------- storage
    static List<Alarm> list(Context c) {
        List<Alarm> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("alarms", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Alarm m = new Alarm();
                m.id = o.getInt("id");
                m.pm = o.optBoolean("pm");
                m.hour12 = o.optInt("h", 7);
                m.minute = o.optInt("m");
                m.mode = o.optInt("mode");
                m.date = o.optLong("date");
                m.tone = o.optString("tone", "raw:1");
                m.enabled = o.optBoolean("on", true);
                m.snoozes = o.optInt("sn", 0);
                out.add(m);
            }
        } catch (Exception ignored) {}
        java.util.Collections.sort(out, new java.util.Comparator<Alarm>() {
            @Override public int compare(Alarm x, Alarm y) { return Integer.compare(minutesOfDay(x), minutesOfDay(y)); }
        });
        return out;
    }

    static int minutesOfDay(Alarm a) { return ((a.hour12 % 12) + (a.pm ? 12 : 0)) * 60 + a.minute; }

    private static void saveAll(Context c, List<Alarm> l) {
        JSONArray a = new JSONArray();
        try {
            for (Alarm m : l) {
                JSONObject o = new JSONObject();
                o.put("id", m.id).put("pm", m.pm).put("h", m.hour12).put("m", m.minute).put("mode", m.mode)
                        .put("date", m.date).put("tone", m.tone).put("on", m.enabled).put("sn", m.snoozes);
                a.put(o);
            }
        } catch (Exception ignored) {}
        sp(c).edit().putString("alarms", a.toString()).apply();
    }

    static Alarm get(Context c, int id) {
        for (Alarm a : list(c)) if (a.id == id) return a;
        return null;
    }

    /** Saves a new or edited alarm (id 0 is new) and schedules it. */
    static Alarm put(Context c, Alarm a) {
        List<Alarm> l = list(c);
        if (a.id == 0) {
            int n = sp(c).getInt("next_id", 1);
            a.id = n;
            sp(c).edit().putInt("next_id", n + 1).apply();
            l.add(a);
        } else {
            for (int i = 0; i < l.size(); i++) if (l.get(i).id == a.id) l.set(i, a);
        }
        saveAll(c, l);
        sp(c).edit().putString("tone_default", a.tone).apply();
        schedule(c, a);
        return a;
    }

    static void remove(Context c, int id) {
        cancel(c, id);
        List<Alarm> l = list(c);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id == id) l.remove(i);
        saveAll(c, l);
    }

    static void setEnabled(Context c, int id, boolean on) {
        List<Alarm> l = list(c);
        for (Alarm a : l) if (a.id == id) {
            a.enabled = on;
            if (on && next(a, System.currentTimeMillis()) < 0) a.enabled = false; // a past one-time date cannot be turned on
            saveAll(c, l);
            schedule(c, a);
            return;
        }
    }

    static String defaultTone(Context c) { return sp(c).getString("tone_default", "raw:1"); }

    // ---------- time maths
    private static boolean matches(int mode, int dow) {
        if (mode == 0 || mode == 1) return true;
        if (mode == 3) return dow >= Calendar.MONDAY && dow <= Calendar.FRIDAY;
        if (mode == 4) return dow >= Calendar.MONDAY && dow <= Calendar.SATURDAY;
        if (mode >= 5 && mode <= 11) return dow == (mode == 11 ? Calendar.SUNDAY : mode - 3);
        return false;
    }

    /** The next time this alarm should ring after "now", or -1 when there is none (a date that has passed). */
    static long next(Alarm a, long now) {
        int h = (a.hour12 % 12) + (a.pm ? 12 : 0);
        Calendar base = Calendar.getInstance();
        if (a.mode == 2) {
            base.setTimeInMillis(a.date);
            base.set(Calendar.HOUR_OF_DAY, h); base.set(Calendar.MINUTE, a.minute); base.set(Calendar.SECOND, 0); base.set(Calendar.MILLISECOND, 0);
            return base.getTimeInMillis() > now ? base.getTimeInMillis() : -1;
        }
        base.setTimeInMillis(now);
        for (int i = 0; i < 8; i++) {
            Calendar d = (Calendar) base.clone();
            d.add(Calendar.DAY_OF_YEAR, i);
            d.set(Calendar.HOUR_OF_DAY, h); d.set(Calendar.MINUTE, a.minute); d.set(Calendar.SECOND, 0); d.set(Calendar.MILLISECOND, 0);
            if (d.getTimeInMillis() <= now) continue;
            if (matches(a.mode, d.get(Calendar.DAY_OF_WEEK))) return d.getTimeInMillis();
        }
        return -1;
    }

    /** "4 hours 35 minutes", rounded up to a whole minute. */
    static String span(long ms) {
        long tm = (ms + 59999) / 60000;
        if (tm < 1) return "less than a minute";
        long days = tm / 1440, hours = (tm % 1440) / 60, min = tm % 60;
        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append(days == 1 ? " day " : " days ");
        if (hours > 0) sb.append(hours).append(hours == 1 ? " hour " : " hours ");
        if (min > 0) sb.append(min).append(min == 1 ? " minute " : " minutes ");
        return sb.toString().trim();
    }

    static String snoozeText(int n) { return n <= 0 ? "Off" : n + (n == 1 ? " time" : " times"); }

    static String timeText(Alarm a) { return a.hour12 + ":" + (a.minute < 10 ? "0" : "") + a.minute + (a.pm ? " PM" : " AM"); }

    static String repeatText(Alarm a) {
        if (a.mode == 2) return java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(new java.util.Date(a.date));
        return REPEAT_NAMES[Math.max(0, Math.min(a.mode, REPEAT_NAMES.length - 1))];
    }

    // ---------- tones
    static String toneName(Context c, String tone) {
        if (tone == null || tone.isEmpty()) return "Default alarm sound";
        if (tone.startsWith("raw:")) return "Tone " + tone.substring(4);
        if (tone.startsWith("uri:")) {
            try {
                android.media.Ringtone r = android.media.RingtoneManager.getRingtone(c, Uri.parse(tone.substring(4)));
                String n = r == null ? null : r.getTitle(c);
                if (n != null && !n.isEmpty()) return n;
            } catch (Exception ignored) {}
            return "Your own tone";
        }
        return "Default alarm sound";
    }

    /** Resource id of a bundled placeholder tone. Swap a tone by replacing res/raw/alarm_tone_NN.* with a file of the same name. */
    static int toneRes(Context c, int n) {
        return c.getResources().getIdentifier(String.format(java.util.Locale.US, "alarm_tone_%02d", n), "raw", c.getPackageName());
    }

    // ---------- scheduling
    private static PendingIntent pi(Context c, String kind, int id, String tone, int code, int left) {
        Intent i = new Intent(c, AlarmReceiver.class);
        i.putExtra("kind", kind).putExtra("id", id).putExtra("tone", tone == null ? "" : tone).putExtra("left", left);
        return PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
    }

    private static void setClock(Context c, long t, PendingIntent op) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        Intent show = new Intent(c, ClockActivity.class);
        PendingIntent sp = PendingIntent.getActivity(c, 7, show, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        am.setAlarmClock(new AlarmManager.AlarmClockInfo(t, sp), op); // exact, also in Doze, and shown as the next alarm
    }

    static void schedule(Context c, Alarm a) {
        cancel(c, a.id);
        if (!a.enabled) return;
        long t = next(a, System.currentTimeMillis());
        if (t < 0) return;
        setClock(c, t, pi(c, "alarm", a.id, a.tone, 5000 + a.id, a.snoozes));
    }

    static void cancel(Context c, int id) {
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi(c, "alarm", id, "", 5000 + id, 0));
    }

    /** Called when an alarm has rung: one-time alarms switch off, repeating ones are set for the next day. */
    static void afterRing(Context c, int id) {
        List<Alarm> l = list(c);
        for (Alarm a : l) if (a.id == id) {
            if (a.mode == 1 || a.mode == 2) { a.enabled = false; saveAll(c, l); }
            else schedule(c, a);
            return;
        }
    }

    static void scheduleSnooze(Context c, String tone, int leftAfter) {
        setClock(c, System.currentTimeMillis() + SNOOZE_MINUTES * 60000L, pi(c, "snooze", 0, tone, 9001, leftAfter));
    }

    static void scheduleTimer(Context c, long at) { setClock(c, at, pi(c, "timer", 0, defaultTone(c), 9000, 0)); }

    static void cancelTimer(Context c) {
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi(c, "timer", 0, "", 9000, 0));
    }

    // ---------- timer state: 0 idle, 1 running, 2 paused
    static int timerState(Context c) {
        int s = sp(c).getInt("t_state", 0);
        if (s == 1 && sp(c).getLong("t_end", 0) <= System.currentTimeMillis()) { timerClear(c); return 0; }
        return s;
    }
    static long timerEnd(Context c) { return sp(c).getLong("t_end", 0); }
    static long timerRemain(Context c) { return sp(c).getLong("t_remain", 0); }
    static long timerTotal(Context c) { return sp(c).getLong("t_total", 0); }

    static void timerStart(Context c, long ms, long total) {
        long end = System.currentTimeMillis() + ms;
        sp(c).edit().putInt("t_state", 1).putLong("t_end", end).putLong("t_total", total).apply();
        scheduleTimer(c, end);
    }
    static void timerPause(Context c) {
        long rem = Math.max(0, sp(c).getLong("t_end", 0) - System.currentTimeMillis());
        cancelTimer(c);
        sp(c).edit().putInt("t_state", 2).putLong("t_remain", rem).apply();
    }
    static void timerClear(Context c) {
        cancelTimer(c);
        sp(c).edit().putInt("t_state", 0).putLong("t_end", 0).putLong("t_remain", 0).apply();
    }

    static void rescheduleAll(Context c) {
        for (Alarm a : list(c)) {
            if (a.enabled && next(a, System.currentTimeMillis()) < 0) { setEnabled(c, a.id, false); continue; }
            schedule(c, a);
        }
        if (timerState(c) == 1) scheduleTimer(c, timerEnd(c));
    }
}
