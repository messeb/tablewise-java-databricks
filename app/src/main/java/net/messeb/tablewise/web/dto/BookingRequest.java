package net.messeb.tablewise.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import net.messeb.tablewise.application.reservation.BookTableCommand;
import net.messeb.tablewise.domain.reservation.Channel;

public record BookingRequest(
        @NotBlank String restaurantId,
        @NotBlank @Size(max = 120) String guestName,
        @Email @Size(max = 200) String guestEmail,
        @Min(1) @Max(20) int partySize,
        @NotNull LocalDateTime reservationTime,
        Channel channel,
        @Size(max = 1000) String specialRequests) {

    public BookTableCommand toCommand() {
        return new BookTableCommand(restaurantId, guestName, guestEmail, partySize, reservationTime, channel, specialRequests);
    }
}
