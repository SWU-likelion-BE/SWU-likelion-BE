UPDATE organization_member
SET organization_role = 'MEMBER'
WHERE organization_role = 'ADMIN';

WITH personal_organizations AS (
    INSERT INTO organization (owner_id)
    SELECT u.id
    FROM app_user u
    WHERE u.withdrawn_at IS NULL
      AND NOT EXISTS (
          SELECT 1
          FROM organization_member m
          WHERE m.user_id = u.id AND m.status = 'ACTIVE'
      )
    RETURNING id, owner_id
)
INSERT INTO organization_member (organization_id, user_id, organization_role, status)
SELECT id, owner_id, 'MEMBER', 'ACTIVE'
FROM personal_organizations;
