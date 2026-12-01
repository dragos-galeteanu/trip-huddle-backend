-- api-expense's tables: copies of trip plans, group members and currencies kept from other services' events, and
-- the trips' shared expenses, their shares, settlements and reminders. Amounts are in the currency's minor units.

create table expense_trip_plans (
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
    title varchar(255),
    start_date date,
    end_date date,
    -- When the plan's group was disabled or deleted: its expenses are then read-only, and removed a year on.
    group_closed_at timestamp(6) with time zone,
    changed_at timestamp(6) with time zone not null,
    primary key (id),
    constraint uk_expense_trip_plan unique (plan_id)
);
create index ix_expense_trip_plan_group on expense_trip_plans (group_id);

create table expense_group_members (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    membership_id uuid not null,
    group_id uuid not null,
    user_id uuid not null,
    role varchar(16) not null,
    primary key (id),
    constraint uk_expense_group_member unique (membership_id)
);
create index ix_expense_group_member_group on expense_group_members (group_id, user_id);

create table expense_currencies (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    currency_id uuid not null,
    code varchar(3) not null,
    primary key (id),
    constraint uk_expense_currency unique (currency_id)
);
create index ix_expense_currency_code on expense_currencies (code);

create table expenses (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    plan_id uuid not null,
    created_by uuid not null,
    paid_by uuid not null,
    title varchar(140) not null,
    category varchar(24) not null check (category in ('TRANSPORT','STAY','FOOD','ACTIVITY','SHOPPING','OTHER')),
    amount_minor bigint not null check (amount_minor > 0),
    currency varchar(3) not null,
    spent_on date not null,
    split_type varchar(16) not null check (split_type in ('EQUAL','EXACT','SHARES','PERCENT')),
    note varchar(1000),
    client_request_id uuid not null,
    primary key (id),
    constraint uk_expense_client_request unique (client_request_id)
);
create index ix_expense_plan on expenses (plan_id, created_at, id);

create table expense_shares (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    expense_id uuid not null references expenses (id),
    user_id uuid not null,
    amount_minor bigint not null check (amount_minor >= 0),
    -- What was entered for SHARES and PERCENT, kept for editing.
    weight integer,
    primary key (id),
    constraint uk_expense_share_user unique (expense_id, user_id)
);

create table expense_settlements (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    plan_id uuid not null,
    from_user_id uuid not null,
    to_user_id uuid not null,
    amount_minor bigint not null check (amount_minor > 0),
    currency varchar(3) not null,
    settled_on date not null,
    recorded_by uuid not null,
    note varchar(500),
    client_request_id uuid not null,
    primary key (id),
    constraint uk_expense_settlement_client_request unique (client_request_id),
    constraint ck_expense_settlement_parties check (from_user_id <> to_user_id)
);
create index ix_expense_settlement_plan on expense_settlements (plan_id);

create table expense_reminders (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    plan_id uuid not null,
    from_user_id uuid not null,
    to_user_id uuid not null,
    primary key (id)
);
create index ix_expense_reminder_pair on expense_reminders (plan_id, from_user_id, to_user_id, created_at);
