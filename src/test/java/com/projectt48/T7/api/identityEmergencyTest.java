/*
 *
 */
package com.projectt48.T7.api;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.part.meshDocument;
import com.projectt48.T7.records.emergencyOffer;
import com.projectt48.T7.records.formerState;
import com.projectt48.T7.records.result;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * {@code identity}, the device key, the emergency and the former master (IDENTITY.md §5.7 of HiF): the routes, their
 * parameters, what the device signs. The network is a fake ({@link fakeServer#transport}).
 */
public class identityEmergencyTest {

    private static final meshDocument.key DEVICE = meshDocument.key.of(filled(0x44));

    private static byte[] filled(int value) {
        final byte[] seed = new byte[32];
        Arrays.fill(seed, (byte) value);
        return seed;
    }

    /** The fields of a signed record, inside the envelope of globalModel. */
    private static JsonObject payload(String compact) {
        return JsonParser.parseString(new String(meshDocument.fromBase64url(compact.split("\\.")[1]), StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonObject("exportImport").getAsJsonObject("dataModel");
    }

    @Test
    public void theDeviceProvesItsKeyAndTheDocumentsAreReadWithIt() throws Exception {
        final fakeServer server = new fakeServer()
                .answer("identityDevice", fakeServer.ok("\"Migration\":[{\"registered\":true}]"))
                .answer("identityDocuments", fakeServer.refused(identity.FROZEN));
        final fakeServer.memory session = new fakeServer.memory("tok", null);
        final identity identity = new identity(server.transport(session), session);
        assertTrue(identity.registerDevice("hif1abc", "https://a.hif.test", "telephone", DEVICE, "pw").successful());
        final var sent = server.requests.get(0).form();
        assertEquals(DEVICE.publicKeyText(), sent.get("key"));
        assertEquals("telephone", sent.get("nameT8"));
        assertEquals("pw", sent.get("password"));
        final byte[] message = ("hif.device|hif1abc|" + DEVICE.publicKeyText() + "|https://a.hif.test").getBytes(StandardCharsets.UTF_8);
        assertTrue("signed by the device", com.projectt48.globalEncryptCore.part.signatureEngine.verify(
                com.projectt48.globalEncryptCore.enumClass.enumSignatureAlgorithm.Ed25519, DEVICE.publicKey(), message,
                meshDocument.fromBase64url(sent.get("proof"))));

        assertEquals(identity.FROZEN, identity.held(DEVICE).reason());
        assertEquals(DEVICE.publicKeyText(), server.requests.get(1).form().get("key"));
    }

    @Test
    public void theCardSaysItsMaster() {
        final String card = "e30." + meshDocument.base64url(("{\"exportImport\":{\"type\":\"modelIdentityCard\","
                + "\"dataModel\":{\"id\":\"hif1abc\",\"origin\":\"https://a.hif.test\"}}}").getBytes(StandardCharsets.UTF_8)) + ".c2ln";
        assertEquals("https://a.hif.test", identity.cardOrigin(card));
        assertNull(identity.cardOrigin("pas.une"));
        assertNull(identity.cardOrigin(null));
    }

    @Test
    public void theDeviceConsentsToTheServerThatBecomesTheMaster() {
        final fakeServer server = new fakeServer()
                .answer("identityEmergency", fakeServer.ok("\"Migration\":[{\"step\":\"identity\",\"id\":\"hif1abc\",\"version\":1,"
                        + "\"basis\":\"digest\",\"origin\":\"https://c.hif.test\",\"key\":\"keyC\"}]"))
                .answer("identityEmergency", fakeServer.ok("\"Migration\":[{\"step\":\"emergency\",\"documents\":[\"bi.r.th\",\"em.er.g\"]}]"));
        final fakeServer.memory session = new fakeServer.memory(null, null);
        final identity identity = new identity(server.transport(session), session);
        final result<emergencyOffer> offer = identity.emergencyOffer(List.of("bi.r.th", "ca.r.d"));
        assertEquals(new emergencyOffer("hif1abc", 1, "digest", "https://c.hif.test", "keyC"), offer.value());
        assertEquals("identity", server.requests.get(0).form().get("step"));

        final result<List<String>> file = identity.emergency(List.of("bi.r.th", "ca.r.d"), offer.value(), DEVICE, null,
                "ada@hif.test", "pw", "Ada");
        assertEquals(List.of("bi.r.th", "em.er.g"), file.value());
        final var sent = server.requests.get(1).form();
        assertEquals("emergency", sent.get("step"));
        assertEquals("ada@hif.test", sent.get("email"));
        assertEquals("Ada", sent.get("name"));
        assertEquals("", sent.get("copy"));
        final JsonObject consent = payload(sent.get("consent"));
        assertEquals("hif1abc", consent.get("id").getAsString());
        assertEquals("the version the new master signs", 2, consent.get("v").getAsLong());
        assertEquals("https://c.hif.test", consent.get("origin").getAsString());
        assertEquals("keyC", consent.get("key").getAsString());
        assertEquals("digest", consent.get("basis").getAsString());
        final JsonObject header = JsonParser.parseString(new String(meshDocument.fromBase64url(sent.get("consent").split("\\.")[0]),
                StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals("hif.consent", header.get("typ").getAsString());
        assertEquals(DEVICE.kid(), header.get("kid").getAsString());
    }

    @Test
    public void theConsentIsWrittenAsHiFWritesIt() {
        // the same string as HiF's EmergencyServiceTest: HiF checks the signature on these bytes
        assertEquals("{\"exportImport\":{\"type\":\"com.projectt48.T6.model.identity.modelIdentityConsent\",\"dataModel\":"
                        + "{\"id\":\"hif1abc\",\"v\":2,\"origin\":\"https://c.hif.test\",\"key\":\"keyC\",\"basis\":\"digest\","
                        + "\"iat\":5,\"jti\":\"AAECAwQFBgcICQoLDA0ODw\"},\"minify\":true,\"sanitizationMode\":\"NONE\"}}",
                meshDocument.canonical(new com.projectt48.T6.model.identity.modelIdentityConsent("hif1abc", 2,
                        "https://c.hif.test", "keyC", "digest", 5, "AAECAwQFBgcICQoLDA0ODw")));
    }

    @Test
    public void theFormerMasterFreezesReturnsGivesItsCopyAndErasesItself() {
        final fakeServer server = new fakeServer()
                .answer("identityFormer", fakeServer.ok("\"Migration\":[{\"step\":\"state\",\"state\":\"frozen\",\"version\":1,\"canReturn\":true}]"))
                .answer("identityFormer", fakeServer.refused("otp"))
                .answer("identityFormer", fakeServer.ok("\"Migration\":[{\"step\":\"final\",\"documents\":[\"co.p.y\",\"ro.t.ation\"]}]"))
                .answer("identityCopy", fakeServer.ok("\"Migration\":[{\"step\":\"copy\",\"documents\":[\"re.ce.ipt\"]}]"))
                .answer("identityFormer", fakeServer.ok("\"Migration\":[{\"step\":\"receipt\",\"erased\":true}]"))
                .answer("identityMoved", fakeServer.ok("\"Migration\":[{\"step\":\"receipt\",\"documents\":[\"mo.v.e\"]}]"));
        final fakeServer.memory session = new fakeServer.memory("tok", null);
        final identity identity = new identity(server.transport(session), session);
        assertEquals(new formerState("frozen", 1, true), identity.freeze(List.of("bi.r.th", "em.er.g")).value());
        assertEquals("state", server.requests.get(0).form().get("step"));
        assertEquals("otp", identity.returnHere("pw", null).reason());
        assertEquals("", server.requests.get(1).form().get("otp"));
        final List<String> copy = identity.finalCopy().value();
        assertEquals(List.of("co.p.y", "ro.t.ation"), copy);
        assertEquals(List.of("re.ce.ipt"), identity.takeCopy(copy).value());
        assertTrue(identity.finalReceipt(List.of("re.ce.ipt")).value());
        assertEquals("receipt", server.requests.get(4).form().get("step"));
        assertEquals(List.of("mo.v.e"), identity.departed(List.of("re.ce.ipt")).value());
        assertFalse(server.requests.get(5).form().containsKey("step"));
    }

    @Test
    public void theOldMasterTakesTheSecondFactorCode() {
        final fakeServer server = new fakeServer().answer("identityLeave", fakeServer.refused("otpCode"));
        final fakeServer.memory session = new fakeServer.memory("tok", null);
        assertEquals("otpCode", new identity(server.transport(session), session).leave(List.of("to.k.en"), "pw", "123456").reason());
        assertEquals("123456", server.requests.get(0).form().get("otp"));
    }
}
