create table handover_document_version_read (
    version_id bigint not null references handover_document_version(id),
    user_id bigint not null references app_user(id),
    first_read_at timestamptz not null,
    last_read_at timestamptz not null,
    acknowledged_at timestamptz,
    primary key (version_id, user_id)
);
