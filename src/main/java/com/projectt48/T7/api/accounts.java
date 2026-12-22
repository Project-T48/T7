/*
 *
 */
package com.projectt48.T7.api;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T6.model.modelUserExtra;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.renewalOutcome;
import com.projectt48.T7.records.serverResponse;
import com.projectt48.T7.records.result;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Create an account, open a session, close it.
 *
 * <h2>What changed with T10 on the server side</h2>
 * <ul>
 *   <li>the {@code idUser} is no longer made up by the client: the server returns it at registration;</li>
 *   <li>the password goes <strong>in clear in the encrypted channel</strong>, no longer as a SHA-512
 *       digest: the server is what hashes, with salt and cost. A precomputed digest would go through
 *       the password policy without respecting it;</li>
 *   <li>the login identifier is the email, whose uniqueness the server enforces.</li>
 * </ul>
 *
 * <p>The login stores the session token itself in the {@link sessionStorage}: all the following calls present it
 * without the caller having to deal with it.
 */
public final class accounts {

    private final transport transport;
    private final sessionStorage session;

    accounts(transport transport, sessionStorage session) {
        this.transport = transport;
        this.session = session;
    }

    /**
     * Creates an account and returns the identifier assigned by the server.
     *
     * @return the {@code idUser} on success, otherwise the failure and its reason — {@code refused} if the email is
     *         already taken or the password outside the policy, {@code registrationClosed} if registration is closed,
     *         {@link capacity#FULL} if this HiF takes no more accounts (the host proposes another HiF)
     */
    public result<String> create(String email, String password, String confirmation,
                                  String name, @Nullable String signature, @Nullable String urlPhoto,
                                  long birthDate, boolean read13Circles) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("email", email);
        parameters.put("password", password);
        parameters.put("verificationPassword", confirmation);
        parameters.put("name", name);
        parameters.put("signature", signature);
        parameters.put("urlPhoto", urlPhoto);
        parameters.put("naissance", String.valueOf(birthDate));
        parameters.put("read13Circle", String.valueOf(read13Circles));

        final serverResponse response = transport.call("insertCompte", parameters);
        if (!response.successful()) return result.failure(response.reason());

        final String idUser = readText(response.data(), "Account", "idUser");
        return idUser != null ? result.success(idUser) : result.failure(serverResponse.REASON_UNREADABLE);
    }

    /**
     * Opens a session.
     *
     * <p>The server answers a decision, not a mere yes/no: {@code otp} asks for a second factor, {@code locked} and
     * {@code blocked} say to wait, {@code invalid} refuses, {@code arrivalRequired} says that a step due by the
     * account (password to replace, rescue keys...) must first be done in a browser. The session token is only stored
     * on {@code ok}; the device token is stored as soon as the server returns one.
     */
    public result<modelUserExtra> login(String email, String password) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("email", email);
        parameters.put("password", password);
        parameters.put("deviceToken", session.deviceToken());

        final serverResponse response = transport.call("selectUser", parameters);
        if (!response.successful()) return result.failure(response.reason());

        final JsonObject user = firstObject(response.data(), "User");
        if (user == null) return result.failure(serverResponse.REASON_UNREADABLE);

        // The device token is kept even when the login is refused because of a step that is due (arrivalRequired):
        // T10 will recognise the device on return, and will not ask for the second factor again.
        final String deviceToken = text(user, "deviceToken");
        if (deviceToken != null) session.deviceToken(deviceToken);

        final String decision = text(user, "auth");
        if (!"ok".equals(decision)) {
            // otp, locked, blocked, invalid, loginDisabled, systemDisabled, arrivalRequired: the decision is the
            // reason
            return result.failure(decision != null ? decision : serverResponse.REASON_UNREADABLE);
        }

        final String token = text(user, "token");
        // a login accepted without a token would give no session: better to say so
        if (token == null || token.isBlank()) return result.failure(serverResponse.REASON_UNREADABLE);
        session.sessionToken(token);
        // missing from a server that issues none: the old token, perhaps another account's, must not stay
        session.renewalToken(text(user, "renewalToken"));

        final String profile = text(user, "model");
        if (profile == null) return result.failure(PROFILE_MISSING);
        return result.success(new Gson().fromJson(profile, modelUserExtra.class));
    }

    /**
     * Closes the session locally: the session token and the renewal token are erased. Nothing goes out on the network
     * — the call is allowed from the display thread. For the server to forget the renewal token too (otherwise a
     * stolen copy would stay valid until its expiry), the host reads both tokens <em>before</em> this call and then
     * passes them to {@link #revoke}, off the display thread.
     *
     * <p>The device token is kept: it does not prove a session, it designates a device already seen — deleting it
     * would impose an extra check at the next return.
     */
    public void logout() {
        session.sessionToken(null);
        session.renewalToken(null);
    }

    /**
     * Asks the server to forget a session and its renewal token (its whole family). The tokens are given and not read
     * from the storage: the local sign-out has often already emptied it. Network call, to be made off the display
     * thread, and on the client of the server that issued these tokens — never on another's.
     *
     * @return success if the server answered; a failure does not prevent the local sign-out already done
     */
    public result<Boolean> revoke(@Nullable String sessionToken, @Nullable String renewalToken) {
        if ((sessionToken == null || sessionToken.isBlank()) && (renewalToken == null || renewalToken.isBlank())) {
            return result.success(false);
        }
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("renewalToken", renewalToken);
        final serverResponse response = transport.callWithToken(ROUTE_REVOKE, parameters, sessionToken);
        return response.successful() ? result.success(true) : result.failure(response.reason());
    }

    /**
     * Reopens the session that the server has just refused to a call made outside T7 (a file upload, an image loaded
     * by the host with the session token). T7's own calls do it by themselves.
     *
     * @param rejectedToken the token the server refused
     */
    public renewalOutcome renew(@Nullable String rejectedToken) {
        return transport.renew(rejectedToken);
    }

    /** The entry point that revokes a session and the family of its renewal token. */
    public static final String ROUTE_REVOKE = "revokeSession";

    /**
     * The T8 profile of the open session's account, read with its token: what {@link #login} returns with the
     * password login, for a session opened otherwise ({@code restAccounts}, {@code t10s_} token). No parameter: the
     * server reads the account from the token.
     *
     * @return the profile, or the reason ({@code session}, {@code profileMissing}, {@code network}...)
     */
    public result<modelUserExtra> profile() {
        final serverResponse response = transport.call(ROUTE_PROFILE, Map.of());
        if (!response.successful()) return result.failure(response.reason());
        final String profile = readText(response.data(), "User", "model");
        if (profile == null) return result.failure(serverResponse.REASON_UNREADABLE);
        return result.success(new Gson().fromJson(profile, modelUserExtra.class));
    }

    /** The reason of an account T10 knows and whose profile HiF does not have ({@link #profile}, {@link #login}). */
    public static final String PROFILE_MISSING = "profileMissing";

    /**
     * Creates again the profile of the open session's account, after {@link #profile()} answered {@link
     * #PROFILE_MISSING}: HiF lost it (its base was recreated) while T10 keeps the account, which could then neither
     * enter nor register again (HiF 2.0.0-beta-141). Nothing of the lost data comes back; an account that has its
     * profile receives it, untouched.
     *
     * @param name the displayed name, required
     * @return the profile, or the reason ({@code var} without a name, {@code identity} when this server is not the
     *         master of the account, {@code session}, {@code network}, {@code http-404} on an older HiF...)
     */
    public result<modelUserExtra> recreateProfile(String name, @Nullable String signature, boolean read13Circles) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("name", name);
        parameters.put("signature", signature == null ? "" : signature);
        parameters.put("read13Circle", String.valueOf(read13Circles));
        final serverResponse response = transport.call(ROUTE_RECREATE_PROFILE, parameters);
        if (!response.successful()) return result.failure(response.reason());
        final String profile = readText(response.data(), "User", "model");
        if (profile == null) return result.failure(serverResponse.REASON_UNREADABLE);
        return result.success(new Gson().fromJson(profile, modelUserExtra.class));
    }

    /** The entry point that writes again a lost profile. */
    public static final String ROUTE_RECREATE_PROFILE = "insertUserProfile";

    /** The entry point of the caller's profile. */
    public static final String ROUTE_PROFILE = "selectUserProfile";

    /**
     * @return true if an address is already registered on this server
     */
    public result<Boolean> emailTaken(String email) {
        final serverResponse response = transport.call("selectCompteExist", Map.of("email", email));
        if (!response.successful()) return result.failure(response.reason());

        final JsonObject exists = firstObject(response.data(), "Exist");
        if (exists == null || !exists.has("value")) return result.failure(serverResponse.REASON_UNREADABLE);
        return result.success(exists.get("value").getAsBoolean());
    }

    // =====================================================================
    // Reading of the envelope
    // =====================================================================

    private static @Nullable JsonObject firstObject(@Nullable String data, String key) {
        if (data == null) return null;
        try {
            final JsonObject root = JsonParser.parseString(data).getAsJsonObject();
            final var array = root.getAsJsonArray(key);
            if (array == null || array.isEmpty()) return null;
            return array.get(0).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }

    private static @Nullable String readText(@Nullable String data, String key, String field) {
        final JsonObject object = firstObject(data, key);
        return object != null ? text(object, field) : null;
    }

    private static @Nullable String text(JsonObject object, String field) {
        return object.has(field) && !object.get(field).isJsonNull() ? object.get(field).getAsString() : null;
    }
}
