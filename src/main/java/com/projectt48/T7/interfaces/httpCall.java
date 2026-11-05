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
     * Envoie une requête dont le corps est du JSON (ou n'en a pas) et lit la réponse : ce que parle T10-rest
     * (connexion, session, déconnexion), dont les corps et les réponses ne sont pas le formulaire chiffré de
     * {@link #post}. Le corps part en clair dans la requête : la confidentialité tient à TLS seul, et l'adresse en
     * {@code https://} est exigée par l'appelant.
     *
     * <p>Les mêmes règles que {@link #post} : utilisable depuis plusieurs threads, jamais d'exception pour un
     * réseau coupé ({@link httpResponse#networkError()}). Un refus du serveur (4xx, 5xx) rend son code et son
     * corps ({@code application/problem+json}) comme une réponse ordinaire.
     *
     * <p>Par défaut, un hôte qui ne l'a pas écrite le dit franchement plutôt que de rendre un faux réseau
     * coupé : la connexion par T10-rest n'a de sens que sur un transport qui sait envoyer du JSON.
     *
     * @param method   {@code GET} ou {@code POST}
     * @param url      l'adresse complète
     * @param headers  les en-têtes à poser, {@code Authorization} compris
     * @param jsonBody le corps JSON, ou {@code null} pour une requête sans corps
     */
    default httpResponse request(String method, String url, Map<String, String> headers, @Nullable String jsonBody) {
        throw new UnsupportedOperationException("Ce transport HTTP ne sait pas envoyer de JSON : "
                + "la connexion par T10-rest demande httpCall.request");
    }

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
