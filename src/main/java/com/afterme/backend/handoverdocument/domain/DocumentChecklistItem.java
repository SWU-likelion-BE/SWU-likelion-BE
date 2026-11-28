package com.afterme.backend.handoverdocument.domain;

import jakarta.persistence.*;
import lombok.Getter;

@Entity
@Table(name = "handover_document_checklist_item")
@Getter
public class DocumentChecklistItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "section_id", updatable = false)
    private DocumentSection section;

    @Column(nullable = false)
    private String label;

    @Column(nullable = false)
    private boolean required;

    protected DocumentChecklistItem() {}

    DocumentChecklistItem(DocumentSection section, String label, boolean required) {
        this.section = section;
        update(label, required);
    }

    public void update(String label, boolean required) {
        this.label = label;
        this.required = required;
    }
}
