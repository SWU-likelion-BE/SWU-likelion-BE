create table handover_document_section_attachment (
    section_id bigint not null references handover_document_section(id) on delete cascade,
    attachment_id bigint not null references handover_task_attachments(id) on delete cascade,
    primary key (section_id, attachment_id)
);

create index ix_document_section_attachment_attachment_id
    on handover_document_section_attachment(attachment_id);
