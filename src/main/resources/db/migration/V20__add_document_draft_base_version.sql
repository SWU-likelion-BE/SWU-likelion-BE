alter table handover_document_version
    add column base_version_id bigint references handover_document_version(id);
