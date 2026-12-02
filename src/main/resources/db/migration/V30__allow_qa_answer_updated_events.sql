alter table qa_outbox_event
    drop constraint qa_outbox_event_type_check,
    drop constraint qa_outbox_event_check,
    add constraint qa_outbox_event_type_check
        check (type in ('QUESTION_CREATED', 'ANSWER_CREATED', 'ANSWER_UPDATED')),
    add constraint qa_outbox_event_reply_id_check
        check ((type = 'QUESTION_CREATED' and reply_id is null)
            or (type in ('ANSWER_CREATED', 'ANSWER_UPDATED') and reply_id is not null));
