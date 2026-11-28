alter table handover_document_version
    alter column confirmation_id drop not null,
    alter column generation_job_id drop not null,
    add column created_by bigint references app_user(id);

create table section_source (
    section_id bigint not null references handover_document_section(id) on delete cascade,
    answer_revision_id bigint not null references answer_revision(id),
    primary key (section_id, answer_revision_id)
);