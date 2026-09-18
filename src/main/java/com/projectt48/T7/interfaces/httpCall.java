/*
 *
 */
package com.projectt48.T7.interfaces;

import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * Comment l'hôte parle au réseau.
 *
 * <p>T7 n'impose pas de client HTTP. La raison est pratique autant que doctrinale : {@code
 * java.net.http} n'existe pas sur Android, OkHttp entraîne Kotlin sur un serveur qui n'en veut
 * peut-être pas, et une application a souvent déjà fait ce choix — intercepteurs, journalisation,
 * épinglage de certificat, proxy d'entreprise. T7 décrit donc le besoin, et l'hôte le remplit.
 *
 * <p>Une implémentation JDK est fournie ({@code appelHttpJdk}) pour les hôtes qui n'ont pas de
 * préférence. L'application Android, elle, branchera OkHttp qu'elle embarque déjà.
 *
 * <p>L'implémentation doit être utilisable depuis plusieurs threads, et ne doit pas lever : un
 * réseau coupé se rend par {@link reponseHttp#erreurReseau()}, pas par une exception — c'est un
 * cas ordinaire, pas un incident.
 */
public interface httpCall {

    /**
     * Envoie une requête POST en {@code application/x-www-form-urlencoded}.
     *
     * @param url        l'adresse complète
     * @param entetes    les en-têtes à poser, jeton de session compris
     * @param formulaire les champs du formulaire, déjà chiffrés par T7
     */
    httpResponse post(String url, Map<String, String> headers, Map<String, String> form);

    /**
     * Ce que rend un appel : un code et un corps, ou l'échec du réseau.
     *
     * @param code  le code HTTP, ou {@code 0} si la requête n'a pas abouti
     * @param corps le corps de la réponse, {@code null} en cas d'échec réseau
     */
    record httpResponse(int code, @Nullable String body) {

        public static httpResponse networkError() {
            return new httpResponse(0, null);
        }

        public boolean networkDown() {
            return code == 0;
        }

        public boolean successful() {
            return code >= 200 && code < 300;
        }
    }
}
