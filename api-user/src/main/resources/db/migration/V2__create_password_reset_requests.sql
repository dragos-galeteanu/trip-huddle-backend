-- Password reset emails sent from the signed-out "forgot password" form, kept for a day to rate-limit them.
-- Addresses and IPs are stored as SHA-256 hashes, never in the clear.

create table user_password_reset_requests (
    id uuid not null,
    created_at timestamp(6) with time zone not null,
    deleted_at timestamp(6) with time zone,
    disabled_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone not null,
    email_hash varchar(64) not null,
    ip_hash varchar(64) not null,
    primary key (id)
);

create index ix_password_reset_request_email on user_password_reset_requests (email_hash, created_at);
create index ix_password_reset_request_ip on user_password_reset_requests (ip_hash, created_at);
