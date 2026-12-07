package com.quicksense.reader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Small client for the public Wikipedia APIs (no key). Always call from a background thread. */
final class WikiApi {
    static final String[][] LANGS = {
            {"en", "English"}, {"hi", "Hindi"}, {"bn", "Bengali"}, {"ta", "Tamil"}, {"te", "Telugu"}, {"mr", "Marathi"},
            {"gu", "Gujarati"}, {"kn", "Kannada"}, {"ml", "Malayalam"}, {"pa", "Punjabi"}, {"ur", "Urdu"}, {"ne", "Nepali"},
            {"es", "Spanish"}, {"fr", "French"}, {"de", "German"}, {"pt", "Portuguese"}, {"it", "Italian"}, {"ru", "Russian"},
            {"ar", "Arabic"}, {"zh", "Chinese"}, {"ja", "Japanese"}, {"id", "Indonesian"}, {"tr", "Turkish"}};
    private static final String UA = "QuickSenseReader/1.4 (https://github.com/mohitm1y1/QuickSense-Android; accessibility document reader)";

    static final class Hit {
        String title;
        String snippet;
    }

    private WikiApi() {}

    static String langName(String code) {
        for (String[] l : LANGS) if (l[0].equals(code)) return l[1];
        return code;
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", "application/json");
        int code = c.getResponseCode();
        if (code != 200) { c.disconnect(); throw new Exception("HTTP " + code); }
        InputStream in = c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        long total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > 8L * 1024 * 1024) break;
            bo.write(buf, 0, n);
        }
        in.close();
        c.disconnect();
        return new String(bo.toByteArray(), "UTF-8");
    }

    static List<Hit> search(String lang, String term) throws Exception {
        String url = "https://" + lang + ".wikipedia.org/w/api.php?action=query&list=search&format=json&srlimit=15&srsearch=" + URLEncoder.encode(term, "UTF-8");
        JSONArray a = new JSONObject(get(url)).getJSONObject("query").getJSONArray("search");
        List<Hit> out = new ArrayList<Hit>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Hit h = new Hit();
            h.title = o.getString("title");
            h.snippet = android.text.Html.fromHtml(o.optString("snippet", ""), android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim();
            out.add(h);
        }
        return out;
    }

    /** Most-read pages of a recent day. Returns plain titles. */
    static List<String> trending(String lang) throws Exception {
        Exception last = null;
        for (int back = 1; back <= 3; back++) {
            Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            c.add(Calendar.DAY_OF_MONTH, -back);
            String url = String.format(Locale.US, "https://wikimedia.org/api/rest_v1/metrics/pageviews/top/%s.wikipedia/all-access/%04d/%02d/%02d",
                    lang, c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
            try {
                JSONArray a = new JSONObject(get(url)).getJSONArray("items").getJSONObject(0).getJSONArray("articles");
                List<String> out = new ArrayList<String>();
                for (int i = 0; i < a.length() && out.size() < 15; i++) {
                    String t = a.getJSONObject(i).getString("article").replace('_', ' ');
                    if (t.equals("Main Page") || t.contains(":") && (t.startsWith("Special") || t.startsWith("Wikipedia") || t.startsWith("Portal")
                            || t.startsWith("File") || t.startsWith("Help") || t.startsWith("Category") || t.startsWith("Template") || t.startsWith("Talk"))) continue;
                    if (t.equals("-") || t.equals("Special:Search")) continue;
                    out.add(t);
                }
                if (!out.isEmpty()) return out;
            } catch (Exception e) {
                last = e;
            }
        }
        throw last == null ? new Exception("none") : last;
    }

    /** The whole page as plain text. Returns {title, text}. */
    static String[] fetchTopic(String lang, String title) throws Exception {
        String url = "https://" + lang + ".wikipedia.org/w/api.php?action=query&prop=extracts&explaintext=1&exsectionformat=plain&redirects=1&format=json&titles="
                + URLEncoder.encode(title, "UTF-8");
        JSONObject pages = new JSONObject(get(url)).getJSONObject("query").getJSONObject("pages");
        java.util.Iterator<String> it = pages.keys();
        if (!it.hasNext()) throw new Exception("none");
        JSONObject p = pages.getJSONObject(it.next());
        String text = p.optString("extract", "").trim();
        if (text.isEmpty()) throw new Exception("empty");
        return new String[] {p.optString("title", title), text};
    }

    static String pageUrl(String lang, String title) {
        try {
            return "https://" + lang + ".wikipedia.org/wiki/" + URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("%2F", "/");
        } catch (Exception e) {
            return "https://" + lang + ".wikipedia.org/";
        }
    }

    /** Splits text into reading pages of about 3000 characters, at paragraph ends. */
    static List<String> paginate(String text) {
        List<String> pages = new ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        for (String para : text.replace("\r", "").split("\n+")) {
            String p = para.trim();
            if (p.isEmpty()) continue;
            for (String piece : TextTools.splitLong(p, 3000)) {
                if (cur.length() > 0 && cur.length() + piece.length() > 3000) { pages.add(cur.toString().trim()); cur.setLength(0); }
                cur.append(piece).append("\n\n");
            }
        }
        if (cur.length() > 0) pages.add(cur.toString().trim());
        return pages;
    }
}
