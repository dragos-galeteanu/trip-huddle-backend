# api-destination

Places, their category tree, tags and photos, imported from Wikidata and Wikimedia Commons, AI content about them, trip plans with AI itineraries, and visa guidance for each traveller, all written through the openai worker, on port **8087**, in PostgreSQL with PostGIS, pgvector, pg_trgm and unaccent (`jobbie_giggle_destination`). Travellers also keep favourites and visited places, write reviews, ask about places, and find places by meaning.

## In short

The heart of the product: where to go and how. It holds the world's places, from countries down to landmarks and restaurants, imported from Wikidata with photos from Wikimedia Commons. It has the AI write about each place, finds places by words, distance or meaning, and plans trips with day-by-day itineraries. It tells each traveller what visa they need, and keeps people's favourites, reviews and questions. Everything needs a license.

**Stack:** Spring Boot (Web, Data JPA, Security), PostgreSQL 16 with PostGIS (geography), pg_trgm and unaccent (fuzzy text search) and pgvector (semantic search), RabbitMQ, Google Cloud Storage (photo copies). AI goes through the [openai](../../openai/docs/README.md) worker over amqp, and open data comes from Wikidata SPARQL, Wikimedia Commons and the passport-index dataset.

## User stories

**Exploring**
- As a traveller, I browse a country's regions, cities and landmarks, filter them by category or tag, and search by name in any language, forgiving typos.
- As a traveller, I find places near me or on the visible map.
- As a traveller, I describe what I'm after ("quiet beach town with seafood"), or ask for places like one I liked.
- As a traveller, I read a place's overview, pros and cons, what visitors say with the sources, and practical tips, in my language.
- As a traveller, I ask my own question about a place and get a sourced answer.

**Planning**
- As a traveller or group member, I make a trip plan with dates, destinations, must-sees, travellers, budget, pace and interests.
- As a traveller, I get an AI itinerary for it, and I'm told by push, email and in the app when it's ready.
- As a traveller or group member, I see whether I and each of my groups have access, and how many AI itineraries are left this month and when they reset, before I try.
- As a traveller, I share our itinerary with someone outside the trip by a link they open without an account, and take the link back when I want.
- As a traveller, I have one day rewritten, or reorder, add and remove items myself.
- As a traveller, I see my fellow travellers' changes to the trip live.
- As a traveller, I vote items and destinations up or down, see how the others voted, and see what I haven't voted on yet.
- As a traveller, I comment on an item and reply to comments, and my comments follow the place when the day is rewritten.
- As a traveller, I ask Huddle AI in my group's chat to change a day, preview what it proposes, and apply or reject it for everyone.

**Visas**
- As a traveller, I see for each country on my trip what my best passport needs, with steps, costs and official links.
- As a group admin, I see every member's visa situation, and who hasn't entered their documents yet, and remind them.

**My lists**
- As a traveller, I save favourites, mark places visited, and write one review per place.
- As a traveller, I report reviews or AI content that are wrong.

**Staff**
- As an administrator, I import a country from Wikidata, then fix, move, merge, hide or feature places and manage the category tree.
- As a support agent, I settle reports on content, reviews and itinerary comments, and have content rewritten.
- As an administrator, I reload the visa rules.

## Main flows

The [root README](../../README.md#end-to-end-flows) shows planning a trip and checking visas end to end. Here:
- **AI content:** see [AI content](#ai-content).
- **Itineraries:** see [Trips and itineraries](#trips-and-itineraries).
- **Visas:** see [Visas](#visas).
- **Semantic search:** see [Semantic search](#semantic-search).

## Requirements

- **DST-1** Every route but `/me/access` and a shared itinerary's link needs a token and a current license with the access entitlement, the user's own or, when acting for a group, the group's. Access lasts 48 hours past a period's end, for a renewal on its way. Staff always have access.
- **DST-2** Places form a tree under each country. Slugs, Wikidata IDs and OSM IDs are unique. Merged places answer with their target, and hidden ones are for staff only.
- **DST-3** Imports load regions, cities above a population threshold, and notable places with photos whose licences allow reuse. Wikimedia's limits are respected with pacing and retries.
- **DST-4** Text search matches every name in any language, ignoring accents and forgiving typos. Points rank by distance; otherwise featured and populous places come first.
- **DST-5** AI content is written once per place, section and language, and shared. It is served while stale and refreshed, within a daily token budget, a hard limit and a per-user share.
- **DST-6** Trip plans run up to 30 days and 10 destinations. An itinerary takes one unit of the owner's monthly quota, and a failure gives it back. Only known, listed places are linked. Travellers are told by socket, push and email.
- **DST-7** Visa checks use each traveller's best passport, and residence permits valid through the trip. Guidance is shared by everyone in the same case and carries a disclaimer. Group admins see everyone, and members only themselves.
- **DST-8** Favourites, visited places and questions are private. There is one review per user and place, and three open reports hide a review until staff decide.
- **DST-9** Semantic search embeds places in the background and caches each query's embedding, so repeated searches are instant.
- **DST-10** A deleted user's documents, marks, reviews and questions are forgotten.
- **DST-11** An itinerary's `version` goes up by one with every change after it is written (reorder, add, remove, a day rewritten), and `updatedAt` moves with it. Refused edits and failed rewrites change neither.
- **DST-12** Every plan created, changed or deleted, and every change to an itinerary (an edit, a day rewrite asked for, written, failed or given up on), is published once saved, to the plan's travellers of that moment. A refused edit and an answer no longer waited for publish nothing.
- **DST-13** A traveller has one vote, up or down, per item or destination of their trip; two first votes at once end as one. Votes change nothing in the trip. A vote follows its place when a day is rewritten, goes with a removed item, and goes with a deleted user.
- **DST-14** Comments on items have 1 to 2,000 characters and replies go one level deep. Deleted comments keep their place in the thread without their text, and three open reports hide one until staff decide. A comment follows its place when a day is rewritten, waits on the day when its place leaves, and comes back when the place does. A deleted user's comments lose their text and author.
- **DST-15** A group's admin can remind a member of the trip who hasn't entered their travel documents, once a day per member and trip, by email (verified users only) and push.
- **DST-16** Huddle AI answers only members of a group with its license, within the day's AI hard limit and the asker's share, without using the itinerary quota. A proposal links only known, listed places and touches only the itinerary and days it was shown; a proposal with nothing left is dropped. Applying it is refused (409 `PROPOSAL_STALE`, and the proposal becomes `STALE`) if its day changed since, and after 48 hours it expires (409 `PROPOSAL_EXPIRED`).
- **DST-17** Any signed-in user reads their own access and AI itinerary quota (limit, used this month, when it resets) and those of each group they are a member of, never another group's. `hasAccess` matches what the other routes decide, the grace included.
- **DST-18** A plan's changes and deletion, and an itinerary being asked for, reach every traveller of that moment as activity events, the deletion included for the travellers the plan had. Events about an item, destination or proposal name it (`itemTitle`) and the plan (`planTitle`).
- **DST-19** A plan's proposals are listed newest first by status to whoever reads the plan, and every outcome (applied, rejected, stale, expired) is published once, with the proposal, to the plan's travellers.
- **DST-20** A traveller shares a written itinerary by one public link, the same each time asked, which anyone opens without signing in. It shows the trip as it is now (title, dates, destinations, days and items) and never its travellers, notes, budget, votes or comments. Any traveller revokes it; a revoked link, or one to a deleted plan or itinerary, opens nothing.

---

## Technical reference

The sections below describe how it works.

## Access

Every route needs a token and, except `GET /me/access`, a license:
- **Staff:** Admin, Support and Inspector always read; Admin and Support manage places and categories.
- **Everyone else:** needs a current subscription whose entitlements include `app.destination.access-entitlement` (`DESTINATIONS`). A value of `false`, `0`, `no` or `off` turns it off.
- **Groups:** a group's license counts only for its members, and only when they pass `groupId`.
- **Grace:** access lasts `access-grace-hours` (48) past a period's end, for a renewal on its way.
- **Asking first:** `GET /api/v1/destinations/me/access` tells any signed-in user what they and their groups have, so the apps can show a meter or a "your group has a plan" prompt instead of meeting a bare 403:

  ```json
  {"self": {"hasAccess": true, "graceUntil": null, "itineraryQuota": {"limit": 10, "used": 7, "resetsAt": "2027-01-01T00:00:00Z"}},
   "groups": [{"groupId": "…", "hasAccess": true, "graceUntil": null, "itineraryQuota": {"limit": null, "used": 3, "resetsAt": "2027-01-01T00:00:00Z"}}]}
  ```

  `groups` are the groups this service knows the caller is in. `graceUntil` is set only while access holds through the grace after a period ended. `limit` is the largest any current license gives: `null` for unlimited, `0` for none. `used` counts this UTC month's itineraries, those being written included; `resetsAt` is the first instant of next month, UTC.

Copies kept from events: countries (api-platform), license subscriptions with entitlements (api-license), and group memberships (api-group, `.destination` queues). They only know what happened after this service started listening, so existing countries, subscriptions and memberships need a replay.

## Endpoints

| Endpoint | Who |
|---|---|
| `GET /api/v1/destinations/places?q=&countryCode=&kind=&categoryId=&tag=&withinId=&parentId=&isFeatured=&latitude=&longitude=&radiusKm=&west=&south=&east=&north=&groupId=` | licensed users, staff |
| `GET /api/v1/destinations/places/{id}`, `/slug/{slug}` | licensed users, staff; a merged place answers with its target |
| `POST /places`, `PUT /places/{id}`, `POST /places/{id}/move`, `/merge`, `/hide`, `/unhide`, `/feature`, `/unfeature`, `DELETE /places/{id}` | Admin, Support |
| `POST /places/{id}/photos/{photoId}/primary`, `DELETE /places/{id}/photos/{photoId}` | Admin, Support |
| `GET /api/v1/destinations/places/{id}/content?language=&sections=&groupId=` | licensed users, staff; `language` or else `Accept-Language`, else English |
| `POST /places/{id}/content/{section}/report {language, reason}` | licensed users |
| `POST /places/{id}/content/regenerate {language, sections}` | Admin, Support; answers `202` |
| `GET /api/v1/destinations/content-reports?isOpen=&cursor=&limit=`, `POST /content-reports/{id}/resolve?isRegenerating=` | staff read; Admin, Support resolve |
| `POST /api/v1/destinations/imports {countryCode, minCityPopulation?, minPoiSitelinks?, isIncludingPois?, isIncludingPhotos?}` | Admin, Support; answers `202` with the queued import |
| `GET /api/v1/destinations/imports?countryCode=&status=`, `GET /imports/{id}` | Admin, Support, Inspector |
| `GET /api/v1/destinations/places/semantic?q=&countryCode=&kind=&withinId=&limit=&groupId=` | licensed users, staff |
| `GET /places/{id}/similar?isSameCountry=&limit=&groupId=` | licensed users, staff |
| `PUT`, `DELETE /places/{id}/favourite`; `PUT /places/{id}/visited {visitedOn?}`, `DELETE /places/{id}/visited` | licensed users (removing: any signed-in user) |
| `GET /me/places?kind=FAVOURITE\|VISITED&cursor=&limit=`, `GET /me/place-marks?placeIds=` | the user |
| `GET /places/{id}/reviews?sort=NEWEST\|HIGHEST\|LOWEST&cursor=&limit=`, `GET /places/{id}/reviews/summary` | licensed users, staff |
| `GET`, `PUT`, `DELETE /places/{id}/reviews/mine` | the author (writing needs the license) |
| `POST /reviews/{id}/report {reason}` | licensed users, not the author |
| `POST /reviews/{id}/moderate?isHiding=&reason=`, `POST /review-reports/{id}/resolve?isHiding=` | Admin, Support |
| `GET /review-reports?isOpen=&cursor=&limit=` | staff |
| `POST /places/{id}/questions {question, language}` | licensed users; answers `202` |
| `GET /places/{id}/questions/mine?cursor=&limit=`, `GET /questions/{id}` | the asker; staff read any |
| `GET /api/v1/destinations/categories` | licensed users, staff |
| `POST`, `PUT`, `DELETE /api/v1/destinations/categories` | Admin, Support |
| `GET /api/v1/destinations/me/access` | any signed-in user, for themselves and their groups (see [Access](#access)) |
| `POST /itineraries/{id}/share`, `DELETE /itineraries/{id}/share` | its travellers: get the public link (made on first use, the same afterwards) or revoke it; `422` `ITINERARY_NOT_READY` unless it is written |
| `GET /itineraries/{id}/share` | its travellers, staff: the live link `{token, url, createdBy, createdAt}`; `404` when there is none |
| `GET /api/v1/destinations/shared-itineraries/{token}` | anyone, without a token or license (see [Sharing](#sharing)) |
| `POST /api/v1/destinations/trip-plans` | licensed users; with `groupId`, members of a licensed group |
| `GET /trip-plans/mine`, `GET /trip-plans/groups/{groupId}` | the user; the group's licensed members, staff |
| `GET`, `PUT /trip-plans/{id}` | its travellers; staff read |
| `DELETE /trip-plans/{id}` | its creator, or an admin of its group |
| `POST /trip-plans/{id}/itineraries` | its travellers; answers `202` with the itinerary `GENERATING` |
| `GET /trip-plans/{id}/itineraries`, `GET /itineraries/{id}` | its travellers, staff |
| `POST /itineraries/{id}/days/{n}/regenerate?instructions=` | its travellers; answers `202` |
| `GET /trip-plans/{id}/visas?language=` | its travellers (a group's admins see everyone, members themselves), staff |
| `GET /api/v1/destinations/visas?passport=&destination=&language=&groupId=` | licensed users, staff |
| `POST /api/v1/destinations/visa-rules/imports` | Admin, Support; answers `202` |
| `GET /visa-rules/imports` | staff |
| `PUT /itineraries/{id}/days/{n}/order [itemIds]`, `POST /itineraries/{id}/days/{n}/items`, `DELETE /itineraries/{id}/items/{itemId}` | its travellers |
| `PUT /trip-plans/{id}/votes {targetType, targetId, value}` | its travellers; `targetType` is `ITINERARY_ITEM`, `PLAN_PLACE` (a place of the plan) or `PROPOSAL` (an open Huddle AI proposal of the plan), `value` 1 or -1; any other target is `422`. Answers the target's votes |
| `DELETE /trip-plans/{id}/votes?targetType=&targetId=` | its travellers, for their own vote; `204` even with no vote |
| `GET /trip-plans/{id}/votes/summary` | its travellers, staff: `[{targetType, targetId, votes}]`, the most recently voted first |
| `GET /me/votes/pending?groupId=` | the user, with the license of their own plans or the group's: `[{planId, planTitle, itineraryId, itemIds}]` for each upcoming trip |
| `GET /itineraries/{id}/items/{itemId}/comments?cursor=&limit=` | its travellers, staff; oldest first |
| `GET /itineraries/{id}/comments?dayNumber=&cursor=&limit=` | its travellers, staff; oldest first, comments on removed stops (`itemId` null) included |
| `POST /itineraries/{id}/items/{itemId}/comments {body, parentId}` | its travellers; answers `201` |
| `PATCH /itinerary-comments/{id} {body}` | its author, while a traveller |
| `DELETE /itinerary-comments/{id}` | its author, an admin of the plan's group, Admin, Support |
| `POST /itinerary-comments/{id}/report {reason}` | its plan's travellers other than the author; answers `201` |
| `GET /itinerary-comment-reports?isOpen=&cursor=&limit=` | staff |
| `POST /itinerary-comment-reports/{id}/resolve?isHiding=` | Admin, Support |
| `GET /trip-plans/{planId}/assistant-proposals?status=&cursor=&limit=` | the plan's travellers, staff: its proposals newest first, each as below; `status` takes `PROPOSED`, `APPLIED`, `REJECTED`, `STALE` or `EXPIRED`, once or more (`?status=PROPOSED` for the chat's open votes), and all when absent |
| `GET /assistant-proposals/{id}` | the plan's travellers, staff: the proposal with its items, places, straight-line kilometres between a day's places before and after (`REPLACE_DAY`), and votes |
| `POST /trip-plans/replay` | Admin: publishes every live plan again as `TripPlanChangedEvent` (not created), for a service that started keeping a copy after they were made (api-expense at rollout); answers `{published}`. Consumers keep the latest change, so for them nothing is new |
| `POST /assistant-proposals/{id}/apply`, `/reject` | the plan's travellers; `409` when its day changed since or it expired |
| `POST /trip-plans/{id}/visas/reminders {userId}` | an admin of the plan's group; answers `202`, or `429` within 24 hours of the last reminder |

Search matches every name a place has, in any language, ignoring accents and forgiving typos (trigram plus full text). Words rank by match, a point ranks by distance, otherwise featured and most populous come first.

Favourites and visited places, a place's reviews, a user's questions, itinerary comments, and the content, review and comment reports use **cursor pagination** (`cursor`, `limit`; the answer has `nextCursor` and `hasMore`): feeds that grow at their head, and report queues that shrink as staff work through them, would make page numbers repeat or skip items. A review cursor belongs to its sort; one from another sort is refused. Other lists keep `page` and `pageSize`.

## Staff operations

- **Create:** needs an active country from api-platform's events, and a parent in the same country if given. A slug like `pt-porto` is made from the country and name unless given; slugs are never reused.
- **Names:** names, categories and tags are replaced as sent. The primary name is always among the names, so search finds it.
- **Wikidata and OpenStreetMap IDs** are unique: a second place with the same one is refused, to be merged instead.
- **Move:** moves a place with its whole subtree, within its country. Moving it into itself or into a place inside it is refused.
- **Merge:** a duplicate's children, names (as aliases), categories, tags and source IDs go to the target, and the duplicate becomes `MERGED`. Reading the duplicate answers with the target. Places in different countries, or a target inside the duplicate, are refused.
- **Hide:** hides a place from customers; its children stay listed. Staff can still read it and include it in searches with `isIncludingHidden`.
- **Delete:** only places with nothing in them; others are moved or merged first.
- **Categories:** a slug is unique among categories that aren't deleted. A new parent moves a category with its subtree, and deleting one with subcategories is refused. Places lose a deleted category.

## Importing from Wikidata

Staff queue an import per country; one country has at most one waiting or running import. `ImportJobRunner` takes waiting imports every `interval-ms` (30s), one per instance at a time. An import whose instance stops renewing its heartbeat for 15 minutes is taken up again by another instance.

1. **Country:** found by its ISO code (`P297`). Several historical states can share a code; the one with the most articles is taken. Its official languages' names are imported along with the configured `languages`.
2. **Regions:** the country's first-level administrative subdivisions (`Q10864048` and subclasses) that weren't dissolved, at the top of the country.
3. **Cities:** human settlements (`Q486972` and subclasses) with at least `minCityPopulation` (20,000) people, under the region they lie in (`P131`).
4. **Places to visit:** for each category with Wikidata classes, e.g. Castle with `Q23413`:
   - the `max-pois-per-class` (300) most notable items of that class and its subclasses, with at least `minPoiSitelinks` (5) Wikipedia articles and coordinates;
   - each is filed under that category, in the nearest city within `poi-city-radius-km` (25 km).
5. **Photos:** each place's Wikidata image (`P18`).

**Names:** a place's name is its English label, else its country's language, else any. Every label in the chosen languages becomes one of its names.

**Re-runs:** a re-run matches places by Wikidata ID, so it updates rather than duplicates.
- It sets coordinates when missing, the population, the OpenStreetMap relation (`P402`, as `relation/<id>`) when free, new names, and the category.
- It leaves the name, kind, parent, slug and visibility as staff set them, and never brings back a deleted place.

**Progress and failure:** progress, counts and the error of a `FAILED` import are on the import. What was imported before a failure stays.

**Wikimedia's limits:**
- **Pacing and retries:** queries go one at a time, at least `query-interval-ms` (2s) apart. A `429` or `5xx` is retried up to `max-attempts` (4), honouring `Retry-After` up to `max-retry-wait-seconds`.
- **User-Agent:** Wikimedia asks automated clients to send one naming the operator and a way to reach them. Set `DESTINATION_IMPORT_USER_AGENT`, e.g. `TripHuddleBot/1.0 (https://your.site; ops@your.site)`.
- **Query safety:** only Q-numbers are put into SPARQL, so nothing else can be injected.

## Photos

Images come from Wikimedia Commons, freely licensed only: CC0, public domain, CC BY, CC BY-SA, GFDL, FAL. Each photo keeps its author (as plain text), licence and its link, and the file's Commons page, and responses carry them. The frontend must show the author and licence when `isAttributionRequired`.

- **Bucket:** with `DESTINATION_PHOTOS_BUCKET` set, a copy at `photo-width` (1600 px) is stored at `places/<placeId>/<id>.<ext>` and served by signed URL (`download-url-ttl-minutes`, 6 h). Without a bucket, photos are shown from Commons, which allows that.
- **Primary photo:** a place's first photo is its primary one, shown in search results; staff can pick another.
- **Removed photos:** a photo staff remove is never added back by an import.

## AI content

Each place has three sections, each generated in each language on its own and shared by every reader:

| Section | Task | Content (strict JSON schema) | Web search | Fresh for |
|---|---|---|---|---|
| `OVERVIEW` | `place-overview` | `summary`, `highlights`, `pros`, `cons`, `goodFor`, `notIdealFor` | no | 180 days |
| `OPINIONS` | `place-opinions` | `summary`, `praise`, `complaints`, `sentiment` (positive, mixed, negative), plus the cited pages | yes | 30 days |
| `PRACTICAL` | `place-practical` | `bestTimeToVisit`, `suggestedDuration`, `costs`, `gettingThere`, `gettingAround`, `safety`, `customs`, `tips` | no | 90 days |

**Prompts:** they give the model the place's facts, so it writes about the right one rather than a namesake: its name, kind, country, breadcrumb, categories, coordinates, population and Wikidata ID. The model is told to write in the reader's language, and not to invent hours, prices or names.

**Each section comes back in one of these states:**
- **`READY`:** with the content, `isAiGenerated` (the frontend shows the label), the model and the citations.
- **`GENERATING`:** the reader asks again shortly. While another language is written, the English version stands in with `isFallback`.
- **`FAILED`:** the last try failed; a read tries again after `retry-failed-after-minutes` (60).
- **`UNAVAILABLE`:** the day's budget or the reader's share is spent.

**Life of a section:**
- **First read:** sends it to the openai worker (`AiTextRequestedEvent`, once the transaction commits) and marks it pending, so other readers don't send it again.
- **Answers:** arrive on `ai.text.completed.destination.queue`. A good one becomes the new version. A failed one leaves the last version in place, to be tried again later. An answer to a job no longer waited for is ignored, but its tokens still count.
- **Aged content:** still served, with `isRefreshing`, while a new version is written. `ContentJobs` (every 10 minutes) refreshes aged sections read in the last `refresh-viewed-within-days` (30) ahead of time; the rest wait for their next read. It also sends again jobs whose answer is over `pending-timeout-minutes` (30) late.

**Cost:**
- **Token budget:** tokens are counted per UTC day. Refreshes and staff requests stop at `daily-token-budget`; generation for readers stops at `daily-token-hard-limit`.
- **Per reader:** each reader may start `max-generations-per-user-per-day` (30) generations. Reading what exists costs nothing.

**Reports:** readers report a section; staff see open reports and keep it or regenerate it.

## Trips and itineraries

**Plans:** a trip plan belongs to a user, or to a group when created with `groupId`. Its travellers are that user, or the group's members: the group's license counts within its plans, and a member's own license doesn't open another group's.
- **What a plan holds:** title, dates (at most `max-trip-days`, 30), adults and children, budget (`BUDGET`, `MODERATE`, `LUXURY`), pace (`RELAXED`, `BALANCED`, `PACKED`), interests, notes and language.
- **Places:** up to `max-places` (10) destinations, plus must-sees; every one must be listed.

**Writing an itinerary:**
- **The job:** `POST .../itineraries` sends the `itinerary` task (a strong model, strict schema) once its transaction commits.
- **What the model gets:** the plan, its destinations, and up to `candidates-per-place` (25) of the best known places within each, with their IDs. Each item may link to one of them.
- **Checking the answer:** a place ID the model made up, or one that is no longer listed, is dropped from its item. Days past the trip's end are dropped.
- **One at a time:** a plan has at most one itinerary `GENERATING`.

**Quota:**
- **Monthly limit:** each itinerary takes one unit of the owner's monthly quota, the largest `AI_ITINERARIES_PER_MONTH` among its current subscriptions (a number, or `unlimited`; none means no itineraries).
- **Group plans:** they count against the group, whoever asks.
- **Failures:** a failed itinerary, or one whose answer is over `pending-timeout-minutes` (30) late, gives its unit back.
- **Token limits:** the day's token hard limit and the user's generation share apply as for content.

**Afterwards:**
- **Rewriting a day:** travellers rewrite one day (`itinerary-day`, optionally with instructions such as "more food, less walking"). Day rewrites are free of quota. A failed or overdue rewrite leaves the day as it was.
- **Editing:** travellers reorder, add and remove items by hand.
- **Version:** an itinerary starts at `version` 0 when written. Each edit and each day rewritten adds one, and the response carries the new `version` and `updatedAt`, so clients can tell a newer copy from an older one. It counts changes, not itineraries: number a plan's itineraries by `createdAt`.

**Delivery:** when an itinerary is `READY` or `FAILED`, this service publishes `ItineraryFinishedEvent` to `destination.itinerary.finished.exchange`, and a push to whoever asked. Then:
- **api-chat** sends `ITINERARY_FINISHED` to every traveller's socket;
- **api-user** emails the requester `ITINERARY_READY` with a link to `plan-url` (READY only);
- **polling:** clients without these can poll `GET /itineraries/{id}`.

**Live changes:** every other change to a trip is published once its transaction commits, with the travellers of that moment (the plan's user, or its group's members as this service last heard of them).
- **Plans:** `TripPlanChangedEvent` (with `isCreated`) on create and update, and `TripPlanDeletedEvent` on delete, each with a `changedAt` in microseconds for consumers' copies.
- **Everything else:** `TripActivityEvent`, which api-chat sends to each traveller's socket as `TRIP_UPDATED`. Events about an item, place or proposal carry `planTitle` and `itemTitle` (the item's title, the destination's name or the proposal's summary), so a feed or notification can say what changed without fetching it.

| `type` | When | `actorUserId` | `targetId` | `params` |
|---|---|---|---|---|
| `PLAN_UPDATED` | a plan's details are saved | the traveller | the plan | `title`, `startDate`, `endDate`, `placeIds` (comma-separated) |
| `PLAN_DELETED` | a plan is deleted, to the travellers it had | who deleted it | the plan | `title` |
| `ITINERARY_STARTED` | an itinerary is asked for | the traveller | the itinerary | `planTitle` |
| `ITINERARY_EDITED` | items reordered, added or removed | the traveller | the item added or removed; none for a reorder | `dayNumber`, `version`, `planTitle`, and `itemTitle` for an item added or removed |
| `DAY_REWRITE_STARTED` | a day's rewrite is asked for | the traveller | the day | `dayNumber` |
| `DAY_REWRITTEN` | the answer is applied | none | the day | `dayNumber`, `version` |
| `DAY_REWRITE_FAILED` | the answer failed, or none came in time | none | the day | `dayNumber` |
| `VOTE_CHANGED` | a vote cast, changed or taken back | the voter | the item, place or proposal | `targetType`, `up`, `down`, `planTitle`, `itemTitle` |
| `COMMENT_CREATED` | a comment or reply written | the author | the comment | `itemId`, `dayNumber`, `planTitle`, `itemTitle`, `preview` (the first 140 characters) |
| `COMMENT_UPDATED`, `COMMENT_DELETED` | a comment edited or deleted | who did it | the comment | `itemId`, `dayNumber`, `planTitle`, and `itemTitle` unless the comment waits on its day |
| `PROPOSAL_CREATED` | Huddle AI proposed a change | who asked | the proposal | `proposalType`, `dayNumber`, `conversationId` |
| `PROPOSAL_APPLIED` | a traveller applied it | the traveller | the proposal | `dayNumber`, `version`, `proposalType` |
| `PROPOSAL_REJECTED` | a traveller rejected it | the traveller | the proposal | `proposalType` |
| `PROPOSAL_STALE` | applying found its day changed | the traveller | the proposal | `proposalType` |
| `PROPOSAL_EXPIRED` | 48 hours passed, found by the job or a traveller | none | the proposal | `proposalType` |

api-chat also pushes `COMMENT_CREATED` to the group's travellers, and keeps some types in the activity feed (see its docs).

## Sharing

A traveller shares a written itinerary with people outside the trip through a public link.

- **The link:** `POST /itineraries/{id}/share` returns `{token, url, createdBy, createdAt}`, where `url` is `share-url` with the token (`http://localhost:3000/shared/{token}`). The token is 32 random bytes, URL-safe, kept in `destination_itinerary_shares`. An itinerary has one live link (a partial unique index), so asking again returns it. `DELETE` revokes it, and sharing again afterwards makes a new one.
- **Reading it:** `GET /api/v1/destinations/shared-itineraries/{token}` needs no token and no license; the gateway and this service let it through, and the link's token is the credential. It returns `{planTitle, startDate, endDate, destinations, summary, days: [{dayNumber, date, title, summary, items: [{timeOfDay, title, description, place, durationMinutes, tips}]}], version, updatedAt}`: the itinerary as it is now, edits included.
- **Left out:** the travellers and who asked, the plan's notes, budget, interests and group, votes and comments, and hidden or deleted places.
- **Gone:** a revoked link, or one whose itinerary or plan was deleted, answers `404`.

## Votes and comments

**Votes:** a traveller votes an item of any of the plan's itineraries (`ITINERARY_ITEM`), one of the plan's destinations (`PLAN_PLACE`, by place ID), or an open Huddle AI proposal of the plan (`PROPOSAL`), up (1) or down (-1).
- **Once each:** voting again replaces the vote, and the same vote again changes nothing and publishes nothing. A partial unique index keeps one live vote per user and target, and a first vote is one `INSERT … ON CONFLICT`, so two at once end as one.
- **Advisory:** votes never reorder or apply anything.
- **In itineraries:** each item carries `votes {up, down, mine, voterIds}`, `voterIds` being up to 10 voters, the most recent first, and `commentCount`.
- **Pending:** `/me/votes/pending` lists, for each plan not yet over (the user's own, or a group's with `groupId`), the items of its latest ready itinerary the user hasn't voted on.
- **Proposals:** a `PROPOSAL` vote needs the proposal to be the plan's and still `PROPOSED` (`422` otherwise); votes already cast stay once it is decided. A proposal's votes come with it in `GET /assistant-proposals/{id}` and the plan's proposal list.

**Comments:** on an item, 1 to 2,000 characters; a reply's parent is a comment on the same item that is not a reply itself.
- **Deleting:** keeps the row: the comment shows with `isDeleted` and no text, so replies keep their place. Only live comments count in `commentCount`.
- **Reports:** as for reviews: one per traveller, not one's own; three open reports hide the comment (`app.destination.social.review-auto-hide-reports`). Travellers then see `isHidden` without the text; staff see the text and why, and keep or hide it, which settles every open report.

**Following places:** when a day is rewritten or an item removed or added (`ItineraryItemSuccession`), in the same transaction:
- each removed item hands its votes and comments to the new item on that day with the same place, the first one if several;
- a removed item with no such successor loses its votes (the rows stay, deleted), and its comments stay on the day with `itemId` null, keeping `dayNumber` and `placeId`;
- an item added to a day takes back the comments waiting there for its place.

**Deleted users:** their votes are deleted, and their comments emptied and marked deleted, with no author.

## Huddle AI

Questions from group chats arrive as `AssistantRequestedEvent` (see api-chat). Each is taken once, by its `requestId`, and kept in `destination_assistant_requests` while the worker answers.

**Checks, in order:** the asker is a member of the group (`NOT_A_MEMBER`), the group's license opens the service (`NO_LICENSE`), and the day's tokens are under the hard limit and the asker within their daily share of generations (`BUDGET`, counted as for content). A refusal answers `UNAVAILABLE` with that reason. The itinerary quota isn't used.

**Context:** the plan asked about if it is the group's, otherwise the group's next trip not yet over; its latest `READY` itinerary with every item's ID and place; the same offered places as an itinerary job; the chat's recent messages, by a short handle rather than a name; and the question. Without a plan it only talks.

**The job:** task `group-assistant` (`gpt-4.1` in the worker's config), with a strict schema: `{reply, proposal}`, the proposal being null or `{type, itineraryId, dayNumber, summary, items, removeItemIds, placeIds}` with items shaped as an itinerary's (`timeOfDay`, not clock times).

**What is kept of a proposal:**
- **Types:** `REPLACE_DAY` (every item of the new day), `ADD_ITEMS` (items to add at the day's end), `REMOVE_ITEMS` (items of that day to take off), `SUGGEST_PLACES` (places to consider).
- **Holds only what the trip has:** a change must name the itinerary it was shown and one of its days; items keep a place only if it is known and listed, at most 12 items; removals only of that day's items; suggestions only of listed places. With nothing left, or an unknown type, the proposal is dropped and the reply stays.
- **Kept with it:** its summary, the itinerary's `version` and a fingerprint of the day (a hash of its items and their order), and for `REPLACE_DAY` the straight-line kilometres between the day's places before and after, from their coordinates. It publishes `PROPOSAL_CREATED`.
- **The reply:** `AssistantRepliedEvent` `READY` with the text (at most 1,200 characters; the summary when the text is empty) and the proposal's ID and summary. A failed or unreadable answer, or one with neither text nor proposal, is `FAILED`. A late or repeated answer only counts its tokens.

**Deciding:** any traveller of the plan applies or rejects an open (`PROPOSED`) proposal, and votes on it (`targetType` `PROPOSAL`).
- **Apply:** refused with `409` and the proposal marked `STALE` when the day's fingerprint changed (an edit, a rewrite, another proposal); `SUGGEST_PLACES` has nothing to apply (422). Otherwise the day changes in one step, votes and comments follow their places as for a rewrite, the `version` goes up once, and `PROPOSAL_APPLIED` is published.
- **Reject:** marks it `REJECTED` and publishes `PROPOSAL_REJECTED`.
- **Expiry:** after 48 hours a proposal is `EXPIRED`, by the maintenance job or when someone tries to apply or reject it (`409`).
- **Every outcome is published:** `PROPOSAL_APPLIED`, `PROPOSAL_REJECTED`, `PROPOSAL_STALE` (by whoever tried to apply it; the refusal doesn't roll back, so the status and the event are kept) and `PROPOSAL_EXPIRED` (by nobody), each with the proposal as `targetId`. api-chat shows the outcome on the message that carried the proposal.
- **Listing:** `GET /trip-plans/{planId}/assistant-proposals` pages a plan's proposals newest first, by status, so the chat's open votes and the itinerary need no proposal IDs from messages.

**Reminders:** a group's admin reminds a member of the plan's group who has no nationality on record. Not themselves, not someone outside the group, and not twice for the same trip within 24 hours (`429`). It publishes `TravelDocumentsReminderRequestedEvent` for api-user's email and a push from here, with `type` `TRAVEL_DOCUMENTS_REMINDER`.

## Visas

**Rules:** one row per passport and destination, from the [passport-index dataset](https://github.com/ilyankou/passport-index-dataset) (MIT).
- **Requirements:** `CITIZEN`, `VISA_FREE` (with days when known), `VISA_ON_ARRIVAL`, `ETA`, `E_VISA`, `VISA_REQUIRED`, `NO_ADMISSION`, from least to most effort.
- **Loading:** staff queue an import, and `ImportJobRunner` downloads `visas.dataset-url` and upserts it. One import runs at a time. Rows with values it doesn't know (the old `covid ban`) are skipped and counted.
- **Removing:** a download of at least `min-rules-for-full-import` (30,000) rows also removes the pairs the dataset dropped. A smaller one removes nothing, as it may have been cut short.
- **Freshness:** the original repository was archived in January 2025, so point `DESTINATION_VISA_DATASET_URL` at a maintained fork in the same `Passport,Destination,Requirement` ISO2 format.

**Travellers' documents:** nationalities and residence permits come from api-user (`UserTravelDocumentsUpdatedEvent`). The latest `changedAt` wins. On `UserDeletedEvent` they are emptied, and the row stays so a late update can't bring them back. No document numbers are kept.

**A trip's checks:**
- **Who and where:** for each traveller, and each country the plan's places are in.
- **The rule:** the traveller's easiest passport, which is also shown against each of their nationalities.
- **Permits:** residence permits count only if valid until the trip ends.
- **No guidance needed:** a citizen's check is `NOT_NEEDED`, and a traveller without a nationality is `isMissingDocuments`.
- **Who sees whom:** a group's admins and staff see every traveller with their documents; members see only themselves.

**Guidance:**
- **The job:** the `visa-guidance` task (a strong model, with web search) explains the case. It is given the passport, destination, the dataset's rule and the permit countries.
- **What comes back:** steps, documents, costs, processing time, stay limit, what the permits change, official links, and warnings where official sources differ from the dataset.
- **Shared:** guidance is keyed by destination, passport, requirement, permit countries and language, so it holds nothing about any one traveller and is written once for everyone in the same case.
- **Lifecycle and limits:** like content: `GENERATING` until answered, fresh for `guidance-fresh-days` (30), retried after `retry-failed-after-minutes` (60), given up on after `pending-timeout-minutes` (30). The daily token hard limit and each user's generation share apply.
- **Disclaimer:** every response carries one, saying the guidance is AI-written and not legal advice.

## Favourites, visited places and reviews

**Marks:** a user's favourites and visited places (with an optional visit date) are theirs alone. Marking twice is harmless. A merged place's mark goes on the place it went into. Hidden and deleted places drop out of the lists while they are hidden.

**Reviews:**
- **One each:** one review per user and place, rated 1 to 5, with an optional title, text and visit date. Writing again rewrites it; deleting it frees the place for a new one.
- **Summary:** count, average to one decimal, and how many give each rating, all over the visible reviews.
- **Reports:** users report others' reviews, once each. At `review-auto-hide-reports` (3) open reports the review is hidden until staff settle the reports, keeping or hiding it. Staff can also hide or show any review.
- **Hidden reviews:** shown only to their author (with the reason) and staff. An author's edit doesn't unhide one.

## Questions about a place

- **Asking:** `POST .../questions` sends the `place-question` task (a strong model, with web search), with the place's facts and the question. Questions are limited to `max-question-length` (1,000). They stop, with `429`, when the day's AI budget is spent (`AI_PAUSED`) or the asker used their daily share (`AI_DAILY_LIMIT`).
- **The answer:** `answer`, `tips`, `caveats` and the cited pages. The model is told to stay on the trip.
- **Private and limited:** each question and answer is the asker's alone. The daily token hard limit and each user's generation share apply. An answer over `question-pending-timeout-minutes` (30) late fails the question.

## Semantic search

- **Place embeddings:** `ContentJobs` (every 10 minutes) sends a batch of up to `embedding-batch-size` (200) listed places to the openai worker (`place-embedding`) while the day's bulk budget lasts. Each place is described in English: name, kind, breadcrumb, other names, categories, tags, and its English overview's summary, highlights and "good for". Vectors are stored in pgvector (`vector(1536)`, HNSW cosine index).
- **Keeping them fresh:** a place is checked again when it or its English overview changes. If the text's hash is unchanged it isn't sent. A vector of the wrong length, or a failed or overdue job, leaves the place to be sent again.
- **Queries:** `GET /places/semantic?q=` normalises the query, then embeds it once (`query-embedding`) and caches it. A new query answers `GENERATING`, so ask again in a moment; after that the same query is answered from the cache.
- **Results:** listed places, nearest in meaning first, with a similarity from 0 to 1. They can be narrowed to a country, kind or subtree. With narrow filters, the index's approximate scan may return fewer than `limit`.
- **Similar places:** `GET /places/{id}/similar` uses the place's own vector, optionally within its country, and answers `GENERATING` until the place is embedded.
- **Dimensions:** `embedding-dimensions` must match the column; changing the embedding model to one with another length means changing the column and embedding again.

## Errors

Every error has the body and general codes described in [common](../../common/docs/README.md#error-responses). This service's own codes:

| `code` | Status | When |
|---|---|---|
| `ITINERARY_IN_PROGRESS` | 422 | asking for an itinerary while one is being written for the plan |
| `NO_LICENSE` | 422 | asking for an itinerary when no current license of the plan's owner includes AI itineraries |
| `QUOTA_USED_UP` | 422 | asking for an itinerary when this month's are used up |
| `DAY_REWRITE_IN_PROGRESS` | 422 | rewriting, reordering or applying a proposal to a day that is being rewritten |
| `AI_PAUSED` | 429 | asking for an itinerary or a question's answer when the service's AI budget for today is spent, for everyone |
| `AI_DAILY_LIMIT` | 429 | asking for an itinerary or a question's answer when the caller used today's AI requests |
| `ITINERARY_NOT_READY` | 422 | changing an itinerary that is still being written or failed |
| `PROPOSAL_CLOSED` | 422 | applying or rejecting a proposal that is no longer PROPOSED |
| `PROPOSAL_STALE` | 409 | applying a proposal whose day changed since; it becomes STALE |
| `PROPOSAL_EXPIRED` | 409 | applying or rejecting a proposal after 48 hours; it becomes EXPIRED |
| `DOCUMENTS_ALREADY_ENTERED` | 422 | a travel documents reminder to someone who entered theirs |
| `REMINDER_TOO_SOON` | 429 | a travel documents reminder to the same traveller on the same trip within 24 hours |

Every daily or time-based limit answers `429`, its code saying which: `AI_PAUSED` and `AI_DAILY_LIMIT` reset at midnight UTC, `REMINDER_TOO_SOON` 24 hours after the last reminder. Business rules answer `422`.

Other refusals (dates, places, votes, comments) answer `RULE_BROKEN` with a message. Access is refused with 403 `ACCESS_DENIED`, whether the caller has no license or is not a member.

## Messages

| | Message | Queue |
|---|---|---|
| consumes | `CountryCreatedEvent`, `CountryDisabledEvent`, `CountryDeletedEvent` | api-platform's country queues, which nobody else reads |
| consumes | `LicenseSubscriptionActivatedEvent`, `LicenseSubscriptionEndedEvent` | their `.destination` queues, bound to the fanout exchanges |
| consumes | `LicenseSubscriptionRenewedEvent`, `LicenseEntitlementsChangedEvent` | their own queues, which nobody else reads |
| consumes | `GroupMembership*`, `GroupDisabledEvent`, `GroupDeletedEvent` | their `.destination` queues |
| publishes | `AiTextRequestedEvent` | `ai.text.requested.queue`, once its transaction commits |
| consumes | `AiTextCompletedEvent` | `ai.text.completed.destination.queue`; tasks `itinerary*` go to itineraries, `visa-guidance` to visas, `group-assistant` to Huddle AI, `place-question` to questions, the rest to content |
| consumes | `AssistantRequestedEvent` | `chat.assistant.requested.queue`, from api-chat |
| publishes | `AssistantRepliedEvent` | `destination.assistant.replied.queue` (api-chat), once its transaction commits |
| consumes | `UserTravelDocumentsUpdatedEvent` | `user.travel.documents.updated.queue` |
| consumes | `UserDeletedEvent` | `user.deleted.destination.queue`, bound to the fanout exchange; forgets the user's documents, marks, reviews, questions and votes, and empties their comments |
| publishes | `AiEmbeddingRequestedEvent` | `ai.embedding.requested.queue`, once its transaction commits |
| consumes | `AiEmbeddingCompletedEvent` | `ai.embedding.completed.destination.queue` |
| publishes | `ItineraryFinishedEvent` | `destination.itinerary.finished.exchange` (api-chat, api-user), once its transaction commits |
| publishes | `TripPlanChangedEvent`, `TripPlanDeletedEvent` | `destination.trip-plan.changed.exchange` and `destination.trip-plan.deleted.exchange` (api-chat, api-expense), once their transaction commits |
| publishes | `TripActivityEvent` | `destination.trip.activity.exchange` (api-chat), once its transaction commits |
| publishes | `TravelDocumentsReminderRequestedEvent` | `destination.travel-documents.reminder.requested.queue` (api-user), once its transaction commits |
| publishes | `SendPushRequest` | `notification.push.queue`, to whoever asked for the itinerary, and to a traveller reminded to enter their documents |

An end that arrives before its activation is kept, so the activation can't reopen access.

## Settings

| Property | Env | Default | Meaning |
|---|---|---|---|
| `app.destination.access-entitlement` | `DESTINATION_ACCESS_ENTITLEMENT` | `DESTINATIONS` | the entitlement that opens the service |
| `app.destination.access-grace-hours` | `DESTINATION_ACCESS_GRACE_HOURS` | 48 | access past a period's end |
| `app.destination.max-radius-km` | | 500 | the largest radius a search may ask for |
| `app.destination.photos.bucket` | `DESTINATION_PHOTOS_BUCKET` | empty | bucket for copies of photos; empty shows them from Commons |
| `app.destination.import.user-agent` | `DESTINATION_IMPORT_USER_AGENT` | a placeholder | sent to Wikimedia; set it to name you and a contact |
| `app.destination.import.languages` | | en, de, fr, es, it, pt, ro, nl, pl | names imported, besides each country's own languages |
| `app.destination.import.*` | | see `application.yml` | thresholds, limits, pacing, retries and timeouts |
| `app.destination.content.daily-token-budget` | `DESTINATION_AI_DAILY_TOKEN_BUDGET` | 2,000,000 | tokens a UTC day before refreshes and staff requests wait |
| `app.destination.content.daily-token-hard-limit` | `DESTINATION_AI_DAILY_TOKEN_HARD_LIMIT` | 5,000,000 | tokens a UTC day before readers' generations wait too |
| `app.destination.content.max-generations-per-user-per-day` | `DESTINATION_AI_MAX_GENERATIONS_PER_USER` | 30 | generations one reader may start per UTC day |
| `app.destination.content.*` | | see `application.yml` | freshness per section, retry and timeout delays, refresh batch |
| `app.destination.trips.itinerary-quota-entitlement` | `DESTINATION_ITINERARY_QUOTA_ENTITLEMENT` | `AI_ITINERARIES_PER_MONTH` | the entitlement holding the monthly itinerary quota |
| `app.destination.trips.plan-url` | `DESTINATION_PLAN_URL` | `http://localhost:3000/trips/{planId}` | the plan's page, linked from push and email |
| `app.destination.trips.share-url` | `DESTINATION_SHARE_URL` | `http://localhost:3000/shared/{token}` | the page an itinerary's public link opens |
| `app.destination.visas.dataset-url` | `DESTINATION_VISA_DATASET_URL` | the passport-index tidy ISO2 CSV | where the visa rules are downloaded from |
| `app.destination.visas.*` | | see `application.yml` | full-import threshold, guidance freshness, retry and timeouts |
| `app.destination.social.*` | | see `application.yml` | reports that hide a review or an itinerary comment, question length and timeout |
| `app.destination.search.embedding-model` | `DESTINATION_EMBEDDING_MODEL` | empty | the embedding model; empty for the worker's own |
| `app.destination.search.*` | | see `application.yml` | dimensions, batch size, timeouts, the most results |
| `app.destination.trips.*` | | see `application.yml` | trip length, places per plan, candidates per destination, timeout |

## Testing

`mvn test` runs the unit tests, with no Docker: the Wikidata and Commons clients and the visa dataset download against mocked HTTP (parsing, pacing, retries, the licence filter), the visa dataset parser, entitlement and quota parsing, quota months (`QuotaPeriodTest`), the destination policy, import naming and the architecture rules. `mvn verify` adds the integration tests, against the project's PostGIS and pgvector image (built once from `docker/postgres` as `triphuddle/postgres-test`; failsafe passes it to test-support), with Flyway building the schema and Hibernate validating it. Wikimedia and the visa dataset are mocks, the clock can be moved, RabbitMQ is replaced by a recorder, and the AI worker is answered by hand through `AiReplyListener`:

- `PlacesIT`: access with the user's or the group's license and its 48 hours of grace (DST-1); the tree, unique slugs and IDs, moves, merges, hiding and deleting (DST-2); search by any name, accents and typos, distance, map areas, subtrees and ranking (DST-4).
- `ShareIT`: sharing, the same link again, reading it without signing in and without people or notes, the itinerary as it is now, revoking, deleted plans, who may share, and unwritten itineraries (DST-20).
- `AccessIT`: the caller's own access and this month's itineraries, each of their groups' and never another's, unlimited and missing quotas, the grace and its end (DST-17).
- `ImportsAndCategoriesIT`: imports of regions, cities and notable places with photos, again over existing places, and their failures (DST-3); photos and the category tree.
- `ContentIT`: content written once per place, section and language and shared, the English stand-in, failures, refreshes, late answers, the daily budget, the hard limit and each reader's share, reports and regeneration (DST-5).
- `TripsIT`: plans' limits, owners and groups; itineraries linking only known places, the quota taken and given back, overdue jobs, day rewrites and edits (DST-6); the version and `updatedAt` after each change (DST-11); the plan and activity events and who they name (DST-12); plan changes and deletions, itineraries asked for, and the titles events carry (DST-18), with `VotesCommentsAndRemindersIT`.
- `VisasIT`: the rule import, each traveller's easiest passport, permits lasting the trip, who sees whom, shared guidance, retries and limits (DST-7).
- `VotesCommentsAndRemindersIT`: votes cast, changed and taken back, their targets, racing first votes, following places and pending votes (DST-13); threads, paging, edits, deletes, reports and staff settling them, comments following, waiting for and coming back with their places, and deleted users (DST-14); reminders, their once-a-day limit and who may send or get them (DST-15).
- `AssistantIT`: who may ask and the refusals, the context, failed and late answers, proposals kept or dropped, applying each type, voting, rejecting, stale days and expiry (DST-16); listing by status and page, and the stale and expired events (DST-19).
- `SocialAndSemanticIT`: favourites and visits, one review per user and place, three reports hiding a review, questions (DST-8); place and query embeddings, the cache, similar places and retries (DST-9); and forgetting a deleted user (DST-10).

Each integration test empties the `destination_*` tables afterwards. Coverage is enforced: 85% of lines and 75% of branches, unit and integration tests together, excluding DTOs and MapStruct's generated code.

## Schema

Flyway's [V1](../src/main/resources/db/migration/V1__create_destination_schema.sql) creates the extensions, the tables, and what JPA doesn't map: the `geo` column, `destination_norm()` and the search indexes, the visa rules, AI usage and embedding tables, and the partial unique indexes. A database whose tables existed before the migrations is baselined at `V1`, so it skips it. [V2](../src/main/resources/db/migration/V2__add_itinerary_version.sql) adds the itineraries' `version`, [V3](../src/main/resources/db/migration/V3__create_votes_comments_and_reminders.sql) the votes (with their partial unique index), the itinerary comments and their reports, and the visa reminders, [V4](../src/main/resources/db/migration/V4__create_assistant_tables.sql) Huddle AI's requests and proposals, and [V5](../src/main/resources/db/migration/V5__create_itinerary_shares.sql) the itineraries' public links, with a partial unique index for one live link per itinerary. It needs PostGIS and pgvector: docker-compose now builds `docker/postgres`, which adds pgvector to `postgis/postgis:16-3.4` (from the PostgreSQL apt archive, as that image is on Debian bullseye). Run `docker compose build postgres` and recreate the container; the data volume carries over; on an existing volume, also run `CREATE DATABASE jobbie_giggle_destination;`.

### Constraints added later

A category's slug is unique among categories not deleted, and a place has one row per content section and language. Run these on databases created before they were added; skip the second if your schema already has a unique constraint on those columns. V1 creates them; `ddl-auto: validate` doesn't check unique constraints, so run these by hand on a database baselined at `V1`. Creating one fails if duplicates already exist, so run the check query first and settle any rows it returns.

```sql
-- Check: each should return no rows.
SELECT slug FROM destination_categories WHERE deleted_at IS NULL GROUP BY slug HAVING count(*) > 1;
SELECT place_id, section, language_code FROM destination_place_contents
GROUP BY place_id, section, language_code HAVING count(*) > 1;

CREATE UNIQUE INDEX IF NOT EXISTS uk_category_slug
    ON destination_categories (slug) WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uk_place_content_place_section_language_code
    ON destination_place_contents (place_id, section, language_code);
```
