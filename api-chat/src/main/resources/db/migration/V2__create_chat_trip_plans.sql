-- A copy of api-destination's trip plans, kept from its events, so presence knows who shares a plan.

create table chat_trip_plans (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    plan_id uuid not null,
    -- Null for a plan heard of only by its deletion.
    owner_type varchar(16) check (owner_type in ('USER','GROUP')),
    owner_id uuid,
    group_id uuid,
    changed_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uk_chat_trip_plan unique (plan_id)
);
