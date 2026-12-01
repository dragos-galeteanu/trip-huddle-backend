-- Huddle AI: requests from group chats while their answer is written, and the changes to trips it proposes.

create table destination_assistant_requests (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    request_id uuid not null,
    conversation_id uuid not null,
    group_id uuid not null,
    requested_by uuid not null,
    plan_id uuid,
    itinerary_id uuid,
    language_code varchar(16) not null,
    status varchar(16) not null check (status in ('PENDING','ANSWERED','REFUSED')),
    primary key (id),
    constraint uk_assistant_request unique (request_id)
);

create table destination_assistant_proposals (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    plan_id uuid not null,
    itinerary_id uuid,
    day_number integer,
    conversation_id uuid not null,
    request_id uuid not null,
    requested_by uuid not null,
    type varchar(24) not null check (type in ('REPLACE_DAY','ADD_ITEMS','REMOVE_ITEMS','SUGGEST_PLACES')),
    payload JSONB not null,
    summary varchar(500) not null,
    base_version integer not null,
    -- A hash of the target day's items and positions when proposed; applying refuses a day changed since.
    base_day_fingerprint varchar(64),
    walking_km_before double precision,
    walking_km_after double precision,
    status varchar(16) not null check (status in ('PROPOSED','APPLIED','REJECTED','STALE','EXPIRED')),
    decided_by uuid,
    decided_at timestamp(6) with time zone,
    expires_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uk_assistant_proposal_request unique (request_id)
);

create index ix_assistant_proposal_open on destination_assistant_proposals (expires_at) where status = 'PROPOSED';
create index ix_assistant_proposal_plan on destination_assistant_proposals (plan_id, created_at);
