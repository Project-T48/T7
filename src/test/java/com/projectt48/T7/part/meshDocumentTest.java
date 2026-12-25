package com.projectt48.T7.part;

import com.projectt48.T6.enums.enumIdentityDocument;
import com.projectt48.T6.model.mesh.modelIdentityDevice;
import com.projectt48.T6.model.mesh.modelMeshCharter;
import com.projectt48.T6.model.mesh.modelMeshMessage;
import com.projectt48.T6.model.mesh.modelMeshReceipt;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class meshDocumentTest {

    /** RFC 8032, test 1. */
    private static final meshDocument.key RFC = meshDocument.key.of(
            HexFormat.of().parseHex("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60"));

    @Test
    public void theCanonicalFormIsWhatGlobalModelWritesOnHiF() {
        // written by modelUnify 3.2.1 on HiF (2026-11-15), byte for byte
        assertEquals("{\"exportImport\":{\"type\":\"com.projectt48.T6.model.mesh.modelMeshCharter\",\"dataModel\":"
                        + "{\"group\":\"g\",\"creator\":\"c\",\"rev\":1,\"members\":[\"a\",\"b\"],\"history\":\"catchUp\","
                        + "\"receipt\":\"r.r.r\",\"device\":\"d.d.d\",\"iat\":5,\"level\":false},\"minify\":true,\"sanitizationMode\":\"NONE\"}}",
                meshDocument.canonical(new modelMeshCharter("g", "c", 1, List.of("a", "b"), "catchUp", "r.r.r", "d.d.d", 5)));
        assertEquals("{\"exportImport\":{\"type\":\"com.projectt48.T6.model.mesh.modelMeshCharter\",\"dataModel\":"
                        + "{\"group\":\"g\",\"creator\":\"c\",\"rev\":2,\"members\":[\"c\"],\"history\":\"direct\","
                        + "\"receipt\":\"r\",\"device\":\"d\",\"iat\":7,\"level\":true},\"minify\":true,\"sanitizationMode\":\"NONE\"}}",
                meshDocument.canonical(new modelMeshCharter("g", "c", 2, List.of("c"), "direct", "r", "d", 7, true)));
        assertEquals("{\"exportImport\":{\"type\":\"com.projectt48.T6.model.mesh.modelMeshCharter\",\"dataModel\":"
                        + "{\"group\":\"g\",\"creator\":\"c\",\"rev\":1,\"members\":[],\"history\":\"direct\",\"device\":\"d\","
                        + "\"iat\":-5,\"level\":false},\"minify\":true,\"sanitizationMode\":\"NONE\"}}",
                meshDocument.canonical(new modelMeshCharter("g", "c", 1, List.of(), "direct", null, "d", -5)));
        assertEquals("{\"exportImport\":{\"type\":\"com.projectt48.T6.model.mesh.modelMeshMessage\",\"dataModel\":"
                        + "{\"group\":\"g\",\"author\":\"a\",\"seq\":1,\"kind\":\"text\",\"body\":\"q\\\" b\\\\ s/ <>&='é"
                        + "😀\\n\\t\\u0001\u007f\\u2028\",\"iat\":9},\"minify\":true,\"sanitizationMode\":\"NONE\"}}",
                meshDocument.canonical(new modelMeshMessage("g", "a", 1, "text",
                        "q\" b\\ s/ <>&='é😀\n\t\u0001\u007f ", 9)));
        assertEquals("{\"exportImport\":{\"type\":\"com.projectt48.T6.model.mesh.modelMeshMessage\",\"dataModel\":"
                        + "{\"group\":\"g\",\"author\":\"a\",\"seq\":9223372036854775807,\"kind\":\"text\",\"body\":\"\","
                        + "\"iat\":0},\"minify\":true,\"sanitizationMode\":\"NONE\"}}",
                meshDocument.canonical(new modelMeshMessage("g", "a", Long.MAX_VALUE, "text", "", 0)));
    }

    @Test
    public void theKidIsHiFs() {
        // base32 of the first 10 bytes of SHA-256 of the RFC 8032 public key, as HiF computes it
        assertEquals("eh7ddx5bksrgcytl", RFC.kid());
        assertEquals("11qYAYKxCrfVS_7TyWQHOg7hcvPapiMlrwIaaPcHURo", RFC.publicKeyText());
    }

    @Test
    public void aSignedDocumentReadsBackAndHoldsOnlyForItsKey() throws Exception {
        final modelMeshReceipt receipt = new modelMeshReceipt("group", "creator", 42);
        final String compact = meshDocument.sign(enumIdentityDocument.meshReceipt, RFC, receipt).compact();
        final meshDocument read = meshDocument.parse(compact).requireType(enumIdentityDocument.meshReceipt);
        assertTrue(read.signedBy(RFC.publicKey()));
        assertFalse(read.signedBy(meshDocument.key.generate().publicKey()));
        assertEquals(receipt, read.content(modelMeshReceipt.class));
        assertEquals("eh7ddx5bksrgcytl", read.kid());
        try {
            read.requireType(enumIdentityDocument.meshCharter);
            fail("type");
        } catch (meshDocument.refused expected) {
            // a receipt is not a charter
        }
    }

    @Test
    public void aChangedContentIsRefused() throws Exception {
        final String compact = meshDocument.sign(enumIdentityDocument.device, RFC,
                new modelIdentityDevice("ana", "phone", "key", 1, 2)).compact();
        final String[] parts = compact.split("\\.");
        final String other = new String(meshDocument.fromBase64url(parts[1]), StandardCharsets.UTF_8)
                .replace("\"ana\"", "\"bob\"");
        final String forged = parts[0] + "." + meshDocument.base64url(other.getBytes(StandardCharsets.UTF_8)) + "."
                + parts[2];
        assertFalse(meshDocument.parse(forged).signedBy(RFC.publicKey()));
    }

    @Test
    public void aContentNotWrittenTheCanonicalWayIsNotRead() throws Exception {
        // signed, but with the fields in another order: a reader must not accept two forms of one content
        final String header = "{\"alg\":\"EdDSA\",\"typ\":\"" + enumIdentityDocument.meshReceipt.typ() + "\",\"kid\":\""
                + RFC.kid() + "\"}";
        final String json = "{\"exportImport\":{\"type\":\"com.projectt48.T6.model.mesh.modelMeshReceipt\",\"dataModel\":"
                + "{\"creator\":\"c\",\"group\":\"g\",\"iat\":1},\"minify\":true,\"sanitizationMode\":\"NONE\"}}";
        final String input = meshDocument.base64url(header.getBytes(StandardCharsets.UTF_8)) + "."
                + meshDocument.base64url(json.getBytes(StandardCharsets.UTF_8));
        final String compact = input + "." + meshDocument.base64url(RFC.sign(input.getBytes(StandardCharsets.US_ASCII)));
        final meshDocument read = meshDocument.parse(compact);
        assertTrue(read.signedBy(RFC.publicKey()));
        try {
            read.content(modelMeshReceipt.class);
            fail("not canonical");
        } catch (meshDocument.refused expected) {
            // refused
        }
    }

    @Test
    public void malformedDocumentsAreRefused() {
        for (String compact : new String[]{null, "", "a.b", "a.b.c.d", "x".repeat(meshDocument.MAX_BYTES + 1),
                "e30.e30.AA"}) {
            try {
                meshDocument.parse(compact);
                fail(String.valueOf(compact).substring(0, Math.min(20, String.valueOf(compact).length())));
            } catch (meshDocument.refused expected) {
                // refused
            }
        }
    }
}
