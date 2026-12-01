# api-group

Owns groups of users, who belongs to them, and the invitations that bring people in, on port **8083**. People join a group by accepting an invitation sent to their email address.

## In short

Groups of people who travel together: who is in each group, who runs it, and the email invitations that bring people in. An invitation can go to someone who has no account yet; they join once they sign up and verify that address.

**Stack:** Spring Boot (Web, Data JPA, Security), PostgreSQL, RabbitMQ.

## User stories

- As a traveller, I create a group and become its admin.
- As a group admin, I invite people by email, see who is pending, and cancel an invitation.
- As an invitee, I accept or reject from the email's links, with or without an account.
- As a group admin, I promote members to admin, demote or remove them, and rename or delete the group.
- As a group admin, I give the group a picture, or remove it.
- As a member, I leave a group.
- As chat, licenses, payments and destinations, I learn about every change to groups and memberships, so that the group chat, the group's subscription and its trip plans follow.

## Main flows

- **An invitation's life:** see [Life of an invitation](#life-of-an-invitation).
- **Accepting before or after signing up:** see [From acceptance to membership](#from-acceptance-to-membership).

## Requirements

- **GRP-1** The creator of a group becomes its first admin. A group always keeps at least one active admin.
- **GRP-2** A user has at most one membership per group, and an email at most one pending invitation per group, among rows not deleted. The database enforces both.
- **GRP-3** Invitations can be answered for 7 days. A rejected or canceled address can be invited again.
- **GRP-4** An accepted invitation becomes a membership only for a verified user with the invited email. Someone signed in with another address is refused.
- **GRP-5** Every change to a group or membership is published, through fanout exchanges where several services consume it.
- **GRP-6** Only a group's Admins set its picture, and they, Admin and Support remove it. It is a JPEG or PNG or WebP of at most 5 MB, served as 128 and 512 pixel squares drawn again without its EXIF. A deleted group's picture is deleted.

---

## Technical reference

The sections below describe how it works.

## Data

Everything is in PostgreSQL (`jobbie_giggle_group`). Users live in `api-user`; this service only keeps their IDs.

```mermaid
erDiagram
    GROUP ||--o{ GROUP_MEMBERSHIP : has
    GROUP ||--o{ GROUP_INVITATION : has
    GROUP {
        uuid id PK
        string name
        text description
        uuid createdByUserId
        string picturePath "512 px, in the bucket"
        string pictureSmallPath "128 px"
    }
    GROUP_MEMBERSHIP {
        uuid id PK
        uuid group_id FK
        uuid userId
        enum role "ADMIN or MEMBER"
    }
    GROUP_INVITATION {
        uuid id PK
        uuid group_id FK
        string email
        enum role
        uuid token
        enum status
        timestamp expiresAt
        uuid invitedByUserId
        uuid acceptedByUserId
    }
```

Every record also has `createdAt`, `updatedAt`, `disabledAt` and `deletedAt`.

## Rules

- The user who creates a group becomes its first **Admin**.
- A group always keeps at least one active Admin: the last one cannot be demoted, disabled or removed.
- A user has at most one membership per group. A disabled membership still holds the place; only a deleted one frees it.
- A group has at most one pending invitation per email address.
- An invitation can be answered for `app.group-invitation.ttl-days` (7) days.
- "Staff" below means the platform roles Admin and Support (plus Inspector for reading).

## Constraints

A user has one membership per group and an email one pending invitation per group, among rows not deleted; the services check before saving, and these partial indexes stop two requests at once. JPA can't declare a partial index, so the entities only say so in a comment. Flyway's [V1](../src/main/resources/db/migration/V1__create_group_schema.sql) creates the tables with these indexes, and [V2](../src/main/resources/db/migration/V2__add_group_picture.sql) adds the picture's paths. A database whose tables existed before the migrations is baselined at `V1`, so it skips it, and `ddl-auto: validate` doesn't check unique constraints, so run these by hand on it. Creating one fails if duplicates already exist, so run the check query first and settle any rows it returns.

```sql
-- Check: each should return no rows.
SELECT group_id, user_id FROM group_memberships WHERE deleted_at IS NULL
GROUP BY group_id, user_id HAVING count(*) > 1;
SELECT group_id, email FROM group_invitations WHERE status = 'PENDING' AND deleted_at IS NULL
GROUP BY group_id, email HAVING count(*) > 1;

CREATE UNIQUE INDEX IF NOT EXISTS uk_group_membership_group_user
    ON group_memberships (group_id, user_id) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uk_group_invitation_pending_email
    ON group_invitations (group_id, email) WHERE status = 'PENDING' AND deleted_at IS NULL;
```

## Endpoints

| Method and path | Who may call it |
|---|---|
| `POST /api/v1/groups` | any signed-in user |
| `GET /api/v1/groups/mine` | any signed-in user |
| `GET /api/v1/groups/{id}` | members of the group, staff |
| `GET /api/v1/groups` | staff |
| `PUT /api/v1/groups` | Admins of the group, Admin or Support |
| `DELETE /api/v1/groups/{id}` | Admins of the group |
| `POST /api/v1/groups/memberships/replay` | Admin: publishes every active membership of a live group again as `GroupMembershipUpdatedEvent`, for a service that started keeping a copy after they were made (api-expense at rollout); answers `{published}`. Consumers upsert updates by membership ID, so for them nothing is new |
| `POST /api/v1/groups/{id}/picture/upload-url {contentType, sizeBytes}` | Admins of the group: `{uploadUrl, method, requiredHeaders, objectPath, expiresAt}` |
| `PUT /api/v1/groups/{id}/picture {objectPath}` | Admins of the group; answers the group |
| `DELETE /api/v1/groups/{id}/picture` | Admins of the group, Admin or Support |
| `GET /api/v1/groups/memberships/group/{groupId}` | members of the group, staff |
| `POST /api/v1/groups/memberships`, `PUT` | Admins of the group, Admin or Support |
| `DELETE /api/v1/groups/memberships/{id}` | Admins of the group, or the member themselves (leave) |
| `POST /api/v1/groups/invitations`, `PUT` | Admins of the group, Admin or Support |
| `GET /api/v1/groups/invitations/group/{groupId}` | Admins of the group, staff |
| `POST /api/v1/groups/invitations/{id}/cancel` | Admins of the group, Admin or Support |
| `DELETE /api/v1/groups/invitations/{id}` | Admins of the group |
| `POST /api/v1/groups/invitations/accept`, `/reject` | **public**, body `{"token": "..."}` |
| `DELETE .../{id}/disable` (all three resources) | Admin or Support |

The token is only ever sent in the invitation email; no API response contains it.

## Life of an invitation

```mermaid
stateDiagram-v2
    [*] --> PENDING : Admin invites an email
    PENDING --> ACCEPTED : invitee accepts (token)
    PENDING --> REJECTED : invitee rejects (token)
    PENDING --> CANCELED : group's side cancels
    ACCEPTED --> [*] : membership created once the user is known
    REJECTED --> [*]
    CANCELED --> [*]
```

Once an invitation is no longer pending, its email links return 422. After expiry, accepting returns 422 as well. A canceled or rejected email address can be invited again.

## From acceptance to membership

This service cannot look users up, so it asks `api-user` over RabbitMQ.

```mermaid
sequenceDiagram
    participant I as Invitee
    participant G as api-group
    participant Q as RabbitMQ
    participant U as api-user
    I->>G: POST /invitations/accept {token}
    G->>G: status = ACCEPTED
    G->>Q: GroupInvitationAcceptedEvent(email)
    Q->>U: deliver
    alt a verified user has that email
        U->>Q: UserMatchedToGroupInvitationEvent(invitationId, userId)
        Q->>G: deliver
        G->>G: create membership, set acceptedByUserId
    else no account yet
        Note over I,U: invitee signs up and verifies their email
        U->>Q: UserEmailVerifiedEvent(userId, email)
        Q->>G: deliver
        G->>G: create membership for every accepted invitation of that email
    end
```

So the membership does not exist the moment `accept` returns; it appears shortly after, or after the invitee verifies their email. Someone signed in with a different email address than the invited one is refused with 403. Linking is safe to repeat: a second delivery of the same message changes nothing.

## Group picture

The picture is uploaded straight to the bucket (`GROUP_PICTURES_BUCKET`) and then set, through common's picture support (see its docs):

1. `upload-url` signs a `PUT` to `groups/<groupId>/uploads/<uuid>` for a JPEG, PNG or WebP file of at most 5 MB.
2. `PUT .../picture` with that `objectPath` (an upload for another group is refused) draws it again as 128 and 512 pixel squares, without its EXIF, deletes the original and, once saved, the previous squares.
3. Group responses carry `pictureUrl` (the 512 pixel square) and `pictureSizes` (`"128"`, `"512"`), signed for 6 hours, so clients take fresh ones from each response.
4. Setting or removing it publishes `GroupUpdatedEvent`, so api-chat sends the group's members `CONVERSATION_UPDATED`, and they refetch the group.

Without a bucket, upload URLs are refused with a 422 and groups have no picture. A deleted group's picture is deleted.

## Errors

Every error has the body and general codes described in [common](../../common/docs/README.md#error-responses). This service's own codes:

| `code` | Status | When |
|---|---|---|
| `INVITATION_PENDING` | 422 | inviting an address that already has a pending invitation to the group |
| `INVITATION_EXPIRED` | 422 | answering an invitation after it expired |
| `INVITATION_CLOSED` | 422 | answering an invitation that was already answered or canceled |
| `ALREADY_A_MEMBER` | 422 | adding someone who is already a member |
| `LAST_ADMIN` | 422 | a change that would leave the group without an Admin |

## Messages

| Direction | Message | When |
|---|---|---|
| publishes | Group × Created, Updated, Disabled, Deleted | a group changes, its picture included; Disabled and Deleted are published once to their fanout exchanges, which feed `api-chat`, `api-license`, `api-payment`, `api-destination` and `api-expense` |
| publishes | GroupMembership × Created, Updated, Disabled, Deleted | a membership changes; each is published once to its fanout exchange, which feeds `api-chat`, `api-license`, `api-payment`, `api-destination` and `api-expense` |
| publishes | GroupInvitation × Created, Updated, Disabled, Deleted | an invitation changes |
| publishes | `GroupInvitationAcceptedEvent`, `...RejectedEvent`, `...CanceledEvent` | an invitation is answered or canceled |
| publishes | `SendEmailRequest(GROUP_INVITATION)` | an invitation is created |
| consumes | `UserMatchedToGroupInvitationEvent`, `UserEmailVerifiedEvent` | from `api-user` |

## Settings

| Property | Default | Meaning |
|---|---|---|
| `app.frontend-url` | `http://localhost:3000` | base of the accept and reject links in the email |
| `app.group-invitation.ttl-days` | `7` | how long an invitation can be answered |
| `app.group.pictures.bucket` | empty (`GROUP_PICTURES_BUCKET`) | the bucket for group pictures; empty turns uploads off |
| `app.group.pictures.upload-url-ttl-minutes` | `15` | life of an upload URL |
| `app.group.pictures.download-url-ttl-minutes` | `360` | life of a picture's URL |

The email links are `{frontend-url}/group-invitations/accept?token=` and `/reject?token=`. They open frontend pages that then `POST` the token, so that a mail scanner following a link changes nothing.
