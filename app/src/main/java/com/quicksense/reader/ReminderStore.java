package com.quicksense.reader;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Reminders: stored in a private preference, scheduled with the alarm service. */
final class ReminderStore {
    static final class Item {
        int id;
        String title;
        long time;
        int repeat; // 0 none, 1 daily, 2 weekly
    }

    private ReminderStore() {}

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("reminders", Context.MODE_PRIVATE); }

    static synchronized List<Item> list(Context c) {
        List<Item> out = new ArrayList<Item>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("items", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Item it = new Item();
                it.id = o.getInt("id");
                it.title = o.getString("title");
                it.time = o.getLong("time");
                it.repeat = o.optInt("repeat", 0);
                out.add(it);
            }
        } catch (Exception ignored) {}
        Collections.sort(out, new Comparator<Item>() {
            @Override public int compare(Item a, Item b) { return a.time < b.time ? -1 : (a.time > b.time ? 1 : 0); }
        });
        return out;
    }

    private static void save(Context c, List<Item> items) {
        JSONArray a = new JSONArray();
        try {
            for (Item it : items) a.put(new JSONObject().put("id", it.id).put("title", it.title).put("time", it.time).put("repeat", it.repeat));
        } catch (Exception ignored) {}
        sp(c).edit().putString("items", a.toString()).apply();
    }

    static synchronized Item add(Context c, String title, long time) { return add(c, title, time, 0); }

    static synchronized Item add(Context c, String title, long time, int repeat) {
        List<Item> items = list(c);
        int next = sp(c).getInt("next", 1);
        sp(c).edit().putInt("next", next + 1).apply();
        Item it = new Item();
        it.id = next;
        it.title = title;
        it.time = time;
        it.repeat = repeat;
        items.add(it);
        save(c, items);
        schedule(c, it);
        return it;
    }

    static synchronized void remove(Context c, int id) {
        List<Item> items = list(c);
        for (int i = items.size() - 1; i >= 0; i--) if (items.get(i).id == id) items.remove(i);
        save(c, items);
        cancel(c, id);
    }

    /** Changes a saved reminder in place, and moves its alarm to the new time. */
    static synchronized void update(Context c, int id, String title, long time, int repeat) {
        List<Item> items = list(c);
        for (Item it : items) {
            if (it.id != id) continue;
            it.title = title;
            it.time = time;
            it.repeat = repeat;
            save(c, items);
            cancel(c, id);
            schedule(c, it);
            return;
        }
    }

    static synchronized Item find(Context c, int id) {
        for (Item it : list(c)) if (it.id == id) return it;
        return null;
    }

    private static PendingIntent pending(Context c, int id, String title) {
        Intent i = new Intent(c, ReminderReceiver.class);
        i.setAction("com.quicksense.reader.REMINDER");
        i.putExtra("id", id);
        i.putExtra("title", title);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(c, id, i, flags);
    }

    /** True when the phone allows exact alarms (always true below Android 12 and with USE_EXACT_ALARM). */
    static boolean exactAllowed(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
    }

    static void schedule(Context c, Item it) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = pending(c, it.id, it.title);
        try {
            if (exactAllowed(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it.time, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it.time, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it.time, pi);
        }
    }

    static void cancel(Context c, int id) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.cancel(pending(c, id, ""));
    }

    /** A repeating reminder that has fired moves to its next time and is scheduled again. */
    static synchronized void advance(Context c, int id) {
        List<Item> items = list(c);
        for (Item it : items) {
            if (it.id != id || it.repeat == 0) continue;
            long step = it.repeat == 2 ? 7L * 24 * 3600 * 1000 : 24L * 3600 * 1000;
            long now = System.currentTimeMillis();
            while (it.time <= now + 2000) it.time += step;
            save(c, items);
            schedule(c, it);
            return;
        }
    }

    /** What a restore left: how many reminders came back, how many are set, how many have passed. */
    static final class RestoreReport {
        int total, scheduled, expired;
        String words() {
            if (total == 0) return "There were no reminders in the backup.";
            StringBuilder sb = new StringBuilder();
            sb.append(total).append(total == 1 ? " reminder was restored. " : " reminders were restored. ");
            sb.append(scheduled).append(scheduled == 1 ? " was scheduled. " : " were scheduled. ");
            if (expired == 0) sb.append("None have passed.");
            else sb.append(expired).append(expired == 1 ? " has already passed." : " have already passed.");
            return sb.toString();
        }
    }

    /**
     * After a restore: reload what came back, set the ones still to come, leave the passed ones in the
     * list without setting them, and count both. Scheduling uses each reminder's own request code, so
     * running this twice updates the same alarm instead of adding a second one.
     */
    static synchronized RestoreReport afterRestore(Context c) {
        RestoreReport r = new RestoreReport();
        long now = System.currentTimeMillis();
        List<Item> items = list(c);
        r.total = items.size();
        for (Item it : items) {
            if (it.repeat > 0) {
                if (it.time <= now) advance(c, it.id);
                schedule(c, it);
                r.scheduled++;
            } else if (it.time > now) {
                schedule(c, it);
                r.scheduled++;
            } else {
                r.expired++;
            }
        }
        return r;
    }

    /** After a restart: set every future reminder again. Past ones stay in the list. */
    static void rescheduleAll(Context c) {
        long now = System.currentTimeMillis();
        for (Item it : list(c)) {
            if (it.repeat > 0 && it.time <= now) advance(c, it.id);
            else if (it.time > now) schedule(c, it);
        }
    }
}
