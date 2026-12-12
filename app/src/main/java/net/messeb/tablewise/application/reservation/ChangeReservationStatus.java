package net.messeb.tablewise.application.reservation;

import java.time.Clock;
import net.messeb.tablewise.application.UseCase;
import net.messeb.tablewise.application.port.EventOutbox;
import net.messeb.tablewise.application.port.Transactions;
import net.messeb.tablewise.domain.reservation.Reservation;
import net.messeb.tablewise.domain.reservation.ReservationId;
import net.messeb.tablewise.domain.reservation.ReservationRepository;
import net.messeb.tablewise.domain.reservation.ReservationStatus;

/** Moves a reservation through its lifecycle (confirm, seat, complete, cancel, no-show). */
@UseCase
public class ChangeReservationStatus {

    private final ReservationRepository reservations;
    private final EventOutbox outbox;
    private final Transactions transactions;
    private final Clock clock;

    public ChangeReservationStatus(ReservationRepository reservations, EventOutbox outbox, Transactions transactions, Clock clock) {
        this.reservations = reservations;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    public Reservation change(ReservationId id, ReservationStatus target) {
        return transactions.inTransaction(() -> {
            Reservation reservation = reservations.require(id);
            reservation.moveTo(target, clock.instant());
            reservations.update(reservation);
            outbox.append(reservation.pullEvents());
            return reservation;
        });
    }
}
