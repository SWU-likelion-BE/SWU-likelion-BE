package com.afterme.backend.handover.service;

import com.afterme.backend.completion.domain.CompletionCriteria;
import com.afterme.backend.completion.repository.CompletionCriteriaRepository;
import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.global.exception.ErrorCode;
import com.afterme.backend.handover.domain.HandoverProject;
import com.afterme.backend.handover.domain.ParticipantRole;
import com.afterme.backend.handover.domain.ProjectParticipant;
import com.afterme.backend.handover.dto.*;
import com.afterme.backend.handover.dto.HandoverSummaryResponse.QuizStatus;
import com.afterme.backend.handover.repository.HandoverProjectRepository;
import com.afterme.backend.handover.repository.ProjectParticipantRepository;
import com.afterme.backend.organization.domain.Organization;
import com.afterme.backend.organization.domain.OrganizationMember;
import com.afterme.backend.organization.repository.OrganizationMemberRepository;
import com.afterme.backend.organization.repository.OrganizationRepository;
import com.afterme.backend.quiz.repository.QuizAttemptRepository;
import com.afterme.backend.quiz.repository.QuizAttemptRepository.ProjectQuizOutcome;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class HandoverService {

    private final HandoverProjectRepository handoverProjectRepository;
    private final ProjectParticipantRepository projectParticipantRepository;
    private final OrganizationRepository organizationRepository;
    private final OrganizationMemberRepository organizationMemberRepository;
    private final CompletionCriteriaRepository completionCriteriaRepository;
    private final QuizAttemptRepository quizAttemptRepository;

    @Transactional
    public HandoverProjectResponse create(Long userId, CreateHandoverRequest request){

        Long organizationId;

        try{
            organizationId = Long.valueOf(request.organizationId());
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }

        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        OrganizationMember organizationMember = organizationMemberRepository.findByOrganization_IdAndUser_Id(organizationId, userId)
                .filter(OrganizationMember::isActive)
                .orElseThrow(() -> new BusinessException(ErrorCode.FORBIDDEN));

        //마감일 검증
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        LocalDate deadline = request.deadline();

        if (deadline.isBefore(today) || deadline.isAfter(today.plusDays(31))){
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }

        //전임자 검증
        List<String> additionalMemberIds = request.predecessorMemberIds() == null
                ? List.of()
                : request.predecessorMemberIds();
        List<Long> predecessorIds;
        try {
            predecessorIds = Stream.concat(Stream.of(organizationMember.getId()),
                            additionalMemberIds.stream().map(Long::valueOf))
                    .distinct()
                    .toList();
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        List<OrganizationMember> predecessors = organizationMemberRepository
                .findAllByOrganization_IdAndIdIn(organizationId, predecessorIds);
        if(predecessors.size() != predecessorIds.size() || predecessors.stream()
                .anyMatch(predecessor -> !predecessor.isActive())){
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }

        HandoverProject newProject = new HandoverProject(
                organization,
                request.title(),
                request.roleName(),
                request.deadline(),
                request.organizationName(),
                request.affiliationName()
        );

        HandoverProject handoverProject = handoverProjectRepository.save(newProject);

        List<ProjectParticipant> participants = predecessors.stream()
                .map(member -> ProjectParticipant.predecessor(handoverProject, member))
                .toList();

        projectParticipantRepository.saveAll(participants);

        List<HandoverProjectResponse.ParticipantResponse> participantResponses =
                predecessors.stream()
                        .map(predecessor ->
                                new HandoverProjectResponse.ParticipantResponse(
                                        predecessor.getId().toString(),
                                        predecessor.getUser().getName(),
                                        ParticipantRole.PREDECESSOR
                                ))
                        .toList();

        List<ParticipantRole> myRoles = List.of(ParticipantRole.PREDECESSOR);

        long dDay = ChronoUnit.DAYS.between(
                today, handoverProject.getDeadLine()
        );

        boolean overdue = dDay < 0;

        return new HandoverProjectResponse(
                handoverProject.getId().toString(),
                handoverProject.getOrganization().getId().toString(),
                handoverProject.getTitle(),
                handoverProject.getRoleName(),
                handoverProject.getDeadLine(),
                handoverProject.getStatus(),
                participantResponses,
                myRoles,
                dDay,
                overdue,
                handoverProject.getCompleteness(),
                handoverProject.getResourceVersion(),
                handoverProject.getCreatedAt(),
                handoverProject.getCompletedAt(),
                handoverProject.getOrganizationName(),
                handoverProject.getAffiliationName()
        );
    }

    @Transactional(readOnly = true)
    public HandoverListResponse findAll(
            Long userId,
            Long organizationId,
            String status,
            int page,
            int size
    ) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }

        Page<HandoverProject> projects =
                handoverProjectRepository.findAccessibleByUserId(
                        userId, organizationId, status, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id"))
                );

        List<Long> projectIds = projects.getContent().stream().map(HandoverProject::getId).toList();
        Map<Long, List<ProjectParticipant>> participantsByProjectId = projectIds.isEmpty()
                ? Map.of()
                : projectParticipantRepository.findParticipantsByProjectIds(projectIds).stream()
                        .collect(Collectors.groupingBy(participant -> participant.getProject().getId()));
        Map<Long, CompletionCriteria> criteriaByProjectId = projectIds.isEmpty()
                ? Map.of()
                : completionCriteriaRepository.findAllById(projectIds).stream()
                        .collect(Collectors.toMap(CompletionCriteria::getProjectId, Function.identity()));
        Map<Long, QuizStatus> quizStatusByProjectId = projectIds.isEmpty()
                ? Map.of()
                : quizAttemptRepository.findProjectOutcomes(userId, projectIds).stream()
                        .collect(Collectors.toMap(ProjectQuizOutcome::getProjectId,
                                outcome -> outcome.getPassed() == 1 ? QuizStatus.PASSED : QuizStatus.FAILED));
        List<Long> predecessorProjectIds = projectIds.stream()
                .filter(id -> myRoles(participantsByProjectId.getOrDefault(id, List.of()), userId)
                        .contains(ParticipantRole.PREDECESSOR))
                .toList();
        var successorOutcomes = predecessorProjectIds.isEmpty() ? Map.<Long, Long>of()
                : quizAttemptRepository.findSuccessorOutcomes(predecessorProjectIds).stream()
                        .collect(Collectors.toMap(outcome -> outcome.getProjectId(), outcome -> outcome.getPassedCount()));
        Map<Long, QuizStatus> predecessorQuizStatuses = predecessorProjectIds.stream()
                .collect(Collectors.toMap(id -> id,
                        id -> successorQuizStatus(participantsByProjectId.get(id), successorOutcomes.get(id))));
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        List<HandoverSummaryResponse> items = projects.getContent().stream()
                .map(project -> toSummary(project,
                        participantsByProjectId.getOrDefault(project.getId(), List.of()),
                        criteriaByProjectId.get(project.getId()),
                        predecessorQuizStatuses.getOrDefault(project.getId(),
                                quizStatusByProjectId.getOrDefault(project.getId(), QuizStatus.NOT_TAKEN)),
                        userId, today))
                .toList();

        return new HandoverListResponse(
                items,
                projects.getNumber(),
                projects.getSize(),
                projects.getTotalElements(),
                projects.getTotalPages()
        );
    }

    private QuizStatus successorQuizStatus(List<ProjectParticipant> participants, Long passedCount) {
        if (passedCount == null) return QuizStatus.NOT_TAKEN;
        long successorCount = participants.stream()
                .filter(participant -> participant.getRole() == ParticipantRole.SUCCESSOR && participant.getMember().isActive())
                .map(participant -> participant.getMember().getUser().getId())
                .distinct()
                .count();
        return passedCount == successorCount ? QuizStatus.PASSED : QuizStatus.FAILED;
    }

    private HandoverSummaryResponse toSummary(HandoverProject project, List<ProjectParticipant> participants,
                                              CompletionCriteria criteria, QuizStatus quizStatus,
                                              Long userId, LocalDate today) {
        int dDay = Math.toIntExact(
                ChronoUnit.DAYS.between(today, project.getDeadLine())
        );
        boolean overdue = dDay < 0;

        return new HandoverSummaryResponse(
                project.getId().toString(),
                project.getOrganization().getId(),
                project.getTitle(),
                project.getRoleName(),
                project.getStatus(),
                myRoles(participants, userId).stream().map(ParticipantRole::name).toList(),
                project.getDeadLine(),
                dDay,
                overdue,
                project.getCompleteness(),
                participantResponses(participants),
                project.getResourceVersion(),
                criteria == null ? CompletionCriteria.DEFAULT_MINIMUM_COMPLETENESS : criteria.getMinimumCompleteness(),
                criteria == null ? CompletionCriteria.DEFAULT_QUIZ_PASSING_SCORE : criteria.getQuizPassingScore(),
                quizStatus,
                project.getCreatedAt(),
                project.getAffiliationName()
        );
    }

    @Transactional(readOnly = true)
    public HandoverDetailResponse findDetail(Long userId, Long projectId) {
        // 조회 권한이 없는 프로젝트도 404로 처리
        HandoverProject project = handoverProjectRepository.findAccessibleById(projectId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        List<ProjectParticipant> projectParticipants = projectParticipantRepository.findParticipantsByProjectId(projectId);
        List<HandoverDetailResponse.ParticipantResponse> participants = participantResponses(projectParticipants);
        List<ParticipantRole> myRoles = myRoles(projectParticipants, userId);
        CompletionCriteria criteria = completionCriteriaRepository.findById(projectId)
                .orElseGet(() -> CompletionCriteria.defaults(projectId));

        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        long dDay = ChronoUnit.DAYS.between(today, project.getDeadLine());

        return new HandoverDetailResponse(
                project.getId().toString(),
                project.getOrganization().getId().toString(),
                project.getTitle(),
                project.getRoleName(),
                project.getDeadLine(),
                project.getStatus(),
                participants,
                myRoles,
                dDay,
                dDay < 0,
                project.getCompleteness(),
                project.getResourceVersion(),
                project.getCreatedAt(),
                project.getCompletedAt(),
                project.getOrganizationName(),
                project.getAffiliationName(),
                criteria.getMinimumCompleteness(),
                criteria.getQuizPassingScore()
        );
    }

    private List<HandoverDetailResponse.ParticipantResponse> participantResponses(List<ProjectParticipant> participants) {
        return participants.stream()
                .map(participant -> new HandoverDetailResponse.ParticipantResponse(
                        participant.getMember().getId().toString(),
                        participant.getMember().getUser().getName(),
                        participant.getRole(),
                        participant.getRoleName()
                ))
                .toList();
    }

    private List<ParticipantRole> myRoles(List<ProjectParticipant> participants, Long userId) {
        return participants.stream()
                .filter(participant -> participant.getMember().getUser().getId().equals(userId))
                .map(ProjectParticipant::getRole)
                .distinct()
                .toList();
    }

    @Transactional
    public void delete(Long userId, Long projectId) {
        HandoverProject project = lockForPredecessor(userId, projectId);
        if ("COMPLETED".equals(project.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT);
        }
        project.markDeleted(OffsetDateTime.now(ZoneOffset.UTC));
    }

    @Transactional
    public HandoverDeadlineExtensionResponse extendDeadline(Long userId, Long projectId, ExtendHandoverDeadlineRequest request){

        HandoverProject project = lockForPredecessor(userId, projectId);

        if ("COMPLETED".equals(project.getStatus())
                || !project.getResourceVersion().equals(request.expectedVersion())) {
            throw new BusinessException(ErrorCode.CONFLICT);
        }

        //날짜 검증
        LocalDate newDeadline = request.deadline();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));

        if(!newDeadline.isAfter(project.getDeadLine()) || newDeadline.isAfter(today.plusDays(31))){
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }

        project.extendDeadline(newDeadline);
        long dDay = ChronoUnit.DAYS.between(today, project.getDeadLine());

        return new HandoverDeadlineExtensionResponse(
                project.getId().toString(),
                project.getDeadLine(),
                dDay,
                dDay < 0,
                project.getResourceVersion()
        );
    }

    private HandoverProject lockForPredecessor(Long userId, Long projectId) {
        HandoverProject project = handoverProjectRepository.findByIdForUpdate(projectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        boolean isActivePredecessor = projectParticipantRepository.findParticipantsByProjectId(projectId).stream()
                .anyMatch(participant -> participant.getRole() == ParticipantRole.PREDECESSOR
                        && participant.getMember().isActive()
                        && participant.getMember().getUser().getId().equals(userId));

        if (!isActivePredecessor) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return project;
    }
}
