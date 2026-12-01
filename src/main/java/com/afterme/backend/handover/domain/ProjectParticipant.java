package com.afterme.backend.handover.domain;

import com.afterme.backend.organization.domain.OrganizationMember;
import jakarta.persistence.*;

@Entity
@Table(name = "project_participant")
public class ProjectParticipant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id", nullable = false)
    private HandoverProject project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id", nullable = false)
    private OrganizationMember member;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false)
    private ParticipantRole role;

    @Column(name = "role_name", length = 255)
    private String roleName;

    private ProjectParticipant(
            HandoverProject project,
            OrganizationMember member,
            ParticipantRole role,
            String roleName
    ){
        this.project = project;
        this.member = member;
        this.role = role;
        this.roleName = roleName;
    }

    protected ProjectParticipant(){}

    public HandoverProject getProject() {
        return project;
    }

    public OrganizationMember getMember() {
        return member;
    }

    public ParticipantRole getRole() {
        return role;
    }

    public String getRoleName() {
        return roleName;
    }

    public static ProjectParticipant successor(HandoverProject project, OrganizationMember member, String roleName) {
        return new ProjectParticipant(project, member, ParticipantRole.SUCCESSOR, roleName);
    }

    public static ProjectParticipant predecessor(
            HandoverProject project,
            OrganizationMember member
    ){
        return new ProjectParticipant(project, member, ParticipantRole.PREDECESSOR, null);
    }

}
