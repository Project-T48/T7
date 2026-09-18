/*
 *
 */
package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumRefModuleVersion;
import com.projectt48.T6.model.modelCircle;
import com.projectt48.T6.model.modelCirclePurchase;
import com.projectt48.T6.model.modelNew;
import com.projectt48.T6.model.modelVersionModule;
import com.projectt48.T7.part.reader;
import com.projectt48.T7.part.transport;
import com.projectt48.T7.records.serverResponse;
import com.projectt48.T7.records.result;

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

    public server(transport transport) {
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
}
