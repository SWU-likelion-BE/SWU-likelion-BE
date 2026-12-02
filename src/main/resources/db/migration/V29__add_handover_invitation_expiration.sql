alter table handover_invitation
    add column created_at timestamp with time zone,
    add column expires_at timestamp with time zone;

update handover_invitation
set expires_at = current_timestamp + interval '168 hours';

alter table handover_invitation alter column expires_at set not null;
