package com.afterme.backend.handoverdocument.domain;

import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@Entity
@Table(name = "handover_document_version")
@Getter
public class DocumentVersion {
    public enum Status { DRAFT, PUBLISHED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", updatable = false)
    private HandoverDocument document;

    @Column(updatable = false)
    private Long confirmationId;

    @Column(updatable = false)
    private Long createdBy;

    @Column(updatable = false)
    private Long baseVersionId;

    @Column(unique = true, updatable = false)
    private String generationJobId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private long revision;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    private Instant publishedAt;

    @OneToMany(mappedBy = "version", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    private List<DocumentSection> sections = new ArrayList<>();

    protected DocumentVersion() {
    }

    public DocumentVersion copyAsDraft(Long authorId, Instant now) {
        DocumentVersion draft = new DocumentVersion();
        draft.document = document;
        draft.baseVersionId = id;
        draft.createdBy = authorId;
        draft.status = Status.DRAFT;
        draft.title = title;
        draft.createdAt = now;
        draft.updatedAt = now;

        for (DocumentSection section : sections) {
            DocumentSection copy = draft.addSection(section.getType(), section.getTitle(), section.getContent(),
                    section.getPosition());
            copy.replaceSources(List.copyOf(section.getSourceAnswerRevisionIds()));
            copy.replaceAttachments(section.getAttachmentIds());
        }
        return draft;
    }

    public List<DocumentSection> getSections() {
        return List.copyOf(sections);
    }

    public DocumentSection addSection(String type, String title, String content, int position) {
        DocumentSection section = new DocumentSection(this, type, title, content, position);
        sections.add(section);
        return section;
    }

    public void removeSections(Collection<DocumentSection> removed) {
        sections.removeAll(removed);
    }

    public void publish(Instant now) {
        status = Status.PUBLISHED;
        publishedAt = now;
        updatedAt = now;
        revision++;
    }

    public void recordEdit(String title, Instant now) {
        this.title = title;
        this.revision++;
        this.updatedAt = now;
    }
}
