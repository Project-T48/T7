package com.projectt48.T7.api;

import com.projectt48.T6.enums.enumSurveyQuestionType;
import com.projectt48.T6.enums.enumSurveyResults;
import com.projectt48.T6.model.modelSurvey;
import com.projectt48.T6.model.modelSurveyAnswer;
import com.projectt48.T6.model.modelSurveyQuestion;
import com.projectt48.T6.model.modelSurveyResults;
import com.projectt48.T7.internal.net.fakeServer;
import com.projectt48.T7.records.result;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The surveys as T7 sends and reads them (HiF APRES-TESTS.md §2). */
public class surveysTest {

    private static surveys on(fakeServer server) {
        return new surveys(server.transport(new fakeServer.memory("t", null)));
    }

    @Test
    public void aSurveyIsSentAsItsDefinitionAndGivesItsId() {
        final fakeServer server = new fakeServer().answer("insertSurvey",
                fakeServer.ok("\"Code_Return\":[{\"reussite\":\"ok\",\"idSurvey\":\"s1\"}]"));
        final modelSurveyQuestion question = new modelSurveyQuestion();
        question.setType(enumSurveyQuestionType.single);
        question.setLabel("Where?");
        question.setOptions(List.of("A", "B"));
        question.setPage(2);
        final modelSurvey survey = new modelSurvey();
        survey.setTitle("Lunch");
        survey.setQuestions(List.of(question));
        survey.setResults(enumSurveyResults.atClose);
        survey.setClosesAt(123L);
        survey.setPlaces(25);

        final result<String> created = on(server).create("u1", "g1", survey);

        assertEquals("s1", created.value());
        final String sent = server.requests.get(0).form().get("survey");
        assertTrue(sent, sent.contains("\"title\":\"Lunch\"") && sent.contains("\"results\":\"atClose\"")
                && sent.contains("\"closesAt\":123") && sent.contains("\"options\":[\"A\",\"B\"]")
                && sent.contains("\"page\":2"));
        // without its places HiF read 0 and refused every survey (owner, 2026-12-01: « 10 à 10000 »)
        assertTrue(sent, sent.contains("\"places\":25"));
        assertEquals("g1", server.requests.get(0).form().get("idGroup"));
    }

    @Test
    public void aListGivesTheSurveysWithWhatConcernsTheAccount() {
        final fakeServer server = new fakeServer().answer("selectSurveys", fakeServer.ok("\"Survey\":[{\"idSurvey\":\"s1\","
                + "\"title\":\"Lunch\",\"results\":\"afterAnswer\",\"closesAt\":9,\"answered\":true,\"answerCount\":3,"
                + "\"resultsVisible\":true,\"questions\":[{\"id\":\"q1\",\"page\":3,\"type\":\"scale\",\"label\":\"?\","
                + "\"scaleMin\":0,\"scaleMax\":10}]}]"));

        final List<modelSurvey> surveys = on(server).ofGroup("u1", "g1").value();

        assertEquals(1, surveys.size());
        assertTrue(surveys.get(0).isAnswered());
        assertEquals(3, surveys.get(0).getAnswerCount());
        assertEquals(enumSurveyQuestionType.scale, surveys.get(0).getQuestions().get(0).getType());
        assertEquals("q1", surveys.get(0).getQuestions().get(0).getId());
        assertEquals(3, surveys.get(0).getQuestions().get(0).getPage());
        assertEquals(10, surveys.get(0).getQuestions().get(0).getScaleMax());
    }

    /** The card of a survey in a group's chat reads it alone (HiF CONTENUS-CHAT.md, owner, 2026-12-07). */
    @Test
    public void oneSurveyForItsCardAndHiFsRefusalAsAReason() {
        final fakeServer server = new fakeServer().answer("selectSurvey", fakeServer.ok("\"Survey\":[{\"idSurvey\":\"s1\","
                + "\"title\":\"Lunch\",\"results\":\"always\",\"answered\":false,\"answerCount\":2}]"));
        final modelSurvey survey = on(server).one("u1", "s1").value();
        assertEquals("Lunch", survey.getTitle());
        assertEquals(2, survey.getAnswerCount());
        assertEquals("s1", server.requests.get(0).form().get("idSurvey"));

        final fakeServer refusing = new fakeServer().answer("selectSurvey", fakeServer.refused("circle13"));
        assertEquals("circle13", on(refusing).one("u1", "s1").reason());
        final fakeServer empty = new fakeServer().answer("selectSurvey", fakeServer.ok("\"Survey\":[]"));
        assertFalse(on(empty).one("u1", "s1").successful());
    }

    @Test
    public void answersGoOnePerQuestionAndARefusalIsAFailure() {
        final fakeServer server = new fakeServer()
                .answer("insertSurveyAnswer", fakeServer.ok("\"Code_Return\":[{\"reussite\":\"ok\"}]"))
                .answer("insertSurveyAnswer", fakeServer.refused(surveys.REASON_ANSWERED));
        final modelSurveyAnswer answer = new modelSurveyAnswer();
        answer.setChoices(List.of(1));

        assertTrue(on(server).answer("u1", "s1", List.of(answer)).successful());
        final result<String> again = on(server).answer("u1", "s1", List.of(answer));

        assertFalse(again.successful());
        assertEquals("exist", again.reason());
        assertTrue(server.requests.get(0).form().get("answers").contains("\"choices\":[1]"));
    }

    @Test
    public void theResultsAreRead() {
        final fakeServer server = new fakeServer().answer("selectSurveyResults", fakeServer.ok("\"SurveyResults\":[{"
                + "\"idSurvey\":\"s1\",\"answerCount\":2,\"questions\":[{\"counts\":[0,2]},{\"texts\":[\"a\",\"b\"]}]}]"));

        final modelSurveyResults results = on(server).results("u1", "s1").value();

        assertEquals(2, results.getAnswerCount());
        assertEquals(List.of(0, 2), results.getQuestions().get(0).getCounts());
        assertEquals(List.of("a", "b"), results.getQuestions().get(1).getTexts());
    }
}
