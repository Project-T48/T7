package com.projectt48.T7.part;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonWriter;
import com.projectt48.T6.enums.enumIdentityDocument;
import com.projectt48.T6.model.mesh.modelIdentityDevice;
import com.projectt48.T6.model.mesh.modelMeshCharter;
import com.projectt48.T6.model.mesh.modelMeshMessage;
import com.projectt48.T6.model.mesh.modelMeshReceipt;
import com.projectt48.globalEncryptCore.enumClass.enumSignatureAlgorithm;
import com.projectt48.globalEncryptCore.part.signatureEngine;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A signed document of the serverless groups (HiF SANS-SERVEUR.md §3), the same as HiF's {@code SignedDocument}: a
 * compact JWS, EdDSA / Ed25519, whose content is the T6 record as globalModel writes it (minified JSON in its envelope).
 *
 * <p>T7 does not use globalModel itself: under Android before 14 it does not see records. It writes the same bytes with
 * Gson's writer (the escaping globalModel uses: no HTML escaping), field by field in the order of the record, and reads
 * a content back only when writing it again gives exactly the bytes that were signed.
 */
public final class meshDocument {

    public static final int MAX_BYTES = 16 * 1024;

    // both braces escaped: Android's ICU refuses a lone '}' the JDK accepts, and this field's failure killed T8 beta79
    // right after login (androidRegexGuardTest)
    private static final Pattern HEADER =
            Pattern.compile("\\{\"alg\":\"([A-Za-z0-9]+)\",\"typ\":\"([a-z.]+)\",\"kid\":\"([a-z2-7]{16})\"\\}");
    private static final char[] BASE32 = "abcdefghijklmnopqrstuvwxyz234567".toCharArray();
    private static final Base64.Encoder URL = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();
    private static final Gson GSON = new Gson();

    /** Why a document is not taken. */
    public static final class refused extends Exception {
        public refused(String why) {
            super(why);
        }
    }

    private final String compact;
    private final enumIdentityDocument type;
    private final String kid;
    private final byte[] signingInput;
    private final byte[] signature;
    private final String json;

    private meshDocument(String compact, enumIdentityDocument type, String kid, byte[] signingInput, byte[] signature,
                         String json) {
        this.compact = compact;
        this.type = type;
        this.kid = kid;
        this.signingInput = signingInput;
        this.signature = signature;
        this.json = json;
    }

    // ------------------------------------------------------------------ an Ed25519 key

    /** An Ed25519 key: the seed of 32 bytes and its public key. */
    public record key(byte[] seed, byte[] publicKey) {

        public static key generate() {
            final var pair = signatureEngine.generate(enumSignatureAlgorithm.Ed25519);
            return new key(pair.privateKey().clone(), pair.publicKey().clone());
        }

        public static key of(byte[] seed) {
            if (seed == null || seed.length != 32) throw new IllegalArgumentException("Ed25519 seed of 32 bytes");
            try {
                return new key(seed.clone(), signatureEngine.publicKey(enumSignatureAlgorithm.Ed25519, seed));
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException("Ed25519 key", e);
            }
        }

        public byte[] sign(byte[] data) {
            try {
                return signatureEngine.sign(enumSignatureAlgorithm.Ed25519, seed, data);
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException("signature", e);
            }
        }

        public String publicKeyText() {
            return base64url(publicKey);
        }

        public String kid() {
            return meshDocument.kid(publicKey);
        }

        @Override
        public String toString() {
            return "key{" + kid() + "}";
        }
    }

    // ------------------------------------------------------------------ signing and reading

    /** Signs a record of the serverless groups. */
    public static meshDocument sign(enumIdentityDocument type, key key, Record content) {
        if (content.getClass() != type.model()) throw new IllegalArgumentException(type.typ());
        final String header = "{\"alg\":\"EdDSA\",\"typ\":\"" + type.typ() + "\",\"kid\":\"" + key.kid() + "\"}";
        final String json = canonical(content);
        final String input = base64url(header.getBytes(StandardCharsets.UTF_8)) + "."
                + base64url(json.getBytes(StandardCharsets.UTF_8));
        final byte[] ascii = input.getBytes(StandardCharsets.US_ASCII);
        final byte[] signature = key.sign(ascii);
        return new meshDocument(input + "." + base64url(signature), type, key.kid(), ascii, signature, json);
    }

    /** Reads a compact document without checking it: {@link #signedBy} does. */
    public static meshDocument parse(@Nullable String compact) throws refused {
        if (compact == null || compact.isEmpty() || compact.length() > MAX_BYTES) throw new refused("size");
        final String[] parts = compact.split("\\.", -1);
        if (parts.length != 3) throw new refused("parts");
        try {
            final Matcher header = HEADER.matcher(new String(fromBase64url(parts[0]), StandardCharsets.UTF_8));
            if (!header.matches() || !"EdDSA".equals(header.group(1))) throw new refused("header");
            final enumIdentityDocument type = enumIdentityDocument.ofTyp(header.group(2));
            if (type == null) throw new refused("type");
            final String json = new String(fromBase64url(parts[1]), StandardCharsets.UTF_8);
            final byte[] input = (parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII);
            return new meshDocument(compact, type, header.group(3), input, fromBase64url(parts[2]), json);
        } catch (IllegalArgumentException unreadable) {
            throw new refused("encoding");
        }
    }

    public meshDocument requireType(enumIdentityDocument expected) throws refused {
        if (type != expected) throw new refused("type");
        return this;
    }

    /** True if this public key signed this document, and the kid is its own. */
    public boolean signedBy(byte @Nullable [] publicKey) {
        return publicKey != null && kid.equals(kid(publicKey))
                && signatureEngine.verify(enumSignatureAlgorithm.Ed25519, publicKey, signingInput, signature);
    }

    /** The content, read only when writing it again gives exactly the signed bytes. */
    public <T extends Record> T content(Class<T> model) throws refused {
        if (model != type.model()) throw new refused("type");
        final T read;
        try {
            final JsonElement root = JsonParser.parseString(json);
            final JsonObject envelope = root.getAsJsonObject().getAsJsonObject("exportImport");
            read = GSON.fromJson(envelope.get("dataModel"), model);
        } catch (RuntimeException unreadable) {
            throw new refused("content");
        }
        if (read == null || !json.equals(canonical(read))) throw new refused("content");
        return read;
    }

    public String compact() {
        return compact;
    }

    public enumIdentityDocument type() {
        return type;
    }

    public String kid() {
        return kid;
    }

    // ------------------------------------------------------------------ the canonical form

    /** What globalModel writes for this record: its envelope, the fields in order, no nulls, no HTML escaping. */
    public static String canonical(Record content) {
        final StringWriter out = new StringWriter();
        try (JsonWriter json = new JsonWriter(out)) {
            json.setHtmlSafe(false);
            json.beginObject().name("exportImport").beginObject();
            json.name("type").value(content.getClass().getName());
            json.name("dataModel").beginObject();
            // instanceof rather than a switch on types: D8 does not desugar SwitchBootstraps for every Android
            if (content instanceof modelIdentityDevice d) {
                text(json, "sub", d.sub());
                text(json, "dev", d.dev());
                text(json, "key", d.key());
                json.name("iat").value(d.iat());
                json.name("exp").value(d.exp());
            } else if (content instanceof modelMeshReceipt r) {
                text(json, "group", r.group());
                text(json, "creator", r.creator());
                json.name("iat").value(r.iat());
            } else if (content instanceof modelMeshCharter c) {
                text(json, "group", c.group());
                text(json, "creator", c.creator());
                json.name("rev").value(c.rev());
                if (c.members() != null) {
                    json.name("members").beginArray();
                    for (String member : c.members()) {
                        if (member == null) json.nullValue();
                        else json.value(member);
                    }
                    json.endArray();
                }
                text(json, "history", c.history());
                text(json, "receipt", c.receipt());
                text(json, "device", c.device());
                json.name("iat").value(c.iat());
                json.name("level").value(c.level());
            } else if (content instanceof com.projectt48.T6.model.identity.modelIdentityConsent consent) {
                // the consent of this device to an emergency migration (HiF IDENTITY.md section 5.7)
                text(json, "id", consent.id());
                json.name("v").value(consent.v());
                text(json, "origin", consent.origin());
                text(json, "key", consent.key());
                text(json, "basis", consent.basis());
                json.name("iat").value(consent.iat());
                text(json, "jti", consent.jti());
            } else if (content instanceof modelMeshMessage m) {
                text(json, "group", m.group());
                text(json, "author", m.author());
                json.name("seq").value(m.seq());
                text(json, "kind", m.kind());
                text(json, "body", m.body());
                json.name("iat").value(m.iat());
            } else {
                throw new IllegalArgumentException(content.getClass().getName());
            }
            json.endObject();
            json.name("minify").value(true);
            json.name("sanitizationMode").value("NONE");
            json.endObject().endObject();
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        return out.toString();
    }

    private static void text(JsonWriter json, String name, @Nullable String value) throws IOException {
        if (value != null) json.name(name).value(value);
    }

    // ------------------------------------------------------------------ encodings

    public static String base64url(byte[] bytes) {
        return URL.encodeToString(bytes);
    }

    /** @throws IllegalArgumentException when it is not base64url without padding */
    public static byte[] fromBase64url(@Nullable String text) {
        if (text == null || text.indexOf('=') >= 0 || text.indexOf('+') >= 0 || text.indexOf('/') >= 0) {
            throw new IllegalArgumentException("base64url");
        }
        return URL_DECODER.decode(text);
    }

    /** base32 of the first 10 bytes of SHA-256(public key): 16 characters (HiF IDENTITY.md §1.3). */
    public static String kid(byte[] publicKey) {
        final byte[] bytes = Arrays.copyOf(sha256(publicKey), 10);
        final StringBuilder out = new StringBuilder(16);
        int buffer = 0;
        int bits = 0;
        for (byte b : bytes) {
            buffer = (buffer << 8) | (b & 0xFF);
            bits += 8;
            while (bits >= 5) {
                out.append(BASE32[(buffer >> (bits - 5)) & 31]);
                bits -= 5;
            }
        }
        if (bits > 0) out.append(BASE32[(buffer << (5 - bits)) & 31]);
        return out.toString();
    }

    private static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
