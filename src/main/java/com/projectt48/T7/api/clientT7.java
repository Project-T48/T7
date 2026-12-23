/*
 *
 */
package com.projectt48.T7.api;

import com.projectt48.T7.internal.net.ContentsWatch;
import com.projectt48.T7.internal.net.ExclusionWatch;
import com.projectt48.T7.interfaces.incidentListener;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.internal.net.OkHttpNetwork;
import com.projectt48.T7.internal.net.httpCall;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.internal.net.wsConnection;
import com.projectt48.T7.net.Network;

/**
 * The entry point of an application into T7, for one Temple.
 *
 * <pre>{@code
 * Network network = Network.create(journal);          // once per process
 * clientT7 client = new clientT7("https://hif-beta.project-t48.com/", myStorage, network);
 * var outcome = client.accounts().login(email, password);
 * }</pre>
 *
 * <p>The host gives the address of the Temple, where the tokens are kept, and the network of its process. All the
 * rest (encryption, envelope, session, renewal after a 401) happens behind this facade: the same library serves an
 * Android application and any other client without either knowing the protocol.
 */
public final class clientT7 {

    private final String baseUrl;
    private final sessionStorage session;
    private final httpCall network;
    private final transport transport;
    private final accounts accounts;
    private final stream stream;
    private final groups groups;
    private final people people;
    private final surveys surveys;
    private final events events;
    private final maps maps;
    private final messages messages;
    private final users users;
    private final reports reports;
    private final server server;
    private final resources resources;
    private final identity identity;
    private final alertHistory alertHistory;
    private final mesh mesh;
    private final maintenance maintenance = new maintenance();
    private final obsolete obsolete = new obsolete();
    private final origin origin = new origin();
    private final ExclusionWatch excluded = new ExclusionWatch();
    private final exclusion exclusion = new exclusion(excluded);
    private final ContentsWatch contents = new ContentsWatch();
    private final underground underground = new underground(contents);

    /**
     * The client of the Sanctuary: its stream is watched closely ({@link Network.Liveness#ACTIVE}).
     *
     * @param baseUrl the address of the Temple, in HTTPS: an address in clear is refused, the encrypted payload
     *                carrying its own key
     * @param session where the host keeps the session token and the device token
     * @param network the network of the process, from {@link Network#create}
     */
    public clientT7(String baseUrl, sessionStorage session, Network network) {
        this(baseUrl, session, network, Network.Liveness.ACTIVE);
    }

    /**
     * A client whose stream is watched as {@code liveness} says: {@link Network.Liveness#LIGHT} for a Shrine.
     */
    public clientT7(String baseUrl, sessionStorage session, Network network, Network.Liveness liveness) {
        this(baseUrl, session, OkHttpNetwork.of(network).calls(), OkHttpNetwork.of(network).streams(liveness));
    }

    /** A client on given wires: the tests of T7 plug their scripted servers here. */
    clientT7(String baseUrl, sessionStorage session, httpCall network, wsConnection wsNetwork) {
        this.baseUrl = baseUrl;
        this.session = session;
        this.network = network;
        this.transport = new transport(baseUrl, session, contents.watch(excluded.watch(
                maintenance.watch(obsolete.watch(origin.watch(network))))));
        this.accounts = new accounts(this.transport, session);
        this.stream = new stream(wsAddress(baseUrl), session, wsNetwork, this.transport);
        this.stream.maintenance(maintenance);
        this.stream.obsolete(obsolete);
        this.stream.origin(origin);
        this.stream.exclusion(excluded);
        this.stream.contents(contents);
        this.groups = new groups(this.transport);
        this.people = new people(this.transport);
        this.surveys = new surveys(this.transport);
        this.events = new events(this.transport);
        this.maps = new maps(this.transport, baseUrl);
        this.messages = new messages(this.transport);
        this.users = new users(this.transport);
        this.reports = new reports(this.transport);
        this.server = new server(this.transport);
        this.resources = new resources(baseUrl, network, session, obsolete, origin);
        this.identity = new identity(this.transport, session, this.resources);
        this.alertHistory = new alertHistory(this.transport);
        this.mesh = new mesh(this.transport, this.stream);
    }

    /**
     * Create an account, open and close a session.
     */
    public accounts accounts() {
        return accounts;
    }

    /**
     * The real-time stream. It requires a session already open: the token travels in the handshake.
     */
    public stream stream() {
        return stream;
    }

    /**
     * Create groups, join them, leave them.
     */
    public groups groups() {
        return groups;
    }

    /** The people of this HiF: find them, follow them (HiF SUIVIS-ESPACES.md). */
    public people people() {
        return people;
    }

    /** The surveys of the groups and of the administration (HiF APRES-TESTS.md §2). */
    public surveys surveys() {
        return surveys;
    }

    /** The events of the groups: create, answer, prove the presence (HiF APRES-TESTS.md §1). */
    public events events() {
        return events;
    }

    /** The map served by HiF, and the cities of the accounts and of the groups (HiF CARTE.md §3). */
    public maps maps() {
        return maps;
    }

    /**
     * Send, edit and read back messages.
     */
    public messages messages() {
        return messages;
    }

    /**
     * The public profiles — not to be confused with {@link #accounts()}, which deals with identity.
     */
    public users users() {
        return users;
    }

    /**
     * Report, and consult the state of the reports.
     */
    public reports reports() {
        return reports;
    }

    /**
     * Versions, news, circles — what does not depend on a session.
     */
    public server server() {
        return server;
    }

    /**
     * Whether the server is under maintenance (HiF in emergency mode): seen on every answer and on the closing of
     * the stream; the host plugs a listener to show it.
     */
    public maintenance maintenance() {
        return maintenance;
    }

    /**
     * The minimum version of T8 (HiF APRES-TESTS.md §13): the host gives its own version (sent on every call), and
     * plugs a listener told when HiF refuses it as too old.
     */
    public obsolete obsolete() {
        return obsolete;
    }

    /**
     * The server meant (HiF APRES-TESTS.md §20): the host gives the public address of the server it means (sent on
     * every call and on the opening of the stream), and plugs a listener told when another server answers.
     */
    public origin origin() {
        return origin;
    }

    /** The exclusion of the account from this HiF, when its last tier leads there: until when. */
    public exclusion exclusion() {
        return exclusion;
    }

    /** The side the account is on: the contents of everyone, or the Underground (the 13th circle). */
    public underground underground() {
        return underground;
    }

    /**
     * Plugs in the listener of technical incidents (network, HTTP code, answer that cannot be decrypted or of an
     * unexpected form): it receives the entry point, the reason and the detail, which {@code result.reason()} does
     * not carry.
     */
    public void incidents(@org.jspecify.annotations.Nullable incidentListener listener) {
        transport.incidents(listener);
    }

    /**
     * The login through T10-rest on this Temple, in realm {@code realmId}: the same storage, the version of the
     * client and the Eclipse watch on each answer, and the reopening of its sessions (tokens {@code t10r_}) plugged
     * into this client. Built once per client and kept: each call builds a new one and plugs it in its place.
     */
    public restAccounts rest(String realmId) {
        final restAccounts rest = new restAccounts(baseUrl, realmId, session, maintenance.watch(obsolete.watch(network)));
        restRenewal(rest);
        return rest;
    }

    /**
     * Has T10-rest reopen the sessions opened through {@code rest}: when a HiF call receives a 401 and the stored
     * renewal token is a {@code t10r_}, {@link restAccounts#reopen()} is what gets called, under the transport's
     * lock. {@code null} unplugs it.
     */
    public void restRenewal(@org.jspecify.annotations.Nullable restAccounts rest) {
        transport.restRenewal(rest == null ? null : rest::reopen);
    }

    /**
     * The files of the resource server (profile photo, group background, message media, default
     * images): their addresses, the naming rule and the meaning of an upload answer. Pure, it does
     * not send anything: the host uploads and downloads with its own HTTP client, on the same base
     * address as every other call of this client.
     */
    public resources resources() {
        return resources;
    }

    /** The serverless groups: members linked by WebRTC, HiF only putting them in contact (HiF SANS-SERVEUR.md). */
    public mesh mesh() {
        return mesh;
    }

    /** Identity by master server: kept documents, entry ticket, entry on a secondary. */
    public identity identity() {
        return identity;
    }

    /** The alerts a session missed, kept by HiF (route {@code selectAlerts}). */
    public alertHistory alertHistory() {
        return alertHistory;
    }

    /**
     * Derives the stream's address from the server's: same host, same path, encrypted protocol. An application thus
     * has only one address to configure, and cannot forget a second one.
     */
    private static String wsAddress(String baseUrl) {
        if (baseUrl == null || !baseUrl.startsWith("https://")) {
            throw new IllegalArgumentException(
                    "Adresse refusée : T7 exige HTTPS. La charge chiffrée transporte sa propre clé, "
                            + "c'est TLS qui la protège — " + baseUrl);
        }
        return "wss://" + baseUrl.substring("https://".length());
    }
}
