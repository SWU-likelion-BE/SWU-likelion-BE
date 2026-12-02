package com.afterme.backend.handover.repository;

import com.afterme.backend.handover.domain.HandoverInvitation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface HandoverInvitationRepository extends JpaRepository<HandoverInvitation, Long> {

    List<HandoverInvitation> findAllByProject_IdOrderByIdDesc(Long projectId);

    Optional<HandoverInvitation> findFirstByProject_IdAndInviteEmailIgnoreCaseAndUsedAtIsNullAndExpiresAtAfterOrderByIdDesc(
            Long projectId, String email, Instant now);

    @Query("""
        select invitation from HandoverInvitation invitation
        join fetch invitation.project
        where invitation.code = :code
        """)
    Optional<HandoverInvitation> findByCode(@Param("code") String code);

    @Query(value = """
        select exists (
            select 1 from handover_invitation invitation
            join handover_project project on project.id = invitation.project_id
            where invitation.code = :code and lower(invitation.invite_email) = lower(:email)
              and project.deleted_at is not null
        )
        """, nativeQuery = true)
    boolean existsForDeletedProject(@Param("code") String code, @Param("email") String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select invitation from HandoverInvitation invitation where invitation.code = :code")
    Optional<HandoverInvitation> findByCodeForUpdate(@Param("code") String code);
}
