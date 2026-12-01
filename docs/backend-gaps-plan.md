# Backend gaps: implementation plan

This plan turns `TripHuddle-Backend-Gaps.md` (from Claude Design) into phases. Each phase ends in a state that can be reviewed, merged and deployed on its own.

The gap document was checked against the code. Where it is wrong, the plan follows the code, as listed in the first section.

## Corrections to the gap document

| The gap document says | The code says | What the plan does |
|---|---|---|
| "Forgot password" has no service route | `POST /api/v1/users/reset-password` exists, but it needs a token and resets the signed-in user's own password. The gateway permits `/api/v1/users/forgot-password`, which nothing serves. | Add the public `forgot-password` endpoint. It reuses `UserService.resetPassword`, which already runs in the background and ignores unknown addresses. |
| Itinerary items have a `time` ("09:30") | Items have `time_of_day` (MORNING, AFTERNOON or EVENING), a `position`, a `description` and `tips`. | The proposal schema uses `timeOfDay`, `position`, `title`, `description`, `tips`, `durationMinutes` and `placeId`. |
| Plan destinations are vote targets with an ID | `destination_trip_plan_places` is keyed by `(plan_id, position)` and has no ID of its own. | A `PLAN_PLACE` vote targets the **place ID**. The service checks that the place is in the plan. |
| Trip plans have a `groupId` | Plans have `owner_type` (USER or GROUP) and `owner_id`. | Events carry `ownerType` and `ownerId`. `groupId` is set only when the owner is a group. |
| api-chat keeps everything in MongoDB | Only messages (`ChatMessage`) are in MongoDB. Participants, mute, blocks, reports and tickets are in PostgreSQL (Flyway). | `chat_trip_plans` is a Flyway table. The activity feed and assistant messages are in MongoDB. |
| A job with `SKIP LOCKED` expires pending assistant replies | Assistant placeholders are chat messages, and those live in MongoDB. | The job uses a conditional update (`status = PENDING and createdAt < cutoff` → FAILED), which is idempotent across instances. |
| `ItineraryResponse` may lack `createdAt` and `model` | It has both. | Only `version` and `updatedAt` are added. |
| Travellers must be resolved for events | `TripNotifier` already resolves them for `ItineraryFinishedEvent`, from `destination_group_members`. | All trip events reuse it. |
| Comment reports need a new flow | Reviews already have a report flow (`destination_review_reports`, `is_hidden`, `hidden_at`, `hidden_reason`). | Comments reuse the same report service pattern and staff list. |
| Rate limits per email and IP | The stack has no Redis. | The limits are kept in a PostgreSQL table, so they hold across instances. |

**Already true, and reused:**

- Port 8089 is free.
- api-platform publishes `Currency*` events.
- `common` has `BaseStorageConfig`, which chat and destination use for buckets.
- api-chat's `ItineraryEventListener` is the model for every "event → user topic" listener.
- The last requirement IDs were FR-28, DST-10, CHT-8 and USR-8. Phases 1 to 6 took FR-29 to FR-38, USR-9 to USR-11, DST-11 to DST-16, CHT-9 to CHT-13, GRP-6 and CMN-6, and Phase 7 took FR-39, EXP-1 to EXP-6 and CHT-14.

## Phase 0: product decisions (decided)

| # | Question | Decision | Effect on the plan |
|---|---|---|---|
| 1 | Expenses: free or paid? | **Free** | api-expense keeps no license copy and checks no `GROUP_EXPENSES` entitlement. Any active traveller can record expenses. Making it paid later means adding the license copy and one policy check. |
| 2 | Where do expense currencies come from? | **api-platform's `Currency*` events** | api-expense keeps `expense_currencies` from those events, as other services keep copies. An expense in an unknown or deleted currency is a 422. |
| 3 | Does Huddle AI count against the user's AI allowance? | **Yes, as in the gap document** | One request uses the requester's `max-generations-per-user-per-day` share and counts toward the daily token hard limit, but not the itinerary quota. api-chat's 20 requests per user per day applies on top. |
| 4 | Votes on plan destinations in v1? | **Yes, as in the gap document** | `PLAN_PLACE` votes target the place ID, checked against the plan's places. |
| 5 | Group picture? | **Include it** | Phase 4 also covers api-group (see 4b). The image processing moves into `common`, so both services share it. |
| 6 | How are pictures served? | **Signed URLs, 6 h** | Buckets stay private. Clients take new URLs from fresh profile and group responses, and must not cache them longer than 6 h. |

## Phase 1: quick wins

**Why first:** these are small, independent, and they unblock screens that already exist in the design.

### api-user

- **Public `POST /api/v1/users/forgot-password {email}`:**
  - It always answers 202, and calls `UserService.resetPassword(email)`.
  - api-user's own security config must permit it, as the gateway already does.
  - Rate limit: at most 3 per email per hour and 20 per IP per hour, in a new `user_password_reset_requests (id, email_hash, ip_hash, created_at)` table, cleaned by a daily job. Over the limit it still answers 202 but sends nothing (no enumeration).
  - The IP comes from `X-Forwarded-For` as set by the gateway.
  - Keep `reset-password` for signed-in users.
- **`GET /api/v1/users/batch?ids=`** (1 to 100 IDs, any signed-in user):
  - Returns `{id, firstName, lastName, profilePictureUrl}`.
  - Deleted and disabled users are left out. The client shows "Deleted user".
  - Over 100 IDs is a 422.

### api-destination

- Add `version INT NOT NULL DEFAULT 0` to `destination_itineraries` (Flyway `V2`).
- Expose `version` and `updatedAt` in `ItineraryResponse`.
- Increment `version` on every item change: reorder, add, remove and a finished day rewrite.

### api-chat

- Document `TicketCategory` values in the OpenAPI (`@Schema(allowableValues…)`, or rely on the enum) and in the README.

**Requirements:**

- USR-9: forgot-password always 202, rate-limited.
- USR-10: batch names for signed-in users only, at most 100.
- DST-11: the itinerary version increases on every change.

**Tests:** UserApiIT cases (202 for known and unknown addresses, the limit stops the email, batch limits and left-out users); a TripsIT case per change type checking `version`.

**Done when:** the gateway route `/api/v1/users/forgot-password` works end to end, and the smoke flow "forgot password" passes.

## Phase 2: live trip updates and presence

**Why now:** votes, comments, Huddle AI and the activity feed all publish through this.

> **Built.** Two changes from what follows: one `TripPlanChangedEvent` with `isCreated` replaces the separate created and updated events, and membership changes don't republish plans (see the note under api-destination).

### amqp

| Contract | Exchange (fanout) | Queues now |
|---|---|---|
| `TripPlanCreatedEvent`, `TripPlanUpdatedEvent` | `destination.trip-plan.changed.exchange` | `.chat` (`.expense` added in Phase 7) |
| `TripPlanDeletedEvent` | `destination.trip-plan.deleted.exchange` | `.chat` |
| `TripActivityEvent` | `destination.trip.activity.exchange` | `.chat` |

- **Plan events** carry `planId, ownerType, ownerId, groupId?, title, startDate, endDate, travellerUserIds, changedAt`.
- **`TripActivityEvent`** carries `eventId, planId, itineraryId?, groupId?, actorUserId?, travellerUserIds, type, targetId?, params, occurredAt`.
- **`TripActivityType` enum:** `ITINERARY_EDITED`, `DAY_REWRITE_STARTED`, `DAY_REWRITTEN`, `DAY_REWRITE_FAILED`, `VOTE_CHANGED`, `COMMENT_CREATED`, `COMMENT_UPDATED`, `COMMENT_DELETED`, `PROPOSAL_CREATED`, `PROPOSAL_APPLIED`, `PROPOSAL_REJECTED`.
  - The later values are declared now, so the contract doesn't change per phase.
- **Registration:** add them to `DestinationExchanges` and `DestinationQueues`, with DLQs.
- **Tests:** JSON round-trip tests, and `RabbitMQConfigTest` declarations.

### api-destination

- **Publishing:** extend `TripNotifier` with `planChanged`, `planDeleted` and `activity(...)`. Each resolves travellers the way `itineraryFinished` does, and publishes after commit.
- **Calls:**
  - `TripPlanService` create, update and delete call the plan events.
  - Reorder, add and remove call `ITINERARY_EDITED` with `params.dayNumber`.
  - Regenerating a day calls `DAY_REWRITE_STARTED`.
  - `AiReplyListener` calls `DAY_REWRITTEN` or `DAY_REWRITE_FAILED` when the `itinerary-day` answer is handled. A late or duplicate answer publishes nothing.
- **Membership changes:** not republished. api-chat's copy holds no travellers (presence reads its own group chat members), and every later consumer keeps its own membership copy, so `travellerUserIds` on a plan event only names the travellers at the time of the change. Phase 7's api-expense keeps `expense_group_members` for the same reason.

### api-chat

- **The plan copy:** Flyway `V2`: `chat_trip_plans (plan_id PK, owner_type, owner_id, group_id, deleted_at, changed_at)`.
  - A new `TripEventListener` keeps it; the latest `changedAt` wins.
  - It forwards `TripActivityEvent` as a new `ChatEventType.TRIP_UPDATED` to `travellerUserIds`, as `ItineraryEventListener` does.
- **Presence**, stateless, with no storage:
  - `@MessageMapping("/presence")` takes `{context: "trip-plan:<planId>", isViewing}`.
  - **Who:** the caller must be the plan owner (USER plans) or an active participant of the group's conversation (GROUP plans). Anything else is dropped silently.
  - **Throttle:** one broadcast per user and context per 10 s, in memory per instance. This is acceptable because it only limits noise.
  - **Broadcast:** `ChatEventType.PRESENCE` with `{userId, context, isViewing, expiresAt = now + 45 s}`, sent to the other travellers. Leave out receivers who block the sender, or whom the sender blocks.
  - **Travellers:** for GROUP plans, the group conversation's active participants; for USER plans, only the owner, so presence is a no-op.

**Requirements:**

- FR-32: travellers see trip changes live.
- DST-12: every plan and itinerary change publishes after commit, to the travellers at that moment.
- CHT-9: trip events reach only travellers' topics.
- CHT-10: presence reaches only the plan's other travellers, is not stored and expires after 45 s.

**Tests:**

- TripsIT: one case per activity type, captured with the test RabbitTemplate.
- api-chat messaging IT: an event reaches only travellers' topics; copy ordering by `changedAt`.
- Presence: a non-traveller is dropped, the throttle, blocks.

## Phase 3: votes and comments (api-destination)

Votes and comments are two pull requests on the same base: they share the "follow the place across a rewrite" helper.

> **Built**, with the visa reminder. Changes from what follows:
> - Comment reports have their own staff endpoints, `GET /itinerary-comment-reports` and `POST /itinerary-comment-reports/{id}/resolve`, rather than a `targetType` filter on the review reports.
> - A rewrite that moves votes publishes no `VOTE_CHANGED` per item: `DAY_REWRITTEN` already tells clients to refetch.
> - `PROPOSAL` votes are refused until Phase 5.
> - The reminder's push comes from api-destination, as the itinerary push does; api-user only sends the email.
> - The policy has `canEditComment`, `canDeleteComment`, `canReportComment`, `canRemindAboutVisas` and `canGetPendingVotes`; voting and reading reuse `canUse`, `canGetById`, `canUseItinerary` and `canReadItinerary`.

### 3a. Shared groundwork

- **`ItineraryItemSuccession`:** when a day's items are replaced (day rewrite now, proposal apply in Phase 5) or an item is removed, it returns the map `oldItemId → newItemId`, matching by `placeId` on the same day.
  - Votes and comments both use it, inside the same transaction as the replacement.
- **`TripAuthorizationPolicy`** gains `canVote`, `canComment`, `canModerateComment` and `canReadSocial` (travellers, plus Admin/Support read).
  - Add the authorization-matrix tests.

### 3b. Votes

- **Flyway `V3`:** `destination_votes`, as in the gap document. `target_type` is ITINERARY_ITEM, PLAN_PLACE or PROPOSAL; PROPOSAL is used from Phase 5.
- **Endpoints**, under `/api/v1/destinations`:
  - `PUT /trip-plans/{planId}/votes {targetType, targetId, value}`;
  - `DELETE /trip-plans/{planId}/votes?targetType=&targetId=`;
  - `GET /trip-plans/{planId}/votes/summary`;
  - `GET /me/votes/pending?groupId=`.
- **Embedded:** `ItineraryItemResponse`, and later `ProposalResponse`, gain `votes {up, down, mine, voterIds≤10}`, filled by one grouped query per itinerary.
- **Rules:**
  - Same value again: no-op. A changed value: update.
  - A concurrent first vote is resolved by the unique index (catch it and retry once as an update).
  - The target must belong to the plan, or 422.
  - A license is needed to vote, as for other trip writes.
- **Rewrite and remove:** soft-delete the votes on removed items. Copy them onto successor items (same user and value). Then publish `VOTE_CHANGED` once per affected item.
- **`UserDeletedEvent`** (the existing `UserEventListener`): hard-delete the user's votes.

### 3c. Comments

- **Flyway `V4`:** `destination_itinerary_comments` as in the gap document, plus `is_hidden` to match reviews. Add `destination_itinerary_comment_reports`, modelled on `destination_review_reports`.
- **Endpoints:** as in the gap document, under `/api/v1/destinations`. Cursor pagination uses the existing cursor helper, oldest first.
- **Rules:**
  - Body 1 to 2,000 characters. One level of replies: a reply's parent must have no parent.
  - A deleted comment keeps its row, and its body is returned as null with `isDeleted`.
  - **Succession:** a comment whose item disappears gets `item_id = null`, then re-attaches by `placeId` through `ItineraryItemSuccession`.
  - **Reports:** three open reports hide the comment. Staff settle them through the existing reports list, filtered by `targetType=ITINERARY_COMMENT`.
  - **`UserDeletedEvent`:** empty the body, null the author.
  - `ItineraryItemResponse` gains `commentCount`.
- **Push:** destination publishes only `TripActivityEvent(COMMENT_CREATED)`. api-chat consumes it and sends `SendPushRequest` to travellers who haven't muted the group conversation, and not to the author.
  - Chat already owns mute, so this keeps one mute switch.

**Requirements:**

- FR-33, DST-13: one vote per user and target; travellers only; votes follow places.
- FR-34, DST-14: comments rules, reports, following places.
- CHT-11: trip comment pushes respect the group conversation's mute.

**Tests:**

- Policy matrices.
- Votes: the unique race, inheritance on a rewrite, the deleted user.
- Comments: paging, reply depth, re-attach and the removed-stops list, three reports hide, push skips muted travellers.
- Add the IT classes to `IntegrationCoverage`.

## Phase 4: profile, cover and group pictures (api-user, api-group)

**When:** this is independent of Phases 2 and 3, so it can be built in parallel with them by another person.

> **Built.** Changes from what follows:
> - No Thumbnailator: the JDK draws the pictures, and TwelveMonkeys' `imageio-webp` (in `common`) only reads WebP. Everything is written as JPEG. The EXIF orientation is applied before it is dropped, so phone photos stay upright, and pictures over 50 million pixels are refused before decoding.
> - `PictureUploads` and `SignedPictureUrls` are one class, `PictureStorage`, which also deletes replaced pictures after commit.
> - The profile keeps three path columns (`profile_picture_path`, `profile_picture_small_path`, `cover_picture_path`) rather than a JSONB of sizes. A user needs a profile before uploading, and setting an upload clears the linked URL.
> - `GroupUpdatedEvent` is unchanged: setting or removing the picture publishes it again, and api-chat already answers with `CONVERSATION_UPDATED`, so clients refetch the group.

### 4a. Shared, in `common`

- **`PictureProcessor`:** add Thumbnailator (plus `imageio-webp` for WebP input) to `common`'s pom.
  - It re-encodes to JPEG or WebP, which drops EXIF, including GPS.
  - It produces the sizes it is asked for.
- **`PictureUploads`:** creates signed upload URLs with `x-goog-content-length-range`, and checks an uploaded object's path, size and type. It follows api-chat's `AttachmentService`.
- **`SignedPictureUrls`:** creates signed download URLs (6 h), as for destination photos.

### 4b. Group picture (api-group)

- **Storage:** a `StorageConfig`, created only when `app.group.pictures.bucket` (`GROUP_PICTURES_BUCKET`) is set. Objects live at `groups/<groupId>/<uuid>`.
- **Flyway `V2` on `groups`:** `picture_path`, `picture_sizes` (JSONB).
- **Endpoints:**
  - `POST /api/v1/groups/{id}/picture/upload-url {contentType, sizeBytes}`;
  - `PUT /api/v1/groups/{id}/picture {objectPath}`;
  - `DELETE /api/v1/groups/{id}/picture`.
  - **Who:** admins of the group. Admin and Support may also delete, for moderation.
- **Rules:** the same types as user pictures, at most 5 MB, sizes 128 and 512 px.
- **Responses:** group responses gain `pictureUrl` (signed) and `pictureSizes`.
- **Events:** `GroupUpdatedEvent` gains `hasPicture`, so api-chat can tell clients to refresh the group's conversation header.
- **Removal:** `GroupDeletedEvent` handling deletes the objects after commit.
- **Requirements:** GRP-6: only group admins set the picture; EXIF stripped; staff moderation.

### 4c. Profile and cover pictures (api-user)

- **Storage:** a `StorageConfig implements BaseStorageConfig`, created only when `app.user.pictures.bucket` (`USER_PICTURES_BUCKET`) is set.
- **Image processing:** `PictureProcessor` from 4a.
  - Sizes: 128 and 512 px for profiles, 1600 px for covers.
- **Flyway `V2` on `user_profiles`:** `profile_picture_path`, `profile_picture_sizes` (JSONB), `cover_picture_path`.
  - The existing URL columns stay, for external URLs set before this change.
- **Endpoints:** as in the gap document.
  - `PUT` checks that the object exists under `users/<callerId>/<kind>/`, and its size and type. Then it processes the image, saves the paths, deletes the original and publishes `UserProfilePictureUpdatedEvent`.
- **Serving:** fill `profilePictureUrl` and `coverPictureUrl` with signed URLs that last 6 h (Phase 0, decision 6). Add `profilePictureSizes`.
  - The batch read from Phase 1 returns signed URLs too.
- **Removing a picture or the user:** `UserDeletedEvent` handling and `DELETE` remove the objects.
  - Do this after commit: if the storage call fails, it is logged, and a sweep job can retry later.
- **Without a bucket:** upload URLs answer 422.

**Requirements:**

- FR-36, USR-11 (and CMN-6 for the shared processing): types and sizes, EXIF stripped, owner-only paths, staff moderation.

**Tests:**

- `common`: `PictureProcessor` unit tests, including an EXIF fixture JPEG with GPS, checked to come out without it.
- api-user and api-group: the upload flow with a `@MockBean Storage`, as in AttachmentsIT.
- Path ownership, the no-bucket 422.
- api-group: only group admins set the picture; staff can delete it.

## Phase 5: Huddle AI in group chat

**Depends on:** Phase 2 (activity events, chat's plan copy) and Phase 3 (proposal votes, succession).

> **Built.** Changes from what follows:
> - api-destination keeps requests in `destination_assistant_requests` while the worker answers (migration V4, with the proposals), and uses the request's ID as the AI job's.
> - Walking distances are straight-line kilometres from the places' coordinates, worked out in Java, not with PostGIS.
> - Applying checks only the day's fingerprint, not `base_version`, since another day's changes don't matter. An expired proposal answers `409` like a stale one.
> - Past the daily limit is `429`, not `422`. Two questions at the very same moment in one chat can both pass the "one at a time" check.
> - Huddle AI's messages are deleted by group admins, and by staff only through message reports, as other messages are.
> - Errors gained `409` (`ConflictException` in `common`).
> - No smoke flow yet: the smoke tests need the Firebase secrets to run at all. The root README has the flow, reported as not walked.

### amqp

- `AssistantRequestedEvent`, published by api-chat and consumed by api-destination (`chat.assistant.requested.queue`).
- `AssistantRepliedEvent`, published by api-destination and consumed by api-chat (`destination.assistant.replied.queue`).
- Both with DLQs and round-trip tests.

### api-chat

- **Message kind:** `MessageKind.ASSISTANT`, plus an embedded `assistant` document on `ChatMessage`: `requestId, status, reply, proposalId, proposalSummary, planId, requestedBy, reason`.
- **Requests:** `SendMessageRequest` gains `assistant: {planId?}`.
  - **Allowed:** only in GROUP conversations, by active participants. Anything else is a 422.
  - **Limits:** one PENDING placeholder per conversation (checked by a Mongo query on the conversation, kind and status), and a per-user daily count from Mongo.
  - **Saving:** save the user message and the placeholder, then publish after commit.
  - **Context:** the last 30 USER messages, leaving out deleted ones and those from users the requester blocks, each cut to 1,000 characters.
- **Rules:**
  - ASSISTANT messages can't be edited.
  - Only group admins and staff can delete them.
  - Reactions and reports work as usual.
- **Replies:** the listener on `AssistantRepliedEvent` fills the placeholder with a conditional update on `requestId` and PENDING, so duplicates are no-ops. It then sends `MESSAGE_UPDATED` and pushes to non-muted participants.
- **`AssistantTimeoutJob`:** turns PENDING messages older than 5 minutes into FAILED with a conditional update. A reply that comes later is ignored.

### api-destination

- **Flyway `V5`:** `destination_assistant_proposals` as in the gap document, plus `base_day_fingerprint` (a hash of the target day's item IDs and positions) for the stale check.
- **The listener on `AssistantRequestedEvent`:**
  - It is idempotent by `request_id`.
  - It picks the plan, then checks membership, the `DESTINATIONS` entitlement and the budget: the requester's `max-generations-per-user-per-day` share and the daily token hard limit (Phase 0, decision 3). A failed check replies UNAVAILABLE with a reason.
  - It builds the context from `ItineraryPrompts`, the same candidate places as the itinerary task. Then it publishes `AiTextRequestedEvent(task "group-assistant")`.
  - It keeps the request in a small pending table, or reuses the AI job tracking `AiReplyListener` already uses.
- **The answer** (`AiReplyListener` gains the `group-assistant` case):
  - It validates the place IDs against the candidates, drops days outside the trip, and drops an empty proposal.
  - It computes walking metrics with PostGIS from consecutive items.
  - It saves the proposal, publishes `PROPOSAL_CREATED`, then replies to chat.
- **Endpoints:**
  - `GET /assistant-proposals/{id}`: the preview, with places and votes.
  - `POST /assistant-proposals/{id}/apply`.
  - `POST /assistant-proposals/{id}/reject`.
- **Apply:**
  - **Stale check:** a 409 and STALE when the target day's fingerprint changed.
  - **REPLACE_DAY:** replace the day's items in one transaction through `ItineraryItemSuccession`.
  - **ADD_ITEMS and REMOVE_ITEMS** use the existing services. SUGGEST_PLACES has nothing to apply.
  - **After applying:** increment `version` and publish `PROPOSAL_APPLIED`.
- **Expiry:** a job expires proposals after 48 h.

### openai

- Register the `group-assistant` task: `gpt-4.1`, a strict schema, no web search.
- The schema uses `timeOfDay` and `position`, not clock times.

### Docs

- NFR-2 gains this line: "Huddle AI sees only the recent messages of the group conversation where it is asked."

**Requirements:**

- FR-37.
- CHT-12: group chats only, one pending per conversation, the rate limit, context limited to recent group messages, the timeout.
- DST-16: the license and budget checks, only known places, no itinerary quota, stale proposals refused, expiry.

**Tests:**

- chat IT: placeholder → READY, FAILED, the timeout; a duplicate reply; 422s.
- destination IT: the checks, validation, apply per type, stale, expiry.
- A smoke flow, "Huddle AI rewrites a day", with the OpenAI stub.

## Phase 6: activity feed (api-chat, MongoDB)

**Depends on:** Phase 2. It gains types as Phases 3, 5 and 7 land.

> **Built.** Changes from what follows:
> - The TTL (90 days) is fixed in the index, not a setting.
> - Votes collapse in fixed 10-minute windows, not a sliding 10 minutes; each collapsed update is sent again as `ACTIVITY_CREATED` with the same ID.
> - `MEMBER_JOINED` goes to the group chat's active members, the newcomer included; `TRIP_CREATED` to the plan's travellers when it was made.
> - A comment's text (`preview`) isn't kept in the feed, so a deleted comment doesn't live on there.

- **The collection:** `activities`, as in the gap document. Create its indexes in `MongoConfig`:
  - the audience/time index;
  - unique `sourceEventId`;
  - TTL on `occurredAt` (90 days).
- **`ActivityRecorder`:** called from the existing listeners (itinerary, group membership, trip activity, and expenses later). Inserting with the event's ID makes redelivery a no-op.
  - **Vote collapsing:** an upsert keyed by actor, plan, `VOTE_CHANGED` and a 10-minute window start.
  - **No stored text:** only `params`.
- **The endpoint:** `GET /api/v1/chats/activity?groupId=&planId=&cursor=&limit=`, newest first, with a cursor.
- **Live:** `ChatEventType.ACTIVITY_CREATED` to the audience.
- **Privacy:**
  - `UserDeletedEvent` deletes the user's activities as actor, and pulls them from every audience.
  - Leaving a group needs nothing: future events don't include them.

**Requirements:**

- FR-38.
- CHT-13: own feed only, idempotent, collapsing, retention, deleted users.

**Tests:** an IT per source event; redelivery; the collapsing window; paging; deleted users.

## Phase 7: api-expense (new service, port 8089)

**Depends on:** Phase 2's plan events. Expenses are free, and currencies come from api-platform (Phase 0, decisions 1 and 2).

> **Built.** Changes from what follows:
> - api-platform's `Currency*` events went to plain queues nobody read; they now go to fanout exchanges (`PlatformExchanges`), bound to the old queues and to api-expense's `.expense` queues.
> - One `ExpenseChangedEvent` with an `ExpenseChangeType` replaces the five separate events.
> - The reminder's push is sent by api-expense; api-user sends only the email.
> - The replays are `POST /api/v1/destinations/trip-plans/replay` and `POST /api/v1/groups/memberships/replay`, republishing `TripPlanChangedEvent` and `GroupMembershipUpdatedEvent`, which other consumers already take as no change.
> - A settlement is capped at the smaller of what its payer owes and what its payee is owed in that currency.
> - Added `GET /plans/{planId}/settlements`, so a trip's settlements can be listed and deleted.
> - The retention job deletes a closed group's rows outright after 365 days.
> - No smoke flow: `ExpenseIT` covers "add expense → balances → settle" against a real database, and api-expense joins the smoke stack only so the gateway route is up.

### Scaffold

Follow "Adding a service" in the root README:

- module, pom, Dockerfile, docker-compose;
- the PostgreSQL database `jobbie_giggle_expense`, with Flyway `V1`;
- Eureka;
- the gateway route `/api/v1/expenses/**`, with a circuit breaker and a 60 s timeout;
- the swagger route `/api-expense/v3/api-docs`;
- the JaCoCo gate;
- CI;
- a README with EXP requirements.

### Copies

- **Kept from events:**
  - `expense_trip_plans`, from the `TripPlan*` `.expense` queues added to the Phase 2 exchanges;
  - `expense_group_members`, from new `.expense` queues on the group exchanges;
  - `expense_currencies (code PK, minor_unit_digits, deleted_at, changed_at)`, from new `.expense` queues on api-platform's `Currency*` exchanges.
  - No license copy: expenses are free.
- **Replay:** a one-off admin endpoint in api-destination and api-group, `POST …/replay/expense` (Admin only), republishes current plans and memberships at rollout.

### Data and rules

- **Tables:** as in the gap document (`expenses`, `expense_shares`, `expense_settlements`).
- **Money:** amounts are in minor units, and the exponent comes from the currency copy.
- **`SplitCalculator`:** a pure class with property-style tests.
  - EQUAL spreads the remainder by user ID.
  - PERCENT uses the largest remainder.
  - EXACT must sum to the amount.
- **`BalanceService`:** computed per currency, and greedy suggested transfers.
  - Settlements are capped at what is owed, under a plan-level row lock (`SELECT … FOR UPDATE` on the plan copy) so two settlements can't both pass.
- **`ExpenseAuthorizationPolicy`:**
  - Readers are travellers, including those who left, for existing items.
  - Writers are active travellers.
  - The creator, the payer or a group admin can edit or delete.
- **Idempotent creates:** a repeated `clientRequestId` returns the original.
- **Locking and retention:** a deleted plan makes its expenses read-only. A deleted group keeps them readable for 365 days, then a job removes them.
- **`UserDeletedEvent`:** null the notes; keep the amounts.

### Messages and other services

- **Publishes:**
  - `ExpenseCreated`, `ExpenseUpdated`, `ExpenseDeleted`, `ExpenseSettlementRecorded` and `ExpenseSettlementDeleted` events. api-chat turns them into `EXPENSES_UPDATED`, pushes for new expenses, and activity types.
  - `ExpenseReminderRequestedEvent`. api-user consumes it, looks up the email and sends `SendEmailRequest(EXPENSE_REMINDER)` plus a push. Reminders are limited to one per pair per 24 h, in api-expense.
- **notification:** an `EXPENSE_REMINDER` template in every supported language, and the `NotificationEmailType` value.
- **smoke-tests:** the flow "add expense → balances → settle".

**Requirements:**

- FR-39.
- EXP-1: exact splits.
- EXP-2: per-currency balances, no conversion.
- EXP-3: who may write.
- EXP-4: idempotent creates.
- EXP-5: deleted users.
- EXP-6: settlements capped at the debt.

**Tests:** split and balance unit tests; an IT per requirement; copy listeners; the reminder limit.

## The visa reminder (from the small gaps)

Built with Phase 3, since it is a small api-destination change:

- `POST /api/v1/destinations/trip-plans/{id}/visas/reminders {userId}`, for group admins, once per traveller per 24 h.
- It publishes `TravelDocumentsReminderRequestedEvent`.
- api-user sends a `TRAVEL_DOCUMENTS_REMINDER` email to verified users only, plus a push.

**Requirements:** FR-35, DST-15.

## Every phase finishes the same way

1. Add the amqp contracts, with round-trip tests and `RabbitMQConfigTest` declarations.
2. Add the policy methods, with authorization-matrix tests.
3. Write the Flyway migration. Use the next `V<n>` in that service; never edit `V1`.
4. Write one IT per requirement ID, register it in `IntegrationCoverage`, and run `TraceabilityTest`.
5. Update the READMEs (requirements, endpoints, messages, settings), and `docs/testing-strategy.md` if the coverage table moves.
6. Run the full `mvn verify` (including the Linux Docker run for time precision). Keep times truncated to microseconds before saving, as established.
7. Add or extend the smoke flow.
8. Turn the matching frontend feature flag on only once the phase is deployed.

## Summary

| Phase | Scope | Services | New tables | Depends on |
|---|---|---|---|---|
| 0 | Decisions (made: see the table above) | none | none | none |
| 1 | Forgot password, batch users, itinerary version, ticket categories | user, destination, chat | `user_password_reset_requests` | none |
| 2 | Live trip updates, presence | amqp, destination, chat | `chat_trip_plans` | 1 (version) |
| 3 | Votes, comments, visa reminder | amqp, destination, chat, user, notification | votes, comments, comment reports | 2 |
| 4 | Profile, cover and group pictures | common, user, group | picture columns | none (parallel to 2 and 3) |
| 5 | Huddle AI | amqp, chat, destination, openai | proposals | 2, 3 |
| 6 | Activity feed | chat | Mongo `activities` | 2 (more types later) |
| 7 | api-expense (free, currencies from api-platform) | new service, gateway, chat, user, notification, group, destination, platform | expense schema | 2 |

---

# Second round: gaps found while designing the screens

Claude Design's second list has ten gaps. Each was checked against the code; the phases below continue the numbering from Phase 8, and requirement IDs continue from FR-40, DST-17, CHT-15, USR-12 and CMN-7. Phase 8 took CMN-7 and USR-12, so Phase 9 continues from FR-40, DST-17 and CHT-15.

## Corrections to the second list

| The list says | The code says | What the plan does |
|---|---|---|
| 1. Nothing returns the itineraries used | True. `QuotaRepository` counts them in `destination_ai_quota_usage`, by owner and month, and nothing reads the count back. A used-up quota is an `IllegalStateException`, so a 422 with an English message only. | Phase 9. |
| 2. Plan edits aren't sent live | True. api-chat's `TripEventListener.onPlanChanged` only updates its copy and the feed's `TRIP_CREATED`; `onPlanDeleted` only marks the copy. Asking for an itinerary publishes nothing until it finishes. | Phase 10. |
| 3. Feed entries carry only IDs | True. `VOTE_CHANGED` has `targetType`, `up`, `down`; `COMMENT_CREATED` has `itemId`, `dayNumber`, `planTitle`, `preview`, but no item title. | Phase 10. |
| 4. No list of proposals; chat never sees their status | True. `AssistantProposalController` serves only `/{id}`, `/apply`, `/reject`. `PROPOSAL_APPLIED` and `PROPOSAL_REJECTED` are published, but `ProposalService.expireDue` and the STALE refusal publish nothing, and api-chat never updates the message's `AssistantInfo`. | Phase 11. |
| 5. Chat polls don't exist | True: nothing in api-chat mentions polls. | Phase 13, if decided (see below). |
| 6. Push `data` is only documented for `TRIP_COMMENT` | Every push already carries `data.type` and its IDs: `CHAT_MESSAGE`, `TRIP_COMMENT`, `ASSISTANT_REPLY`, `EXPENSE_CREATED` (api-chat), `ITINERARY_FINISHED`, `TRAVEL_DOCUMENTS_REMINDER` (api-destination), `EXPENSE_REMINDER` (api-expense). Only the documentation is missing. | Phase 8, documentation only. |
| 7. The verification link hits the API and shows raw JSON | Half true. The link is `app.base-url` (the gateway) + `/api/v1/users/verify-email?token=`. A good token gets a small HTML page ("Email verified! You can close this tab"), not JSON, but an unknown or used token gets the JSON error body. Invitations already link to `app.frontend-url`. | Phase 8: link to the frontend's `/verify-email?token=` page, which calls the API. |
| 8. `GET /api/v1/users` is open; no way to find someone to chat with | True: `UserPolicy.canGetAll` returns true, so any signed-in user can page through every user. `GET /api/v1/users/user-profiles` is just as open. Private chats can be started with anyone (`ConversationPolicy.canCreate` checks only sign-in). | Phases 8 and 12. |
| 9. `GET /users/{id}` may leak email or phone | Not a leak: `UserResponse` is `id`, names, `role`, `createdAt`, `disabledAt`, `deletedAt`. No email, no phone. The role and disabled state are more than other users need, though. | Phase 8: leave `/users/{id}` open, as chats and groups show names; the listing becomes staff only. |
| 10. 402 is undocumented | `InsufficientTokensException` is never thrown: no endpoint returns 402. 409 comes only from applying a stale or expired proposal. 429 comes from the visa reminder, Huddle AI's daily limit and expense reminders. Business-rule refusals are 422 (`IllegalStateException`), told apart only by their English message. | Phase 8: remove the dead exception, add a machine-readable `code` to the error body, document each endpoint's 409, 422 and 429. |

## Decisions needed

| # | Question | Recommendation |
|---|---|---|
| A | Chat polls: build them, or cut them from the design? | Build a small version in api-chat (Phase 13): it is self-contained, and the design leans on it in the side panel. |
| B | Who may start a private chat? | Only people who share an active group with you, or staff. Existing private chats stay. |
| C | Error codes: add a `code` to every error body? | Yes, so the apps can tell "no license" from "not a member" and "quota used up" from other 422s without reading messages. |
| D | Should the access endpoint also return Huddle AI's daily allowance? | No: api-chat owns that limit. Phase 11 adds it to api-chat as `GET /api/v1/chats/assistant/allowance` instead, if wanted. |

## Phase 8: quick fixes and the error contract (common, user, chat, all READMEs)

> **Built.** Changes from what follows:
> - Codes were given to the refusals the trip, chat, expense, group and checkout screens branch on, in `TripErrorCodes`, `ChatErrorCodes`, `ExpenseErrorCodes`, `GroupErrorCodes` and `PaymentErrorCodes`. The other refusals (about 200, mostly form rules and staff tools) answer `RULE_BROKEN`.
> - No status changed then. Later, so that every limit that passes with time is a `429`, `AI_PAUSED` and `AI_DAILY_LIMIT` moved from 422 to 429, for itineraries and questions about places alike.
> - `POST /verify-email` answers 404 `NOT_FOUND` for an unknown or used token, with no `TOKEN_UNKNOWN` or `TOKEN_USED`: a used token is cleared, so the two can't be told apart.
> - `app.base-url` is gone. The welcome email's `appUrl` pointed at the gateway too, and now opens the web app.
> - "Staff" for the listings is Admin, Support and Inspector.
> - The push `data` contract and the codes the apps need most are in the root README's "Client contracts".

- **Error codes (CMN-7):** `ErrorResponse` gains `code`, a stable string such as `NO_LICENSE`, `NOT_A_MEMBER`, `QUOTA_USED_UP`, `PROPOSAL_STALE`, `REMINDER_TOO_SOON`, `PLAN_READ_ONLY`. Add a `BusinessRuleException(code, message)` mapped to 422, and give `ConflictException` and `TooManyRequestsException` an optional code. Existing throwers keep their status. Remove `InsufficientTokensException` and its 402 mapping.
- **403 reasons:** an `AccessDeniedException` stays a bare 403 (Spring Security can't say why). The access endpoint (Phase 9) is how the app learns why before it calls.
- **Verification link:** api-user gets `app.frontend-url`; the email links to `{frontend-url}/verify-email?token=`. `GET /verify-email` stays for links already sent, and `POST /api/v1/users/verify-email {token}` is added for the page to call, returning 204 or a coded error (`TOKEN_UNKNOWN`, `TOKEN_USED`).
- **User listing:** `UserPolicy.canGetAll` and `UserProfilePolicy.canGetAll` become Admin or Support. Single reads and `/batch` stay open to signed-in users.
- **Docs:** each service README gets an "Errors" table (endpoint, status, code, when). The root README gets the push `data` contract: each `type`, its IDs, who sends it and where it deep-links.
- **Requirements:** CMN-7 (every refusal has a code), USR-12 (users are listed by staff only).

## Phase 9: access and quota status (api-destination)

> **Built.** Changes from what follows:
> - `groups` are ordered by group ID; the self entry has no `groupId`.
> - The month arithmetic moved from `ItineraryService` to `QuotaPeriod`, shared by the quota and the endpoint.
> - The quota refusal's codes came with Phase 8.

- **Endpoint:** `GET /api/v1/destinations/me/access`, for any signed-in user:
  `{self: {hasAccess, graceUntil, itineraryQuota: {limit, used, resetsAt}}, groups: [{groupId, hasAccess, graceUntil, itineraryQuota}]}`.
  - `groups` are the caller's groups from api-destination's own member copy, so it never says anything about a group they aren't in.
  - `hasAccess` and `limit` reuse `AccessService.hasEntitlement` and `quotaOf`; `limit` is null for unlimited.
  - `used` reads `destination_ai_quota_usage` for this month (`QuotaRepository.usedIn`); `resetsAt` is the start of next month, UTC, as `period()` counts.
  - `graceUntil` is set only while access holds through the grace: the latest current period's end plus `access-grace-hours`.
- **Quota refusal:** the 422 from `ItineraryService` gets `code` `NO_LICENSE` or `QUOTA_USED_UP`.
- **Requirement:** DST-17 (and FR-40): a user sees their own and their groups' access and quota, and nothing about other groups.

## Phase 10: live plan changes and readable feed entries (amqp, destination, chat)

> **Built.** Changes from what follows:
> - `PROPOSAL_EXPIRED` and `PROPOSAL_STALE` are left to Phase 11, which publishes them; nothing would send them yet.
> - `PLAN_UPDATED` carries no `version`: plans have none. It is sent with every save.
> - `ITINERARY_STARTED`'s itinerary is its `targetId` and `itineraryId`, so `params` hold only `planTitle`.
> - A collapsed entry now names the latest to change it: always the voter for votes, and whoever changed the plan last.
> - Titles also reach `COMMENT_DELETED` and, for an added or removed item, `ITINERARY_EDITED`; a comment waiting on its day names no item.

- **New `TripActivityType` values:**
  - `PLAN_UPDATED`, params `title`, `startDate`, `endDate`, `destinationIds` (comma-separated), `version`;
  - `PLAN_DELETED`, params `title`; its travellers are read before the plan is deleted;
  - `ITINERARY_STARTED`, params `itineraryId`, published when an itinerary is asked for (the quota taken);
  - `PROPOSAL_EXPIRED` and `PROPOSAL_STALE` (used in Phase 11).
- **Publishing:** `TripPlanService.update` and `delete`, and `ItineraryService.request`, call `TripNotifier.activity`. Not `replayLive`: a replay changes nothing for travellers. They reach apps as `TRIP_UPDATED` like every other activity; no new socket type.
- **Titles in params:** `VOTE_CHANGED`, `COMMENT_CREATED`, `COMMENT_UPDATED` and `ITINERARY_EDITED` add `itemTitle` (the item's title, or the plan place's name for votes on places) and `planTitle`. They are read in the same transaction, so no extra query per entry later.
- **Feed (api-chat):** `PLAN_DELETED` and `ITINERARY_STARTED` become feed entries; `PLAN_UPDATED` collapses like votes, one per plan per 10 minutes. The feed's `params` carry `itemTitle` and `planTitle` through.
- **Requirements:** DST-18 (plan changes, deletions and new itineraries are sent to every traveller), CHT-15 (feed entries name what they concern).

## Phase 11: proposals listed and kept current (destination, chat)

> **Built.** Changes from what follows:
> - The STALE refusal already commits (`noRollbackFor`), so `PROPOSAL_STALE` is published in the same transaction, not its own. An expiry found by a traveller publishes `PROPOSAL_EXPIRED` too, not only the job's.
> - The chat finds the message by `assistant.proposalId` (a new sparse index), so the events carry no `conversationId`.
> - `proposalStatus` is a string on `AssistantInfo`: `PROPOSED` when the answer carries a proposal, then the first outcome. Outcomes are final in api-destination, so "only a `PROPOSED` status changes" is the whole ordering rule.
> - The allowance endpoint (decision D) was built: `GET /api/v1/chats/assistant/allowance`.
> - `PROPOSAL_REJECTED` now goes through the same helper as the new events; its params are unchanged.

- **List:** `GET /api/v1/destinations/trip-plans/{planId}/assistant-proposals?status=&cursor=&limit=`, newest first, for whoever reads the plan. `status` takes one or more of PROPOSED, APPLIED, REJECTED, STALE, EXPIRED.
- **Status events:** `expireDue` publishes `PROPOSAL_EXPIRED` for each one; the STALE refusal on apply publishes `PROPOSAL_STALE` after it commits (in its own transaction, as the apply rolls back).
- **Chat message (api-chat):** on `PROPOSAL_APPLIED`, `REJECTED`, `EXPIRED` and `STALE`, find the message whose `assistant.proposalId` matches, set `assistant.proposalStatus`, and send `MESSAGE_UPDATED` to the chat. Idempotent: an older status never overwrites a newer one.
- **Optional (decision D):** `GET /api/v1/chats/assistant/allowance` → `{limit, used, resetsAt}`.
- **Requirements:** DST-19 (proposals listed by status), CHT-16 (Huddle AI messages show their proposal's current status).

## Phase 12: finding people to chat with (chat)

> **Built.** Changes from what follows:
> - The rule is checked in `ConversationService.openPrivate`, not the policy, so the refusal can say why: `422` `NO_SHARED_GROUP`. Only a new chat is checked; one already started opens as before.
> - "Staff" here is Admin and Support, who can write; Inspector only reads.
> - A shared group chat must be active: both members still in it, the chat neither deleted nor read-only (a disabled or deleted group).
> - Contacts are gathered whole and paged in memory by user ID, as groups are small; there is no search by name.
> - The tests' `privateChat` helper first gives the pair a group chat in common, written straight to the tables, so the other tests keep their meaning.

- **Contacts:** `GET /api/v1/chats/contacts?cursor=&limit=` returns the user IDs who share an active group chat with the caller, minus blocks either way, with the groups they share. The app gets names and pictures from `/api/v1/users/batch` and filters by name itself; no server-side name search, so no directory of all users.
- **Private chats (decision B):** `ConversationPolicy.canCreate` requires a shared active group chat, or the caller to be staff. A chat that already exists still opens.
- **Requirement:** CHT-17 (private chats start only between people who share a group).

## Phase 13: chat polls (chat), if decision A is "build"

> **Built** (decision A: build). Changes from what follows:
> - Votes are kept per voter (`poll.votes.<userId>` → option IDs), not as counts and voter lists per option. Changing a vote is then one conditional write, and the counts, worked out on read, always match the votes.
> - `MESSAGE_UPDATED` is sent for every vote, not collapsed to one a second: groups are small, and the whole message is sent each time.
> - A poll's body is its question, so lists, pushes and previews need nothing new. It comes alone (no attachments, note or Huddle AI) and can't be edited.
> - Closing by hand is idempotent; the job sets `closedAt` to the poll's own `closesAt`.
> - Option texts must differ, ignoring case.

- **Message kind `POLL`:** `{question, options: [{id, label}] (2 to 6), isMultipleChoice, closesAt (optional, at most 14 days)}`, in group chats only, embedded in the Mongo message.
- **Endpoints:** `POST /api/v1/chats/messages/{id}/poll-votes {optionIds}` (replaces the caller's vote), `DELETE` the same to withdraw, `POST /api/v1/chats/messages/{id}/poll/close` (its author or a group admin).
- **Counts:** kept on the message (`votes` per option, `voterIds` per option), updated with one atomic Mongo update per vote; each change sends `MESSAGE_UPDATED`, collapsed to at most one per second per poll.
- **Closing:** a job closes polls past `closesAt`; closed polls refuse votes (422, `POLL_CLOSED`).
- **Feed:** `POLL_CREATED` entries; no pushes for votes.
- **Requirement:** CHT-18 (one vote per member per poll, counts always match the votes).

## Second round summary

| Phase | Scope | Services | New tables | Depends on |
|---|---|---|---|---|
| 8 | Error codes, verification link, user listing, push and error docs | common, user, chat, every README | none | none |
| 9 | Access and quota status | destination | none | 8 (codes) |
| 10 | Live plan changes, titles in feed entries | amqp, destination, chat | none | none |
| 11 | Proposal list and status in chat | destination, chat | none | 10 (new types) |
| 12 | Contacts, private chats between group members | chat | none | none |
| 13 | Chat polls (if decided) | chat | none (Mongo fields) | none |

## After the second round

- **The bell (CHT-19):** the activity feed has a per-user "seen up to" marker (`activity_reads` in MongoDB) and `GET /api/v1/chats/activity/unread-count`, `PUT /api/v1/chats/activity/seen`. The count leaves out the user's own doings and stops at 99 with `hasMore`; the marker only moves forward and is sent to the user's other devices as `ACTIVITY_SEEN`.
- **Sharing an itinerary (DST-20, FR-42):** a public, read-only link per itinerary (`POST`/`GET`/`DELETE /itineraries/{id}/share`), read without a token at `GET /api/v1/destinations/shared-itineraries/{token}`. It shows the itinerary as it is now, without people, notes, budget, votes or comments, and opens nothing once revoked or its plan is deleted. Chosen: one live link per itinerary, no expiry (revoke instead), a random token stored as it is so the travellers can copy it again.
- **Notification settings (USR-13, NTF-6, FR-43):** api-user's `GET`/`PUT /api/v1/users/me/notification-settings`, by `NotificationType` (the push `data.type` names) and channel. api-user skips emails turned off; `notification` keeps a copy of the push kinds each user turned off (from `UserNotificationSettingsUpdatedEvent`) and leaves them out. Emails about the account, payments, invitations and support can't be turned off.
- **Still open:** the smoke flows: they need the Firebase test project's secrets, and Huddle AI, expenses, polls, sharing and notification settings have no flow.
