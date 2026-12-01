-- Public read-only links to an itinerary, made by its travellers; a revoked link keeps its row, deleted.

create table destination_itinerary_shares (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    itinerary_id uuid not null,
    plan_id uuid not null,
    token varchar(64) not null,
    created_by uuid not null,
    primary key (id),
    constraint uk_itinerary_share_token unique (token)
);

-- One live link per itinerary.
create unique index uk_itinerary_share_live on destination_itinerary_shares (itinerary_id) where deleted_at is null;
