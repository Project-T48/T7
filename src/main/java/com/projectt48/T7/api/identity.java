/*
 *
 */
package com.projectt48.T7.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.projectt48.T6.enums.enumIdentityDocument;
import com.projectt48.T6.model.identity.modelIdentityConsent;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.part.meshDocument;
import com.projectt48.T7.internal.net.reader;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.emergencyOffer;
import com.projectt48.T7.records.formerState;
import com.projectt48.T7.records.identityEntry;
import com.projectt48.T7.records.identityHeld;
import com.projectt48.T7.records.migrationExport;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;
import com.projectt48.T7.records.uploadResult;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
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
    /** Where the photo of the public identity is sent; {@code null} for an identity built without them (tests). */
    private final @Nullable resources files;

    identity(transport transport, sessionStorage session) {
        this(transport, session, null);
    }

    identity(transport transport, sessionStorage session, @Nullable resources files) {
        this.transport = transport;
        this.session = session;
        this.files = files;
    }

    /**
     * Sur le maître, session ouverte : la fiche publique, la copie complète du compte, la chaîne et les documents de
     * clés. À demander à chaque connexion. Motifs d'échec : {@code unknown} (ce serveur n'est pas le maître de
     * l'identité), {@code identity} (serveur pas prêt).
     */
    public result<identityHeld> held() {
        return held(null);
    }

    /**
     * The same, with the device key of this installation (IDENTITY.md §5.7): the master sees the device now (a device
     * not seen for a year leaves the card). More failure reasons: {@link #FROZEN} (an emergency replaced this server:
     * offer the return, the final copy or the deletion), {@link #ARRIVING} (the account arrives by a normal migration
     * and the move has not come yet: sign out).
     */
    public result<identityHeld> held(meshDocument.@Nullable key device) {
        final serverResponse response = transport.call("identityDocuments",
                device == null ? Map.of() : Map.of("key", device.publicKeyText()));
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
     * lui-même), {@code unknown}, {@code identity}, {@code incompatible} (another major version: the master never
     * shares the identity with it).
     *
     * @param major the major version of the secondary, as its card says it ({@link server#card()})
     */
    public result<List<String>> ticket(String aud, int major) {
        final serverResponse response = transport.call("identityTicket", Map.of("aud", aud, "major", String.valueOf(major)));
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
        // a HiF before 2026-12-08 does not say it: no photo asked
        final boolean photoWanted = entered.has("photoWanted") && !entered.get("photoWanted").isJsonNull()
                && entered.get("photoWanted").getAsBoolean();
        return result.success(new identityEntry(idUser, entered.get("version").getAsLong(), text(entered, "circle"),
                text(entered, "master"), entered.get("online").getAsBoolean(), entered.get("unverified").getAsBoolean(),
                photoWanted));
    }

    // ---------------------------------------------------------------- the public identity (HiF owner, 2026-12-08)

    /**
     * On a secondary, after an entry that asked it ({@link identityEntry#photoWanted}): sends the photo of the public
     * identity, the very bytes the master keeps (the secondary keeps it only if they have the digest the master signed
     * in the card), then names it. Failure reasons: those of the upload ({@code upload:} and its outcome), {@code photo}
     * (not a file of this account there), {@code photoDigest} (other bytes than the master's, or no photo asked),
     * {@code identity}.
     *
     * @param photo     the photo as the master serves it, unchanged
     * @param mediaType its type ({@code image/jpeg}…)
     */
    public result<Boolean> givePhoto(java.io.File photo, String mediaType) {
        final resources sending = files;
        if (sending == null) return result.failure(serverResponse.REASON_UNREADABLE);
        final uploadResult sent = sending.upload(resources.PROFILE_DIR, resources.PROFILE_PHOTO_NAME, photo, mediaType, null)
                .result();
        if (!sent.successful() || sent.path() == null) return result.failure(UPLOAD + sent.outcome());
        return attachPhoto(sent.path());
    }

    /** Prefix of a {@link #givePhoto} that failed at the upload; the rest is the {@code uploadOutcome}. */
    public static final String UPLOAD = "upload:";

    /** Names the photo already sent there ({@code /identityPhoto}); see {@link #givePhoto}. */
    public result<Boolean> attachPhoto(String path) {
        final serverResponse response = transport.call("identityPhoto", Map.of("photo", path == null ? "" : path));
        return response.successful() ? result.success(Boolean.TRUE) : result.failure(response.reason());
    }

    // ---------------------------------------------------------------- the device key (HiF IDENTITY.md §5.7)

    /** {@link #held} refused: this server was the master and an emergency replaced it. */
    public static final String FROZEN = "frozen";

    /** {@link #held} refused: the account arrives by a normal migration, the move of the former master has not come. */
    public static final String ARRIVING = "arriving";

    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * On the master, session open, just after each login by password: registers the device key of this installation
     * in the card; one of the devices of the card consents to an emergency migration. The password is typed again: a
     * stolen session must not be enough. Failure reasons: {@code unknown} (not the master), {@code key}, {@code proof},
     * {@code password}, {@code identity}.
     *
     * @param id     the global id ({@link identityHeld#id()})
     * @param origin the public address of the master, as its card says it ({@link #cardOrigin})
     */
    public result<Boolean> registerDevice(String id, String origin, String nameT8, meshDocument.key device, String password) {
        final String key = device.publicKeyText();
        final String proof = meshDocument.base64url(device.sign(
                ("hif.device|" + id + "|" + key + "|" + origin).getBytes(StandardCharsets.UTF_8)));
        final serverResponse response = transport.call("identityDevice", Map.of("key", key, "nameT8", nameT8 == null ? "" : nameT8,
                "proof", proof, "password", password == null ? "" : password));
        if (!response.successful()) return result.failure(response.reason());
        final JsonObject migration = reader.firstObject(response.data(), "Migration");
        return migration == null ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(Boolean.TRUE);
    }

    /** The address of the master a card names ({@code origin}), {@code null} if the card cannot be read. */
    public static @Nullable String cardOrigin(@Nullable String card) {
        if (card == null) return null;
        final String[] parts = card.split("\\.");
        if (parts.length != 3) return null;
        try {
            final JsonObject payload = com.google.gson.JsonParser.parseString(
                    new String(meshDocument.fromBase64url(parts[1]), StandardCharsets.UTF_8)).getAsJsonObject();
            // the envelope of modelUnify: {exportImport: {type, dataModel: {...}}}
            final JsonObject envelope = payload.has("exportImport") ? payload.getAsJsonObject("exportImport") : null;
            final JsonObject content = envelope != null && envelope.has("dataModel") ? envelope.getAsJsonObject("dataModel") : payload;
            return text(content, "origin");
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    // ---------------------------------------------------------------- the emergency (HiF IDENTITY.md §5.7)

    /**
     * Step 1, on the server that will be the master, no session: the identity file this host kept of its master (the
     * chain, the documents of keys, the last card); gives what the device signs. Failure reasons: {@code selfMaster},
     * {@code noDevice} (the card lists no device of this account: no emergency with it), {@code server_full},
     * {@code server_busy}, {@link #DOCUMENT_REFUSED} and a reason ({@code INCOMPATIBLE}: another major version),
     * {@code identity}.
     */
    public result<emergencyOffer> emergencyOffer(List<String> kept) {
        final serverResponse response = transport.call("identityEmergency", Map.of("step", "identity", "documents", array(kept)));
        if (!response.successful()) return result.failure(response.reason());
        final JsonObject offer = reader.firstObject(response.data(), "Migration");
        if (offer == null) return result.failure(serverResponse.REASON_UNREADABLE);
        final String id = text(offer, "id");
        final String basis = text(offer, "basis");
        final String origin = text(offer, "origin");
        final String key = text(offer, "key");
        if (id == null || basis == null || origin == null || key == null || !offer.has("version")) {
            return result.failure(serverResponse.REASON_UNREADABLE);
        }
        return result.success(new emergencyOffer(id, offer.get("version").getAsLong(), basis, origin, key));
    }

    /**
     * Step 2, same server, no session: the device of this installation consents (signed here, valid ten minutes), the
     * account is created there with this address and password, the profile from the copy (or the name without one),
     * and that server signs the emergency link: it is the master. Gives its identity file; then log in there by
     * password and register the device again ({@link #registerDevice}). Failure reasons: those of
     * {@link #emergencyOffer}, {@code email}, {@code password}, {@code name}, {@code emailTaken},
     * {@code registrationClosed}, {@code pending}, {@code refused}, {@link #DOCUMENT_REFUSED} and a reason ({@code KEY}:
     * this device is not in the card), {@code identity}.
     */
    public result<List<String>> emergency(List<String> kept, emergencyOffer offer, meshDocument.key device,
                                          @Nullable String copy, String email, String password, @Nullable String name) {
        final byte[] jti = new byte[16];
        RANDOM.nextBytes(jti);
        final meshDocument consent = meshDocument.sign(enumIdentityDocument.consent, device, new modelIdentityConsent(offer.id(),
                offer.version() + 1, offer.origin(), offer.key(), offer.basis(), System.currentTimeMillis(), meshDocument.base64url(jti)));
        final Map<String, String> parameters = new HashMap<>();
        parameters.put("step", "emergency");
        parameters.put("documents", array(kept));
        parameters.put("consent", consent.compact());
        parameters.put("copy", copy == null ? "" : copy);
        parameters.put("email", email == null ? "" : email);
        parameters.put("password", password == null ? "" : password);
        parameters.put("name", name == null ? "" : name);
        return documents(transport.call("identityEmergency", parameters));
    }

    // ---------------------------------------------------------------- the former master (HiF IDENTITY.md §5.7)

    /**
     * On the former master, session open (its password): the identity file of the new master. It keeps the higher
     * chain and is frozen. Failure reasons: {@code unknown}, {@code notReplaced}, {@link #DOCUMENT_REFUSED} and a
     * reason, {@code identity}.
     */
    public result<formerState> freeze(List<String> identityFileOfTheNewMaster) {
        final serverResponse response = transport.call("identityFormer",
                Map.of("step", "state", "documents", array(identityFileOfTheNewMaster)));
        if (!response.successful()) return result.failure(response.reason());
        final JsonObject state = reader.firstObject(response.data(), "Migration");
        if (state == null || text(state, "state") == null || !state.has("version") || !state.has("canReturn")) {
            return result.failure(serverResponse.REASON_UNREADABLE);
        }
        return result.success(new formerState(text(state, "state"), state.get("version").getAsLong(), state.get("canReturn").getAsBoolean()));
    }

    /**
     * The former master signs the return and is the master again (the sessions opened before are closed on every
     * secondary). Gives its identity file. Failure reasons: {@code notFrozen}, {@code password}, {@code otp},
     * {@code otpCode}, {@code returnClosed}, {@code identity}.
     */
    public result<List<String>> returnHere(String password, @Nullable String otp) {
        return documents(transport.call("identityFormer", Map.of("step", "return", "password", password == null ? "" : password,
                "otp", otp == null ? "" : otp)));
    }

    /**
     * The final copy of the account, to carry to the new master ({@link #takeCopy}). Failure reasons: {@code notFrozen},
     * {@code unknown}, {@code identity}.
     */
    public result<List<String>> finalCopy() {
        return documents(transport.call("identityFormer", Map.of("step", "final")));
    }

    /**
     * The receipt of the new master for the final copy: the former master erases its master data. Failure reasons:
     * {@code notFrozen}, {@code none}, {@code expired}, {@code code}, {@link #DOCUMENT_REFUSED} and a reason,
     * {@code identity}.
     */
    public result<Boolean> finalReceipt(List<String> receipt) {
        return done(transport.call("identityFormer", Map.of("step", "receipt", "documents", array(receipt))));
    }

    /**
     * The former master erases everything it has of the identity, its account included. Failure reasons:
     * {@code notFrozen}, {@code password}, {@code otp}, {@code otpCode}, {@code identity}.
     */
    public result<Boolean> deleteHere(String password, @Nullable String otp) {
        return done(transport.call("identityFormer", Map.of("step", "delete", "password", password == null ? "" : password,
                "otp", otp == null ? "" : otp)));
    }

    /**
     * On the new master, session open: the final copy of the former master completes the profile; gives the receipt,
     * to carry back ({@link #finalReceipt}). Failure reasons: {@code unknown}, {@code noEmergency},
     * {@link #DOCUMENT_REFUSED} and a reason, {@code identity}.
     */
    public result<List<String>> takeCopy(List<String> copy) {
        return documents(transport.call("identityCopy", Map.of("documents", array(copy))));
    }

    private static result<Boolean> done(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        return reader.firstObject(response.data(), "Migration") == null
                ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(Boolean.TRUE);
    }

    // ---------------------------------------------------------------- normal migration (HiF IDENTITY.md §5.4)

    /** Prefix of a migration document's refusal; the rest is a stable reason ({@code EXPIRED}, {@code SIGNATURE}...). */
    public static final String DOCUMENT_REFUSED = "documentRefused:";

    /**
     * Step 1, on the old master, session open: the identity file, to carry to the new server ({@link #arrive}).
     * Failure reasons: {@code unknown} (not the master of this identity), {@code identity}.
     */
    public result<List<String>> leaveIdentity() {
        return documents(transport.call("identityLeave", Map.of("step", "identity")));
    }

    /**
     * Step 3, on the old master, session open: the new server's token and the password typed again; gives the export
     * and its one-time code. Failure reasons: {@code password}, {@code self}, {@code aud}, {@code unknown},
     * {@link #DOCUMENT_REFUSED} and a reason, {@code identity}.
     */
    public result<migrationExport> leave(List<String> token, String password) {
        return leave(token, password, null);
    }

    /**
     * The same, with the six-digit code of an account that has a second factor (IDENTITY.md §5.7). More failure
     * reasons: {@code otp} (the code is owed), {@code otpCode} (wrong code).
     */
    public result<migrationExport> leave(List<String> token, String password, @Nullable String otp) {
        final serverResponse response = transport.call("identityLeave",
                Map.of("step", "token", "documents", array(token), "password", password == null ? "" : password,
                        "otp", otp == null ? "" : otp));
        if (!response.successful()) return result.failure(response.reason());
        final JsonObject migration = reader.firstObject(response.data(), "Migration");
        final List<String> documents = migration == null ? null : texts(migration, "documents");
        final String code = migration == null ? null : text(migration, "code");
        if (documents == null || documents.isEmpty() || code == null || code.isBlank()) {
            return result.failure(serverResponse.REASON_UNREADABLE);
        }
        return result.success(new migrationExport(documents, code));
    }

    /**
     * Step 5, on the old master, session open: the new server's receipt. The old master signs the move, becomes a
     * secondary and closes its sessions (this client's among them); gives the move, to carry to the new server
     * ({@link #complete}). Failure reasons: {@code none}, {@code expired}, {@code code}, {@code unknown},
     * {@link #DOCUMENT_REFUSED} and a reason, {@code identity}.
     */
    public result<List<String>> depart(List<String> receipt) {
        return documents(transport.call("identityLeave", Map.of("step", "receipt", "documents", array(receipt))));
    }

    /**
     * Step 5 again, no session: once it signed the move the old master erased its master data, the account with them
     * (IDENTITY.md §5.7); the same receipt gives the same move again, for 30 days. To call when {@link #depart} did not
     * answer. Failure reasons: {@code none}, {@code expired}, {@code code}, {@link #DOCUMENT_REFUSED} and a reason,
     * {@code identity}.
     */
    public result<List<String>> departed(List<String> receipt) {
        return documents(transport.call("identityMoved", Map.of("documents", array(receipt))));
    }

    /**
     * Step 2, on the new server, no session: the identity file of the old master; gives the migration token. Failure
     * reasons: {@code selfMaster}, {@code server_full}, {@code server_busy}, {@link #DOCUMENT_REFUSED} and a reason,
     * {@code identity}.
     */
    public result<List<String>> arrive(List<String> identityFile) {
        return documents(transport.call("identityArrive", Map.of("step", "identity", "documents", array(identityFile))));
    }

    /**
     * Step 4, on the new server, no session: the export, its code and the password chosen for the new server; the
     * account is created there; gives the receipt. Failure reasons: {@code none}, {@code expired}, {@code code},
     * {@code password}, {@code emailTaken}, {@code registrationClosed}, {@code pending}, {@code refused},
     * {@code selfMaster}, {@link #DOCUMENT_REFUSED} and a reason, {@code identity}.
     */
    public result<List<String>> receive(List<String> export, String code, String password) {
        return documents(transport.call("identityArrive",
                Map.of("step", "export", "documents", array(export), "code", code == null ? "" : code,
                        "password", password == null ? "" : password)));
    }

    /**
     * Step 6, on the new server, no session: the move signed by the old master; the identity becomes master there.
     * Gives the global id. Failure reasons: {@code none}, {@link #DOCUMENT_REFUSED} and a reason, {@code identity}.
     */
    public result<String> complete(List<String> move) {
        final serverResponse response = transport.call("identityArrive", Map.of("step", "move", "documents", array(move)));
        if (!response.successful()) return result.failure(response.reason());
        final JsonObject migration = reader.firstObject(response.data(), "Migration");
        final String id = migration == null ? null : text(migration, "id");
        return id == null || id.isBlank() ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(id);
    }

    /** The documents a migration step gives ({@code Migration: [{documents}]}). */
    private static result<List<String>> documents(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final JsonObject migration = reader.firstObject(response.data(), "Migration");
        final List<String> documents = migration == null ? null : texts(migration, "documents");
        return documents == null || documents.isEmpty()
                ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(documents);
    }

    private static String array(List<String> documents) {
        final JsonArray array = new JsonArray();
        for (String document : documents) array.add(document);
        return array.toString();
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
