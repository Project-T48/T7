/*
 *
 */
package com.projectt48.T7.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.part.reader;
import com.projectt48.T7.part.transport;
import com.projectt48.T7.records.identityEntry;
import com.projectt48.T7.records.identityHeld;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * L'identité par serveur maître (IDENTITY.md de HiF) : le maître remet les documents signés que l'hôte garde et le
 * paquet d'entrée sur un secondaire ; le secondaire fait entrer l'identité sans joindre le maître.
 *
 * <p>Un client par serveur : {@link #held} et {@link #ticket} s'appellent sur le client du maître (session ouverte),
 * {@link #enter} sur celui du secondaire, à qui l'on remet le paquet que le maître a rendu. Aucun serveur ne parle à un
 * autre : c'est l'hôte qui porte le paquet.
 */
public final class identity {

    /** Préfixe du motif d'un refus d'entrée ; la suite est une raison stable ({@code REPLAYED}, {@code EXPIRED}…). */
    public static final String ENTRY_REFUSED = "entryRefused:";

    /** Ce serveur est le maître de l'identité : la connexion passe par le mot de passe ({@link accounts#login}). */
    public static final String SELF_MASTER = "selfMaster";

    private final transport transport;
    private final sessionStorage session;

    public identity(transport transport, sessionStorage session) {
        this.transport = transport;
        this.session = session;
    }

    /**
     * Sur le maître, session ouverte : la fiche publique, la copie complète du compte, la chaîne et les documents de
     * clés. À demander à chaque connexion. Motifs d'échec : {@code unknown} (ce serveur n'est pas le maître de
     * l'identité), {@code identity} (serveur pas prêt).
     */
    public result<identityHeld> held() {
        final serverResponse response = transport.call("identityDocuments", Map.of());
        if (!response.successful()) return result.failure(response.reason());
        final JsonObject held = reader.firstObject(response.data(), "Identity");
        if (held == null) return result.failure(serverResponse.REASON_UNREADABLE);
        final String id = text(held, "id");
        final String card = text(held, "card");
        final String copy = text(held, "copy");
        final List<String> chain = texts(held, "chain");
        final List<String> keys = texts(held, "keys");
        if (id == null || card == null || copy == null || chain == null || chain.isEmpty() || keys == null) {
            return result.failure(serverResponse.REASON_UNREADABLE);
        }
        return result.success(new identityHeld(id, held.get("version").getAsLong(), card, copy, chain, keys));
    }

    /**
     * Sur le maître, session ouverte : le paquet d'entrée sur le secondaire {@code aud} ({@code https://hôte[:port]}),
     * valable une minute et une seule fois. Motifs d'échec : {@code aud} (adresse invalide), {@code self} (le maître
     * lui-même), {@code unknown}, {@code identity}.
     */
    public result<List<String>> ticket(String aud) {
        final serverResponse response = transport.call("identityTicket", Map.of("aud", aud));
        if (!response.successful()) return result.failure(response.reason());
        final JsonObject ticket = reader.firstObject(response.data(), "Ticket");
        final List<String> bundle = ticket == null ? null : texts(ticket, "bundle");
        return bundle == null || bundle.isEmpty() ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(bundle);
    }

    /**
     * Sur le secondaire : présente le paquet rendu par {@link #ticket}. Acceptée, l'entrée range le jeton de session
     * dans le stockage de ce client et efface tout jeton de renouvellement (ce serveur n'en émet pas pour une identité
     * venue d'ailleurs). Motifs d'échec : {@link #ENTRY_REFUSED} suivi de la raison, {@link #SELF_MASTER},
     * {@code identity}.
     */
    public result<identityEntry> enter(List<String> bundle) {
        final JsonArray documents = new JsonArray();
        for (String document : bundle) documents.add(document);
        final serverResponse response = transport.call("identityEnter", Map.of("bundle", documents.toString()));
        if (!response.successful()) return result.failure(response.reason());
        final JsonObject entered = reader.firstObject(response.data(), "Session");
        if (entered == null) return result.failure(serverResponse.REASON_UNREADABLE);
        final String token = text(entered, "token");
        final String idUser = text(entered, "idUser");
        if (token == null || token.isBlank() || idUser == null) return result.failure(serverResponse.REASON_UNREADABLE);
        session.sessionToken(token);
        session.renewalToken(null);
        return result.success(new identityEntry(idUser, entered.get("version").getAsLong(), text(entered, "circle"),
                text(entered, "master"), entered.get("online").getAsBoolean(), entered.get("unverified").getAsBoolean()));
    }

    /** La raison stable d'un motif d'échec de {@link #enter}, ou {@code null} si ce n'est pas un refus d'entrée. */
    public static @Nullable String refusalReason(@Nullable String reason) {
        return reason != null && reason.startsWith(ENTRY_REFUSED) ? reason.substring(ENTRY_REFUSED.length()) : null;
    }

    private static @Nullable String text(JsonObject object, String field) {
        final JsonElement value = object.get(field);
        return value == null || value.isJsonNull() ? null : value.getAsString();
    }

    private static @Nullable List<String> texts(JsonObject object, String field) {
        final JsonElement value = object.get(field);
        if (value == null || !value.isJsonArray()) return null;
        final List<String> texts = new ArrayList<>();
        for (JsonElement element : value.getAsJsonArray()) texts.add(element.getAsString());
        return texts;
    }
}
