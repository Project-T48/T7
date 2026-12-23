package com.projectt48.T7.records;

import org.junit.Test;

import java.util.Set;

import static org.junit.Assert.assertEquals;

/** The longest voice note on a HiF's card (HiF beta-131, FORMATS.md step 3). */
public class instanceContentsVoiceTest {

    @Test
    public void aCardThatDoesNotSayItGivesFiveMinutes() {
        assertEquals(instanceContents.VOICE_NOTE_SECONDS, new instanceContents(Set.of(), "on", "on").voiceNoteSeconds());
        assertEquals(instanceContents.VOICE_NOTE_SECONDS, new instanceContents(Set.of(), "on", "on", 0).voiceNoteSeconds());
        assertEquals(90, new instanceContents(Set.of(), "on", "on", 90).voiceNoteSeconds());
        assertEquals(instanceContents.SHORT_LOOP_SECONDS, new instanceContents(Set.of(), "on", "on", 90).shortLoopSeconds());
        assertEquals(instanceContents.SLIDE_SECONDS, new instanceContents(Set.of(), "on", "on", 90, 0, -1).slideSeconds());
        assertEquals(4, new instanceContents(Set.of(), "on", "on", 90, 4, 5).shortLoopSeconds());
        assertEquals(120, new instanceContents(Set.of(), "on", "on", 90, 4, 5).limits().eventTitle());
        assertEquals(60, new instanceContents(Set.of(), "on", "on", 90, 4, 5,
                new contentLimits(60, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)).limits().eventTitle());
    }
}
