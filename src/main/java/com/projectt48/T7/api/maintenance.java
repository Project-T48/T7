package com.projectt48.T7.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T7.interfaces.httpCall;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * Le serveur est-il en maintenance ? HiF en mode d'urgence (une base injoignable, ou une maintenance demandée par
 * ses développeurs) répond à chaque appel {@code 503 {"error":"maintenance","retryAfter":N}} et ferme le flux en
 * {@code 1013 maintenance}.
 *
 * <p>T7 le voit sur chaque réponse qui passe par le client ({@link #watch}) et à la fermeture du flux, et le dit à
 * l'hôte une fois au début et une fois à la fin ({@link listener}) : l'hôte affiche « serveur en maintenance » et
 * continue simplement d'appeler — la première réponse ordinaire met fin à la maintenance. Rien n'est réessayé ici :
 * les réessais de l'hôte et la politique de reconnexion du flux s'en chargent, le {@code Retry-After} n'étant qu'une
 * indication.
 */
public final class maintenance {

    /** Le motif avec lequel HiF ferme le flux pendant sa maintenance. */
    public static final String REASON = "maintenance";

    /** Le code d'erreur du corps que HiF répond pendant sa maintenance. */
    static final String ERROR = "maintenance";

    /** Prévenu quand la maintenance commence et quand elle finit. */
    public interface listener {
        /**
         * @param active            le serveur est en maintenance
         * @param retryAfterSeconds quand il a dit de rappeler, en secondes ; 0 à la fin ou s'il ne l'a pas dit
         */
        void changed(boolean active, long retryAfterSeconds);
    }

    private volatile boolean active;
    private volatile long retryAfterSeconds;
    private volatile @Nullable listener listener;

    maintenance() {
    }

    /** Le serveur est-il en maintenance, d'après la dernière réponse ? */
    public boolean active() {
        return active;
    }

    /** Ce que le serveur a dit du prochain appel, en secondes ; 0 hors maintenance. */
    public long retryAfterSeconds() {
        return active ? retryAfterSeconds : 0;
    }

    /** Branche l'écouteur des changements ; {@code null} débranche. */
    public void listener(@Nullable listener listener) {
        this.listener = listener;
    }

    /**
     * Enveloppe un transport pour que chaque réponse soit regardée : un hôte qui bâtit lui-même son
     * {@link restAccounts} y fait passer son transport aussi, pour qu'une connexion refusée dise « maintenance ».
     */
    public httpCall watch(httpCall network) {
        return new httpCall() {
            @Override
            public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
                return seen(network.post(url, headers, form));
            }

            @Override
            public httpResponse request(String method, String url, Map<String, String> headers,
                                        @Nullable String jsonBody) {
                return seen(network.request(method, url, headers, jsonBody));
            }
        };
    }

    /** Une réponse : un refus de maintenance commence (ou prolonge) l'état, toute autre réponse du serveur y met fin. */
    httpCall.httpResponse seen(httpCall.httpResponse response) {
        if (response == null || response.networkDown()) return response;
        if (response.code() == 503) {
            final long retryAfter = maintenanceRetryAfter(response.body());
            if (retryAfter >= 0) {
                set(true, retryAfter);
                return response;
            }
        }
        set(false, 0);
        return response;
    }

    /** Le flux est fermé : par HiF pour sa maintenance, ou pour autre chose (qui n'en dit rien). */
    void streamClosed(int code, @Nullable String reason) {
        if (code == 1013 && REASON.equals(reason)) set(true, retryAfterSeconds);
    }

    /** Le flux s'est ouvert : le serveur sert de nouveau. */
    void streamOpened() {
        set(false, 0);
    }

    private void set(boolean nowActive, long retryAfter) {
        final boolean changed;
        synchronized (this) {
            changed = active != nowActive;
            active = nowActive;
            retryAfterSeconds = nowActive ? Math.max(0, retryAfter) : 0;
        }
        final listener current = listener;
        if (changed && current != null) {
            try {
                current.changed(nowActive, retryAfterSeconds);
            } catch (RuntimeException ignored) {
                // l'écouteur d'un hôte ne doit pas casser l'appel qui apporte la nouvelle
            }
        }
    }

    /** Le {@code retryAfter} d'un corps de maintenance (0 s'il manque), ou -1 si le corps n'en est pas un. */
    static long maintenanceRetryAfter(@Nullable String body) {
        if (body == null || body.isBlank()) return -1;
        try {
            final JsonElement parsed = JsonParser.parseString(body);
            if (!parsed.isJsonObject()) return -1;
            final JsonObject object = parsed.getAsJsonObject();
            if (!object.has("error") || !ERROR.equals(object.get("error").getAsString())) return -1;
            return object.has("retryAfter") ? Math.max(0, object.get("retryAfter").getAsLong()) : 0;
        } catch (RuntimeException notJson) {
            return -1;
        }
    }
}
