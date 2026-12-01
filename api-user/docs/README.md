# api-user

Owns users, their public profiles, their preferences and their travel documents (nationalities and residence permits, for visa guidance), on port **8081**. It is also the only service that talks to Firebase about accounts: it registers users, sets their token claims and keeps their roles in sync.

## In short

The home of everyone's account: who they are, their public profile, their settings, their push devices, and the passports and residence permits used for visa checks. It is also the bridge to Firebase, and turns other services' news (support tickets, subscriptions, finished itineraries) into emails to the right address.

**Stack:** Spring Boot (Web, Data JPA, Data MongoDB, Security), PostgreSQL, MongoDB, Firebase Admin SDK, RabbitMQ.

## User stories

- As a new visitor, I sign up with the account I made in Firebase, so that I get a TripHuddle user and a verification email.
- As a new user, I open the link in that email, which opens the app and verifies my address, and get a welcome email.
- As a signed-in user, I ask for a password reset link by email.
- As a signed-out user who forgot my password, I type my email address and get a reset link, without the form telling anyone whether the address has an account.
- As a client showing members, participants or authors, I get the names and pictures of many users in one call.
- As a user, I edit my profile (bio, country, pictures, social links) and my preferences (language, country, marketing emails).
- As a user, I upload a profile picture and a cover from my phone, and my photo's location never leaves with it.
- As a user, I register my phone for push notifications, and unregister it when I sign out.
- As a traveller, I enter my nationalities and residence permits, so that visa checks know which passport I travel on, and I get an email when my group's admin reminds me to.
- As a user, I delete my account, and other services forget what they kept about me.
- As a support agent or admin, I disable a user who breaks the rules.
- As a user, I choose which notifications I get, by kind and by push or email, and account and payment emails still reach me.

## Main flows

- **Signing up and verifying:** see [Registration and verification](#registration-and-verification).
- **Travel documents:**

```mermaid
sequenceDiagram
    actor T as Traveller
    participant U as api-user
    participant D as api-destination
    T->>U: PUT /me/travel-documents (PT, IN; US permanent permit)
    U->>U: validate and replace them
    U-->>D: UserTravelDocumentsUpdatedEvent, once saved
    D->>D: keep the latest copy for visa checks
```

## Requirements

- **USR-1** Registering creates one platform user per Firebase account; registering again returns the same user.
- **USR-2** Each user gets the Customer role and the `userId` and `role` token claims. If Firebase can't be reached, a job sets them later.
- **USR-3** Email addresses are verified through a single-use link, which opens the app's `/verify-email` page; the page sends the token to the API. Verifying sends the welcome email and lets pending group invitations complete.
- **USR-4** Emails, Firebase UIDs and phone numbers are unique. A user has at most one profile and one preference document.
- **USR-5** Push device tokens are passed on to `notification`, which owns them.
- **USR-6** Travel documents hold at most 4 nationalities and 10 residence permits, by ISO country code (plus Kosovo, `XK`). There is no permit for a country of nationality, one per country, and none expired. No document numbers are stored.
- **USR-7** Deleting a user removes their travel documents and tells the other services (`UserDeletedEvent`). Disabling tells the other services too (`UserDisabledEvent`), which stop serving the user.
- **USR-8** Emails about tickets, subscriptions, itineraries, and travel documents and expense reminders go only to verified, active users.
- **USR-9** The signed-out "forgot password" form needs no token and always answers 202, whether or not the address has an account. It sends at most 3 reset emails per address and 20 per IP address an hour. Addresses and IPs are kept only as hashes, for a day.
- **USR-10** Any signed-in user can read the names and profile pictures of up to 100 users in one call. Deleted, disabled and unknown users are left out.
- **USR-11** Users upload their own profile picture (JPEG, PNG or WebP, at most 5 MB, served as 128 and 512 pixel squares) and cover (at most 10 MB, served at most 1600 pixels wide), drawn again without their EXIF. Uploads go only to the user's own paths, staff can remove anyone's picture, and a deleted user's pictures are deleted.
- **USR-12** Any signed-in user reads one user or profile, without email or phone, but only staff (Admin, Support, Inspector) list every user or profile.
- **USR-13** A user turns each kind of notification off by push or email, and on again; every kind starts on. Kinds without an email take no email setting. Emails they turned off are not sent; the pushes they turned off are sent to `notification`, which leaves them out. A deleted user's settings go here and there.

---

## Technical reference

The sections below describe how it works.

## Data

Users and profiles are in PostgreSQL (`jobbie_giggle_user`); preferences are documents in MongoDB.

```mermaid
erDiagram
    USER ||--o| USER_PROFILE : has
    USER ||--o| USER_PREFERENCE : "has (Mongo, by userId)"
    USER {
        uuid id PK
        string firebaseUid
        string email
        string firstName
        string lastName
        string phoneNumber
        enum role
        enum firebaseSyncedRole
        boolean emailVerified
        uuid emailVerificationToken
    }
    USER_PROFILE {
        uuid id PK
        uuid user_id FK
        string bio
        string countryCode
        string profilePictureUrl
        string coverPictureUrl
        string profilePicturePath "512 px, in the bucket"
        string profilePictureSmallPath "128 px"
        string coverPicturePath "1600 px"
        string xUrl
        string facebookUrl
        string instagramUrl
        string websiteUrl
    }
    USER_PREFERENCE {
        objectid id PK
        uuid userId
        string languageCode
        string countryCode
        boolean isMarketingOptIn
    }
```

Every record also has `createdAt`, `updatedAt`, `disabledAt` and `deletedAt`.

**Pictures:** uploaded pictures are in the bucket (`USER_PICTURES_BUCKET`), and their paths on the profile (Flyway [V3](../src/main/resources/db/migration/V3__add_profile_picture_paths.sql)). A path, when set, is served instead of the URL column beside it, which keeps pictures linked from elsewhere before uploads existed.

**Password reset requests:** each reset email the signed-out form sends, in `user_password_reset_requests` (Flyway [V2](../src/main/resources/db/migration/V2__create_password_reset_requests.sql)), with the SHA-256 of the lower-cased address and of the IP address, never the values themselves. They exist only to count against the hourly limits, and `PasswordResetRequestCleanupJob` deletes them after a day (`app.password-reset.cleanup-cron`, 03:30 daily).

**Travel documents:** each user's nationalities and residence permits, in `user_travel_documents`. Only countries, permit kinds and expiry dates are kept, never document numbers. They are removed when the user is deleted. Flyway's [V1](../src/main/resources/db/migration/V1__create_user_schema.sql) creates it; on a database baselined at `V1` (its tables existed before the migrations), create it by hand:

```sql
CREATE TABLE user_travel_documents (
    id           UUID PRIMARY KEY,
    created_at   TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at   TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    disabled_at  TIMESTAMP(6) WITH TIME ZONE,
    deleted_at   TIMESTAMP(6) WITH TIME ZONE,
    user_id      UUID        NOT NULL REFERENCES users (id),
    type         VARCHAR(24) NOT NULL,
    country_code VARCHAR(2)  NOT NULL,
    permit_kind  VARCHAR(16),
    valid_until  DATE
);
CREATE UNIQUE INDEX user_travel_documents_uq ON user_travel_documents (user_id, type, country_code);
```

## Constraints

A user has at most one profile; the service checks before saving, and this index stops two requests at once. V1 creates it. A database whose tables existed before the migrations is baselined at `V1`, so it skips it, and `ddl-auto: validate` doesn't check unique constraints, so run these by hand on it. Creating one fails if duplicates already exist, so run the check query first and settle any rows it returns.

```sql
-- Check: should return no rows.
SELECT user_id FROM user_profiles GROUP BY user_id HAVING count(*) > 1;

CREATE UNIQUE INDEX IF NOT EXISTS uk_user_profile_user ON user_profiles (user_id);
```

## Endpoints

All need a Firebase token except `verify-email` and `forgot-password`.

| Method and path | Who may call it |
|---|---|
| `POST /api/v1/users/register` | any signed-in Firebase account |
| `POST /api/v1/users/verify-email {token}` | public, from the app's `/verify-email?token=` page; 204, or 404 `NOT_FOUND` if the token is unknown or was already used |
| `GET /api/v1/users/verify-email?token=` | public; answers a small HTML page. Kept for links sent before they opened the app |
| `POST /api/v1/users/reset-password` | the signed-in user, for themselves |
| `POST /api/v1/users/forgot-password` `{email}` | public; always 202. The address is matched ignoring case, and the link goes to the address stored |
| `GET /api/v1/users/{id}` | any signed-in user: `{id, firstName, lastName, role, createdAt, disabledAt, deletedAt}`, no email or phone |
| `GET /api/v1/users` | Admin, Support, Inspector |
| `POST /api/v1/users/me/pictures/upload-url {kind, contentType, sizeBytes}` | the signed-in user, with a profile; `kind` is `PROFILE` or `COVER`. Answers `{uploadUrl, method, requiredHeaders, objectPath, expiresAt}` |
| `PUT /api/v1/users/me/pictures {kind, objectPath}` | the signed-in user; answers the profile |
| `DELETE /api/v1/users/me/pictures/{kind}` | the signed-in user |
| `DELETE /api/v1/users/{id}/pictures/{kind}` | Admin or Support |
| `GET /api/v1/users/batch?ids=` | any signed-in user; 1 to 100 IDs (422 otherwise). Returns `[{id, firstName, lastName, profilePictureUrl}]` in the order asked, without deleted, disabled or unknown users |
| `PUT /api/v1/users` | the user themselves, Admin or Support |
| `DELETE /api/v1/users/{id}/disable` | Admin or Support |
| `DELETE /api/v1/users/{id}` | the user themselves |
| `POST /api/v1/users` | nobody: returns 405, use `/register` |
| `POST /api/v1/users/me/devices` `{token, platform}` | the signed-in user, for themselves |
| `POST /api/v1/users/me/devices/unregister` `{token}` | the signed-in user, for themselves |
| `GET /api/v1/users/me/travel-documents` | the signed-in user, for themselves |
| `GET /api/v1/users/me/notification-settings`, `PUT` `{settings: [{type, isPushEnabled, isEmailEnabled}]}` | the signed-in user, for themselves (see [Notification settings](#notification-settings)) |
| `PUT /api/v1/users/me/travel-documents` `{nationalities, residencePermits: [{countryCode, kind, validUntil}]}` | the signed-in user; replaces every document. At most 4 nationalities and 10 permits; no permit for a country they're a citizen of, one per country, none expired |

Profiles live under `/api/v1/users/user-profiles` and preferences under `/api/v1/users/user-preferences`, each with the standard create, get, list, update, disable and delete.

| Resource | Read | Create and update | Delete |
|---|---|---|---|
| Profile | one: any signed-in user; the list: Admin, Support, Inspector | owner, Admin or Support | owner |
| Preference | owner, or Admin, Support, Inspector | owner, Admin or Support | owner or Admin |

A user has at most one profile and one preference document.

Device tokens (Firebase Cloud Messaging, platform `ANDROID`, `IOS` or `WEB`) are not stored here. They are passed on to the notification service, which owns them, so the device endpoints answer 202.

## Registration and verification

```mermaid
sequenceDiagram
    participant C as Client
    participant U as api-user
    participant F as Firebase
    participant Q as RabbitMQ
    participant N as notification
    C->>F: sign up (email, password)
    F-->>C: ID token
    C->>U: POST /register (token, names, phone)
    U->>U: save User (role Customer, verification token)
    U->>F: set claims userId and role
    U->>Q: SendEmailRequest(EMAIL_VERIFICATION)
    U->>Q: UserRegisteredEvent
    Q->>N: email with a link to <frontend-url>/verify-email?token=
    C->>U: POST /verify-email {token}
    U->>U: emailVerified = true
    U->>Q: UserEmailVerifiedEvent
    U->>Q: SendEmailRequest(WELCOME)
```

Registering twice with the same Firebase account returns the existing user. If Firebase cannot be reached while setting the claims, registration still succeeds and the role sync job sets them later.

## Forgot password

The gateway lets `POST /api/v1/users/forgot-password` through without a token, and so does this service.

1. The address is hashed (SHA-256, lower-cased) and so is the caller's IP address. The IP is the last entry of `X-Forwarded-For`, which the gateway appends and a caller cannot forge; a direct call uses the socket's address.
2. If the address had 3 reset emails in the last hour (`app.password-reset.max-per-email-per-hour`), or the IP asked for 20 (`max-per-ip-per-hour`), nothing is sent.
3. Otherwise the request is recorded and the same background reset as `reset-password` runs: an unknown address is ignored.
4. The answer is 202 in every case, so the form never reveals whether an address has an account or hit a limit. A malformed address is a 400.

Two requests at the same moment can both pass the count, so a limit may let one extra through.

## Pictures

A picture is uploaded straight to the bucket and then set, through common's picture support (see its docs):

1. `upload-url` signs a `PUT` to `users/<userId>/<kind>/uploads/<uuid>` for a JPEG, PNG or WebP file: at most 5 MB for a profile picture, 10 MB for a cover. The user needs a profile first.
2. `PUT /me/pictures` with that `objectPath` (an upload under someone else's path, or for the other kind, is refused) draws it again, without its EXIF, and deletes the original. A profile picture becomes 128 and 512 pixel squares, a cover at most 1600 pixels on its longest side. Once saved, the pictures it replaced are deleted and its linked URL cleared.
3. Profiles carry `profilePictureUrl` (the 512 pixel square), `profilePictureSizes` (`"128"`, `"512"`) and `coverPictureUrl`, signed for 6 hours, so clients take fresh ones from each response. The batch read gives the 128 pixel square.
4. Setting or removing one sends `UserProfilePictureUpdatedEvent` and the `PROFILE_PICTURE_UPDATED` email, as changing a linked URL does.

Without a bucket, upload URLs are refused with a 422, so clients hide the control, and linked pictures still show and can be removed. A deleted user's uploaded pictures are deleted once the deletion is saved.

## Notification settings

Each user chooses which notifications they get, by kind and channel. The kinds are `NotificationType` in amqp, the same names as a push's `data.type`:

| Kind | Push | Email |
|---|---|---|
| `CHAT_MESSAGE`, `ASSISTANT_REPLY`, `TRIP_COMMENT`, `EXPENSE_CREATED` | yes | none |
| `ITINERARY_FINISHED`, `TRAVEL_DOCUMENTS_REMINDER`, `EXPENSE_REMINDER` | yes | yes |

- **Reading:** `GET /me/notification-settings` lists every kind with `isPushEnabled` and `isEmailEnabled` (`null` for a kind without an email). Everything starts on.
- **Changing:** `PUT` takes the kinds to change; a channel left `null` keeps its setting, and kinds not given stay as they are. An email setting on a kind without an email is `422`; an unknown kind is `400`.
- **Storage:** what a user turned off, in MongoDB (`user_notification_settings`, one document per user).
- **Emails:** the itinerary, travel documents and expense reminder listeners skip a user who turned that email off, as they skip unverified ones.
- **Pushes:** each change publishes `UserNotificationSettingsUpdatedEvent` with the push kinds turned off and `changedAt`; `notification` keeps the latest and leaves those users out of such pushes.
- **Always sent:** verification, welcome, password reset, invitations, support tickets, subscriptions, payments and pictures updated. They are about the account or money, so they can't be turned off.
- **Deleting a user** removes their settings and publishes an empty list, so `notification` forgets them too.

## Role sync job

`FirebaseRoleSyncJob` runs every `app.firebase-role-sync.interval-ms` (60 seconds). It finds users whose `role` differs from `firebaseSyncedRole`, sets their Firebase claims in batches of 200, and stops for this run after three consecutive failures.

## Messages

| Direction | Message | When |
|---|---|---|
| publishes | `SendEmailRequest` | verification, welcome, password reset, pictures updated, support tickets, license subscriptions, itineraries, travel documents and expense reminders |
| publishes | `UserRegisteredEvent` | a user registers |
| publishes | `UserTravelDocumentsUpdatedEvent` | travel documents are replaced; the whole set and `changedAt`, for `api-destination`, once saved |
| publishes | `UserEmailVerifiedEvent` | a user verifies their email address |
| publishes | `UserProfilePictureUpdatedEvent` | a profile or cover picture URL changes |
| publishes | `UserDisabledEvent`, `UserDeletedEvent` | a user is disabled or deleted; once, to its fanout exchange, which feeds `api-chat` and `api-payment`, and for deletes `api-destination` and `api-expense` |
| publishes | `UserContactUpdatedEvent` | a user registers, verifies their email address, or changes their email address or name; the whole contact and `changedAt`, for `api-payment` |
| publishes | `UserDeviceRegisteredEvent`, `UserDeviceUnregisteredEvent` | a device is registered or unregistered for push |
| publishes | `UserNotificationSettingsUpdatedEvent` | a user changes their notification settings, or is deleted; the push kinds turned off and `changedAt`, on `user.notification-settings.updated.queue` for `notification` |
| consumes | `GroupInvitationAcceptedEvent` | an invitation is accepted in `api-group` |
| publishes | `UserMatchedToGroupInvitationEvent` | in reply, if a verified user has the invited email |
| consumes | `SupportTicketCreatedEvent` | emails the customer that their ticket is open, or that support contacted them |
| consumes | `SupportTicketRepliedEvent` | emails the customer that support replied |
| consumes | `SupportTicketStatusChangedEvent` | emails the customer when the ticket is resolved, or closed by someone else |
| consumes | `LicenseSubscriptionActivatedEvent` | emails the customer that their subscription is active |
| consumes | `LicenseSubscriptionRenewalDueEvent` | emails the customer that their subscription renews soon, with the price |
| consumes | `LicenseSubscriptionCanceledEvent` | emails the customer that their subscription will not renew, and until when it runs |
| consumes | `LicenseSubscriptionEndedEvent` | emails the customer when their subscription expired; one ended early gets no email |
| consumes | `ItineraryFinishedEvent` | on `destination.itinerary.finished.user.queue`; emails whoever asked when it is READY (verified, active users only) |
| consumes | `ExpenseReminderRequestedEvent` | on `expense.reminder.requested.queue`; emails the debtor `EXPENSE_REMINDER`, naming who is owed and how much, with a link to the trip's expenses (`<frontend-url>/trips/<planId>/expenses`; verified, active users only) |
| consumes | `TravelDocumentsReminderRequestedEvent` | on `destination.travel-documents.reminder.requested.queue`; emails the traveller `TRAVEL_DOCUMENTS_REMINDER` with links to their travel documents (`<frontend-url>/account/travel-documents`) and the trip (verified, active users only) |

## Settings

| Property | Default | Meaning |
|---|---|---|
| `app.frontend-url` | `http://localhost:3000` | the web app, base of every link in emails: `<frontend-url>/verify-email?token=` to verify, `<frontend-url>` itself in the welcome email, `<frontend-url>/support/tickets/<ticketId>` for tickets, `<frontend-url>/account/subscriptions/<subscriptionId>` for subscriptions |
| `app.firebase-role-sync.interval-ms` | `60000` | pause between role sync runs |
| `app.user.pictures.bucket` | empty (`USER_PICTURES_BUCKET`) | the bucket for profile and cover pictures; empty turns uploads off |
| `app.user.pictures.max-size-bytes` | `10485760` | the largest upload, a cover's; a profile picture may have 5 MB |
| `app.user.pictures.download-url-ttl-minutes` | `360` | life of a picture's URL |
| `app.password-reset.max-per-email-per-hour` | `3` | reset emails the signed-out form sends one address in an hour |
| `app.password-reset.max-per-ip-per-hour` | `20` | reset emails one IP address may ask for in an hour |
| `app.password-reset.cleanup-cron` | `0 30 3 * * *` | when the day-old reset requests are deleted |
| `firebase.project-id` | `jobbiegiggle` | Firebase project |
| `firebase.enabled` | `true` | set to `false` to start without Firebase |
