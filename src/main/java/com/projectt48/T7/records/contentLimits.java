package com.projectt48.T7.records;

/**
 * The limits of the events, the surveys and the reason of a ban a HiF applies, read on its card (route {@code selectHiF}, HiF beta-136): the
 * server rules its administration sets (owner, 2026-12-14). T8 checks the same before sending. A HiF that does not say
 * one (0 or less) gives the value HiF had before the rules were settable.
 */
public record contentLimits(int eventTitle, int eventDescription, int eventPrivateText, int eventUrl, int eventAheadDays,
                            int surveyTitle, int surveyQuestions, int surveyLabel, int surveyOptions, int surveyOption,
                            int surveyScale, int surveyTextAnswer, int surveyPlaces, int exclusionReason) {

    public contentLimits {
        eventTitle = or(eventTitle, 120);
        eventDescription = or(eventDescription, 2000);
        eventPrivateText = or(eventPrivateText, 1000);
        eventUrl = or(eventUrl, 500);
        eventAheadDays = or(eventAheadDays, 365);
        surveyTitle = or(surveyTitle, 200);
        surveyQuestions = or(surveyQuestions, 20);
        surveyLabel = or(surveyLabel, 500);
        surveyOptions = or(surveyOptions, 10);
        surveyOption = or(surveyOption, 200);
        surveyScale = or(surveyScale, 11);
        surveyTextAnswer = or(surveyTextAnswer, 2000);
        surveyPlaces = or(surveyPlaces, 10_000);
        exclusionReason = or(exclusionReason, 300);
    }

    /** The limits of a HiF that says none. */
    public static contentLimits defaults() {
        return new contentLimits(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    private static int or(int value, int fallback) {
        return value > 0 ? value : fallback;
    }
}
