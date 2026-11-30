package com.afterme.backend.handover.repository;

import com.afterme.backend.handover.domain.ParticipantRole;
import com.afterme.backend.handover.domain.ProjectParticipant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ProjectParticipantRepository extends JpaRepository<ProjectParticipant, Long> {

    @Query("""
        select participant
        from ProjectParticipant participant
        join fetch participant.member orgMember
        join fetch orgMember.user
        where participant.project.id in :projectIds
        order by participant.id
        """)
    List<ProjectParticipant> findParticipantsByProjectIds(@Param("projectIds") List<Long> projectIds);

    @Query("""
        select participant
        from ProjectParticipant participant
        join fetch participant.member orgMember
        join fetch orgMember.user
        where participant.project.id = :projectId
        order by participant.id
        """)
    List<ProjectParticipant> findParticipantsByProjectId(@Param("projectId") Long projectId);

    boolean existsByProject_IdAndMember_User_IdAndRole(
            Long projectId,
            Long userId,
            ParticipantRole role
    );
}
