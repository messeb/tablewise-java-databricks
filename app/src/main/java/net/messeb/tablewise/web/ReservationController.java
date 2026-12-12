package net.messeb.tablewise.web;

import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import net.messeb.tablewise.application.reservation.BookTable;
import net.messeb.tablewise.application.reservation.ChangeReservationStatus;
import net.messeb.tablewise.application.reservation.ReservationQueries;
import net.messeb.tablewise.domain.reservation.ReservationId;
import net.messeb.tablewise.domain.reservation.ReservationRepository.Criteria;
import net.messeb.tablewise.domain.reservation.ReservationStatus;
import net.messeb.tablewise.domain.restaurant.RestaurantId;
import net.messeb.tablewise.web.dto.BookingRequest;
import net.messeb.tablewise.web.dto.ReservationView;
import net.messeb.tablewise.web.dto.RestaurantView;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ReservationController {

    private static final Map<String, ReservationStatus> ACTIONS = Map.of(
            "confirm", ReservationStatus.CONFIRMED,
            "seat", ReservationStatus.SEATED,
            "complete", ReservationStatus.COMPLETED,
            "cancel", ReservationStatus.CANCELLED,
            "no-show", ReservationStatus.NO_SHOW);

    private final BookTable bookTable;
    private final ChangeReservationStatus changeStatus;
    private final ReservationQueries queries;

    public ReservationController(BookTable bookTable, ChangeReservationStatus changeStatus, ReservationQueries queries) {
        this.bookTable = bookTable;
        this.changeStatus = changeStatus;
        this.queries = queries;
    }

    @GetMapping("/restaurants")
    public List<RestaurantView> restaurants() {
        return queries.restaurants().stream().map(RestaurantView::of).toList();
    }

    @GetMapping("/reservations")
    public List<ReservationView> search(@RequestParam(required = false) String restaurantId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) ReservationStatus status,
            @RequestParam(defaultValue = "100") int limit) {
        RestaurantId restaurant = restaurantId == null || restaurantId.isBlank() ? null : RestaurantId.of(restaurantId);
        return queries.search(new Criteria(restaurant, date, status, limit)).stream().map(ReservationView::of).toList();
    }

    @GetMapping("/reservations/{id}")
    public ReservationView get(@PathVariable String id) {
        return ReservationView.of(queries.reservation(ReservationId.of(id)));
    }

    @PostMapping("/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationView create(@Valid @RequestBody BookingRequest request) {
        return ReservationView.of(bookTable.book(request.toCommand()));
    }

    @PostMapping("/reservations/{id}/{action}")
    public ReservationView change(@PathVariable String id, @PathVariable String action) {
        ReservationStatus target = ACTIONS.get(action);
        if (target == null) {
            throw new IllegalArgumentException("Unknown action '" + action + "'. Use one of " + ACTIONS.keySet());
        }
        return ReservationView.of(changeStatus.change(ReservationId.of(id), target));
    }
}
