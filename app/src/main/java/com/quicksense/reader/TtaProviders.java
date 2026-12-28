package com.quicksense.reader;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The list of services. Adding a provider is one line here plus its own class. */
final class TtaProviders {
    private static final Map<String, TtaProvider> MADE = new LinkedHashMap<String, TtaProvider>();

    private TtaProviders() {}

    static synchronized List<TtaProvider> all(Context c) {
        List<TtaProvider> out = new ArrayList<TtaProvider>();
        // The phone voice first, then the services that need no key, then the ones that do.
        // Every service is listed the same way and nothing here is hidden or preferred.
        out.add(phone(c));
        out.add(make(c, "sarvam", new SarvamProvider()));
        out.add(make(c, "gnani", new GnaniProvider()));
        out.add(make(c, "eleven", new ElevenLabsProvider()));
        out.add(make(c, "custom", new CustomApiProvider()));
        // Azure and on-phone models are added here the same way when they are built.
        return out;
    }

    static synchronized TtaProvider byId(Context c, String id) {
        for (TtaProvider p : all(c)) if (p.id().equals(id)) return p;
        return phone(c);
    }

    private static synchronized TtaProvider make(Context c, String id, TtaProvider p) {
        TtaProvider old = MADE.get(id);
        if (old == null) { MADE.put(id, p); return p; }
        return old;
    }

    private static synchronized TtaProvider phone(Context c) {
        TtaProvider p = MADE.get("phone");
        if (p == null) { p = new PhoneTtsProvider(); MADE.put("phone", p); }
        return p;
    }
}
