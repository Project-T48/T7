/*
 *
 */
package com.projectt48.T7.internal.net;

import com.projectt48.globalEncryptCore.enumClass.enumAlgoSymmetric;
import com.projectt48.globalEncryptCore.enumClass.enumLevel;
import com.projectt48.globalEncryptCore.model.parameterEncrypt;
import com.projectt48.globalEncryptVector.api.globalEncrypt;
import org.jspecify.annotations.Nullable;

/**
 * Le seul endroit de T7 qui appelle {@code globalEncrypt-vector}.
 *
 * <p>Même rôle que {@code fonctionGlobalEncrypt} côté serveur, et pour la même raison : le jour où
 * les paramètres de chiffrement changent — passage par {@code globalEncryptPrism}, autre
 * algorithme, autre coût —, un seul fichier bouge de chaque côté du fil.
 *
 * <p><strong>Les réglages doivent rester identiques à ceux du serveur.</strong> Ils le sont
 * aujourd'hui : symétrique seul, AES, niveau normal. En mode symétrique la clé voyage dans la
 * charge : la confidentialité vient de TLS, ce que les deux transports vérifient en refusant les
 * adresses en clair.
 */
public final class encryption {

    /** Tant que {@code globalEncryptPrism} n'est pas déployé, l'enveloppe asymétrique n'existe pas. */
    private static final boolean SYMMETRIC_ONLY = true;

    private static final enumLevel LEVEL = enumLevel.normal;
    private static final enumAlgoSymmetric ALGO = enumAlgoSymmetric.AES;

    private encryption() {
    }

    /**
     * Chiffre une valeur à destination du serveur.
     */
    public static String encrypt(@Nullable String plain) {
        if (plain == null || plain.isEmpty()) return "";

        final parameterEncrypt param = new parameterEncrypt();
        param.setPlainText(plain);
        param.setSymmetricOnly(SYMMETRIC_ONLY);
        param.setCompress(false);
        param.setLevel(LEVEL);
        param.setAlgoSymmetric(ALGO);
        return globalEncrypt.encryptData(param);
    }

    /**
     * Déchiffre une charge reçue du serveur.
     *
     * @return le texte en clair, ou {@code null} si la charge est absente ou illisible — vector
     *         rend une chaîne vide dans ce cas, la frontière est ramenée ici
     */
    public static @Nullable String decrypt(@Nullable String payload) {
        try {
            return decryptOrThrow(payload);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Déchiffre une charge reçue du serveur, en disant pourquoi elle ne se déchiffre pas.
     *
     * @return le texte en clair, ou {@code null} si la charge est absente ou vide une fois déchiffrée
     * @throws RuntimeException l'erreur de vector, telle quelle : son message dit ce qui manque
     */
    public static @Nullable String decryptOrThrow(@Nullable String payload) {
        if (payload == null || payload.isEmpty()) return null;
        // une charge altérée ou d'un autre format : vector peut lever au lieu de rendre une chaîne vide ; l'erreur
        // remonte telle quelle, decrypt la ramène à null
        final String plain = globalEncrypt.decryptData(payload);
        return plain == null || plain.isEmpty() ? null : plain;
    }
}
