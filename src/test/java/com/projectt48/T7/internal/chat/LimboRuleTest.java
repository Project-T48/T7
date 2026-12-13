package com.projectt48.T7.internal.chat;

import org.junit.Test;

import static com.projectt48.T7.chat.Limbo.Outcome.REFUSED;
import static com.projectt48.T7.chat.Limbo.Outcome.SENT;
import static com.projectt48.T7.chat.Limbo.Outcome.WAIT;
import static org.junit.Assert.assertEquals;

/** The rule of an answer for a waiting text (T8 {@code OutboxRuleTest} before phase 2). */
public class LimboRuleTest {

    @Test
    public void aRecordedTextIsSent() {
        assertEquals(SENT, LimboRule.of(true, null));
        assertEquals(SENT, LimboRule.of(true, "network"));
    }

    @Test
    public void aFailureThatCanPassWaits() {
        for (String reason : new String[]{null, "network", "session", "renewalRefused", "maintenance", "obsolete",
                "connexion", "sql", "unreadable", "undecryptable", "malformed", "exception",
                "http-500", "http-502", "http-503", "http-408", "http-429", "busy"}) {
            assertEquals(String.valueOf(reason), WAIT, LimboRule.of(false, reason));
        }
    }

    @Test
    public void aRefusalOfTheMessageIsFinal() {
        for (String reason : new String[]{"access", "var", "forbidden_text", "forbidden_link", "circle13",
                "http-403", "http-404", "http-400", "something-new"}) {
            assertEquals(reason, REFUSED, LimboRule.of(false, reason));
        }
    }
}
