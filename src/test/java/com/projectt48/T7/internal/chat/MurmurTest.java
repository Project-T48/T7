package com.projectt48.T7.internal.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.projectt48.T6.enums.enumWs;
import com.projectt48.T6.model.modelMessageGroup;
import com.projectt48.T7.chat.Drafts;
import com.projectt48.T7.chat.Murmur;
import com.projectt48.T7.chat.MurmurBoard;
import com.projectt48.T7.chat.MurmurFrames;
import com.projectt48.T7.host.Journal;
import com.projectt48.T7.testkit.FakeClock;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Defect D15 of the tests of 2026-11-25 (HiF IL-ECRIT.md §6): one line per group naming everyone typing there, the
 * account's other devices, the shared draft. Frames as HiF 2.0.0-beta-89 relays them (T8 {@code TypingBoardTest}
 * before phase 2 of HiF T8-VERS-T7.md).
 */
public class MurmurTest {

    private final List<String> changes = new ArrayList<>();
    private final FakeClock clock = new FakeClock(1_000);
    private final MurmurBoard board = MurmurBoard.create();
    private boolean sharing = true;
    private final DraftKeeper drafts = new DraftKeeper(() -> sharing, clock, Runnable::run);
    private final MurmurFrames frames = MurmurFrames.create(board, drafts, clock, Journal.SILENT);

    @Before
    public void setUp() {
        board.addListener((server, idGroup) -> changes.add(server + "/" + idGroup));
    }

    private static modelMessageGroup frame(String idUser, String idGroup, String draft) {
        final modelMessageGroup frame = Murmur.announcement(idGroup, idUser, 1, "k", draft);
        frame.setKeyMessage(null);
        return frame;
    }

    // ------------------------------------------------------------------ the board

    @Test
    public void oneLinePerGroupWithEveryoneTypingInTheOrderTheyBegan() {
        assertTrue(board.heard("", "g1", "ana", 1_000));
        assertTrue(board.heard("", "g1", "ben", 1_100));
        assertFalse("a repeat begins nothing", board.heard("", "g1", "ana", 1_200));

        assertEquals(Arrays.asList("ana", "ben"), board.typists("", "g1", 1_300));
        assertEquals(Collections.emptyList(), board.typists("", "g2", 1_300));
        assertEquals(Collections.emptyList(), board.typists("https://other", "g1", 1_300));
        assertEquals("one change per typist who began", Arrays.asList("/g1", "/g1"), changes);
    }

    @Test
    public void aTypistNotHeardForAMinuteGoesAndBeginsAgainAfter() {
        board.heard("", "g1", "ana", 1_000);
        assertEquals(Collections.singletonList("ana"), board.typists("", "g1", 1_000 + MurmurBoard.MAX_AGE_MS - 1));
        assertEquals(Collections.emptyList(), board.typists("", "g1", 1_000 + MurmurBoard.MAX_AGE_MS));
        assertTrue("a new typing, a new notification", board.heard("", "g1", "ana", 2_000 + MurmurBoard.MAX_AGE_MS));
    }

    @Test
    public void anEndOrAMessageRemovesOnlyItsAuthor() {
        board.heard("", "g1", "ana", 1_000);
        board.heard("", "g1", "ben", 1_000);
        board.ended("", "g1", "ana");
        assertEquals(Collections.singletonList("ben"), board.typists("", "g1", 1_000));

        final modelMessageGroup message = new modelMessageGroup();
        message.setIdUser("ben");
        message.setIdGroup("g1");
        message.setIdMessage("m1");
        frames.message("", "me", message);
        assertEquals(Collections.emptyList(), board.typists("", "g1", 1_000));
    }

    @Test
    public void anEndWithoutAnnouncementChangesNothing() {
        board.ended("", "g1", "ana");
        assertTrue(changes.isEmpty());
    }

    @Test
    public void aClosedStreamOrADepartureClearsTheirTypists() {
        board.heard("", "g1", "ana", 1_000);
        board.heard("", "g2", "ana", 1_000);
        board.heard("", "g2", "ben", 1_000);
        board.heard("https://other", "g1", "ana", 1_000);

        board.removeAuthor("", "ana");
        assertEquals(Collections.emptyList(), board.typists("", "g1", 1_000));
        assertEquals(Collections.singletonList("ben"), board.typists("", "g2", 1_000));
        assertEquals("another server keeps its own", Collections.singletonList("ana"),
                board.typists("https://other", "g1", 1_000));

        board.clearServer("");
        assertEquals(Collections.emptyList(), board.typists("", "g2", 1_000));
        assertEquals(Collections.singletonList("ana"), board.typists("https://other", "g1", 1_000));
    }

    // ------------------------------------------------------------------ frames

    @Test
    public void theNotificationComesOncePerTypingAndNeverForTheAccount() {
        assertTrue(frames.received("", "me", enumWs.presCallMessageWs, frame("ana", "g1", null)));
        assertFalse(frames.received("", "me", enumWs.presCallMessageWs, frame("ana", "g1", null)));
        assertFalse("the account on another device", frames.received("", "me", enumWs.presCallMessageWs,
                frame("me", "g1", null)));
        assertEquals("the account counts on the line", Arrays.asList("ana", "me"), board.typists("", "g1",
                clock.now()));

        assertFalse(frames.received("", "me", enumWs.removePresCallMessageWs, frame("ana", "g1", null)));
        assertEquals(Collections.singletonList("me"), board.typists("", "g1", clock.now()));
    }

    @Test
    public void aFrameWithoutGroupOrAuthorIsIgnored() {
        assertFalse(frames.received("", "me", enumWs.presCallMessageWs, frame("", "g1", null)));
        assertFalse(frames.received("", "me", enumWs.presCallMessageWs, frame("ana", "", null)));
        assertTrue(changes.isEmpty());
    }

    // ------------------------------------------------------------------ the shared draft

    @Test
    public void theDraftOfAnotherDeviceOfTheAccountIsAppliedToItsGroup() {
        final List<String> applied = new ArrayList<>();
        final Drafts.Listener shown = (key, text) -> applied.add(key + "=" + text);
        drafts.addListener(shown);
        try {
            frames.received("", "me", enumWs.presCallMessageWs, frame("me", "g1", "bonjour"));
            assertEquals("bonjour", drafts.draftOf("g1"));
            assertEquals(Collections.singletonList("g1=bonjour"), applied);

            frames.received("", "me", enumWs.presCallMessageWs, frame("me", "g1", null));
            assertEquals("a frame without draft says nothing about it", "bonjour", drafts.draftOf("g1"));

            frames.received("", "me", enumWs.removePresCallMessageWs, frame("me", "g1", ""));
            assertEquals("erased everywhere", "", drafts.draftOf("g1"));
        } finally {
            drafts.removeListener(shown);
        }
    }

    @Test
    public void theDraftOfAnotherAccountIsNeverApplied() {
        frames.received("", "me", enumWs.presCallMessageWs, frame("ana", "g1", "secret"));
        assertEquals("", drafts.draftOf("g1"));
    }

    @Test
    public void nothingIsAppliedWhenTheDraftsAreNotShared() {
        sharing = false;
        frames.received("", "me", enumWs.presCallMessageWs, frame("me", "g1", "bonjour"));
        assertEquals("", drafts.draftOf("g1"));
    }

    @Test
    public void aDraftReceivedWhileTypingWaitsForTheFieldToBeIdle() {
        drafts.keep("g1", "ici", 10_000);
        drafts.remote("g1", "là-bas", 10_000 + Drafts.LOCAL_GUARD_MS - 1);
        assertEquals("not overwritten under the fingers", "ici", drafts.draftOf("g1"));
        assertEquals(1, clock.pending());

        drafts.applyHeld("g1", 10_000 + Drafts.LOCAL_GUARD_MS);
        assertEquals("applied once idle", "là-bas", drafts.draftOf("g1"));
    }

    @Test
    public void typingAgainAfterADraftReceivedKeepsTheLocalText() {
        drafts.keep("g1", "ici", 10_000);
        drafts.remote("g1", "là-bas", 10_001);
        drafts.keep("g1", "ici encore", 10_002);

        drafts.applyHeld("g1", 20_000);
        assertEquals("the local text, sent after, is the last", "ici encore", drafts.draftOf("g1"));
    }

    @Test
    public void aMessageOfAnotherDeviceClearsTheDraftAMessageSentHereDoesNot() {
        drafts.remote("g1", "bonjour", 1);
        final modelMessageGroup echo = new modelMessageGroup();
        echo.setIdUser("me");
        echo.setIdGroup("g1");
        echo.setIdMessage("m-here");
        drafts.sentHere("m-here");
        frames.message("", "me", echo);
        assertEquals("bonjour", drafts.draftOf("g1"));

        echo.setIdMessage("m-other-device");
        frames.message("", "me", echo);
        assertEquals("", drafts.draftOf("g1"));
    }

    @Test
    public void aMessageOfAnotherAccountLeavesTheDraft() {
        drafts.remote("g1", "bonjour", 1);
        final modelMessageGroup message = new modelMessageGroup();
        message.setIdUser("ana");
        message.setIdGroup("g1");
        message.setIdMessage("m1");
        frames.message("", "me", message);
        assertEquals("bonjour", drafts.draftOf("g1"));
    }
}
