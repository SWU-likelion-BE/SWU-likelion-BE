package com.afterme.backend.handoverdocument.domain;

import jakarta.persistence.*;
import lombok.Getter;

import java.util.List;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "handover_document_section")
@Getter
public class DocumentSection {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "version_id", updatable = false)
    private DocumentVersion version;

    @Column(nullable = false)
    private String type;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, columnDefinition = "text")
    private String content;

    @Column(nullable = false)
    private int position;

    @ElementCollection
    @CollectionTable(name = "section_source", joinColumns = @JoinColumn(name = "section_id"))
    @Column(name = "answer_revision_id", nullable = false)
    private Set<Long> sourceAnswerRevisionIds = new HashSet<>();

    @ElementCollection
    @CollectionTable(name = "handover_document_section_attachment", joinColumns = @JoinColumn(name = "section_id"))
    @Column(name = "attachment_id", nullable = false)
    private Set<Long> attachmentIds = new HashSet<>();

    public void replaceAttachments(Set<Long> ids) {
        attachmentIds.clear();
        attachmentIds.addAll(ids);
    }

    public void replaceSources(List<Long> sourceIds) {
        sourceAnswerRevisionIds.clear();
        sourceAnswerRevisionIds.addAll(sourceIds);
    }

    protected DocumentSection() {
    }

    DocumentSection(DocumentVersion version, String type, String title, String content, int position) {
        this.version = version;
        update(type, title, content, position);
    }

    public void update(String type, String title, String content, int position) {
        DocumentSectionType.requireValid(type);
        this.type = type;
        this.title = title;
        this.content = content;
        this.position = position;
    }
}
