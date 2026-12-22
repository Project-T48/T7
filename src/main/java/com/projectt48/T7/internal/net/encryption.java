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
 * The only place in T7 that calls {@code globalEncrypt-vector}.
 *
 * <p>Same role as {@code fonctionGlobalEncrypt} on the server side, and for the same reason: the day the encryption
 * parameters change — move to {@code globalEncryptPrism}, another algorithm, another cost —, a single file moves on
 * each end of the wire.
 *
 * <p><strong>The settings must stay identical to the server's.</strong> They are today: symmetric only, AES, normal
 * level. In symmetric mode the key travels in the payload: confidentiality comes from TLS, which both transports
 * check by refusing addresses in clear.
 */
public final class encryption {

    /** As long as {@code globalEncryptPrism} is not deployed, the asymmetric envelope does not exist. */
    private static final boolean SYMMETRIC_ONLY = true;

    private static final enumLevel LEVEL = enumLevel.normal;
    private static final enumAlgoSymmetric ALGO = enumAlgoSymmetric.AES;

    private encryption() {
    }

    /**
     * Encrypts a value for the server.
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
     * Decrypts a payload received from the server.
     *
     * @return the clear text, or {@code null} if the payload is missing or unreadable — vector returns an empty
     *         string in that case, the boundary is brought back here
     */
    public static @Nullable String decrypt(@Nullable String payload) {
        try {
            return decryptOrThrow(payload);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Decrypts a payload received from the server, saying why it cannot be decrypted.
     *
     * @return the clear text, or {@code null} if the payload is missing or empty once decrypted
     * @throws RuntimeException vector's error, as is: its message says what is missing
     */
    public static @Nullable String decryptOrThrow(@Nullable String payload) {
        if (payload == null || payload.isEmpty()) return null;
        // an altered payload or one of another format: vector may throw instead of returning an empty string; the
        // error is passed on as is, decrypt brings it back to null
        final String plain = globalEncrypt.decryptData(payload);
        return plain == null || plain.isEmpty() ? null : plain;
    }
}
