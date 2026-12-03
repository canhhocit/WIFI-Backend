package com.wificaptive.surveys;

import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wificaptive.common.exception.BadRequestException;
import com.wificaptive.surveys.dto.SurveyResponseDto;
import com.wificaptive.surveys.dto.SurveyResponseSubmitRequest;
import com.wificaptive.surveys.dto.SurveyBranchingRuleDto;
import com.wificaptive.surveys.dto.SurveyDto;
import com.wificaptive.surveys.dto.SurveyQuestionDto;
import com.wificaptive.surveys.entity.Survey;
import com.wificaptive.surveys.entity.SurveyBranchingRule;
import com.wificaptive.surveys.entity.SurveyQuestion;
import com.wificaptive.surveys.entity.SurveyResponse;
import com.wificaptive.surveys.repository.SurveyBranchingRuleRepository;
import com.wificaptive.surveys.repository.SurveyQuestionRepository;
import com.wificaptive.surveys.repository.SurveyRepository;
import com.wificaptive.surveys.repository.SurveyResponseRepository;
import com.wificaptive.locations.repository.WifiLocationRepository;
import com.wificaptive.surveys.service.SurveyExcelService;
import com.wificaptive.surveys.service.SurveyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.Optional;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SurveyServiceTest {

    @Mock
    private SurveyRepository surveyRepository;

    @Mock
    private SurveyQuestionRepository questionRepository;

    @Mock
    private SurveyBranchingRuleRepository branchingRuleRepository;

    @Mock
    private SurveyResponseRepository responseRepository;

    @Mock
    private WifiLocationRepository locationRepository;

    @Mock
    private SurveyExcelService surveyExcelService;

    private SurveyService surveyService;
    private ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        surveyService = new SurveyService(
                surveyRepository,
                questionRepository,
                branchingRuleRepository,
                responseRepository,
                locationRepository,
                surveyExcelService,
                objectMapper
        );
    }

    @Test
    void testSubmitSurveyResponseEnforcesQuota() {
        Survey s = new Survey();
        s.setId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        s.setTitle("Khảo sát mức độ hài lòng về chất lượng Wi-Fi Nhà văn hóa");
        s.setActive(true);
        s.setMaxResponsesQuota(100);
        s.setCurrentResponsesCount(100); // Already reached quota

        when(surveyRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000001"))).thenReturn(Optional.of(s));

        SurveyResponseSubmitRequest req = new SurveyResponseSubmitRequest();
        req.setClientMac("00:11:22:33:44:55");
        req.setAnswers(Map.of("q1", "Rất hài lòng"));

        assertThrows(BadRequestException.class, () -> surveyService.submitResponse(UUID.fromString("00000000-0000-0000-0000-000000000001"), req));
    }

    @Test
    void createSurveyMapsDraftBranchTargetsToSavedQuestionIds() {
        Survey survey = new Survey();
        survey.setId(UUID.fromString("00000000-0000-0000-0000-000000000007"));
        List<SurveyQuestion> createdQuestions = new ArrayList<>();
        when(surveyRepository.save(any(Survey.class))).thenAnswer(invocation -> {
            Survey saved = invocation.getArgument(0);
            saved.setId(UUID.fromString("00000000-0000-0000-0000-000000000007"));
            return saved;
        });
        when(surveyRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000007"))).thenReturn(Optional.of(survey));
        when(questionRepository.save(any(SurveyQuestion.class))).thenAnswer(invocation -> {
            SurveyQuestion question = invocation.getArgument(0);
            question.setId(question.getSortOrder() == 0
                    ? UUID.fromString("00000000-0000-0000-0000-000000000100")
                    : UUID.fromString("00000000-0000-0000-0000-000000000101"));
            createdQuestions.add(question);
            return question;
        });
        when(questionRepository.findBySurveyIdOrderBySortOrderAsc(UUID.fromString("00000000-0000-0000-0000-000000000007"))).thenReturn(createdQuestions);
        when(branchingRuleRepository.findByQuestionId(any())).thenReturn(List.of());

        SurveyQuestionDto first = question(UUID.fromString("00000000-0000-0000-0000-0000000000d1"), "Câu đầu", 0);
        SurveyBranchingRuleDto branch = new SurveyBranchingRuleDto();
        branch.setConditionValue("Không hài lòng");
        branch.setNextQuestionId(UUID.fromString("00000000-0000-0000-0000-0000000000d2"));
        first.setBranchingRules(List.of(branch));
        SurveyQuestionDto second = question(UUID.fromString("00000000-0000-0000-0000-0000000000d2"), "Câu tiếp", 1);

        SurveyDto request = new SurveyDto();
        request.setTitle("Khảo sát thử");
        request.setQuestions(List.of(first, second));

        surveyService.createSurvey(request);

        org.mockito.ArgumentCaptor<SurveyBranchingRule> ruleCaptor = org.mockito.ArgumentCaptor.forClass(SurveyBranchingRule.class);
        verify(branchingRuleRepository).save(ruleCaptor.capture());
        assertEquals(UUID.fromString("00000000-0000-0000-0000-000000000100"), ruleCaptor.getValue().getQuestionId());
        assertEquals(UUID.fromString("00000000-0000-0000-0000-000000000101"), ruleCaptor.getValue().getNextQuestionId());
        assertTrue(createdQuestions.get(0).isRequired());
    }

    @Test
    void createSurveyRejectsBackwardBranchTargets() {
        Survey survey = new Survey();
        survey.setId(UUID.fromString("00000000-0000-0000-0000-000000000008"));
        when(surveyRepository.save(any(Survey.class))).thenAnswer(invocation -> {
            Survey saved = invocation.getArgument(0);
            saved.setId(UUID.fromString("00000000-0000-0000-0000-000000000008"));
            return saved;
        });
        when(questionRepository.save(any(SurveyQuestion.class))).thenAnswer(invocation -> {
            SurveyQuestion question = invocation.getArgument(0);
            question.setId(question.getSortOrder() == 0
                    ? UUID.fromString("00000000-0000-0000-0000-000000000200")
                    : UUID.fromString("00000000-0000-0000-0000-000000000201"));
            return question;
        });

        SurveyQuestionDto first = question(UUID.fromString("00000000-0000-0000-0000-0000000000d1"), "Câu đầu", 0);
        SurveyQuestionDto second = question(UUID.fromString("00000000-0000-0000-0000-0000000000d2"), "Câu sau", 1);
        SurveyBranchingRuleDto branch = new SurveyBranchingRuleDto();
        branch.setConditionValue("Có");
        branch.setNextQuestionId(UUID.fromString("00000000-0000-0000-0000-0000000000d1"));
        second.setBranchingRules(List.of(branch));

        SurveyDto request = new SurveyDto();
        request.setTitle("Khảo sát thử");
        request.setQuestions(List.of(first, second));

        assertThrows(BadRequestException.class, () -> surveyService.createSurvey(request));
        verify(branchingRuleRepository, never()).save(any(SurveyBranchingRule.class));
    }

    private SurveyQuestionDto question(UUID id, String text, int order) {
        SurveyQuestionDto question = new SurveyQuestionDto();
        question.setId(id);
        question.setQuestionText(text);
        question.setQuestionType("SINGLE_CHOICE");
        question.setSortOrder(order);
        question.setRequired(false);
        return question;
    }

    @Test
    void testSubmitSurveyResponseSuccess() {
        Survey s = new Survey();
        s.setId(UUID.fromString("00000000-0000-0000-0000-000000000002"));
        s.setTitle("Khảo sát chuyển đổi số");
        s.setActive(true);
        s.setMaxResponsesQuota(50);
        s.setCurrentResponsesCount(10);

        when(surveyRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000002"))).thenReturn(Optional.of(s));

        SurveyResponse mockResp = new SurveyResponse();
        mockResp.setId(UUID.fromString("00000000-0000-0000-0000-000000000101"));
        mockResp.setSurveyId(UUID.fromString("00000000-0000-0000-0000-000000000002"));
        mockResp.setClientMac("00:11:22:33:44:55");
        mockResp.setAnswersJson("{\"q1\":\"Rất tốt\"}");

        when(responseRepository.save(any(SurveyResponse.class))).thenReturn(mockResp);

        SurveyResponseSubmitRequest req = new SurveyResponseSubmitRequest();
        req.setClientMac("00:11:22:33:44:55");
        req.setAnswers(Map.of("q1", "Rất tốt"));

        SurveyResponseDto result = surveyService.submitResponse(UUID.fromString("00000000-0000-0000-0000-000000000002"), req);
        assertNotNull(result);
        assertEquals(11, s.getCurrentResponsesCount());
        verify(surveyRepository, times(1)).save(s);
    }

    @Test
    void testGetSurveyAnalyticsComputesBreakdownAndPercentage() {
        Survey s = new Survey();
        s.setId(UUID.fromString("00000000-0000-0000-0000-000000000005"));
        s.setTitle("Khảo sát tiện ích số TDP 1");
        s.setMaxResponsesQuota(200);

        when(surveyRepository.findById(UUID.fromString("00000000-0000-0000-0000-000000000005"))).thenReturn(Optional.of(s));

        SurveyQuestion q1 = new SurveyQuestion();
        q1.setId(UUID.fromString("00000000-0000-0000-0000-000000000010"));
        q1.setSurveyId(UUID.fromString("00000000-0000-0000-0000-000000000005"));
        q1.setQuestionText("Chất lượng Wi-Fi");
        q1.setQuestionType("SINGLE_CHOICE");
        q1.setOptionsJson("[\"Tốt\",\"Kém\"]");

        when(questionRepository.findBySurveyIdOrderBySortOrderAsc(UUID.fromString("00000000-0000-0000-0000-000000000005"))).thenReturn(java.util.List.of(q1));

        SurveyResponse r1 = new SurveyResponse();
        r1.setId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        r1.setSurveyId(UUID.fromString("00000000-0000-0000-0000-000000000005"));
        r1.setAnswersJson("{\"10\":\"Tốt\"}");

        SurveyResponse r2 = new SurveyResponse();
        r2.setId(UUID.fromString("00000000-0000-0000-0000-000000000002"));
        r2.setAnswersJson("{\"10\":\"Tốt\"}");

        SurveyResponse r3 = new SurveyResponse();
        r3.setId(UUID.fromString("00000000-0000-0000-0000-000000000003"));
        r3.setAnswersJson("{\"10\":\"Kém\"}");

        when(responseRepository.findBySurveyId(eq(UUID.fromString("00000000-0000-0000-0000-000000000005")), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(java.util.List.of(r1, r2, r3)));

        var analytics = surveyService.getSurveyAnalytics(UUID.fromString("00000000-0000-0000-0000-000000000005"));
        assertNotNull(analytics);
        assertEquals(3, analytics.getTotalResponses());
        assertEquals(200, analytics.getMaxResponsesQuota());
        assertEquals(1.5, analytics.getCompletionRatePercent());
        assertEquals(1, analytics.getQuestionAnalytics().size());

        var qa = analytics.getQuestionAnalytics().get(0);
        assertEquals(UUID.fromString("00000000-0000-0000-0000-000000000002"), qa.getOptionCounts().get("Tốt"));
        assertEquals(UUID.fromString("00000000-0000-0000-0000-000000000001"), qa.getOptionCounts().get("Kém"));
        assertEquals(66.7, qa.getOptionPercentages().get("Tốt"));
        assertEquals(33.3, qa.getOptionPercentages().get("Kém"));
    }
}

