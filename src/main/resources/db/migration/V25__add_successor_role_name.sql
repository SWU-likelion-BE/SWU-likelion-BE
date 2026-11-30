alter table project_participant add column role_name varchar(255);

-- Only backfill when the used invitation history gives an unambiguous role.
update project_participant participant
set role_name = historical.role_name
from (
    select p.id, min(invite.invite_role) as role_name
    from project_participant p
    join organization_member member on member.id = p.member_id
    join app_user account on account.id = member.user_id
    join handover_invitation invite
      on invite.project_id = p.project_id and lower(invite.invite_email) = lower(account.email)
    where p.role = 'SUCCESSOR' and invite.used_at is not null
    group by p.id
    having count(distinct invite.invite_role) = 1
) historical
where participant.id = historical.id;
