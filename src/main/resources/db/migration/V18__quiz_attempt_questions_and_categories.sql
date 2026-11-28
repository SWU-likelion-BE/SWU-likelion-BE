alter table quiz_set add column attempt_only boolean not null default false;
alter table quiz_question add column category varchar(20)
    check (category is null or category in ('SITUATIONAL', 'KNOWLEDGE'));
alter table quiz_attempt add column question_set_id bigint references quiz_set(id);
-- Preserve every existing attempt's original question composition, including submitted history.
update quiz_attempt set question_set_id = quiz_set_id;
alter table quiz_attempt add column generation_job_id bigint references quiz_generation_job(id);
alter table quiz_generation_job add column target_attempt_id bigint unique references quiz_attempt(id);
