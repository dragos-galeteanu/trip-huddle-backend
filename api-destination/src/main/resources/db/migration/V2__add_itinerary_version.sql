-- How many times an itinerary was changed since it was written: reordered, added to, removed from or a day rewritten.
-- Clients compare it to drop live updates older than the copy they hold.

alter table destination_itineraries add column version integer not null default 0;
