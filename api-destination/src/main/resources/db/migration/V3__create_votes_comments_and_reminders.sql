-- Travellers' votes and comments on a trip, reports of comments, and reminders to enter travel documents.

create table destination_votes (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    plan_id uuid not null,
    target_type varchar(24) not null check (target_type in ('ITINERARY_ITEM','PLAN_PLACE','PROPOSAL')),
    target_id uuid not null,
    user_id uuid not null,
    value smallint not null check (value in (-1, 1)),
    primary key (id)
);

-- One live vote per user and target; a removed vote keeps its row.
create unique index uk_destination_vote_target_user
    on destination_votes (target_type, target_id, user_id) where deleted_at is null;
create index ix_destination_vote_plan on destination_votes (plan_id) where deleted_at is null;

create table destination_itinerary_comments (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    plan_id uuid not null,
    itinerary_id uuid not null,
    -- Null once its item is gone; day_number and place_id let it follow the place to a new item.
    item_id uuid,
    day_number integer not null,
    place_id uuid,
    -- Null once the author's account is deleted.
    author_id uuid,
    parent_id uuid references destination_itinerary_comments (id),
    body varchar(2000) not null,
    edited_at timestamp(6) with time zone,
    open_report_count integer not null,
    is_hidden boolean not null,
    hidden_at timestamp(6) with time zone,
    hidden_by_user_id uuid,
    hidden_reason varchar(500),
    primary key (id)
);

create index ix_itinerary_comment_item
    on destination_itinerary_comments (item_id, created_at, id) where deleted_at is null;
create index ix_itinerary_comment_itinerary
    on destination_itinerary_comments (itinerary_id, created_at, id);
create index ix_itinerary_comment_author on destination_itinerary_comments (author_id);

create table destination_itinerary_comment_reports (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    comment_id uuid not null references destination_itinerary_comments (id),
    user_id uuid not null,
    reason varchar(500) not null,
    status varchar(16) not null check (status in ('OPEN','KEPT','HIDDEN')),
    resolved_by_user_id uuid,
    resolved_at timestamp(6) with time zone,
    primary key (id),
    constraint uk_itinerary_comment_report_comment_user unique (comment_id, user_id)
);

create table destination_visa_reminders (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    plan_id uuid not null,
    user_id uuid not null,
    requested_by_user_id uuid not null,
    primary key (id)
);

create index ix_visa_reminder_plan_user on destination_visa_reminders (plan_id, user_id, created_at);
