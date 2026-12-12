package net.messeb.tablewise.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.messeb.tablewise.application.assistant.BookFromText;
import net.messeb.tablewise.application.concierge.AnswerGuestQuestion;
import net.messeb.tablewise.application.review.ReviewQueries;
import net.messeb.tablewise.application.review.SubmitReview;
import net.messeb.tablewise.web.dto.AssistantResultView;
import net.messeb.tablewise.web.dto.ReviewView;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Guest-facing AI features: plain-language booking, concierge, reviews. */
@RestController
@RequestMapping("/api")
public class AssistantController {

    private final BookFromText assistant;
    private final AnswerGuestQuestion concierge;
    private final SubmitReview submitReview;
    private final ReviewQueries reviews;

    public AssistantController(BookFromText assistant, AnswerGuestQuestion concierge, SubmitReview submitReview, ReviewQueries reviews) {
        this.assistant = assistant;
        this.concierge = concierge;
        this.submitReview = submitReview;
        this.reviews = reviews;
    }

    @PostMapping("/assistant/book")
    public AssistantResultView book(@Valid @RequestBody BookRequest request) {
        return AssistantResultView.of(
                assistant.book(request.text(), request.guestName(), request.guestEmail(), Boolean.TRUE.equals(request.dryRun())));
    }

    @PostMapping("/concierge/ask")
    public AnswerGuestQuestion.Answer ask(@Valid @RequestBody AskRequest request) {
        return concierge.ask(request.question(), request.restaurantId());
    }

    @GetMapping("/reviews")
    public List<ReviewView> reviews(@RequestParam(required = false) String restaurantId, @RequestParam(defaultValue = "50") int limit) {
        return reviews.latest(restaurantId, limit).stream().map(ReviewView::of).toList();
    }

    @PostMapping("/reviews")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewView submit(@Valid @RequestBody ReviewRequest request) {
        return ReviewView.of(submitReview.submit(request.restaurantId(), request.reservationId(), request.guestName(), request.rating(),
                request.text()));
    }

    public record BookRequest(@NotBlank @Size(max = 1000) String text, @NotBlank @Size(max = 120) String guestName,
            @Email String guestEmail, Boolean dryRun) {}

    public record AskRequest(@NotBlank @Size(max = 500) String question, String restaurantId) {}

    public record ReviewRequest(@NotBlank String restaurantId, String reservationId, @Size(max = 120) String guestName,
            @Min(1) @Max(5) int rating, @NotBlank @Size(max = 4000) String text) {}
}
