package net.messeb.tablewise.application.reservation;

import java.lang.System.Logger.Level;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import net.messeb.tablewise.application.UseCase;
import net.messeb.tablewise.application.port.AiAssistant;
import net.messeb.tablewise.application.port.EventOutbox;
import net.messeb.tablewise.application.port.NoShowRiskModel;
import net.messeb.tablewise.application.port.Transactions;
import net.messeb.tablewise.domain.reservation.BookingPolicy;
import net.messeb.tablewise.domain.reservation.BookingRejectedException;
import net.messeb.tablewise.domain.reservation.Channel;
import net.messeb.tablewise.domain.reservation.Guest;
import net.messeb.tablewise.domain.reservation.NoShowRiskFactors;
import net.messeb.tablewise.domain.reservation.PartySize;
import net.messeb.tablewise.domain.reservation.Reservation;
import net.messeb.tablewise.domain.reservation.ReservationId;
import net.messeb.tablewise.domain.reservation.ReservationRepository;
import net.messeb.tablewise.domain.reservation.RiskScore;
import net.messeb.tablewise.domain.restaurant.Restaurant;
import net.messeb.tablewise.domain.restaurant.RestaurantId;
import net.messeb.tablewise.domain.restaurant.RestaurantRepository;

/**
 * Books a table: checks the booking policy and capacity, scores the no-show risk, stores the
 * reservation with its CREATED event and drafts a confirmation.
 */
@UseCase
public class BookTable {

    private static final System.Logger LOG = System.getLogger(BookTable.class.getName());
    private static final int MAX_ALTERNATIVES = 3;

    private final RestaurantRepository restaurants;
    private final ReservationRepository reservations;
    private final EventOutbox outbox;
    private final NoShowRiskModel riskModel;
    private final AiAssistant ai;
    private final Transactions transactions;
    private final BookingPolicy policy;
    private final BookingSettings settings;
    private final Clock clock;

    public BookTable(RestaurantRepository restaurants, ReservationRepository reservations, EventOutbox outbox,
            NoShowRiskModel riskModel, AiAssistant ai, Transactions transactions, BookingPolicy policy, BookingSettings settings,
            Clock clock) {
        this.restaurants = restaurants;
        this.reservations = reservations;
        this.outbox = outbox;
        this.riskModel = riskModel;
        this.ai = ai;
        this.transactions = transactions;
        this.policy = policy;
        this.settings = settings;
        this.clock = clock;
    }

    public Reservation book(BookTableCommand command) {
        Restaurant restaurant = restaurants.require(RestaurantId.of(command.restaurantId()));
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime time = command.reservationTime().withSecond(0).withNano(0);
        PartySize partySize = PartySize.of(command.partySize());

        policy.checkBookable(restaurant, partySize, time, now);
        if (!hasRoom(restaurant, partySize, time)) {
            throw new BookingRejectedException(restaurant.name() + " is fully booked at " + time.toLocalTime(),
                    alternatives(restaurant, partySize, time, now));
        }

        Guest guest = Guest.of(command.guestName(), command.guestEmail());
        Channel channel = command.channel() == null ? Channel.WEB : command.channel();
        RiskScore risk = riskModel.score(NoShowRiskFactors.of(partySize, time, now, channel, reservations.historyOf(guest.id())));
        Reservation reservation = Reservation.book(ReservationId.newId(), restaurant.id(), guest, partySize, time, channel,
                command.specialRequests(), risk, policy, clock.instant());

        transactions.run(() -> {
            // check again inside the transaction to keep the race window small
            if (!hasRoom(restaurant, partySize, time)) {
                throw new BookingRejectedException(restaurant.name() + " was just booked out at " + time.toLocalTime());
            }
            reservations.add(reservation);
            outbox.append(reservation.pullEvents());
        });
        LOG.log(Level.INFO, "Booked {0} at {1} for {2} (risk {3}, {4})", reservation.id(), restaurant.id(), time,
                risk.probability(), reservation.status());
        attachConfirmation(reservation, restaurant);
        return reservation;
    }

    private void attachConfirmation(Reservation reservation, Restaurant restaurant) {
        if (!settings.generateConfirmation()) return;
        try {
            reservation.attachConfirmationMessage(ai.draftConfirmation(reservation, restaurant));
            reservations.update(reservation);
        } catch (RuntimeException e) {
            // the booking stands; the confirmation text is a nice-to-have
            LOG.log(Level.WARNING, "No confirmation message for {0}: {1}", reservation.id(), e.getMessage());
        }
    }

    private boolean hasRoom(Restaurant restaurant, PartySize partySize, LocalDateTime time) {
        BookingPolicy.SeatingWindow window = policy.windowAround(time);
        return policy.hasRoom(restaurant, partySize, reservations.coversBookedBetween(restaurant.id(), window.from(), window.to()));
    }

    private List<LocalDateTime> alternatives(Restaurant restaurant, PartySize partySize, LocalDateTime time, LocalDateTime now) {
        return policy.alternativeTimes(restaurant, time, now).stream()
                .filter(candidate -> hasRoom(restaurant, partySize, candidate))
                .limit(MAX_ALTERNATIVES)
                .toList();
    }
}
