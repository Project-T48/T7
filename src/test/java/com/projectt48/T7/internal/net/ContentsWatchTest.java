package com.projectt48.T7.internal.net;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The side of the account as HiF 2.0.0-beta-150 says it, at each answer and on the stream it closes. */
public class ContentsWatchTest {

    private final ContentsWatch watch = new ContentsWatch();
    private final List<Boolean> told = new ArrayList<>();
    private String side = "T8";
    private int code = 200;

    private final httpCall wrapped = watch.watch(new httpCall() {
        @Override
        public httpResponse post(String url, Map<String, String> headers, Map<String, String> form) {
            return new httpResponse(code, "{}", null, side);
        }
    });

    public ContentsWatchTest() {
        watch.listener(told::add);
    }

    private void call(String route) {
        assertEquals("the answer goes on to the caller", code, wrapped.post("https://h/" + route, Map.of(), Map.of()).code());
    }

    @Test
    public void theFirstSideIsKeptAndEachChangeIsToldOnce() {
        call("a");
        assertEquals("nothing was read before", List.of(), told);
        side = "UNDERGROUND";
        call("a");
        call("a");
        assertEquals(List.of(true), told);
        assertTrue(watch.inside());
        side = "T8";
        call("a");
        assertEquals(List.of(true, false), told);
        assertFalse(watch.inside());
    }

    @Test
    public void theClosedStreamTellsItAndTheNextCallDoesNotRepeatIt() {
        call("a");
        watch.streamClosed(1012, "contents:UNDERGROUND");
        side = "UNDERGROUND";
        call("a");
        assertEquals(List.of(true), told);
    }

    @Test
    public void anAnswerWithoutTheSideSaysNothing() {
        call("a");
        for (String unknown : new String[]{null, "", "elsewhere"}) {
            side = unknown;
            call("a");
        }
        watch.streamClosed(1012, "restart");
        watch.streamClosed(1012, null);
        code = 0;
        side = "UNDERGROUND";
        call("a");
        assertEquals(List.of(), told);
    }

    @Test
    public void anotherAccountOnTheDeviceIsNotAMove() {
        side = "UNDERGROUND";
        call("a");
        side = null;
        call("selectUserProfile");
        side = "T8";
        call("a");
        assertEquals(List.of(), told);
        assertFalse(watch.inside());
    }
}
