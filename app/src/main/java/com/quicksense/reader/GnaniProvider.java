package com.quicksense.reader;

/** Gnani.ai, through the relay. No key on the phone, and its voices come from the relay. */
final class GnaniProvider extends RelayTtsProvider {
    @Override String id() { return TtaStore.PROVIDER_GNANI; }
    @Override String name() { return "Gnani"; }
    @Override String relayProvider() { return "gnani"; }
    @Override String builtInDefault() { return "Shivani"; }

    @Override String describe() { return "Gnani, online, through the relay"; }
}
