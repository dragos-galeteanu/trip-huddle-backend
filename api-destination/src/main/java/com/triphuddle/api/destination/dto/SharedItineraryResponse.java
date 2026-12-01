package com.triphuddle.api.destination.dto;

import com.triphuddle.api.destination.entity.TimeOfDay;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * An itinerary as anyone with its link sees it: the trip's title, dates, places and days, without the travellers,
 * the plan's notes and budget, votes or comments.
 *
 * @param planTitle the trip's title
 * @param startDate its first day
 * @param endDate its last day
 * @param destinations the trip's destinations
 * @param summary the itinerary's summary
 * @param days its days, in order
 * @param version the itinerary's version, which goes up with every change
 * @param updatedAt when it last changed
 */
public record SharedItineraryResponse(
        String planTitle,
        LocalDate startDate,
        LocalDate endDate,
        List<PlaceRef> destinations,
        String summary,
        List<Day> days,
        int version,
        Instant updatedAt
) {

    /**
     * A day of the trip.
     *
     * @param dayNumber its number, from 1
     * @param date its date
     * @param title its title
     * @param summary its summary
     * @param items what to do, in order
     */
    public record Day(int dayNumber, LocalDate date, String title, String summary, List<Item> items) {
    }

    /**
     * Something to do on a day.
     *
     * @param timeOfDay MORNING, AFTERNOON or EVENING
     * @param title what it is
     * @param description more about it
     * @param place where, when it is a known place
     * @param durationMinutes how long, when known
     * @param tips advice for it
     */
    public record Item(TimeOfDay timeOfDay, String title, String description, PlaceRef place,
                       Integer durationMinutes, String tips) {
    }
}
