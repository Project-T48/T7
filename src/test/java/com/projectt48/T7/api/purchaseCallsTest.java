package com.projectt48.T7.api;

import com.projectt48.T6.model.modelCircleRights;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.projectt48.T6.enums.enumRefCircleCommon;
import com.projectt48.T6.model.modelItemWallet;
import com.projectt48.T7.internal.net.httpCall;
import com.projectt48.T7.interfaces.sessionStorage;
import com.projectt48.T7.internal.net.reader;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;

import org.junit.Test;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Buying circle items and reading what is left to spend (POINTS-V2.md §6), and the decimal points of an account. The
 * network is a fake; as in {@code deleteCallsTest}, answers are read from an already opened {@link serverResponse}.
 */
public class purchaseCallsTest {

    private static final class Session implements sessionStorage {
        @Override
        public String sessionToken() {
            return "tok";
        }

        @Override
        public void sessionToken(String token) {
        }

        @Override
        public String deviceToken() {
            return null;
        }

        @Override
        public void deviceToken(String token) {
        }
    }

    private static final class Fake implements httpCall {
        final AtomicReference<String> url = new AtomicReference<>();
        final AtomicReference<Map<String, String>> form = new AtomicReference<>();

        @Override
        public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
            this.url.set(url);
            this.form.set(form);
            return new httpResponse(200, null);
        }
    }

    private static final String WALLET = "{\"StateRequest\":[{\"error\":\"\",\"state\":1}],\"Wallet\":[{\"points\":125.25,"
            + "\"threshold\":90.0,\"spent\":25.0,\"spendable\":10.25,\"canBuy\":true}]}";

    @Test
    public void buyingCallsTheRouteWithTheAccountTheCircleAndTheT6NameOfTheItem() {
        final Fake network = new Fake();
        new server(new transport("https://hif.example.com", new Session(), network))
                .buyItem("ada", "esZ6eR29", enumRefCircleCommon.timeDisplay);

        assertEquals("https://hif.example.com/buyItem", network.url.get());
        assertEquals(Set.of("idUser", "idCircle", "item"), network.form.get().keySet());
    }

    @Test
    public void theCircleItselfIsNotAnItemAndNothingIsSent() {
        final Fake network = new Fake();
        final result<modelItemWallet> outcome = new server(new transport("https://hif.example.com", new Session(), network))
                .buyItem("ada", "esZ6eR29", enumRefCircleCommon.circle);

        assertFalse(outcome.successful());
        assertEquals("var", outcome.reason());
        assertNull(network.url.get());
    }

    @Test
    public void theWalletIsReadWithItsDecimals() {
        final result<modelItemWallet> outcome = server.walletOf(serverResponse.success(WALLET));

        assertTrue(outcome.successful());
        assertEquals(125.25, outcome.value().points(), 0);
        assertEquals(10.25, outcome.value().spendable(), 0);
        assertTrue(outcome.value().canBuy());
    }

    @Test
    public void aRefusalKeepsTheCodeOfTheServer() {
        for (String code : new String[]{"points", "owned", "above", "circle", "status", "sql"}) {
            final result<modelItemWallet> outcome = server.walletOf(serverResponse.failure(code));
            assertFalse(outcome.successful());
            assertEquals(code, outcome.reason());
        }
    }

    @Test
    public void anAnswerWithoutWalletIsUnreadable() {
        final result<modelItemWallet> outcome = server.walletOf(serverResponse.success("{\"StateRequest\":[{\"state\":1}]}"));

        assertEquals(serverResponse.REASON_UNREADABLE, outcome.reason());
    }

    private static final String RIGHTS = "{\"StateRequest\":[{\"error\":\"\",\"state\":1}],\"Rights\":[{\"idCircle\":\"esZ6eR29\","
            + "\"lawLevel\":2,\"master\":false,\"fallen\":false,\"timeDisplay\":14400000,\"sizeExtraUser\":2,"
            + "\"numberExtraUser\":1,\"numberUserConvers\":5,\"rewards\":[\"imageMedia\",\"modifMessage\"]}]}";

    @Test
    public void theRightsComputedByHiFAreReadAsTheyCome() {
        final result<modelCircleRights> outcome = server.rightsOf(serverResponse.success(RIGHTS));

        assertTrue(outcome.successful());
        assertEquals("esZ6eR29", outcome.value().idCircle());
        assertEquals(14400000L, outcome.value().timeDisplay());
        assertEquals(5, outcome.value().numberUserConvers());
        assertTrue(outcome.value().grants("imageMedia"));
        assertFalse(outcome.value().grants("videoMedia"));
    }

    @Test
    public void theRightToCreateComplexContentsIsReadAndFalseFromAnOlderHiF() {
        assertFalse(server.rightsOf(serverResponse.success(RIGHTS)).value().complexContent());
        final String bought = RIGHTS.replace("\"rewards\":", "\"complexContent\":true,\"costs\":{\"complex_content\":200.0,"
                + "\"event\":20.0},\"rewards\":");
        final modelCircleRights rights = server.rightsOf(serverResponse.success(bought)).value();
        assertTrue(rights.complexContent());
        assertEquals(200.0, rights.cost("complex_content"), 0);
        assertEquals(20.0, rights.cost("event"), 0);
    }

    @Test
    public void buyingTheRightToCreateComplexContentsCallsTheItemRoute() {
        final Fake network = new Fake();
        new server(new transport("https://hif.example.com", new Session(), network)).buyComplexContent("ada");

        assertEquals("https://hif.example.com/buyItem", network.url.get());
        assertEquals(Set.of("idUser", "idCircle", "item"), network.form.get().keySet());
    }

    @Test
    public void anAnswerWithoutRightsIsUnreadable() {
        assertEquals(serverResponse.REASON_UNREADABLE, server.rightsOf(serverResponse.success(WALLET)).reason());
        assertEquals("sql", server.rightsOf(serverResponse.failure("sql")).reason());
    }

    @Test
    public void theHeldCircleOfAProfileReadOverHttpIsKept() {
        // HiF writes the profile JSON by hand over HTTP; T7 reads it into the same model as the stream (modelUserWs)
        final com.projectt48.T6.model.modelUserWs profile = reader.first(
                "{\"User\":[{\"name\":\"Ada\",\"photoUser\":\"\",\"idCircle\":\"esZ6eR29\"}]}", "User",
                com.projectt48.T6.model.modelUserWs.class);
        assertEquals("esZ6eR29", profile.getIdCircle());
    }

    @Test
    public void accountPointsAreDecimalAndMayBeNegative() {
        assertEquals(12.34, reader.decimal("{\"PointsUser\":[{\"points\":12.34}]}", "PointsUser", "points", 0), 0);
        assertEquals(-3.5, reader.decimal("{\"PointsUser\":[{\"points\":-3.5}]}", "PointsUser", "points", 0), 0);
        assertEquals(0, reader.decimal("{\"PointsUser\":[{\"points\":\"x\"}]}", "PointsUser", "points", 0), 0);
        assertEquals(7, reader.decimal(null, "PointsUser", "points", 7), 0);
    }
}
