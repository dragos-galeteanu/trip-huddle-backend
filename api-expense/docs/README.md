# api-expense

Owns a trip's shared expenses, on port **8089**: who paid what, how it is split, who owes whom, and the settlements that even it out. Expenses are free: no license is needed.

## In short

Travellers on a trip record what they paid for others and how to split it, in any active currency. The service works out who owes whom in each currency, suggests the payments that would settle everyone, and records them once made. A creditor can remind a debtor, once a day.

**Stack:** Spring Boot (Web, Data JPA, Security), PostgreSQL, RabbitMQ.

## User stories

- As a traveller, I record an expense I paid, split equally, by exact amounts, by shares or by percentages.
- As a traveller, I see each traveller's balance on the trip, per currency, and the payments that would settle everyone.
- As a traveller, I record that I paid someone back, or that someone paid me.
- As a traveller who is owed, I remind someone who owes me, by email and push.
- As a traveller, I see where I stand on every trip ("You are owed 84.50 EUR").
- As a group admin, I correct or delete anyone's expense on our trip.
- As a traveller who left the group, I still see what involves me and settle up.

## Main flows

```mermaid
sequenceDiagram
    actor A as Ana
    actor B as Bob
    participant E as api-expense
    participant CH as api-chat
    participant U as api-user
    A->>E: dinner, 90.00 EUR, split equally
    E-->>CH: ExpenseChangedEvent (EXPENSE_CREATED)
    CH-->>B: EXPENSES_UPDATED, a push, a feed entry
    B->>E: balances
    E-->>B: Bob owes Ana 30.00 EUR
    A->>E: remind Bob
    E-->>U: ExpenseReminderRequestedEvent
    U-->>B: "a reminder to settle up" email
    B->>E: settlement, Bob to Ana, 30.00 EUR
    E-->>CH: ExpenseChangedEvent (SETTLEMENT_RECORDED)
```

## Requirements

- **EXP-1** An expense's parts add up to its amount exactly, in minor units. Equal splits, shares and percentages give the units left one at a time to the largest remainders, ties by user ID, so the result never depends on the order travellers are given; exact amounts must add up.
- **EXP-2** Balances are worked out per currency, with no conversion: net = paid − owed + settlements paid − settlements received. Suggested transfers settle everyone.
- **EXP-3** A trip's travellers record expenses; the creator, the payer or an admin of the trip's group changes or deletes one. Someone who left the group keeps their parts, still reads and settles, and isn't added to new expenses. A deleted plan or a closed group makes expenses read-only.
- **EXP-4** Recording an expense or a settlement again with the same `clientRequestId` returns the first one.
- **EXP-5** A deleted user's notes are emptied; their amounts stay, as others' balances depend on them.
- **EXP-6** A settlement is at most what its payer owes and its payee is owed in that currency, and a trip's settlements are checked one at a time, so two can't both pay the same debt. Only the two, or a group admin, record one.

---

## Technical reference

The sections below describe how it works.

## Data

Everything is in PostgreSQL (`jobbie_giggle_expense`), created by Flyway's [V1](../src/main/resources/db/migration/V1__create_expense_schema.sql). Amounts are `bigint`s in the currency's minor units (cents for EUR, yen for JPY).

```mermaid
erDiagram
    EXPENSE ||--|{ EXPENSE_SHARE : "split into"
    EXPENSE {
        uuid planId
        uuid createdBy
        uuid paidBy
        string title
        enum category "TRANSPORT, STAY, FOOD, ACTIVITY, SHOPPING, OTHER"
        bigint amountMinor
        string currency
        date spentOn
        enum splitType "EQUAL, EXACT, SHARES, PERCENT"
        string note
        uuid clientRequestId "unique"
    }
    EXPENSE_SHARE {
        uuid userId
        bigint amountMinor
        int weight "for SHARES and PERCENT"
    }
    EXPENSE_SETTLEMENT {
        uuid planId
        uuid fromUserId
        uuid toUserId
        bigint amountMinor
        string currency
        date settledOn
        uuid recordedBy
        uuid clientRequestId "unique"
    }
    EXPENSE_REMINDER { uuid planId uuid fromUserId uuid toUserId }
```

**Copies of other services' data**, kept from their events on `.expense` queues:

| Table | From | Kept |
|---|---|---|
| `expense_trip_plans` | api-destination's `TripPlanChangedEvent`, `TripPlanDeletedEvent` | owner, group, title and dates; the latest `changedAt` wins, and a deleted plan stays deleted (a deletion heard first leaves a row with no owner). `group_closed_at` is set when the group is disabled or deleted |
| `expense_group_members` | api-group's `GroupMembership*` | active members and their role; a membership that ends is removed |
| `expense_currencies` | api-platform's `Currency*` | codes, with disabled and deleted ones marked; a deleted currency doesn't come back |

These copies only know what happens after the queues exist. At rollout, an Admin calls `POST /api/v1/destinations/trip-plans/replay` and `POST /api/v1/groups/memberships/replay`, which publish every live plan and active membership again; other consumers see nothing new. Currencies must be created again in api-platform, or inserted by hand.

## Endpoints

All under `/api/v1/expenses`, all needing a token.

| Method and path | Who may call it |
|---|---|
| `GET /plans/{planId}/expenses?cursor=&limit=` | the plan's travellers, those who left but are involved, staff; newest first |
| `POST /plans/{planId}/expenses {title, category, amountMinor, currency, spentOn, paidBy, splitType, shares: [{userId, amountMinor, weight}], note, clientRequestId}` | the plan's travellers |
| `GET /{id}` | whoever reads its plan |
| `PUT /{id}`, `DELETE /{id}` | its creator, its payer, or an admin of the plan's group |
| `GET /plans/{planId}/balances` | whoever reads the plan: `{perCurrency: [{currency, total, perUser: [{userId, paid, owed, net}], suggestedTransfers: [{fromUserId, toUserId, amountMinor}]}]}` |
| `GET /plans/{planId}/settlements` | whoever reads the plan; newest first |
| `POST /plans/{planId}/settlements {fromUserId, toUserId, amountMinor, currency, settledOn, note, clientRequestId}` | one of the two, or an admin of the plan's group (403 for anyone else) |
| `DELETE /settlements/{id}` | whoever recorded it, or an admin of the plan's group |
| `POST /plans/{planId}/reminders {userId, currency}` | someone the user owes; `202`, or `429` within 24 hours of the last reminder to them on that trip |
| `GET /me/summary` | the caller: `[{planId, planTitle, currency, net}]` for each trip and currency where they owe or are owed |

## Rules

- **Splits** (`SplitCalculator`): `EQUAL` ignores amounts and weights; `EXACT` takes each `amountMinor`, which must add up; `SHARES` takes whole-number `weight`s; `PERCENT` takes `weight`s that add up to 100. Each traveller once, at least one.
- **Who may be in an expense:** the payer and everyone with a part must travel on the plan now. When an expense is changed, those already in it stay allowed, even after leaving.
- **Currencies:** an expense is in one active currency from the copy (422 otherwise); its code is kept upper case.
- **Balances** (`BalanceCalculator`): worked out from the live expenses and settlements on each read, nothing stored. Suggested transfers come from the greedy rule: the largest debtor pays the largest creditor as much as both allow, until everyone is even.
- **Settlements:** the plan's copy is locked (`SELECT … FOR UPDATE`) before the balances are read, then the amount is checked against `min(what the payer owes, what the payee is owed)` in that currency.
- **Reminders:** the caller must be owed, and the other must owe, in the currency given, or the first one where that holds. The amount is the smaller of the two. One per creditor, debtor and trip in 24 hours.
- **Read-only trips:** a deleted plan, or a disabled or deleted group, refuses new and changed expenses and settlements (422); reading goes on.
- **Retention:** `RetentionJob` (04:15 daily) removes the expenses, shares, settlements and plan copy of groups closed longer than `app.expense.retention-days` (365).

## Errors

Every error has the body and general codes described in [common](../../common/docs/README.md#error-responses). This service's own codes:

| `code` | Status | When |
|---|---|---|
| `PLAN_READ_ONLY` | 422 | recording, changing or deleting an expense or settlement on a deleted plan or a closed group |
| `CURRENCY_NOT_ACTIVE` | 422 | an expense in a currency that is unknown, disabled or deleted |
| `NOT_A_TRAVELLER` | 422 | an expense whose payer or someone with a part doesn't travel on the trip |
| `SETTLEMENT_TOO_LARGE` | 422 | a settlement above what its payer owes or its payee is owed |
| `NOTHING_OWED` | 422 | reminding someone who doesn't owe the caller anything |
| `REMINDER_TOO_SOON` | 429 | reminding the same traveller about the same trip within 24 hours |

Split errors (amounts that don't add up, percentages that aren't 100) answer `RULE_BROKEN` with a message.

## Messages

| Direction | Message | Queue or exchange |
|---|---|---|
| publishes | `ExpenseChangedEvent` (`EXPENSE_CREATED`, `EXPENSE_UPDATED`, `EXPENSE_DELETED`, `SETTLEMENT_RECORDED`, `SETTLEMENT_DELETED`), with the plan's travellers | `expense.changed.exchange` (api-chat), once its transaction commits |
| publishes | `ExpenseReminderRequestedEvent` | `expense.reminder.requested.queue` (api-user, for the email) |
| publishes | `SendPushRequest` | `notification.push.queue`, to a reminded debtor |
| consumes | `TripPlanChangedEvent`, `TripPlanDeletedEvent` | `destination.trip-plan.*.expense.queue` |
| consumes | `GroupMembership*`, `GroupDisabledEvent`, `GroupDeletedEvent` | `group.*.expense.queue` |
| consumes | `CurrencyCreatedEvent`, `CurrencyDisabledEvent`, `CurrencyDeletedEvent` | `platform.currency.*.expense.queue` |
| consumes | `UserDeletedEvent` | `user.deleted.expense.queue` |

## Settings

| Property | Default | Meaning |
|---|---|---|
| `app.expense.retention-days` | `365` (`EXPENSE_RETENTION_DAYS`) | how long a closed group's expenses stay readable |
| `app.expense.retention-cron` | `0 15 4 * * *` | when the retention job runs |
| `app.expense.plan-url` | `http://localhost:3000/trips/{planId}` (`EXPENSE_PLAN_URL`) | the trip's page, sent with a reminder's push |
| `RABBITMQ_HOST`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD`, `RABBITMQ_VIRTUAL_HOST` | | broker connection |

## Testing

`mvn test` runs the unit tests, with no Docker: `SplitCalculatorTest` (each split type, refusals, and 50 random splits checked to add up and not to depend on order), `BalanceCalculatorTest` (per-currency balances, settlements, transfers, money formatting) and the architecture rules. `mvn verify` adds `ExpenseIT`, against Postgres in Testcontainers with Flyway building the schema, RabbitMQ replaced by a recorder and a clock tests can move: recording and idempotency, who may write and read, paging, balances, settlements capped and racing, reminders and their limit, the summary, leaving, closed groups and retention, deleted users, and the copies (EXP-1 to EXP-6).

Each integration test empties the tables afterwards. Coverage is enforced: 85% of lines and 75% of branches, unit and integration tests together.
