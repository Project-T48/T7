/**
 * T7 — l'API cliente de HiF.
 *
 * <p>Ce que fait T7 : chiffrer les appels, présenter le jeton de session, ouvrir l'enveloppe de
 * réponse, et rendre des résultats typés. Ce qu'il ne fait pas : décider où l'hôte range ses
 * secrets, sur quel thread il rend la main, ni comment il affiche quoi que ce soit.
 *
 * <p>Il dépend du core {@code T6} pour les modèles échangés — il n'en redéfinit aucun — et de
 * {@code globalEncrypt-vector} pour le chiffrement, strictement le même des deux côtés du fil.
 *
 * <p>T7 n'impose aucun client HTTP : le transport est une interface que l'hôte remplit. Une
 * implémentation sur le client du JDK est fournie pour les hôtes sans préférence — mais pas pour
 * Android, dont le SDK n'embarque pas {@code java.net.http}. L'application Android branche le
 * sien, OkHttp, qu'elle a déjà.
 */
module com.projectt48.T7 {
    requires transitive com.projectt48.T6;
    requires com.projectt48.globalEncryptVector;
    requires com.projectt48.globalEncryptCore;
    requires com.google.gson;
    requires java.net.http;
    requires transitive org.jspecify;

    exports com.projectt48.T7.api;
    exports com.projectt48.T7.interfaces;
    exports com.projectt48.T7.records;
    exports com.projectt48.T7.part;
    // what the host gives the client state: Store, Clock, Journal (HiF T8-VERS-T7.md, phase 0)
    exports com.projectt48.T7.host;
    // T7 looks like an API (owner, 2026-11-26): the exported packages show interfaces, records and aliases only; the
    // implementations live in com.projectt48.T7.internal…, never exported (ApiSurfaceTest)

    // Gson lit les modèles par réflexion : le paquet doit lui être ouvert
    opens com.projectt48.T7.records to com.google.gson;
}
