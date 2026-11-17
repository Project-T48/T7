/*
 *
 */
package com.projectt48.T7.api;

import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.interfaces.httpCall;
import com.projectt48.T7.interfaces.incidentListener;
import com.projectt48.T7.interfaces.wsConnection;
import com.projectt48.T7.part.httpCallJdk;
import com.projectt48.T7.part.wsConnectionJdk;
import com.projectt48.T7.part.transport;

/**
 * Le point d'entrée d'une application dans T7.
 *
 * <pre>{@code
 * clientT7 client = new clientT7("https://hif-beta.project-t48.com/", myStorage);
 * var outcome = client.accounts().login(email, password);
 * }</pre>
 *
 * <p>Deux choses seulement sont demandées à l'hôte : l'adresse du serveur, et où ranger les jetons.
 * Tout le reste — chiffrement, enveloppe, session, reprise après un 401 — se passe derrière cette
 * façade. C'est ce qui permet à la même bibliothèque de servir une application Android et une
 * application web sans qu'aucune ne connaisse le protocole.
 *
 * <p>Une instance est bâtie une fois et partagée : elle porte un client HTTP dont le pool de
 * connexions n'a d'intérêt que s'il est réutilisé.
 */
public final class clientT7 {

    private final transport transport;
    private final accounts accounts;
    private final stream stream;
    private final groups groups;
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

    /**
     * Client bâti sur le transport du JDK — le choix par défaut pour un hôte qui n'a pas de
     * préférence. <strong>Ne convient pas à Android</strong>, dont le SDK n'embarque pas
     * {@code java.net.http} : une application Android passe par l'autre constructeur.
     *
     * @param baseUrl adresse du serveur, en HTTPS — une adresse en clair est refusée, la charge
     *                chiffrée transportant sa propre clé
     * @param session où l'hôte range le jeton de session et le jeton d'appareil
     */
    public clientT7(String baseUrl, sessionStorage session) {
        this(baseUrl, session, new httpCallJdk(), new wsConnectionJdk());
    }

    /**
     * Client bâti sur les transports de l'hôte : c'est par là que l'application Android branche son
     * OkHttp — pour HTTP comme pour le WebSocket —, et qu'une application déjà outillée garde ses
     * intercepteurs et son épinglage de certificat.
     */
    public clientT7(String baseUrl, sessionStorage session, httpCall network, wsConnection wsNetwork) {
        this.transport = new transport(baseUrl, session, maintenance.watch(obsolete.watch(origin.watch(network))));
        this.accounts = new accounts(this.transport, session);
        this.stream = new stream(wsAddress(baseUrl), session, wsNetwork, this.transport);
        this.stream.maintenance(maintenance);
        this.stream.obsolete(obsolete);
        this.stream.origin(origin);
        this.groups = new groups(this.transport);
        this.surveys = new surveys(this.transport);
        this.events = new events(this.transport);
        this.maps = new maps(this.transport, baseUrl);
        this.messages = new messages(this.transport);
        this.users = new users(this.transport);
        this.reports = new reports(this.transport);
        this.server = new server(this.transport);
        this.resources = new resources(baseUrl);
        this.identity = new identity(this.transport, session);
        this.alertHistory = new alertHistory(this.transport);
        this.mesh = new mesh(this.transport, this.stream);
    }

    /**
     * Créer un compte, ouvrir et fermer une session.
     */
    public accounts accounts() {
        return accounts;
    }

    /**
     * Le flux temps réel. Il exige une session déjà ouverte : le jeton voyage dans le handshake.
     */
    public stream stream() {
        return stream;
    }

    /**
     * Créer des groupes, s'y inscrire, en sortir.
     */
    public groups groups() {
        return groups;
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
     * Envoyer, modifier et relire des messages.
     */
    public messages messages() {
        return messages;
    }

    /**
     * Les profils publics — à ne pas confondre avec {@link #accounts()}, qui traite l'identité.
     */
    public users users() {
        return users;
    }

    /**
     * Signaler, et consulter l'état des signalements.
     */
    public reports reports() {
        return reports;
    }

    /**
     * Versions, nouveautés, cercles — ce qui ne dépend pas d'une session.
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

    /**
     * Branche l'écouteur des incidents techniques (réseau, code HTTP, réponse indéchiffrable ou d'une forme
     * inattendue) : il reçoit le point d'entrée, le motif et le détail, que {@code result.reason()} ne porte pas.
     */
    public void incidents(@org.jspecify.annotations.Nullable incidentListener listener) {
        transport.incidents(listener);
    }

    /**
     * Fait rouvrir par T10-rest les sessions ouvertes par {@code rest} : quand un appel de HiF reçoit un 401 et que
     * le jeton de renouvellement rangé est un {@code t10r_}, c'est {@link restAccounts#reopen()} qui est appelé,
     * sous le verrou du transport. {@code null} débranche.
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

    /** L'identité par serveur maître : documents gardés, ticket d'entrée, entrée sur un secondaire. */
    public identity identity() {
        return identity;
    }

    /** The alerts a session missed, kept by HiF (route {@code selectAlerts}). */
    public alertHistory alertHistory() {
        return alertHistory;
    }

    /**
     * Déduit l'adresse du flux de celle du serveur : même hôte, même chemin, protocole chiffré.
     * Une application n'a donc qu'une adresse à configurer, et ne peut pas en oublier une seconde.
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
