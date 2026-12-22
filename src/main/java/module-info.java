/**
 * T7 — the client API of HiF, the core of every client (HiF T8-VERS-T7.md, decision M2).
 *
 * <p>What T7 does: encrypt the calls, present the session token, open the envelope of the answers and give typed
 * results; carry the network of the process (calls, streams, files), written on OkHttp 5 (decision M5). What it does
 * not do: decide where the host keeps its secrets, on which thread it takes the results back, nor how anything is
 * drawn.
 *
 * <p>It depends on the core {@code T6} for the exchanged models (it redefines none) and on
 * {@code globalEncrypt-vector} for the encryption, strictly the same on both sides of the wire.
 */
module com.projectt48.T7 {
    requires transitive com.projectt48.T6;
    requires com.projectt48.globalEncryptVector;
    requires com.projectt48.globalEncryptCore;
    requires com.google.gson;
    requires transitive org.jspecify;
    // the engine of the network (M5); transitive because Network.client() lends its client to the host (M6)
    requires transitive okhttp3;
    requires okio;

    exports com.projectt48.T7.api;
    exports com.projectt48.T7.interfaces;
    exports com.projectt48.T7.records;
    // the Vigil (meshNetwork, meshDocument) only, until they move in phase 9 of HiF T8-VERS-T7.md
    exports com.projectt48.T7.part;
    // what the host gives the client state: Store, Clock, Journal (HiF T8-VERS-T7.md, phase 0)
    exports com.projectt48.T7.host;
    // the network of the process: Network, Transfer, Reconnection (phase 1)
    exports com.projectt48.T7.net;
    // the state of the chat: Limbo, Murmur, drafts, the key of a Temple (phase 2)
    exports com.projectt48.T7.chat;
    // the inbox of the Herald (phase 2)
    exports com.projectt48.T7.herald;
    // the identity carried by the phone: Exodus, Crossing, Ark, Ruin, the Narthexes visited (phase 2)
    exports com.projectt48.T7.identity;
    // the stream of a Temple and its life: TempleSession (phase 3)
    exports com.projectt48.T7.temple;
    // the state of the account logged in and the circle rules: AccountState (phase 5)
    exports com.projectt48.T7.account;
    // the loading before the client opens: Startup (phase 7)
    exports com.projectt48.T7.startup;
    // the serverless groups of the account: Vigils (phase 9)
    exports com.projectt48.T7.vigil;
    exports com.projectt48.T7.map;
    // T7 looks like an API (owner, 2026-11-26): the exported packages show interfaces, records and aliases only; the
    // implementations live in com.projectt48.T7.internal…, never exported (ApiSurfaceTest)

    // Gson reads the models by reflection: the package must be open to it
    opens com.projectt48.T7.records to com.google.gson;
    // the stored forms of the client state (phase 2), read and written by Gson
    opens com.projectt48.T7.internal.chat to com.google.gson;
    opens com.projectt48.T7.internal.herald to com.google.gson;
    opens com.projectt48.T7.internal.identity to com.google.gson;
}
