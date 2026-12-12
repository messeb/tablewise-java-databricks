package net.messeb.tablewise.infrastructure.local;

import net.messeb.tablewise.domain.reservation.Reservation;
import net.messeb.tablewise.domain.reservation.ReservationStatus;
import net.messeb.tablewise.domain.restaurant.Restaurant;
import net.messeb.tablewise.application.port.AiAssistant;
import net.messeb.tablewise.application.port.BookingIntent;
import net.messeb.tablewise.application.port.KnowledgeHit;
import net.messeb.tablewise.domain.review.Rating;
import net.messeb.tablewise.domain.review.ReviewAnalysis;
import net.messeb.tablewise.domain.review.Sentiment;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Rule-based stand-in for the LLM. Good enough for the demo flows and fully deterministic, so the
 * service works without any model endpoint.
 */
@Component
public class LocalAiAssistant implements AiAssistant {

    static final String ANALYZED_BY = "LOCAL";

    private static final Map<String, Integer> NUMBER_WORDS = Map.ofEntries(
            Map.entry("one", 1), Map.entry("two", 2), Map.entry("three", 3), Map.entry("four", 4),
            Map.entry("five", 5), Map.entry("six", 6), Map.entry("seven", 7), Map.entry("eight", 8),
            Map.entry("nine", 9), Map.entry("ten", 10), Map.entry("eleven", 11), Map.entry("twelve", 12));
    private static final String NUMBER = "(\\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)";

    private static final Pattern PARTY_FOR = Pattern.compile(
            "\\b(?:table for|party of|for)\\s+" + NUMBER + "\\b(?!\\s*(?:pm|am|:|h\\b|o'clock|uhr))");
    private static final Pattern PARTY_PEOPLE = Pattern.compile(
            "\\b" + NUMBER + "\\s*(?:people|persons|person|guests|pax|ppl|adults|of us)\\b");
    private static final Pattern ISO_DATE = Pattern.compile("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b");
    private static final Pattern EU_DATE = Pattern.compile("\\b(\\d{1,2})\\.(\\d{1,2})\\.(\\d{2,4})?");
    private static final Pattern MONTH_DAY = Pattern.compile(
            "\\b(january|february|march|april|may|june|july|august|september|october|november|december)\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b");
    private static final Pattern DAY_MONTH = Pattern.compile(
            "\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?(january|february|march|april|may|june|july|august|september|october|november|december)\\b");
    private static final Pattern WEEKDAY = Pattern.compile(
            "\\b(next\\s+|this\\s+|on\\s+)?(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b");
    private static final Pattern TIME_COLON = Pattern.compile("\\b(\\d{1,2}):(\\d{2})\\s*(am|pm)?\\b");
    private static final Pattern TIME_AMPM = Pattern.compile("\\b(\\d{1,2})\\s*(am|pm)\\b");
    private static final Pattern TIME_AT = Pattern.compile("\\bat\\s+(\\d{1,2})(?:\\s*(?:o'clock|h|uhr))?\\b(?![.:\\d])");
    private static final Pattern TIME_H = Pattern.compile("\\b(\\d{1,2})h\\b");

    private static final Map<String, String> REQUESTS = new LinkedHashMap<>();

    static {
        REQUESTS.put("window", "window seat");
        REQUESTS.put("terrace", "terrace table");
        REQUESTS.put("outside", "outdoor table");
        REQUESTS.put("birthday", "birthday celebration");
        REQUESTS.put("anniversary", "anniversary");
        REQUESTS.put("wheelchair", "wheelchair access");
        REQUESTS.put("high chair", "high chair");
        REQUESTS.put("highchair", "high chair");
        REQUESTS.put("quiet", "quiet table");
        REQUESTS.put("vegan", "vegan options");
        REQUESTS.put("gluten", "gluten-free options");
        REQUESTS.put("allerg", "allergy - please ask the guest");
        REQUESTS.put("dog", "bringing a dog");
        REQUESTS.put("booth", "booth");
    }

    private static final Set<String> POSITIVE = Set.of(
            "amazing", "awesome", "best", "brilliant", "delicious", "excellent", "fantastic", "fresh", "friendly",
            "good", "great", "lovely", "love", "loved", "nice", "outstanding", "perfect", "pleasant", "recommend",
            "superb", "tasty", "wonderful", "attentive", "cozy", "cosy", "beautiful", "helpful", "warm", "enjoyed");
    private static final Set<String> NEGATIVE = Set.of(
            "awful", "bad", "bland", "cold", "dirty", "disappointing", "disappointed", "expensive", "horrible",
            "late", "loud", "mediocre", "noisy", "overpriced", "poor", "rude", "slow", "terrible", "worst",
            "waited", "wait", "burnt", "salty", "unfriendly", "cramped", "ignored", "forgot", "forgotten", "never");
    private static final Set<String> NEGATIONS = Set.of("not", "no", "never", "hardly", "wasn't", "isn't", "didn't", "don't");
    private static final Map<String, List<String>> TOPICS = new LinkedHashMap<>();

    static {
        TOPICS.put("food", List.of("food", "dish", "pasta", "pizza", "sushi", "fish", "dessert", "taste", "tasty", "delicious", "menu", "bland", "salty"));
        TOPICS.put("service", List.of("service", "staff", "waiter", "waitress", "server", "friendly", "rude", "attentive", "ignored"));
        TOPICS.put("ambience", List.of("ambience", "atmosphere", "music", "loud", "noisy", "cozy", "cosy", "decor", "view", "quiet"));
        TOPICS.put("price", List.of("price", "expensive", "cheap", "value", "overpriced", "bill", "worth"));
        TOPICS.put("wait time", List.of("wait", "waited", "slow", "late", "minutes", "hour", "quick", "fast"));
        TOPICS.put("drinks", List.of("wine", "cocktail", "beer", "drink", "sake", "coffee"));
    }

    private static final Set<String> STOPWORDS = Set.of(
            "the", "and", "for", "you", "your", "are", "can", "is", "do", "does", "have", "has", "what", "which", "when",
            "where", "how", "there", "any", "with", "from", "our", "about", "at", "in", "of", "to", "a", "an", "i", "we",
            "me", "my", "it", "be", "on", "or", "if", "this", "that", "will", "would", "could", "should");

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    @Override
    public BookingIntent parseBookingRequest(String text, List<Restaurant> restaurants, LocalDateTime now) {
        String t = text.toLowerCase(Locale.ROOT);
        String restaurantId = findRestaurant(t, restaurants);
        LocalDate date = findDate(t, now.toLocalDate());
        LocalTime time = findTime(t);
        Integer party = findPartySize(t);
        String requests = findRequests(t);
        int found = (restaurantId != null ? 1 : 0) + (date != null ? 1 : 0) + (time != null ? 1 : 0) + (party != null ? 1 : 0);
        return new BookingIntent(restaurantId, date, time, party, requests, found / 4.0);
    }

    @Override
    public String answerGuestQuestion(String question, List<KnowledgeHit> context) {
        if (context.isEmpty()) {
            return "Sorry, I could not find anything about that in our menus and house rules. "
                    + "Please call the restaurant and our team will help you.";
        }
        Set<String> terms = terms(question);
        record Scored(String sentence, KnowledgeHit hit, double score, int order) {}
        List<Scored> scored = new ArrayList<>();
        int order = 0;
        for (KnowledgeHit hit : context) {
            for (String sentence : hit.content().split("(?<=[.!?])\\s+|\\n+")) {
                String s = sentence.replaceFirst("^[-*]\\s*", "").trim();
                if (s.length() < 15) {
                    continue;
                }
                long overlap = terms(s).stream().filter(terms::contains).count();
                scored.add(new Scored(s, hit, overlap + hit.score() * 0.1, order++));
            }
        }
        List<Scored> best = scored.stream()
                .filter(s -> s.score() >= 1)
                .sorted(Comparator.comparingDouble(Scored::score).reversed())
                .limit(3)
                .sorted(Comparator.comparingInt(Scored::order))
                .toList();
        if (best.isEmpty()) {
            KnowledgeHit top = context.getFirst();
            return "This is the closest information I found (" + top.title() + " – " + top.section() + "): "
                    + abbreviate(top.content().replace('\n', ' '), 320);
        }
        StringBuilder answer = new StringBuilder("Here is what I found:\n");
        Set<String> sources = new LinkedHashSet<>();
        for (Scored s : best) {
            answer.append("- ").append(s.sentence()).append('\n');
            sources.add(s.hit().title() + " – " + s.hit().section());
        }
        answer.append("Source: ").append(String.join("; ", sources));
        return answer.toString();
    }

    @Override
    public String draftConfirmation(Reservation r, Restaurant restaurant) {
        StringBuilder text = new StringBuilder();
        text.append("Hello ").append(r.guest().firstName()).append(",\n\n");
        text.append("thank you for booking with ").append(restaurant.name()).append(". ");
        text.append("We have a table for ").append(r.partySize().value()).append(r.partySize().value() == 1 ? " guest" : " guests")
                .append(" on ").append(r.reservationTime().format(DATE_FORMAT))
                .append(" at ").append(r.reservationTime().format(TIME_FORMAT)).append(".\n");
        if (r.specialRequests() != null && !r.specialRequests().isBlank()) {
            text.append("We noted your request: ").append(r.specialRequests()).append(".\n");
        }
        if (r.status() == ReservationStatus.PENDING) {
            text.append("Please confirm your booking using the link in this message. We hold the table for 24 hours.\n");
        }
        text.append("\nYou will find us at ").append(restaurant.address()).append(". ");
        text.append("If your plans change, please let us know at ").append(restaurant.phone()).append(".\n\n");
        text.append("See you soon,\nThe ").append(restaurant.name()).append(" team");
        return text.toString();
    }

    @Override
    public ReviewAnalysis analyzeReview(String text, Rating rating) {
        String[] words = text.toLowerCase(Locale.ROOT).split("[^a-z']+");
        int pos = 0;
        int neg = 0;
        for (int i = 0; i < words.length; i++) {
            boolean negated = i > 0 && NEGATIONS.contains(words[i - 1]) || i > 1 && NEGATIONS.contains(words[i - 2]);
            if (POSITIVE.contains(words[i])) {
                if (negated) neg++; else pos++;
            } else if (NEGATIVE.contains(words[i]) && !NEGATIONS.contains(words[i])) {
                if (negated) pos++; else neg++;
            }
        }
        double lexical = (pos - neg) / (double) (pos + neg + 1);
        double ratingScore = (rating.stars() - 3) / 2.0;
        double score = round(0.5 * lexical + 0.5 * ratingScore);
        String sentiment;
        if (pos > 0 && neg > 0 && Math.abs(score) < 0.35) {
            sentiment = "MIXED";
        } else if (score > 0.2) {
            sentiment = "POSITIVE";
        } else if (score < -0.2) {
            sentiment = "NEGATIVE";
        } else {
            sentiment = "NEUTRAL";
        }
        String lower = text.toLowerCase(Locale.ROOT);
        List<String> topics = TOPICS.entrySet().stream()
                .filter(e -> e.getValue().stream().anyMatch(lower::contains))
                .map(Map.Entry::getKey)
                .toList();
        String firstSentence = text.split("(?<=[.!?])\\s+")[0].trim();
        return new ReviewAnalysis(Sentiment.valueOf(sentiment), score, abbreviate(firstSentence, 140), topics, ANALYZED_BY);
    }

    // --- parsing helpers -------------------------------------------------------------------

    private static String findRestaurant(String t, List<Restaurant> restaurants) {
        for (Restaurant r : restaurants) {
            if (Pattern.compile("\\b" + Pattern.quote(r.name().toLowerCase(Locale.ROOT)) + "\\b").matcher(t).find()) {
                return r.id().value();
            }
        }
        List<Restaurant> candidates = restaurants.stream()
                .filter(r -> t.contains(r.city().toLowerCase(Locale.ROOT)))
                .toList();
        if (candidates.isEmpty()) {
            candidates = restaurants;
        }
        for (Restaurant r : candidates) {
            for (String keyword : r.keywords()) {
                String k = keyword.trim().toLowerCase(Locale.ROOT);
                if (!k.isEmpty() && Pattern.compile("\\b" + Pattern.quote(k)).matcher(t).find()) {
                    return r.id().value();
                }
            }
        }
        return null;
    }

    static LocalDate findDate(String t, LocalDate today) {
        if (t.contains("day after tomorrow")) return today.plusDays(2);
        if (t.contains("tomorrow")) return today.plusDays(1);
        if (t.matches("(?s).*\\b(today|tonight|this evening)\\b.*")) return today;
        Matcher m = ISO_DATE.matcher(t);
        if (m.find()) {
            return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
        }
        m = MONTH_DAY.matcher(t);
        if (m.find()) return nextDate(today, Month.valueOf(m.group(1).toUpperCase(Locale.ROOT)), Integer.parseInt(m.group(2)));
        m = DAY_MONTH.matcher(t);
        if (m.find()) return nextDate(today, Month.valueOf(m.group(2).toUpperCase(Locale.ROOT)), Integer.parseInt(m.group(1)));
        m = EU_DATE.matcher(t);
        if (m.find()) {
            int day = Integer.parseInt(m.group(1));
            int month = Integer.parseInt(m.group(2));
            if (month >= 1 && month <= 12 && day >= 1 && day <= 31) {
                if (m.group(3) != null) {
                    int year = Integer.parseInt(m.group(3));
                    return LocalDate.of(year < 100 ? 2000 + year : year, month, day);
                }
                return nextDate(today, Month.of(month), day);
            }
        }
        m = WEEKDAY.matcher(t);
        if (m.find()) {
            DayOfWeek dow = DayOfWeek.valueOf(m.group(2).toUpperCase(Locale.ROOT));
            boolean next = m.group(1) != null && m.group(1).trim().equals("next");
            LocalDate date = today.with(TemporalAdjusters.nextOrSame(dow));
            if (next && date.equals(today)) {
                date = date.plusWeeks(1);
            }
            return date;
        }
        return null;
    }

    private static LocalDate nextDate(LocalDate today, Month month, int day) {
        LocalDate candidate = LocalDate.of(today.getYear(), month, Math.min(day, month.length(today.isLeapYear())));
        return candidate.isBefore(today) ? candidate.plusYears(1) : candidate;
    }

    static LocalTime findTime(String t) {
        if (t.contains("noon")) return LocalTime.NOON;
        Matcher m = TIME_COLON.matcher(t);
        if (m.find()) return toTime(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), m.group(3));
        m = TIME_AMPM.matcher(t);
        if (m.find()) return toTime(Integer.parseInt(m.group(1)), 0, m.group(2));
        m = TIME_H.matcher(t);
        if (m.find()) return toTime(Integer.parseInt(m.group(1)), 0, null);
        m = TIME_AT.matcher(t);
        while (m.find()) {
            int hour = Integer.parseInt(m.group(1));
            if (hour >= 1 && hour <= 23) {
                // "at 7" in a restaurant context means the evening
                return toTime(hour < 11 ? hour + 12 : hour, 0, null);
            }
        }
        if (t.contains("lunch")) return LocalTime.of(12, 30);
        return null;
    }

    private static LocalTime toTime(int hour, int minute, String ampm) {
        if ("pm".equals(ampm) && hour < 12) hour += 12;
        if ("am".equals(ampm) && hour == 12) hour = 0;
        if (hour > 23 || minute > 59) return null;
        return LocalTime.of(hour, minute);
    }

    static Integer findPartySize(String t) {
        if (t.matches("(?s).*\\b(just me|only me|table for one|by myself)\\b.*")) return 1;
        if (t.matches("(?s).*\\b(two of us|for a couple|for us two|date night)\\b.*")) return 2;
        Matcher m = PARTY_PEOPLE.matcher(t);
        if (m.find()) return number(m.group(1));
        m = PARTY_FOR.matcher(t);
        if (m.find()) return number(m.group(1));
        return null;
    }

    private static Integer number(String value) {
        Integer n = NUMBER_WORDS.containsKey(value) ? NUMBER_WORDS.get(value) : Integer.valueOf(value);
        return n >= 1 && n <= 20 ? n : null;
    }

    private static String findRequests(String t) {
        Set<String> found = new LinkedHashSet<>();
        REQUESTS.forEach((keyword, label) -> {
            if (t.contains(keyword)) found.add(label);
        });
        return found.isEmpty() ? null : String.join(", ", found);
    }

    static Set<String> terms(String text) {
        Set<String> result = new LinkedHashSet<>();
        for (String w : text.toLowerCase(Locale.ROOT).split("[^a-zäöüß0-9]+")) {
            if (w.length() > 2 && !STOPWORDS.contains(w)) {
                result.add(stem(w));
            }
        }
        return result;
    }

    static String stem(String w) {
        if (w.length() > 4 && w.endsWith("ies")) return w.substring(0, w.length() - 3) + "y";
        if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss")) return w.substring(0, w.length() - 1);
        return w;
    }

    private static String firstName(String name) {
        return name == null || name.isBlank() ? "there" : name.trim().split("\\s+")[0];
    }

    private static String abbreviate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1).trim() + "…";
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
