/*
 *
 */
package com.projectt48.T7.records;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Où en est une connexion par T10-rest : T10 ne répond pas par oui ou non, mais par un <em>état</em> que le
 * client doit lire pour savoir quoi faire ensuite.
 *
 * <ul>
 *   <li>{@link Kind#OPEN} : la session est ouverte, son jeton est déjà rangé dans le
 *       {@code sessionStorage} ; rien d'autre à faire ;</li>
 *   <li>{@link Kind#OTP_REQUIRED} : demander le code du second facteur, puis
 *       {@code restAccounts.verifyOtp(pendingId, code)} ;</li>
 *   <li>{@link Kind#BROWSER} : une étape que seul un navigateur sait faire (clés de secours d'une première
 *       connexion, captcha, mot de passe échu, passkey). Montrer à la personne {@code code} et
 *       {@code verificationUri} (ou {@code verificationUriComplete}, qui porte déjà le code), puis interroger
 *       {@code restAccounts.poll(pollId)} toutes les {@code intervalSeconds} secondes ;</li>
 *   <li>{@link Kind#CONTINUE} : l'étape est faite dans le navigateur ; rappeler
 *       {@code restAccounts.login(email, password, pendingId)} pour finir ;</li>
 *   <li>{@link Kind#PENDING} et {@link Kind#SLOW_DOWN} : (réponse de {@code poll}) l'étape n'est pas encore faite,
 *       réinterroger après {@code intervalSeconds} ; {@code SLOW_DOWN} demande un délai plus long ;</li>
 *   <li>{@link Kind#EXPIRED} : le code est périmé (10 minutes) ; recommencer la connexion ;</li>
 *   <li>{@link Kind#ORDERS} : (T10-rest 0.0.171) des ordres attendent le compte avant que la session s'ouvre. Si
 *       {@code keys} : {@code restAccounts.backupKeys(pendingId)}, les montrer, puis
 *       {@code restAccounts.keysNoted(pendingId)} ; pour chaque ordre de {@code offered} ({@code exportData},
 *       un effacement) : {@code export}, {@code erase} ou {@code withdraw} ; enfin {@code restAccounts.ordersDone(pendingId)},
 *       qui rend l'état suivant. {@code code} et {@code verificationUri}, s'ils sont là, permettent de tout faire
 *       dans un navigateur à la place ({@code poll(pollId)}) ;</li>
 *   <li>{@link Kind#ERASED} : le compte vient d'être effacé par un ordre confirmé ({@code order}) ; la connexion
 *       s'arrête là ;</li>
 *   <li>{@link Kind#FAILED} : refus ou panne, {@code failure} en donne le motif, dans les mots de
 *       {@code accounts.login} : {@code invalid}, {@code locked}, {@code blocked}, {@code loginDisabled},
 *       {@code awaitingValidation}, {@code linkRequired}, {@code network}, {@code session}, {@code unreadable}...</li>
 * </ul>
 */
public record loginStep(Kind kind,
                        @Nullable String pendingId,
                        @Nullable String pollId,
                        @Nullable String code,
                        @Nullable String verificationUri,
                        @Nullable String verificationUriComplete,
                        int intervalSeconds,
                        @Nullable String failure,
                        boolean keys,
                        List<String> offered,
                        @Nullable String order) {

    public loginStep {
        offered = offered == null ? List.of() : List.copyOf(offered);
    }

    /** Un état sans ordre en attente. */
    public loginStep(Kind kind, @Nullable String pendingId, @Nullable String pollId, @Nullable String code,
                     @Nullable String verificationUri, @Nullable String verificationUriComplete, int intervalSeconds,
                     @Nullable String failure) {
        this(kind, pendingId, pollId, code, verificationUri, verificationUriComplete, intervalSeconds, failure,
                false, List.of(), null);
    }

    /** L'état d'une connexion, dans les mots de T10-rest. */
    public enum Kind {
        OPEN, OTP_REQUIRED, BROWSER, CONTINUE, ORDERS, ERASED, PENDING, SLOW_DOWN, EXPIRED, FAILED
    }

    /** L'intervalle de relève quand le serveur n'en donne pas. */
    public static final int DEFAULT_INTERVAL_SECONDS = 5;

    public static loginStep of(Kind kind) {
        return new loginStep(kind, null, null, null, null, null, 0, null);
    }

    public static loginStep failed(@Nullable String reason) {
        return new loginStep(Kind.FAILED, null, null, null, null, null, 0, reason != null ? reason : "unknown");
    }

    public boolean open() {
        return kind == Kind.OPEN;
    }

    public boolean failed() {
        return kind == Kind.FAILED;
    }
}
