package com.projectt48.T7.api;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.projectt48.T6.model.modelSurvey;
import com.projectt48.T6.model.modelSurveyAnswer;
import com.projectt48.T6.model.modelSurveyResults;
import com.projectt48.T7.internal.net.reader;
import com.projectt48.T7.internal.net.transport;
import com.projectt48.T7.records.result;
import com.projectt48.T7.records.serverResponse;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The surveys (HiF APRES-TESTS.md §2): always anonymous, every answer final. A member who bought the right to create
 * complex contents (HiF beta-24, §1; the group's creator too) opens one in a group; HiF caps how long it stays open
 * by the display hours of their circle read as days.
 */
public final class surveys {

    /** The survey kind is forbidden in this group (its content restriction). */
    public static final String REASON_FORBIDDEN = "forbidden_survey";
    /** Neither the circle gives {@code createSurvey} nor is the account the group's creator (a HiF before beta-24). */
    public static final String REASON_CIRCLE = "circle";
    /**
     * The account did not buy the right to create complex contents (events, surveys), the group's creator included
     * (HiF beta-24, APRES-TESTS.md §1): {@code server().buyComplexContent} buys it.
     */
    public static final String REASON_COMPLEX = "complex";
    /** The circle rights could not be read: try again later. */
    public static final String REASON_RIGHTS = "rights";
    /** The author has too many surveys open in this group. */
    public static final String REASON_TOO_MANY = "too_many";
    /** The title is empty or too long. */
    public static final String REASON_TITLE = "survey_title";
    /** No question, or too many, or pages out of order (the first not 1, one skipped or going back). */
    public static final String REASON_QUESTIONS = "survey_questions";
    /** A question is not complete (label, at least two distinct options, a scale of two steps or more). */
    public static final String REASON_QUESTION = "survey_question";
    /** The closing date is past, or later than the circle allows. */
    public static final String REASON_CLOSING = "survey_closing";
    /** The creator has not enough spendable points for these places (HiF 2.0.0-beta-19). */
    public static final String REASON_POINTS = "points";
    /** No place bought, or more than the server allows. */
    public static final String REASON_PLACES = "survey_places";
    /** Every place is taken: the survey is closed. */
    public static final String REASON_FULL = "full";
    /** The survey is closed: no more answers. */
    public static final String REASON_CLOSED = "closed";
    /** The thirteenth circle keeps this account and the author of the survey apart. */
    public static final String REASON_CIRCLE13 = com.projectt48.T7.records.serverResponse.REASON_CIRCLE13;

    /** The group is read only: its creator entered the Underground (HiF UNDERGROUND.md §6.4). */
    public static final String REASON_GROUP_FROZEN = com.projectt48.T7.records.serverResponse.REASON_GROUP_FROZEN;
    /** The conversation is only read by this account, in the 13th circle ({@link com.projectt48.T7.records.serverResponse#REASON_CONVERSATION_LOCKED}). */
    public static final String REASON_CONVERSATION_LOCKED = com.projectt48.T7.records.serverResponse.REASON_CONVERSATION_LOCKED;
    /** This account has already answered: an answer is final. */
    public static final String REASON_ANSWERED = "exist";
    /** The results are not visible to this account (yet). */
    public static final String REASON_HIDDEN = "hidden";
    /** Only the author closes a survey, and only while it is open. */
    public static final String REASON_REFUSED = "refused";

    private static final Gson GSON = new Gson();

    private final transport transport;

    surveys(transport transport) {
        this.transport = transport;
    }

    /**
     * Opens a survey in a group.
     *
     * @param survey its title, questions, results visibility, closing date and places (the answers its author pays,
     *               HiF 2.0.0-beta-19: without them HiF reads 0 and refuses with {@link #REASON_PLACES}); the other
     *               fields are ignored
     * @return the id HiF gave it
     */
    public result<String> create(String idUser, String idGroup, modelSurvey survey) {
        final JsonObject definition = new JsonObject();
        definition.addProperty("title", survey.getTitle());
        definition.add("questions", GSON.toJsonTree(survey.getQuestions()));
        definition.addProperty("results", survey.getResults().name());
        definition.addProperty("closesAt", survey.getClosesAt());
        definition.addProperty("places", survey.getPlaces());

        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idGroup", idGroup);
        parameters.put("survey", definition.toString());
        final serverResponse response = transport.call("insertSurvey", parameters);
        if (!response.successful()) return result.failure(response.reason());
        final String id = reader.text(response.data(), "Code_Return", "idSurvey");
        return id == null ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(id);
    }

    /** The surveys of a group, the newest first, with what concerns this account (answered, results visible…). */
    public result<List<modelSurvey>> ofGroup(String idUser, String idGroup) {
        return list(idUser, idGroup);
    }

    /**
     * One survey, as {@link #ofGroup} gives it, for its card in a group's chat (HiF CONTENUS-CHAT.md): HiF applies the
     * rules of the lists ({@code access}, {@code circle13}).
     */
    public result<modelSurvey> one(String idUser, String idSurvey) {
        final serverResponse response = transport.call("selectSurvey", Map.of("idUser", idUser, "idSurvey", idSurvey));
        if (!response.successful()) return result.failure(response.reason());
        final modelSurvey survey = reader.first(response.data(), "Survey", modelSurvey.class);
        return survey == null ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(survey);
    }

    /** The surveys of the administration this account may answer. */
    public result<List<modelSurvey>> ofServer(String idUser) {
        return list(idUser, "");
    }

    private result<List<modelSurvey>> list(String idUser, String idGroup) {
        final serverResponse response = transport.call("selectSurveys", Map.of("idUser", idUser, "idGroup", idGroup));
        if (!response.successful()) return result.failure(response.reason());
        return result.success(reader.list(response.data(), "Survey", modelSurvey.class));
    }

    /**
     * Answers a survey, once and for all.
     *
     * @param answers one per question, in their order
     */
    public result<String> answer(String idUser, String idSurvey, List<modelSurveyAnswer> answers) {
        final JsonArray array = new JsonArray();
        for (modelSurveyAnswer answer : answers) array.add(GSON.toJsonTree(answer));
        final Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("idUser", idUser);
        parameters.put("idSurvey", idSurvey);
        parameters.put("answers", array.toString());
        return returnCode(transport.call("insertSurveyAnswer", parameters));
    }

    /** The author closes a survey before its date. */
    public result<String> close(String idUser, String idSurvey) {
        return returnCode(transport.call("closeSurvey", Map.of("idUser", idUser, "idSurvey", idSurvey)));
    }

    /** The results, when the author's choice lets this account see them. */
    public result<modelSurveyResults> results(String idUser, String idSurvey) {
        final serverResponse response = transport.call("selectSurveyResults", Map.of("idUser", idUser, "idSurvey", idSurvey));
        if (!response.successful()) return result.failure(response.reason());
        final modelSurveyResults results = reader.first(response.data(), "SurveyResults", modelSurveyResults.class);
        return results == null ? result.failure(serverResponse.REASON_UNREADABLE) : result.success(results);
    }

    private static result<String> returnCode(serverResponse response) {
        if (!response.successful()) return result.failure(response.reason());
        final String code = reader.text(response.data(), "Code_Return", "reussite");
        return result.success(code != null ? code : "ok");
    }
}
