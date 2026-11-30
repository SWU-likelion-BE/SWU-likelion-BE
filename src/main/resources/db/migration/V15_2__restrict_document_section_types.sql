update handover_document_section
set type = 'PROCEDURE'
where type = 'PROCESS';

-- Preserve historical values until they can be assigned an appropriate type.
-- PostgreSQL still enforces this constraint on new or updated rows.
alter table handover_document_section
    add constraint ck_handover_document_section_type
    check (type in ('OVERVIEW', 'PROCEDURE', 'TOOLS_ACCOUNTS', 'CONTACTS', 'EXCEPTIONS', 'REFERENCES'))
    not valid;
