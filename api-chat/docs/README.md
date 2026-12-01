# api-chat

Owns conversations between users and their messages, on port **8084**. A conversation is **private**, between two users, the **group chat** of a group in `api-group`, or a **support chat**: the conversation of a support ticket between one customer and Support or Admin staff. Clients send over REST and receive in real time over STOMP on a WebSocket.

## In short

Everything people say to each other in TripHuddle: private chats between two users, each group's chat, and support chats between a customer and staff. Messages arrive live over a WebSocket, and as push notifications on phones. Support tickets live here too, with their queue, statuses and ratings.

**Stack:** Spring Boot (Web, Data JPA, Data MongoDB, WebSocket/STOMP, Security), PostgreSQL (conversations, tickets), MongoDB (messages), RabbitMQ (events and the STOMP relay), Google Cloud Storage (attachments).

## User stories

- As a traveller, I open a private chat with someone, or write in my group's chat, and see replies, typing and read receipts live.
- As a traveller, I pick whom to message from the people in my groups, and strangers can't start a chat with me.
- As a traveller, I ask my group a quick question ("Day 4: Sintra or Cascais?") as a poll, vote, change my mind, and see the results live.
- As a traveller, I send photos and files, edit or delete my messages, and react to others'.
- As a traveller, I mute a chat, block a person, or report a message.
- As a group admin, I delete anyone's message in my group's chat.
- As a customer, I open a support ticket with a category and a first message, follow it in its chat, and rate the help.
- As a support agent, I work a queue sorted by urgency, claim tickets, write internal notes the customer never sees, and resolve or close them.
- As a moderator, I review reported messages and remove the bad ones.
- As a traveller, I'm told live when my group's itinerary is ready.
- As a traveller, I see a trip change live when a fellow traveller edits it or a day is rewritten.
- As a traveller, I see which fellow travellers are viewing the trip with me.
- As a traveller, my phone tells me of new comments on my group's trip, unless I muted the group's chat.
- As a traveller, I ask Huddle AI in my group's chat and the whole group sees its answer, and any change to the trip it proposes.
- As a traveller, I see my trip's expenses change live, and my phone tells me of a new one unless I muted the group's chat.
- As a traveller, I follow what happened in my groups and trips in one feed: itineraries written, days rewritten, votes, comments, people joining.
- As a traveller, I see on the bell how many things happened since I last looked, on any of my devices.

## Main flows

- **Sending a message:**

```mermaid
sequenceDiagram
    actor A as Sender
    participant CH as api-chat
    participant R as RabbitMQ STOMP relay
    actor B as Other participants
    participant N as notification
    A->>CH: POST message (clientMessageId)
    CH->>CH: check access, blocks; save
    CH->>R: MESSAGE_CREATED to each participant's topic
    R->>B: live event on every open socket
    CH-->>N: push to those not muted
```

- **A support ticket's life:** see [Support tickets](#support-tickets).

## Requirements

- **CHT-1** There is one private chat per pair of users and one chat per group, kept in step with api-group's events.
- **CHT-2** A message has up to 4,000 characters and 10 attachments. Sending again with the same `clientMessageId` returns the first message.
- **CHT-3** Blocks stop private chats both ways. Disabled or deleted users can't send. A disabled or deleted group's chat is read-only.
- **CHT-4** Members who leave keep the history up to their leaving. Rejoining brings it back.
- **CHT-5** Reports are one per reader while open. Staff review them and may remove the message.
- **CHT-6** A customer has at most 3 ongoing tickets. Tickets follow their status rules, close 7 days after being resolved, and can be rated 1 to 5.
- **CHT-7** Internal notes never reach the customer.
- **CHT-8** Real-time events reach every instance through RabbitMQ's STOMP relay. Message history, conversations, tickets and reports use cursor pagination.
- **CHT-9** A change to a trip reaches the user topics of its travellers only. The copy of trip plans keeps the latest change, and a deleted plan stays deleted.
- **CHT-10** Presence on a trip reaches only the plan's other travellers (the active members of its group's chat), never across a block. It is not stored, at most one heartbeat per user and trip is passed on every 10 seconds, and it expires 45 seconds after the last.
- **CHT-11** A new comment on a group's trip is pushed to its travellers in the group's chat, except the author, anyone who muted the chat or blocks the author, and inactive users. A user's own trip pushes nothing.
- **CHT-12** Huddle AI is asked in group chats only, one question at a time per chat, at most 20 times a day per user. Its placeholder answers at once; the answer fills it in once, and one not given in 5 minutes fails. It sees only the chat's latest 30 messages, none deleted or from someone the asker blocks or is blocked by. Nobody edits its messages; group admins delete them.
- **CHT-13** The activity feed holds what happened in a user's groups and trips, for the users who could see it then, and each user reads only their own. A redelivered event adds nothing, a voter's votes on a trip within the same 10 minutes are one entry, entries are kept 90 days, and a deleted user's doings leave every feed.
- **CHT-14** A change to a trip's expenses reaches its travellers' topics only, a new expense on a group's trip is pushed with the same exclusions as a trip comment, and new expenses and settlements enter the activity feed.
- **CHT-15** Plan changes, deletions and itineraries asked for enter the activity feed, a trip's plan changes within the same 10 minutes as one entry naming the latest to change it, and trip entries carry the titles of the plan and of the item, destination or proposal they concern.
- **CHT-16** Huddle AI's message shows its proposal's status: `PROPOSED`, then the first outcome api-destination publishes (applied, rejected, stale or expired), which nothing changes after. Each user can read how many questions they have left today.
- **CHT-17** A user's contacts are those who share an active group chat with them, without blocks either way or inactive users, and only contacts may start a new private chat with each other; Admin and Support may start one with anyone, and a chat already started still opens.
- **CHT-18** Group members send polls of 2 to 6 options in their group's chat. Each member has one vote, which they change or take back until the poll closes, by hand (its author or a group admin) or at its time; after that, votes are refused. The counts are always those of the votes, whoever votes at the same moment.
- **CHT-19** Each user's bell counts the feed entries others did after the user's own "seen up to" marker, up to 99 and whether there are more. The marker only moves forward, and marking it on one device updates the others.

---

## Technical reference

The sections below describe how it works.

## Data

Conversations, participants, support tickets and their history, blocks and reports are in PostgreSQL (`jobbie_giggle_chat`). Messages are in MongoDB (`jobbie_giggle_chat`, collection `chat_messages`), and so is the activity feed (collection `activities`). Users and groups live in their own services; this service keeps their IDs, learned from events.

```mermaid
erDiagram
    CONVERSATION ||--o{ CONVERSATION_PARTICIPANT : has
    CONVERSATION ||--o{ CHAT_MESSAGE : "has (Mongo)"
    CONVERSATION ||--o| SUPPORT_TICKET : "has (SUPPORT only)"
    SUPPORT_TICKET ||--o{ SUPPORT_TICKET_EVENT : has
    CONVERSATION {
        uuid id PK
        enum type "PRIVATE, GROUP or SUPPORT"
        uuid groupId "unique, GROUP only"
        string privateKey "unique, PRIVATE only"
        string name
        timestamp readOnlyAt
        string lastMessageId
        string lastMessagePreview
    }
    CONVERSATION_PARTICIPANT {
        uuid id PK
        uuid conversation_id FK
        uuid userId
        enum role "ADMIN, MEMBER or STAFF"
        timestamp joinedAt
        timestamp leftAt
        timestamp lastActivityAt
        string lastReadMessageId
        int unreadCount
        boolean isMuted
        timestamp mutedUntil
    }
    CHAT_MESSAGE {
        ObjectId id PK
        uuid conversationId
        uuid senderId
        string clientMessageId
        enum kind "USER, SYSTEM, INTERNAL_NOTE, ASSISTANT or POLL"
        string body
        object systemEvent "SYSTEM only"
        object assistant "ASSISTANT only"
        object poll "POLL only"
        ObjectId replyToMessageId
        list attachments
        list reactions
        timestamp editedAt
    }
    SUPPORT_TICKET {
        uuid id PK
        uuid conversation_id FK "unique"
        long number "unique, from support_ticket_number_seq"
        uuid requesterId
        uuid openedByUserId
        uuid assigneeId
        string subject
        enum category
        enum priority "LOW, NORMAL, HIGH, URGENT"
        enum status "OPEN, IN_PROGRESS, WAITING_ON_CUSTOMER, RESOLVED, CLOSED"
        uuid groupId
        uuid linkedConversationId
        string messageId
        uuid messageReportId
        timestamp firstResponseAt
        timestamp resolvedAt
        timestamp closedAt
        uuid closedByUserId
        int rating "1 to 5"
        string ratingComment
        timestamp ratedAt
    }
    SUPPORT_TICKET_EVENT {
        uuid ticket_id FK
        enum type
        uuid actorId
        uuid targetUserId
        string fromValue
        string toValue
    }
    CHAT_USER { uuid userId "unique" }
    CHAT_TRIP_PLAN {
        uuid planId "unique"
        string ownerType "USER, GROUP"
        uuid ownerId
        uuid groupId
        timestamp changedAt
    }
    USER_BLOCK { uuid blockerId uuid blockedId }
    MESSAGE_REPORT {
        string messageId
        uuid reporterId
        string reason
        enum status "OPEN, DISMISSED, ACTION_TAKEN"
    }
```

Every record also has `createdAt`, `updatedAt`, `disabledAt` and `deletedAt`.

Flyway's [V1](../src/main/resources/db/migration/V1__create_chat_schema.sql) creates the tables, the sequence `support_ticket_number_seq` that ticket numbers are drawn from, and the partial index below; `ddl-auto: validate` then checks the tables at startup. [V2](../src/main/resources/db/migration/V2__create_chat_trip_plans.sql) adds `chat_trip_plans`.

**Trip plans:** a copy of api-destination's plans, from its events, so presence knows who shares a plan. An event with a `changedAt` no later than the copy's is ignored, and a deleted plan stays deleted. A deletion heard before the plan itself leaves a row with no owner, which only stops the late creation.

## Constraints

A user has at most one open report of a message; the service checks before saving, and this partial index stops two requests at once. JPA can't declare a partial index, so `MessageReport` only says so in a comment. A database whose tables existed before the migrations is baselined at `V1`, so it skips it, and `ddl-auto: validate` doesn't check unique constraints, so run these by hand on it. Creating one fails if duplicates already exist, so run the check query first and settle any rows it returns.

```sql
-- Check: should return no rows.
SELECT message_id, reporter_id FROM message_reports WHERE status = 'OPEN'
GROUP BY message_id, reporter_id HAVING count(*) > 1;

CREATE UNIQUE INDEX IF NOT EXISTS uk_message_report_open
    ON message_reports (message_id, reporter_id) WHERE status = 'OPEN';
```

## Rules

- **Private chats**: a user opens a new one only with a contact, someone who shares an active group chat with them (`422` `NO_SHARED_GROUP` otherwise; Admin and Support with anyone), and never while either blocks the other. There is one per pair: opening it again returns the same conversation, even after they stop sharing a group.
- **Group chats**: one per group, created and kept in step from `api-group`'s events. Group Admins are chat Admins and may delete anyone's message.
- **Leaving a group**: the member keeps reading the history up to the moment they left, but cannot send, react or type, and receives no more events. Rejoining brings back the whole history.
- **Disabled or deleted group**: its chat becomes read-only for everyone.
- **Messages**: up to 4,000 characters and 10 attachments, and at least one of the two. The sender can edit the text at any time. Deleting hides the content but keeps it for moderation.
- **Retries**: the client sends a `clientMessageId` with each message; sending again with the same one returns the first message instead of posting twice.
- **Blocks** apply to private chats: neither side can send or open the chat. In group chats a blocked user's messages are still shown, but they trigger no push to the blocker.
- **Disabled or deleted users** cannot send, and nobody can open a new private chat with them.
- **Who may start a private chat:** a new one only with someone who shares an active group chat with the caller (both active members, the chat neither deleted nor read-only), otherwise `422` `NO_SHARED_GROUP`. Admin and Support may start one with anyone. A chat that already exists still opens after the pair stop sharing a group. There is no search of all users: `GET /api/v1/chats/contacts` lists the caller's contacts, and the app names them through api-user's batch read and filters by name itself.
- **Mute** stops push notifications for a conversation, indefinitely or until `mutedUntil`.
- **Reports**: anyone who can read a message may report it, once while the report is open. Admin, Support and Inspector review reports and may remove the message. Messages in support chats and system messages cannot be reported.
- **Message kinds**: `USER` messages are written by participants. `SYSTEM` messages record changes to a support ticket; they carry a `systemEvent` for clients to render in their own language, and nobody can edit, delete or react to them. `INTERNAL_NOTE` messages are written by staff in a support chat and never reach the customer: not in the history, events, pushes, unread counts or the conversation's last message.

## Support tickets

A support ticket is a `SUPPORT` conversation with a ticket attached. The customer is a `MEMBER` participant and the staff helping them are `STAFF` participants. "Staff" means the Support and Admin roles, read from the token.

```mermaid
stateDiagram-v2
    [*] --> OPEN: customer opens
    [*] --> IN_PROGRESS: staff open towards a user
    OPEN --> IN_PROGRESS: claimed
    IN_PROGRESS --> OPEN: assignee releases or leaves
    WAITING_ON_CUSTOMER --> OPEN: assignee releases or leaves
    IN_PROGRESS --> WAITING_ON_CUSTOMER
    WAITING_ON_CUSTOMER --> IN_PROGRESS: staff, or the customer replies
    IN_PROGRESS --> RESOLVED
    WAITING_ON_CUSTOMER --> RESOLVED
    RESOLVED --> IN_PROGRESS: reopened, or the customer replies
    OPEN --> CLOSED
    IN_PROGRESS --> CLOSED
    WAITING_ON_CUSTOMER --> CLOSED
    RESOLVED --> CLOSED: staff, the customer, or after 7 days
    CLOSED --> IN_PROGRESS: staff reopen
```

- **Opening**: a customer opens a ticket with a subject, a category and a first message. They can have at most 3 tickets (`app.chat.support.max-ongoing-tickets-per-customer`) that are `OPEN`, `IN_PROGRESS` or `WAITING_ON_CUSTOMER`. Disabled or deleted users cannot open tickets or reply. Staff can open a ticket towards another user (`userId`); it starts `IN_PROGRESS`, assigned to them, and does not count towards the user's limit. Retrying with the same `clientMessageId` returns the ticket already opened.
- **Categories**: `ACCOUNT`, `GROUP`, `PAYMENT`, `SAFETY`, `BUG` and `OTHER`. The OpenAPI lists the same values, since the fields are typed as the enum; clients should take the list from there.
- **Links**: a ticket may point at a group, a conversation, a message and a message report. A customer can only point at what they took part in, can see, or reported themselves.
- **Priority**: `SAFETY` tickets start `HIGH`, all others `NORMAL`. Only staff see and change the priority.
- **Assignment**: staff claim an unassigned ticket from the queue, which makes them its assignee, adds them to the chat and moves an `OPEN` ticket to `IN_PROGRESS`. Other staff join to help. The assignee, or any Admin, can release the ticket; the assignee leaving releases it too. Either puts an `IN_PROGRESS` or `WAITING_ON_CUSTOMER` ticket back to `OPEN`. Nobody can claim or join their own ticket.
- **Status**: staff follow the diagram. `IN_PROGRESS` and `WAITING_ON_CUSTOMER` need an assignee. The customer can only close their ticket, or reopen it while `RESOLVED`. Reopening goes to `IN_PROGRESS` if the ticket is assigned, otherwise to `OPEN`. A customer's reply moves a `WAITING_ON_CUSTOMER` or `RESOLVED` ticket back the same way.
- **Closed** tickets are read-only for everyone until staff reopen them.
- **Auto-close**: a ticket left `RESOLVED` for `app.chat.support.auto-close-after-days` (7) closes on its own, with no actor. A job checks every 10 minutes. Instances running it at the same time skip the tickets another one has locked, so each ticket is closed once.
- **Rating**: once a ticket is `RESOLVED` or `CLOSED`, its customer can rate the support from 1 to 5, with an optional comment. Rating again replaces the earlier rating. The rating is kept in the ticket's events but not posted to the chat.
- **Reading**: any Support or Admin user can read every support chat in full, internal notes included, without joining. To write, react or type they must join, and they need to still hold the role.
- **Moderation**: staff cannot delete the customer's messages. Customers cannot mute a support chat; staff can.
- **History**: every change is kept in the ticket's events. All changes except priority are also posted as system messages, and participants get `CONVERSATION_UPDATED`. Staff subscribed to the support queue topic get `TICKET_UPDATED` with the whole ticket.
- **Emails**: the service publishes `SupportTicketCreatedEvent`, `SupportTicketStatusChangedEvent` and `SupportTicketRepliedEvent`. `api-user`, which knows the customer's email address, turns them into emails. `SupportTicketRepliedEvent` is only published for the first staff message after the customer last wrote, so a burst of replies sends one email.
- **Response time**: `firstResponseAt` is set by the first message a staff participant writes to the customer, on tickets the customer opened.

## Endpoints

All need a Firebase token. "Participants" includes those who left, for reading their part of the history.

| Method and path | Who may call it |
|---|---|
| `GET /api/v1/chats/conversations?cursor=&limit=&type=` | any signed-in user (their own) |
| `POST /api/v1/chats/conversations/private` `{userId}` | any signed-in user, for a new chat only with someone from one of their groups; Admin and Support with anyone |
| `GET /api/v1/chats/contacts?cursor=&limit=` | any signed-in user: `[{userId, groupIds}]`, everyone sharing an active group chat with them, without blocks either way or disabled and deleted users, by user ID |
| `GET /api/v1/chats/conversations/{id}` | participants |
| `GET /api/v1/chats/assistant/allowance` | any signed-in user, for themselves (see Huddle AI) |
| `GET /api/v1/chats/activity/unread-count`, `PUT /api/v1/chats/activity/seen {upTo}` | any signed-in user, for themselves: the bell's count, and marking the feed seen |
| `PUT /api/v1/chats/conversations/{id}/mute` `{isMuted, mutedUntil}` | participants, except customers of a support chat |
| `POST /api/v1/chats/conversations/{id}/read` `{messageId}` | participants |
| `GET /api/v1/chats/conversations/{id}/messages?before=&after=&limit=` | participants; Support and Admin for support chats |
| `POST /api/v1/chats/conversations/{id}/messages` `{…, isInternalNote}` | active participants; notes by staff of a support chat |
| `POST /api/v1/chats/conversations/{id}/attachments/upload-url` | active participants |
| `GET /api/v1/chats/messages/{id}` | participants who can see it; Support and Admin in support chats |
| `PATCH /api/v1/chats/messages/{id}` `{body}` | the sender, while active |
| `DELETE /api/v1/chats/messages/{id}` | the sender while active, Admins of the group |
| `PUT`, `DELETE /api/v1/chats/messages/{id}/reactions/{emoji}` | active participants |
| `POST /api/v1/chats/messages/{id}/poll-votes {optionIds}`, `DELETE /api/v1/chats/messages/{id}/poll-votes` | the chat's active members: vote, replacing an earlier vote, or take it back |
| `POST /api/v1/chats/messages/{id}/poll/close` | the poll's author, or an admin of the group |
| `POST /api/v1/chats/messages/{id}/reports` `{reason}` | participants who can see it |
| `GET /api/v1/chats/reports?status=&cursor=&limit=`, `/reports/{id}`, `/reports/{id}/context` | Admin, Support, Inspector |
| `PATCH /api/v1/chats/reports/{id}` `{status, resolutionNote, isMessageRemoved}` | Admin, Support, Inspector |
| `POST /api/v1/chats/blocks` `{userId}`, `GET`, `DELETE /blocks/{userId}` | any signed-in user (their own) |
| `POST /api/v1/chats/support-tickets` `{subject, category, clientMessageId, body, groupId, conversationId, messageId, messageReportId}` | any signed-in user; with `userId`, Support and Admin |
| `GET /api/v1/chats/support-tickets/mine?status=&cursor=&limit=` | any signed-in user (their own) |
| `GET /api/v1/chats/support-tickets?status=&category=&priority=&assigneeId=&isUnassigned=&cursor=&limit=` | Support, Admin |
| `GET /api/v1/chats/support-tickets/{id}` | its customer, Support, Admin |
| `PATCH /api/v1/chats/support-tickets/{id}` `{priority, category}` | Support, Admin |
| `PATCH /api/v1/chats/support-tickets/{id}/status` `{status}` | its customer (close, reopen), Support, Admin |
| `POST /api/v1/chats/support-tickets/{id}/claim`, `/join`, `/leave` | Support, Admin |
| `POST /api/v1/chats/support-tickets/{id}/release` | its assignee, Admin |
| `PUT /api/v1/chats/support-tickets/{id}/rating` `{rating, comment}` | its customer |
| `GET /api/v1/chats/support-tickets/{id}/events` | Support, Admin |

Conversations and messages use **cursor pagination** (`CursorPaginated` from `common`), because new messages arrive at the head of the list while it is read and would shift page numbers. Pass `nextCursor` back as `cursor` (conversations) or `before` (messages). `after=<messageId>` returns what is newer than a message, oldest first, for catching up after a reconnect. A customer's support tickets (newest first), the staff ticket queue (most urgent first, then oldest first) and message reports (oldest first) use cursors too: tickets and reports leave the queue while staff work through it, which would make page numbers skip items. Blocks use the usual `page` and `pageSize`.

## Real time

```mermaid
sequenceDiagram
    participant C as Client
    participant GW as api-gateway
    participant CH as api-chat (any instance)
    participant R as RabbitMQ STOMP
    C->>GW: WebSocket /ws/chats
    GW->>CH: forward (no token check on the handshake)
    C->>CH: CONNECT, Authorization: Bearer <token>
    CH->>CH: verify token, bind the user to the session
    C->>CH: SUBSCRIBE /topic/user.<own userId>
    CH->>R: relay the subscription
    Note over C,R: later, someone sends a message over REST to any instance
    CH->>R: SEND /topic/user.<recipient> for each active participant
    R-->>C: MESSAGE ChatEvent
```

- **One topic per user.** Each event is sent to the topic of every active participant, never to a shared conversation topic. So someone removed from a group stops receiving at once, without unsubscribing.
- **Support queue topic.** The one shared topic is `/topic/support.queue`, for Support and Admin sessions only. Every new ticket and every change to a ticket is sent there as `TICKET_UPDATED`, so staff see the queue move live. The role is checked when subscribing, from the token used to CONNECT.
- A session may only subscribe to its own user topic (and staff to the support queue topic) and only `SEND` to `/app/**`. A frame that breaks these rules gets an ERROR frame. An expired token must reconnect.
- Every event is a `ChatEvent {type, conversationId, payload, occurredAt}`:

| `type` | `payload` |
|---|---|
| `MESSAGE_CREATED`, `MESSAGE_UPDATED`, `MESSAGE_DELETED`, `REACTIONS_UPDATED` | `MessageResponse` |
| `READ_RECEIPT` | `{userId, messageId, readAt}` |
| `TYPING` | `{userId, isTyping}` |
| `CONVERSATION_UPDATED` | none: refetch the conversation |
| `TICKET_UPDATED` | `SupportTicketResponse` as staff see it; only on `/topic/support.queue` |
| `ITINERARY_FINISHED` | `ItineraryFinishedEvent` from api-destination, with no conversation; on each traveller's user topic |
| `TRIP_UPDATED` | `TripActivityEvent` from api-destination, with no conversation; on each traveller's user topic. Refetch or patch that plan or itinerary; drop an event whose `params.version` isn't above the copy held, and a repeated `eventId` |
| `PRESENCE` | `{userId, context, isViewing, expiresAt}`; a fellow traveller is viewing a trip, or stopped |
| `EXPENSES_UPDATED` | `ExpenseChangedEvent` from api-expense, with no conversation; on each traveller's user topic. Refetch that trip's expenses and balances |
| `ACTIVITY_CREATED` | `ActivityResponse`: an entry of the user's activity feed, new, or a collapsed vote updated (replace it by `id`) |
| `ACTIVITY_SEEN` | `ActivityUnreadResponse` `{count, hasMore, seenUpTo}`: the user marked their feed seen on one of their devices; set the bell |

Messages carry `assistant {requestId, status, planId, requestedBy, proposalId, proposalSummary, proposalStatus, reason}` when their `kind` is `ASSISTANT` (see Huddle AI), and null otherwise. `POLL` messages carry `poll {question, options: [{id, label, voteCount, voterIds}], isMultipleChoice, voterCount, closesAt, closedAt, isClosed}` (see Polls), and null otherwise.

- **Typing**: `SEND /app/conversations/{id}/typing` with `{"isTyping": true}`. It is relayed to the other active participants and not stored.
- **Presence**: `SEND /app/presence` with `{"context": "trip-plan:<planId>", "isViewing": true}` on opening a trip and every 20 seconds while it is open, and `"isViewing": false` on leaving.
  - Only a group's plan has others to tell: the caller must be an active member of the group's chat, and the event goes to the other active members, except anyone the caller blocks or is blocked by. Anything else is dropped without an ERROR frame.
  - One heartbeat per user and trip is passed on every 10 seconds; leaving always goes through. The throttle is per instance, which only lets a little more noise through.
  - Clients stop showing a viewer at `expiresAt` (45 seconds on) unless a newer heartbeat comes. Nothing is stored, so a newcomer sees others within one heartbeat.
- With `app.chat.broker.relay-enabled=false` an in-memory broker is used instead of RabbitMQ. Events then only reach clients connected to the same instance, so turn it off only for a single instance.

## Activity feed

`GET /api/v1/chats/activity?groupId=&planId=&cursor=&limit=` gives the caller's own entries, newest first by when they happened, optionally only one group's or one plan's. Entries are documents in the MongoDB collection `activities`.

| `type` | From | `params` |
|---|---|---|
| `ITINERARY_READY`, `ITINERARY_FAILED` | `ItineraryFinishedEvent`, for its travellers | `planTitle`, and `dayCount` when ready |
| `PLAN_UPDATED`, `PLAN_DELETED`, `ITINERARY_STARTED`, `DAY_REWRITTEN`, `PROPOSAL_APPLIED`, `COMMENT_CREATED`, `VOTE_CHANGED` | `TripActivityEvent`, for its travellers | the event's, without a comment's text: `planTitle` and `itemTitle` where it names an item, destination or proposal (see api-destination's docs) |
| `TRIP_CREATED` | `TripPlanChangedEvent` with `isCreated`, for the plan's travellers then | `title`, `startDate`, `endDate` |
| `EXPENSE_ADDED`, `SETTLEMENT_RECORDED` | `ExpenseChangedEvent`, for the trip's travellers | `title` (expenses), `amountMinor`, `currency` |
| `MEMBER_JOINED` | `GroupMembershipCreatedEvent`, for the group chat's active members, the newcomer included | none |
| `POLL_CREATED` | a poll sent in a group's chat, for the chat's active members | `question`, `conversationId`, `messageId` |

- **No text is stored:** clients write it in their own language from `type` and `params`, and name people from `actorUserId` through api-user's batch read.
- **Once per event:** each entry keeps the ID of its event under a unique index, so a redelivered event adds nothing.
- **Collapsing:** a voter's votes on one trip, and a trip's plan changes by anyone, within the same 10-minute window (fixed windows from the hour) share one entry, with the latest `params`, the latest `actorUserId` and a `count`.
- **Live:** each new entry, and each collapsed one again with the same ID, is sent as `ACTIVITY_CREATED` to its audience.
- **The bell:** `GET /api/v1/chats/activity/unread-count` gives `{count, hasMore, seenUpTo}`: the entries after the user's marker that someone else did (their own doings never count), at most 99, `hasMore` past that. `PUT /api/v1/chats/activity/seen {upTo}` moves the marker to the newest entry they saw (now when absent; a future time counts as now), never back, and sends `ACTIVITY_SEEN` with the new count to their other devices. Markers live in `activity_reads`, one per user; a deleted user's goes with them. A collapsed entry updated after the marker counts again.
- **Retention:** a TTL index removes entries 90 days after they happened.
- **Privacy:** a deleted user's doings are removed from every feed, and they are taken out of every audience. Someone who leaves a group keeps what they saw and gets nothing new, as with chat history.

## Huddle AI

A participant asks Huddle AI by sending a message with `assistant: {planId, languageCode}`; the client adds it when the text mentions `@Huddle AI`, and the server doesn't read the text for it. `planId` is the plan to talk about, or null for the group's next trip; `languageCode` defaults to `en`.

- **Who and when:** group chats only, a message with text, and not while Huddle AI is still answering in that chat (422). Each user may ask 20 times a UTC day (`app.chat.assistant.max-requests-per-user-per-day`, 429 beyond).
- **The placeholder:** the user's message is sent as usual, then an `ASSISTANT` message with no sender, replying to it, with `assistant {requestId, status: PENDING, planId, requestedBy}`. Both reach the chat as `MESSAGE_CREATED`.
- **The question:** `AssistantRequestedEvent` goes to api-destination with the prompt and the chat's latest 30 participants' messages before it (`context-messages`), oldest first, each cut to 1,000 characters, leaving out deleted ones and those of anyone the asker blocks or is blocked by.
- **The answer:** `AssistantRepliedEvent` fills the placeholder with a conditional update on its request and `PENDING`, so a repeated or late answer changes nothing. `READY` sets the text and any `proposalId` and `proposalSummary` (the proposal itself is api-destination's), counts as the chat's latest message, and pushes to the participants who haven't muted the chat. `UNAVAILABLE` gives a `reason`: `NOT_A_MEMBER`, `NO_LICENSE` or `BUDGET`. `FAILED` has no text. Each sends `MESSAGE_UPDATED`.
- **The proposal's outcome:** an answer with a proposal sets `proposalStatus` `PROPOSED`. When api-destination publishes `PROPOSAL_APPLIED`, `PROPOSAL_REJECTED`, `PROPOSAL_STALE` or `PROPOSAL_EXPIRED`, the message carrying that proposal (found by `assistant.proposalId`, indexed) takes `APPLIED`, `REJECTED`, `STALE` or `EXPIRED` and is sent again as `MESSAGE_UPDATED`. Only a `PROPOSED` status changes, so a repeated or later event changes nothing. Without a proposal it stays null.
- **The allowance:** `GET /api/v1/chats/assistant/allowance` gives the caller `{limit, used, resetsAt}`: the questions allowed a UTC day, those asked today, and the next midnight UTC.
- **The timeout:** `AssistantTimeoutJob` (every `timeout-interval-ms`, 60 seconds) marks `FAILED`, reason `TIMEOUT`, the placeholders older than 5 minutes (`pending-timeout-minutes`), so the group can ask again.
- **Its messages:** nobody edits them; group admins delete them, and they can be reacted to and reported like others.

## Polls

A member sends a poll in a group's chat with `poll: {question, options, isMultipleChoice, closesAt}` instead of a body. It becomes a `POLL` message whose body is the question, so lists, pushes and previews show it like any message.

- **Shape:** a question of up to 300 characters; 2 to 6 options of up to 100 characters each, different ignoring case, numbered `"1"` to `"6"` in the order given; one choice, or several with `isMultipleChoice`; an optional `closesAt`, in the future and at most 14 days ahead. A poll comes alone: no attachments, internal note or Huddle AI. Group chats only (`422` `POLL_GROUP_CHATS_ONLY`).
- **Votes:** each member has one vote, kept on the message as their chosen option IDs, so changing it is a single conditional write that also checks the poll is still open. Counts and voter lists are worked out from those votes, so they always match, and two members voting at once never overwrite each other. Voting again replaces the vote; taking it back removes it. Unknown options, or several in a one-choice poll, are refused (`422`).
- **Closing:** its author or a group admin closes it by hand; `PollCloseJob` (every `close-interval-ms`, a minute) closes those past `closesAt`, with `closedAt` set to that time. Votes after either are refused with `422` `POLL_CLOSED`, whether or not the job has run. Votes are kept when a poll closes.
- **Live:** each vote, withdrawal and closing sends the whole message again as `MESSAGE_UPDATED` to the chat. Votes send no push.
- **Otherwise a message:** it can be reacted to, reported and deleted like others, but not edited. A new poll enters the activity feed as `POLL_CREATED`.

## Attachments

```mermaid
sequenceDiagram
    participant C as Client
    participant CH as api-chat
    participant GCS as Cloud Storage
    C->>CH: POST .../attachments/upload-url {fileName, contentType, sizeBytes}
    CH-->>C: uploadUrl, requiredHeaders, objectPath
    C->>GCS: PUT uploadUrl with requiredHeaders
    C->>CH: POST .../messages {attachments: [{objectPath, fileName}]}
    CH->>GCS: check the object exists, is the sender's and at most 20 MB
    CH-->>C: message with short-lived downloadUrls
```

- Any file type is accepted, up to 20 MB. The signed upload URL carries `x-goog-content-length-range`, so GCS refuses a larger body.
- Objects are stored at `chats/<conversationId>/<uploaderId>/<uuid>`. A message can only attach its sender's uploads for that conversation.
- Attachments are off when `app.chat.attachments.bucket` is empty: upload URLs are then refused with 422.
- Signing URLs needs a service account: a key file in `GOOGLE_APPLICATION_CREDENTIALS` locally, or `iam.serviceAccounts.signBlob` for the runtime service account on GCP.

## Push notifications

Every push's `data` (its `type` and IDs) is listed in the root README, under [Client contracts](../../README.md#client-contracts).

For each new message, the service publishes a `SendPushRequest` to the notification service. Its `data` has `type` `CHAT_MESSAGE` with `conversationId`, `messageId` and `senderId`. Its recipients are the active participants except the sender, anyone who muted the conversation, anyone who blocks the sender, and disabled or deleted users.

**New expenses** (`ExpenseChangedEvent` of type `EXPENSE_CREATED`) are pushed the same way as comments, below, with the title "New expense" and the body "Dinner: 84.50 EUR".

**Comments on trips:** for a `TripActivityEvent` of type `COMMENT_CREATED` on a group's trip, the push goes to the travellers who are active in the group's chat, with the same exclusions: the author, anyone who muted the group's chat, anyone who blocks the author, and inactive users. Its title is the plan's title, its body the comment's first 140 characters, and its `data` has `type` `TRIP_COMMENT` with `planId`, `itineraryId`, `itemId` and `commentId`. api-destination leaves this push to this service so the group chat's mute silences its trip too.

## Errors

Every error has the body and general codes described in [common](../../common/docs/README.md#error-responses). This service's own codes:

| `code` | Status | When |
|---|---|---|
| `ASSISTANT_GROUP_CHATS_ONLY` | 422 | asking Huddle AI outside a group chat |
| `ASSISTANT_BUSY` | 422 | asking Huddle AI while it is still answering in that chat |
| `ASSISTANT_DAILY_LIMIT` | 429 | asking Huddle AI more than `app.chat.assistant.max-requests-per-user-per-day` times today |
| `CONVERSATION_READ_ONLY` | 422 | sending to a conversation that no longer takes messages |
| `USER_UNAVAILABLE` | 422 | messaging a user who was disabled or deleted |
| `POLL_GROUP_CHATS_ONLY` | 422 | sending a poll outside a group chat |
| `POLL_CLOSED` | 422 | voting in, or taking back a vote from, a poll that was closed or passed its closing time |
| `NO_SHARED_GROUP` | 422 | starting a new private chat with someone who shares no active group chat with the caller |

A block between the two is refused with 403 `ACCESS_DENIED`.

## Messages

| Direction | Message | Effect |
|---|---|---|
| consumes | `UserRegisteredEvent` | the user becomes known |
| consumes | `UserDisabledEvent`, `UserDeletedEvent` | the user can no longer chat |
| consumes | `GroupCreatedEvent`, `GroupUpdatedEvent` | creates or renames the group chat |
| consumes | `GroupDisabledEvent`, `GroupDeletedEvent` | the group chat becomes read-only |
| consumes | `GroupMembershipCreatedEvent` | adds the member, or brings them back |
| consumes | `GroupMembershipUpdatedEvent` | follows their role |
| consumes | `GroupMembershipDisabledEvent`, `GroupMembershipDeletedEvent` | the member leaves the chat |
| consumes | `ItineraryFinishedEvent` | on `destination.itinerary.finished.chat.queue`; sends `ITINERARY_FINISHED` to the travellers' sockets |
| consumes | `TripPlanChangedEvent`, `TripPlanDeletedEvent` | on `destination.trip-plan.changed.chat.queue` and `destination.trip-plan.deleted.chat.queue`; keeps the copy of trip plans |
| consumes | `TripActivityEvent` | on `destination.trip.activity.chat.queue`; sends `TRIP_UPDATED` to the travellers' sockets, pushes new comments on a group's trip, records feed entries, and shows a proposal's outcome on Huddle AI's message |
| consumes | `AssistantRepliedEvent` | on `destination.assistant.replied.queue`; fills in Huddle AI's message |
| consumes | `ExpenseChangedEvent` | on `expense.changed.chat.queue`; sends `EXPENSES_UPDATED` to the travellers' sockets, pushes new expenses on a group's trip, and records feed entries |
| publishes | `AssistantRequestedEvent` | `chat.assistant.requested.queue`, when someone asks Huddle AI |
| publishes | `ChatMessageSentEvent`, `ChatMessageEditedEvent`, `ChatMessageDeletedEvent` | a message is sent, edited or deleted |
| publishes | `ChatMessageReportedEvent` | a message is reported |
| publishes | `SendPushRequest` | a new message, Huddle AI's answer, or a new comment or expense on a group's trip, should reach phones |
| publishes | `SupportTicketCreatedEvent` | a support ticket is opened |
| publishes | `SupportTicketStatusChangedEvent` | a support ticket moves to another status |
| publishes | `SupportTicketRepliedEvent` | staff reply to the customer after the customer last wrote |

Group events arrive on separate queues, so a membership can arrive before its group. Each handler creates whatever is missing and is safe to run twice.

## Settings

| Property | Default | Meaning |
|---|---|---|
| `app.chat.broker.relay-enabled` | `true` (`CHAT_STOMP_RELAY_ENABLED`) | relay STOMP to RabbitMQ; `false` for one instance only |
| `app.chat.broker.relay-port` | `61613` (`RABBITMQ_STOMP_PORT`) | port of RabbitMQ's `rabbitmq_stomp` plugin |
| `app.chat.attachments.bucket` | empty (`CHAT_ATTACHMENTS_BUCKET`) | Cloud Storage bucket; empty turns attachments off |
| `app.chat.attachments.max-size-bytes` | `20971520` | largest attachment |
| `app.chat.attachments.upload-url-ttl-minutes` | `15` | life of an upload URL |
| `app.chat.attachments.download-url-ttl-minutes` | `60` | life of a download URL |
| `app.chat.support.max-ongoing-tickets-per-customer` | `3` | unresolved tickets a customer may have opened at once |
| `app.chat.support.auto-close-after-days` | `7` (`CHAT_SUPPORT_AUTO_CLOSE_AFTER_DAYS`) | how long a ticket stays `RESOLVED` before it closes on its own |
| `app.chat.support.auto-close-interval-ms` | `600000` | pause between runs of the auto-close job |
| `app.chat.assistant.max-requests-per-user-per-day` | `20` (`CHAT_ASSISTANT_MAX_REQUESTS_PER_USER_PER_DAY`) | questions one user may ask Huddle AI in a UTC day |
| `app.chat.assistant.context-messages` | `30` | the chat's latest messages Huddle AI is given |
| `app.chat.assistant.pending-timeout-minutes` | `5` | how long an answer is waited for |
| `app.chat.assistant.timeout-interval-ms` | `60000` | pause between checks for late answers |
| `app.chat.polls.close-interval-ms` | `60000` | pause between closing polls past their time |
| `app.cors.allowed-origins` | `http://localhost:3000` | browser origins allowed to open the WebSocket |
| `RABBITMQ_HOST`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD`, `RABBITMQ_VIRTUAL_HOST` | | broker connection, for AMQP and STOMP |

## Testing

`mvn test` runs the unit tests, with no Docker: the authorization policies and `ChatAccess` (who is a participant, who sees which message), attachments against a mocked Storage, the event publisher's after-commit delivery, the STOMP subscription rule for the support queue, the auto-close job's batching, message previews and the architecture rules. `mvn verify` adds the integration tests, against Postgres and MongoDB in Testcontainers, with Flyway building the schema and Hibernate validating it. RabbitMQ and the STOMP broker are replaced by recorders, so each test checks what was published and which user's topic got which event; users and groups are seeded the way api-user and api-group announce them.

- `PrivateChatIT`: one chat per pair, sending with replays, the size limits, replies, blocks, inactive users, edits, deletes, reactions, read receipts, mutes, pushes and cursor pages (CHT-1, CHT-2, CHT-3, and the pagination of CHT-8). The STOMP relay itself is left to the smoke tests.
- `PollsIT`: sending a poll and its feed entry, the limits on its shape, one vote per member changed and taken back, votes cast at once all counted, and closing by hand and at its time (CHT-18).
- `ContactsIT`: contacts from shared group chats and who is left out, paging, a new private chat needing a shared group, an old one still opening, and staff (CHT-17). The other tests' private chats come from `ChatApiSupport.privateChat`, which first gives the pair a group chat in common, written straight to the tables.
- `GroupChatIT`: chats following api-group's events in any order, read-only groups, group admins, leaving and rejoining, typing and finished itineraries (CHT-1, CHT-3, CHT-4).
- `SupportTicketIT`: the three-ticket limit, replays, links, outbound tickets, claiming, joining, leaving, releasing, the status rules, auto-close after seven days, ratings, internal notes and the queue's filters and order (CHT-6, CHT-7).
- `ModerationIT`: one open report per reader, what can't be reported, the review with its context, removal and the staff list (CHT-5).
- `TripsAndPresenceIT`: trip changes reaching travellers only, the plan copy's ordering and deletions (CHT-9); presence to the other members only, the throttle, blocks, and everything dropped (CHT-10); trip comment pushes and who they skip (CHT-11). `PresenceServiceTest` moves a clock past the 10-second throttle.
- `AssistantIT`: the placeholder and the question's context, group chats only, one question at a time and the daily limit, answers filled in once with their push, refusals, the timeout and late answers, and who may edit or delete Huddle AI's messages (CHT-12); a proposal's outcome shown once, and the allowance (CHT-16).
- `ActivityIT`: an entry from each source and for whom, redelivery, collapsed votes, paging and filters, and deleted users (CHT-13); plan changes collapsed, deletions, itineraries started and titles (CHT-15); the bell's count, its marker only moving forward, the cap at 99, and a deleted user's marker (CHT-19).
- `ExpenseEventsIT`: expense changes to travellers, the push for a new expense and who it skips, and the feed entries (CHT-14).

Each integration test empties the tables and the message and activity collections afterwards. Coverage is enforced: 85% of lines and 75% of branches, unit and integration tests together, excluding DTOs.
