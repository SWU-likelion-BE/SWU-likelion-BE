package com.afterme.backend.handoverdocument.domain;

import jakarta.persistence.*;
import lombok.Getter;

import java.util.ArrayList;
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

    @OneToMany(mappedBy = "section", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<DocumentChecklistItem> checklistItems = new ArrayList<>();

    public void replaceSources(List<Long> sourceIds) {
        sourceAnswerRevisionIds.clear();
        sourceAnswerRevisionIds.addAll(sourceIds);
    }

    public void addChecklistItem(String label, boolean required) {
        checklistItems.add(new DocumentChecklistItem(this, label, required));
    }

    public void removeChecklistItems(java.util.Collection<DocumentChecklistItem> items) {
        checklistItems.removeAll(items);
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
