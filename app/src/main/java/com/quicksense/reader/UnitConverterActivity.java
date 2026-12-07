package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Unit Converter: offline units, and currencies with rates from api.frankfurter.dev. */
public class UnitConverterActivity extends Activity {
    // name, factor to the base unit (temperature is handled apart)
    private static final String[] CATS = {"Length", "Mass", "Volume", "Temperature", "Area", "Speed", "Time", "Data", "Currency"};
    private static final Object[][][] UNITS = {
        {{"Meter", 1.0}, {"Kilometer", 1000.0}, {"Centimeter", 0.01}, {"Millimeter", 0.001}, {"Mile", 1609.344}, {"Yard", 0.9144}, {"Foot", 0.3048}, {"Inch", 0.0254}, {"Nautical mile", 1852.0}},
        {{"Kilogram", 1.0}, {"Gram", 0.001}, {"Milligram", 0.000001}, {"Quintal", 100.0}, {"Tonne", 1000.0}, {"Pound", 0.45359237}, {"Ounce", 0.028349523125}, {"Stone", 6.35029318}},
        {{"Liter", 1.0}, {"Milliliter", 0.001}, {"Cubic meter", 1000.0}, {"US gallon", 3.785411784}, {"UK gallon", 4.54609}, {"US cup", 0.2365882365}, {"US fluid ounce", 0.0295735295625}, {"Tablespoon", 0.01478676478125}, {"Teaspoon", 0.00492892159375}},
        {{"Celsius", 1.0}, {"Fahrenheit", 1.0}, {"Kelvin", 1.0}},
        {{"Square meter", 1.0}, {"Square kilometer", 1000000.0}, {"Hectare", 10000.0}, {"Acre", 4046.8564224}, {"Square foot", 0.09290304}, {"Square yard", 0.83612736}, {"Square mile", 2589988.110336}},
        {{"Meter per second", 1.0}, {"Kilometer per hour", 1.0 / 3.6}, {"Mile per hour", 0.44704}, {"Knot", 0.514444444}, {"Foot per second", 0.3048}},
        {{"Second", 1.0}, {"Minute", 60.0}, {"Hour", 3600.0}, {"Day", 86400.0}, {"Week", 604800.0}, {"Year of 365 days", 31536000.0}},
        {{"Byte", 1.0}, {"Kilobyte", 1000.0}, {"Megabyte", 1000000.0}, {"Gigabyte", 1e9}, {"Terabyte", 1e12}, {"Kibibyte", 1024.0}, {"Mebibyte", 1048576.0}, {"Gibibyte", 1073741824.0}, {"Bit", 0.125}},
        {}
    };
    private static final String[][] COMMON = {{"USD", "United States Dollar"}, {"EUR", "Euro"}, {"INR", "Indian Rupee"}, {"GBP", "British Pound"}, {"JPY", "Japanese Yen"},
        {"AUD", "Australian Dollar"}, {"CAD", "Canadian Dollar"}, {"CHF", "Swiss Franc"}, {"CNY", "Chinese Yuan"}, {"AED", "UAE Dirham"}, {"SGD", "Singapore Dollar"}};

    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private int cat = 0;
    private int from = 0, to = 1;
    private String curFrom = "USD", curTo = "INR";
    private List<String[]> currencies = new ArrayList<String[]>();
    private Button catBtn, fromBtn, toBtn;
    private EditText value;
    private TextView result, status;
    private int seq;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        prefs = getSharedPreferences("unit_conv", MODE_PRIVATE);
        LinearLayout body = Ui.page(this, "Unit Converter", "Convert length, mass, volume, temperature, area, speed, time and data on the phone, with no internet. "
                + "Currency uses exchange rates from the free Frankfurter service, api.frankfurter.dev, which needs internet. "
                + "Rates are reference rates for information only, not for trading. The last rate is kept for offline use and its date is shown. "
                + "Choose a category, type a number, then choose the From and To units.");
        catBtn = Ui.bigButton(this, "", "Category", 0xFF558B2F);
        body.addView(catBtn);
        value = new EditText(this);
        value.setHint("Number");
        value.setContentDescription("Number to convert");
        value.setTextSize(24);
        value.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        value.setText("1");
        body.addView(value);
        fromBtn = Ui.bigButton(this, "", "From unit", 0xFF1E88E5);
        toBtn = Ui.bigButton(this, "", "To unit", 0xFF1E88E5);
        Button swap = Ui.bigButton(this, "Swap", "Swap units", 0xFF546E7A);
        body.addView(fromBtn);
        body.addView(toBtn);
        body.addView(swap);
        result = Ui.text(this, "", 24, true);
        result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(result);
        status = Ui.text(this, "", 16, true);
        body.addView(status);
        loadCurrencyCache();
        refreshLabels();
        catBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickCategory(); }
        });
        fromBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickUnit(true); }
        });
        toBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickUnit(false); }
        });
        swap.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isCurrency()) { String t = curFrom; curFrom = curTo; curTo = t; }
                else { int t = from; from = to; to = t; }
                refreshLabels();
                convert();
            }
        });
        value.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            @Override public void afterTextChanged(Editable e) { convert(); }
        });
        convert();
    }

    private boolean isCurrency() { return CATS[cat].equals("Currency"); }

    private String unitName(int c, int i) { return (String) UNITS[c][i][0]; }

    private String curLabel(String code) {
        for (String[] c : currencies) if (c[0].equals(code)) return code + ", " + c[1];
        return code;
    }

    private void refreshLabels() {
        catBtn.setText("Category: " + CATS[cat]);
        catBtn.setContentDescription("Category: " + CATS[cat] + ". Press to change");
        String f = isCurrency() ? curLabel(curFrom) : unitName(cat, from);
        String t = isCurrency() ? curLabel(curTo) : unitName(cat, to);
        fromBtn.setText("From: " + f);
        fromBtn.setContentDescription("From: " + f + ". Press to change");
        toBtn.setText("To: " + t);
        toBtn.setContentDescription("To: " + t + ". Press to change");
    }

    private void pickCategory() {
        new AlertDialog.Builder(this).setTitle("Category").setItems(CATS, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int which) {
                cat = which;
                from = 0;
                to = Math.min(1, Math.max(0, UNITS[cat].length - 1));
                if (isCurrency()) loadCurrencies();
                refreshLabels();
                convert();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void pickUnit(final boolean isFrom) {
        final String[] items;
        if (isCurrency()) {
            items = new String[currencies.size()];
            for (int i = 0; i < items.length; i++) items[i] = currencies.get(i)[0] + ", " + currencies.get(i)[1];
        } else {
            items = new String[UNITS[cat].length];
            for (int i = 0; i < items.length; i++) items[i] = unitName(cat, i);
        }
        new AlertDialog.Builder(this).setTitle(isFrom ? "From unit" : "To unit").setItems(items, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int which) {
                if (isCurrency()) { if (isFrom) curFrom = currencies.get(which)[0]; else curTo = currencies.get(which)[0]; }
                else if (isFrom) from = which; else to = which;
                refreshLabels();
                convert();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private static String fmt(double v) {
        if (v == 0) return "0";
        double a = Math.abs(v);
        if (a >= 1e15 || a < 1e-9) return String.format(Locale.US, "%.6e", v);
        String s = a >= 1000 ? String.format(Locale.US, "%.4f", v) : String.format(Locale.US, "%.8f", v);
        if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s;
    }

    private void convert() {
        status.setText("");
        String s = value.getText().toString().trim();
        double x;
        try { x = Double.parseDouble(s); } catch (Exception e) { result.setText(s.isEmpty() ? "Type a number." : "That is not a number."); return; }
        if (isCurrency()) { convertCurrency(x); return; }
        String fn = unitName(cat, from), tn = unitName(cat, to);
        double out;
        if (CATS[cat].equals("Temperature")) {
            double c;
            if (fn.equals("Celsius")) c = x; else if (fn.equals("Fahrenheit")) c = (x - 32) * 5 / 9; else c = x - 273.15;
            if (tn.equals("Celsius")) out = c; else if (tn.equals("Fahrenheit")) out = c * 9 / 5 + 32; else out = c + 273.15;
        } else {
            out = x * (Double) UNITS[cat][from][1] / (Double) UNITS[cat][to][1];
        }
        result.setText(fmt(x) + " " + fn + " = " + fmt(out) + " " + tn);
    }

    // ---- currency
    private void loadCurrencyCache() {
        currencies.clear();
        try {
            String j = prefs.getString("currencies", "");
            if (!j.isEmpty()) {
                JSONArray a = new JSONArray(j);
                for (int i = 0; i < a.length(); i++) currencies.add(new String[] {a.getJSONObject(i).getString("c"), a.getJSONObject(i).getString("n")});
            }
        } catch (Exception ignored) {}
        if (currencies.isEmpty()) for (String[] c : COMMON) currencies.add(c);
    }

    private static String get(String u) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "QuickSenseReader/1.6 (Android)");
        InputStream in = c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return new String(bo.toByteArray(), "UTF-8");
    }

    private void loadCurrencies() {
        if (prefs.getString("currencies", "").length() > 10) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONArray a = new JSONArray(get("https://api.frankfurter.dev/v2/currencies"));
                    final JSONArray keep = new JSONArray();
                    for (int i = 0; i < a.length(); i++) {
                        JSONObject o = a.getJSONObject(i);
                        if (!"currency".equals(o.optString("type", "currency"))) continue;
                        keep.put(new JSONObject().put("c", o.getString("iso_code")).put("n", o.optString("name", o.getString("iso_code"))));
                    }
                    if (keep.length() == 0) return;
                    prefs.edit().putString("currencies", keep.toString()).apply();
                    main.post(new Runnable() {
                        @Override
                        public void run() { if (!isDestroyed()) { loadCurrencyCache(); refreshLabels(); } }
                    });
                } catch (Exception ignored) {}
            }
        }).start();
    }

    private void convertCurrency(final double x) {
        if (curFrom.equals(curTo)) { result.setText(fmt(x) + " " + curFrom + " = " + fmt(x) + " " + curTo); return; }
        final String key = "rate:" + curFrom + ":" + curTo;
        final String f = curFrom, t = curTo;
        final int my = ++seq;
        String cached = prefs.getString(key, "");
        if (!cached.isEmpty()) showRate(x, f, t, cached, true);
        else result.setText("Getting the rate.");
        new Thread(new Runnable() {
            @Override
            public void run() {
                String line = null;
                try {
                    JSONArray a = new JSONArray(get("https://api.frankfurter.dev/v2/rates?base=" + f + "&quotes=" + t));
                    JSONObject o = a.getJSONObject(0);
                    line = o.getDouble("rate") + "|" + o.optString("date", "");
                    prefs.edit().putString(key, line).apply();
                } catch (Exception ignored) {}
                final String fl = line;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed() || my != seq) return;
                        if (fl != null) showRate(x, f, t, fl, false);
                        else if (prefs.getString(key, "").isEmpty()) result.setText("The rate could not be loaded. Check your internet and try again.");
                        else status.setText("No internet. This uses the last saved rate.");
                    }
                });
            }
        }).start();
    }

    private void showRate(double x, String f, String t, String line, boolean cachedOnly) {
        try {
            String[] p = line.split("\\|", -1);
            double rate = Double.parseDouble(p[0]);
            result.setText(fmt(x) + " " + f + " = " + fmt(x * rate) + " " + t);
            status.setText("Rate 1 " + f + " = " + fmt(rate) + " " + t + (p.length > 1 && !p[1].isEmpty() ? ", reference rate of " + p[1] : "")
                    + ". For information only." + (cachedOnly ? " Checking for a newer rate." : ""));
        } catch (Exception e) {
            result.setText("The rate could not be read.");
        }
    }
}
