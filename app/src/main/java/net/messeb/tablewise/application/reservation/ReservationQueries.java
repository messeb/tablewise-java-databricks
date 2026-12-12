package net.messeb.tablewise.application.reservation;

import java.util.List;
import net.messeb.tablewise.application.UseCase;
import net.messeb.tablewise.domain.reservation.Reservation;
import net.messeb.tablewise.domain.reservation.ReservationId;
import net.messeb.tablewise.domain.reservation.ReservationRepository;
import net.messeb.tablewise.domain.restaurant.Restaurant;
import net.messeb.tablewise.domain.restaurant.RestaurantId;
import net.messeb.tablewise.domain.restaurant.RestaurantRepository;

/** Read side for restaurants and reservations. */
@UseCase
public class ReservationQueries {

    private final RestaurantRepository restaurants;
    private final ReservationRepository reservations;

    public ReservationQueries(RestaurantRepository restaurants, ReservationRepository reservations) {
        this.restaurants = restaurants;
        this.reservations = reservations;
    }

    public List<Restaurant> restaurants() {
        return restaurants.findAll();
    }

    public Restaurant restaurant(String id) {
        return restaurants.require(RestaurantId.of(id));
    }

    public Reservation reservation(ReservationId id) {
        return reservations.require(id);
    }

    public List<Reservation> search(ReservationRepository.Criteria criteria) {
        return reservations.search(criteria);
    }
}
