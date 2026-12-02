package com.afterme.backend.interview.service;

import com.afterme.backend.handovertask.repository.HandoverTaskRepository;
import com.afterme.backend.interview.domain.InterviewSession;
import com.afterme.backend.interview.repository.InterviewQuestionRepository;
import com.afterme.backend.interview.repository.InterviewQuestionRepository.RequiredCount;
import com.afterme.backend.interview.repository.InterviewQuestionTemplateRepository;
import com.afterme.backend.interview.repository.InterviewSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 완료 판정용 업무별 인터뷰 진행 현황. 문서 모듈의 evidence에서 호출한다.
 * 권한 검사는 호출자가 한다.
 */
@Service
@RequiredArgsConstructor
public class InterviewProgressReader {

    private final HandoverTaskRepository tasks;
    private final InterviewQuestionTemplateRepository templates;
    private final InterviewSessionRepository sessions;
    private final InterviewQuestionRepository questions;

    /**
     * @param requiredQuestions         필수 질문 수. 인터뷰를 시작하지 않은 업무는 템플릿 기준. 추가 질문은 제외
     * @param answeredRequiredQuestions 최신 답변이 있는 필수 질문 수
     * @param confirmed                 현재 확정 상태인지. 확정 후 수정해서 진행 중이면 false
     */
    public record TaskProgress(Long taskId, int requiredQuestions, int answeredRequiredQuestions, boolean confirmed) {
    }

    /** 프로젝트의 모든 업무를 업무 ID 순서로 반환한다. */
    @Transactional(readOnly = true)
    public List<TaskProgress> progress(Long projectId) {
        Map<Long, InterviewSession> sessionByTask = sessions.findAllByProjectId(projectId).stream()
                .collect(Collectors.toMap(InterviewSession::getTaskId, s -> s));
        Map<Long, RequiredCount> countBySession = sessionByTask.isEmpty() ? Map.of()
                : questions.countRequiredBySession(sessionByTask.values().stream().map(InterviewSession::getId).toList())
                .stream().collect(Collectors.toMap(RequiredCount::getSessionId, c -> c));
        int templateRequired = (int) templates.countByActiveTrueAndRequiredTrue();

        return tasks.findAllByProjectIdOrderByIdAsc(projectId).stream().map(task -> {
            var session = sessionByTask.get(task.getId());
            if (session == null) return new TaskProgress(task.getId(), templateRequired, 0, false);

            var count = countBySession.get(session.getId());
            int required = count == null ? 0 : count.getRequired().intValue();
            int answered = count == null ? 0 : count.getAnswered().intValue();
            return new TaskProgress(task.getId(), required, answered,
                    session.getStatus() == InterviewSession.Status.CONFIRMED);
        }).toList();
    }
}