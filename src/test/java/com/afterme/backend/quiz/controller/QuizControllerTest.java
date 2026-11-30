package com.afterme.backend.quiz.controller;

import com.afterme.backend.global.security.*;
import com.afterme.backend.quiz.dto.QuizDtos.*;
import com.afterme.backend.quiz.service.QuizService;
import com.afterme.backend.user.domain.User;
import com.afterme.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.time.Instant;
import java.util.*;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(QuizController.class)
@Import({SecurityConfig.class, JwtConfig.class, TokenProvider.class, SecurityErrorResponder.class})
@EnableConfigurationProperties(JwtProperties.class)
@TestPropertySource(properties = {
        "jwt.secret=test-secret-key-must-be-at-least-32-bytes!!", "jwt.issuer=afterme",
        "jwt.access-token-ttl=30m", "jwt.refresh-token-ttl=14d"
})
class QuizControllerTest {
    static final String PATH = "/api/handovers/1/quizzes/4/attempts";
    static final Instant NOW = Instant.parse("2026-11-29T00:00:00Z");
    @Autowired MockMvc mvc;
    @Autowired TokenProvider tokens;
    @MockitoBean QuizService service;
    @MockitoBean UserRepository users;

    String token() {
        given(users.findById(2L)).willReturn(Optional.of(User.create("quiz@example.test", "hash", "User")));
        return "Bearer " + tokens.createAccessToken(2L, Instant.now());
    }

    @Test void historyReturnsSubmittedRecordsAndAvailabilityForAuthenticatedUser() throws Exception {
        given(service.history(2L, 1L, 4L)).willReturn(new AttemptHistory(
                List.of(new AttemptSummary(7L, 1, 3, 5, false, NOW, NOW.plusSeconds(259200))),
                NOW.plusSeconds(259200), 2, null));
        mvc.perform(get(PATH).header("Authorization", token())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.attempts[0].attemptId").value(7))
                .andExpect(jsonPath("$.data.attempts[0].attemptNo").value(1))
                .andExpect(jsonPath("$.data.attempts[0].correctCount").value(3))
                .andExpect(jsonPath("$.data.attempts[0].totalCount").value(5))
                .andExpect(jsonPath("$.data.attempts[0].passed").value(false))
                .andExpect(jsonPath("$.data.attempts[0].submittedAt").value(NOW.toString()))
                .andExpect(jsonPath("$.data.remainingAttempts").value(2))
                .andExpect(jsonPath("$.data.nextAllowedAt").value(NOW.plusSeconds(259200).toString()));
        verify(service).history(2L, 1L, 4L);
    }

    @Test void submissionAndDirectResultBothExposeAttemptNo() throws Exception {
        var result = new Result(9L, 2, 1, 1, 100, 70, true, NOW, null, 3L, List.of(), List.of());
        given(service.submit(2L, 1L, 4L, 9L, new Submission(List.of(new Answer(5L, 0))))).willReturn(result);
        given(service.result(2L, 1L, 4L, 9L)).willReturn(result);
        String authorization = token();
        mvc.perform(post(PATH + "/9/submission").header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                .content("{\"answers\":[{\"questionId\":5,\"selectedOption\":0}]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.attemptNo").value(2));
        mvc.perform(get(PATH + "/9/result").header("Authorization", authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.attemptNo").value(2));
    }

    @Test void startReturnsResumableGenerationJobForRetake() throws Exception {
        given(service.start(2L, 1L, 4L)).willReturn(new AttemptStarted(9L, 2, 70, NOW, "quiz-20", "QUEUED"));
        mvc.perform(post(PATH).header("Authorization", token())).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.attemptId").value(9))
                .andExpect(jsonPath("$.data.generationJobId").value("quiz-20"))
                .andExpect(jsonPath("$.data.status").value("QUEUED"));
    }

    @Test void historyRequiresAuthentication() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
