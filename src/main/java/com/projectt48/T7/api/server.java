/*
 *
 */
package com.projectt48.T7.api;

import com.projectt48.T6.model.modelCircleRights;
import com.projectt48.T6.enums.enumGroupContent;
import com.projectt48.T6.enums.enumRefCircleCommon;
import com.projectt48.T6.model.modelItemWallet;
import com.projectt48.T6.enums.enumRefModuleVersion;
import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCirclePurchase;
import com.projectt48.T6.model.modelNew;
import com.projectt48.T6.model.modelVersionModule;
import com.projectt48.T7.internal.net.reader;
import org.jspecify.annotations.Nullable;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.serverResponse;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverCard;

import java.util.List;
import java.util.Map;

/**
 * Ce que le serveur dit de lui-même, et ce qui ne dépend pas d'une session : versions, nouveautés,
 * cercles.
 *
 * <p>Tous ces appels sauf {@link #purchasedCircles} passent avant la connexion — ils font partie des
 * points d'entrée que le serveur laisse ouverts, faute de quoi une application ne pourrait pas
 * vérifier sa version avant d'ouvrir une session.
 */
public final class server {

    private final transport transport;

    server(transport transport) {
        this.transport = transport;
    }

    /**
     * L'identité de l'instance : version et branche servie.
     */
    public result<String> identity() {
        final serverResponse response = transport.call("selectHiF", Map.of());
        if (!response.successful()) return result.failure(response.reason());
        final String value = reader.text(response.data(), "Code_Return", "idHiF");
        return value != null ? result.success(value) : result.failure(serverResponse.REASON_UNREADABLE);
    }

    /**
     * The card of the server (same route as {@link #identity()}): its instance id, its public address and the id of
     * its signing key, which a T8 shows and pins at its first start before taking it as its master server.
     */
    public result<serverCard> card() {
        final serverResponse response = transport.call("selectHiF", Map.of());
        if (!response.successful()) return result.failure(response.reason());
        final String id = reader.text(response.data(), "Code_Return", "idHiF");
        if (id == null) return result.failure(serverResponse.REASON_UNREADABLE);
        final String origin = reader.text(response.data(), "Code_Return", "serverOrigin");
        final String kid = reader.text(response.data(), "Code_Return", "serverKid");
        return result.success(new serverCard(id, origin == null ? "" : origin, kid == null || kid.isBlank() ? null : kid,
                major(reader.text(response.data(), "Code_Return", "majorVersionHiF"),
                        reader.text(response.data(), "Code_Return", "codeVersionHiF")),
                profileOf(reader.firstObject(response.data(), "Code_Return"))));
    }

    /**
     * The identity of the instance on its card (HiF beta-61): {@link com.projectt48.T7.records.instanceProfile#NONE}
     * when it says nothing or cannot be read.
     */
    static com.projectt48.T7.records.instanceProfile profileOf(com.google.gson.@Nullable JsonObject card) {
        try {
            if (card == null || !card.has("instanceProfile") || !card.get("instanceProfile").isJsonObject()) {
                return com.projectt48.T7.records.instanceProfile.NONE;
            }
            final com.google.gson.JsonObject profile = card.getAsJsonObject("instanceProfile");
            return new com.projectt48.T7.records.instanceProfile(textOf(profile, "name"),
                    textOf(profile, "description"), textOf(profile, "logo"));
        } catch (RuntimeException unreadable) {
            return com.projectt48.T7.records.instanceProfile.NONE;
        }
    }

    private static String textOf(com.google.gson.JsonObject object, String field) {
        final com.google.gson.JsonElement value = object.get(field);
        return value == null || value.isJsonNull() || !value.isJsonPrimitive() ? "" : value.getAsString();
    }

    /**
     * The major version a server gives (HiF beta-58), or the first number of its readable version for an older one; 0
     * when neither can be read.
     */
    static int major(@Nullable String major, @Nullable String codeVersion) {
        try {
            if (major != null && !major.isBlank()) return Integer.parseInt(major.strip());
        } catch (NumberFormatException unreadable) {
            return 0;
        }
        if (codeVersion == null) return 0;
        final int dot = codeVersion.indexOf('.');
        try {
            return Integer.parseInt((dot < 0 ? codeVersion : codeVersion.substring(0, dot)).strip());
        } catch (NumberFormatException unreadable) {
            return 0;
        }
    }

    /**
     * The contents this HiF switched off for everyone (HiF beta-32, owner 2026-11-14), read on its card (same route as
     * {@link #identity()}): T8 hides what leads to them — {@code location} is the map and everything placed on it. The
     * contents of a group also come switched off in its {@code forbiddenContent}; this is for what lives outside a group.
     * A HiF older than beta-32 gives nothing: it offers everything.
     */
    public result<java.util.Set<enumGroupContent>> disabledContents() {
        final result<com.projectt48.T7.records.instanceContents> read = contents();
        return read.successful() && read.value() != null ? result.success(read.value().disabled())
                : result.failure(read.reason());
    }

    /**
     * What this HiF offers, in one read of its card: the contents switched off for everyone and the state of its
     * ephemeral groups (HiF beta-106: {@code meshState}).
     */
    public result<com.projectt48.T7.records.instanceContents> contents() {
        final serverResponse response = transport.call("selectHiF", Map.of());
        if (!response.successful()) return result.failure(response.reason());
        return result.success(new com.projectt48.T7.records.instanceContents(
                disabledOf(reader.text(response.data(), "Code_Return", "disabledContent")),
                reader.text(response.data(), "Code_Return", "meshState"),
                reader.text(response.data(), "Code_Return", "conversationState"),
                seconds(reader.text(response.data(), "Code_Return", "voiceNoteSeconds")),
                seconds(reader.text(response.data(), "Code_Return", "shortLoopSeconds")),
                seconds(reader.text(response.data(), "Code_Return", "slideSeconds")),
                limits(response)));
    }

    /** The limits of the events and surveys on the card (HiF beta-136); each absent one keeps its former value. */
    private com.projectt48.T7.records.contentLimits limits(serverResponse response) {
        final java.util.function.ToIntFunction<String> read =
                key -> seconds(reader.text(response.data(), "Code_Return", key));
        return new com.projectt48.T7.records.contentLimits(read.applyAsInt("eventTitle"),
                read.applyAsInt("eventDescription"), read.applyAsInt("eventPrivateText"), read.applyAsInt("eventUrl"),
                read.applyAsInt("eventAheadDays"), read.applyAsInt("surveyTitle"), read.applyAsInt("surveyQuestions"),
                read.applyAsInt("surveyLabel"), read.applyAsInt("surveyOptions"), read.applyAsInt("surveyOption"),
                read.applyAsInt("surveyScale"), read.applyAsInt("surveyTextAnswer"), read.applyAsInt("surveyPlaces"));
    }

    /** A number of seconds of the card; 0 when absent or unreadable (the record's default then applies). */
    static int seconds(String value) {
        if (value == null) return 0;
        try {
            return Integer.parseInt(value.strip());
        } catch (NumberFormatException unreadable) {
            return 0;
        }
    }

    /** The kinds of a comma-separated list; a name this version does not know is skipped. */
    static java.util.EnumSet<enumGroupContent> disabledOf(String names) {
        final java.util.EnumSet<enumGroupContent> kinds = java.util.EnumSet.noneOf(enumGroupContent.class);
        if (names == null) return kinds;
        for (String name : names.split(",")) {
            final enumGroupContent kind = enumGroupContent.of(name);
            if (kind != null) kinds.add(kind);
        }
        return kinds;
    }

    /**
     * Les versions attendues des modules — ce qui permet à une application de savoir qu'elle est
     * dépassée avant que le serveur ne refuse ses appels.
     */
    public result<modelVersionModule> versions() {
        final serverResponse response = transport.call("selectVersion", Map.of());
        if (!response.successful()) return result.failure(response.reason());
        final modelVersionModule value = reader.first(response.data(), "Code_Return", modelVersionModule.class);
        return value != null ? result.success(value) : result.failure(serverResponse.REASON_UNREADABLE);
    }

    /**
     * Les nouveautés publiées pour un module.
     */
    public result<List<modelNew>> news(enumRefModuleVersion module) {
        final serverResponse response = transport.call("selectNews",
                Map.of("moduleSelect", module.name()));
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.list(response.data(), "News", modelNew.class));
    }

    /**
     * Les cercles proposés — les paliers qui décident de ce qu'un compte peut faire.
     */
    public result<List<modelCircle>> circles() {
        final serverResponse response = transport.call("selectAllCircle", Map.of());
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.list(response.data(), "Cercle", modelCircle.class));
    }

    /**
     * Les cercles acquis par un utilisateur. Demande une session, contrairement aux autres appels
     * de cette classe.
     */
    public result<List<modelCirclePurchase>> purchasedCircles(String idUser) {
        final serverResponse response = transport.call("selectPurchaseCircle", Map.of("idUser", idUser));
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.list(response.data(), "PurchaseCircle", modelCirclePurchase.class));
    }

    /**
     * Ce que l'utilisateur connecté peut dépenser en articles de cercle (POINTS-V2.md §6). Demande une session ; le
     * serveur ne le donne qu'au compte lui-même.
     */
    public result<modelItemWallet> wallet(String idUser) {
        return walletOf(transport.call("selectPurchaseCircle", Map.of("idUser", idUser)));
    }

    /**
     * Achète un article dans un cercle pour l'utilisateur connecté, au prix de ce cercle.
     *
     * @param item l'article ; {@code circle} ne s'achète pas
     * @return ce qu'il reste à dépenser, ou le refus du serveur : {@code status} (Maître ou déchu), {@code circle}
     *         (cercle inconnu ou qui ne s'achète pas), {@code above} (au-dessus du cercle tenu), {@code owned} (déjà
     *         acheté dans ce cercle), {@code points} (plus cher que le dépensable), {@code var}, {@code sql}
     */
    public result<modelItemWallet> buyItem(String idUser, String idCircle, enumRefCircleCommon item) {
        if (item == null || item == enumRefCircleCommon.circle) return result.failure("var");
        return walletOf(transport.call("buyItem", Map.of("idUser", idUser, "idCircle", idCircle, "item", item.name())));
    }

    /**
     * Buys, once, the right to create complex contents: events and surveys (HiF APRES-TESTS.md §1, beta-24), at the
     * price HiF sets divided by the weight of the account's circle ({@code costs.complex_content} of the rights).
     *
     * @return what is left to spend, or HiF's refusal: {@code status} (fallen), {@code circle13} (banished),
     *         {@code owned} (already bought), {@code points} (more than the spendable), {@code var}, {@code sql}
     */
    public result<modelItemWallet> buyComplexContent(String idUser) {
        return walletOf(transport.call("buyItem", Map.of("idUser", idUser, "idCircle", "", "item", COMPLEX_CONTENT)));
    }

    /** The name HiF reads for the right to create complex contents. */
    static final String COMPLEX_CONTENT = "complexContent";

    /**
     * Ce que le cercle tenu et les articles achetés donnent à l'utilisateur connecté, calculé par HiF, seule source de
     * ces valeurs : l'application les lit et ne les recalcule pas. Demande une session ; le serveur ne les donne qu'au
     * compte lui-même.
     */
    public result<modelCircleRights> rights(String idUser) {
        return rightsOf(transport.call("selectPurchaseCircle", Map.of("idUser", idUser)));
    }

    /** Les droits d'une réponse ouverte ; illisibles s'ils n'y sont pas. */
    static result<modelCircleRights> rightsOf(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final modelCircleRights rights = reader.first(response.data(), "Rights", modelCircleRights.class);
        return rights == null ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(rights);
    }

    /** Le porte-monnaie d'une réponse ouverte ; illisible s'il n'y est pas. */
    static result<modelItemWallet> walletOf(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final modelItemWallet wallet = reader.first(response.data(), "Wallet", modelItemWallet.class);
        return wallet == null ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(wallet);
    }
}
