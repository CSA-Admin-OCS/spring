package com.open.spring.mvc.automaticFRQFeedback;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.open.spring.mvc.aiconnections.AiConnectionService;
import com.open.spring.mvc.aiconnections.AiGradingRouter;
import com.open.spring.mvc.aiconnections.AiProviderClient;
import com.open.spring.mvc.aiconnections.AiTestProvider;
import com.open.spring.mvc.assignments.Assignment;
import com.open.spring.mvc.assignments.AssignmentAiGradingService.GradeResult;
import com.open.spring.mvc.assignments.AssignmentSubmission;
import com.open.spring.mvc.assignments.AssignmentSubmissionJPA;
import com.open.spring.mvc.assignments.GradingOutcome;
import com.open.spring.mvc.assignments.GradingResult;
import com.open.spring.mvc.assignments.SubmissionGradingService;
import com.open.spring.mvc.person.Person;
import com.open.spring.mvc.synergy.SynergyGrade;
import com.open.spring.mvc.synergy.SynergyGradeJpaRepository;

/** FRQ feedback stores its grade out of the assignment's points, like every other grade. */
class FeedbackGradeScaleTest {

    @ParameterizedTest
    @CsvSource({"9, 9, 9, 9.0", "9, 6, 9, 6.0", "9, 12, 9, 9.0", "1, 0.8, 1, 0.8"})
    void theGradeIsOnTheAssignmentsPointsScale(double points, double totalScore, int maxScore, double expected) {
        AiConnectionService keys = AiTestProvider.signedIn(7);
        AiProviderClient client = mock(AiProviderClient.class);
        when(client.isConfigured(any())).thenReturn(true);
        when(client.generate(any(), any(), any())).thenReturn("""
                {"totalScore":%s,"maxScore":%d,"overallFeedback":["Good."],
                 "breakdown":[{"criterion":"Code","pointsEarned":1,"pointsPossible":1,"feedback":"Good."}]}
                """.formatted(totalScore, maxScore));
        AssignmentSubmission work = new AssignmentSubmission();
        work.setAssignment(new Assignment("FRQ 1", "frq", "Rubric", points, "10/25/2026"));
        work.setSubmitter(new Person());
        work.setContent(Map.of("notes", "Student answer"));
        AssignmentSubmissionJPA submissions = mock(AssignmentSubmissionJPA.class);
        when(submissions.findById(42L)).thenReturn(Optional.of(work));
        FeedbackRepository feedback = mock(FeedbackRepository.class);
        when(feedback.save(any())).then(returnsFirstArg());
        SubmissionGradingService grading = mock(SubmissionGradingService.class);
        when(grading.recordAiGrade(anyLong(), anyInt(), any()))
                .thenReturn(GradingResult.of(GradingOutcome.AI_GRADE_APPLIED, null));
        SynergyGradeJpaRepository gradebook = mock(SynergyGradeJpaRepository.class);

        new GeminiFeedbackService(new AiGradingRouter(keys, client, "", "system-groq"), new ObjectMapper(),
                feedback, submissions, grading, gradebook).evaluateAndPersistForSubmission(42L);

        ArgumentCaptor<GradeResult> recorded = ArgumentCaptor.forClass(GradeResult.class);
        verify(grading).recordAiGrade(anyLong(), anyInt(), recorded.capture());
        assertEquals(expected, recorded.getValue().grade(), 0.000001);
        ArgumentCaptor<SynergyGrade> entry = ArgumentCaptor.forClass(SynergyGrade.class);
        verify(gradebook).save(entry.capture());
        assertEquals(expected, entry.getValue().getGrade(), 0.000001);
    }
}
