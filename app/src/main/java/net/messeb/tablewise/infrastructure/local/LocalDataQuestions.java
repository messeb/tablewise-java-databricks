package net.messeb.tablewise.infrastructure.local;

import net.messeb.tablewise.application.port.DataQuestions;
import net.messeb.tablewise.application.port.TabularResult;
import net.messeb.tablewise.infrastructure.sql.ReadOnlySqlGuard;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Maps common questions to SQL templates on the operational database. Stand-in for Genie. */
@Component
public class LocalDataQuestions implements DataQuestions {

    private static final Pattern LAST_DAYS = Pattern.compile("\\b(?:last|past)\\s+(\\d{1,3})\\s+days?\\b");

    private final LocalAnalytics analytics;
    private final Clock clock;

    public LocalDataQuestions(LocalAnalytics analytics, Clock clock) {
        this.analytics = analytics;
        this.clock = clock;
    }

    @Override
    public DataAnswer ask(String question) {
        String q = question.toLowerCase(Locale.ROOT);
        int days = windowDays(q);
        String since = "TIMESTAMP '" + LocalDate.now(clock).minusDays(days) + " 00:00:00'";
        String until = "TIMESTAMP '" + LocalDate.now(clock).plusDays(1) + " 00:00:00'";
        String window = "r.reservation_time >= " + since + " AND r.reservation_time < " + until;
        Template template = pick(q);
        String sql = ReadOnlySqlGuard.check(template.sql().replace("{window}", window));
        TabularResult result = analytics.query(sql);
        return new DataAnswer(question, describe(template, result, days), sql, result, "local templates");
    }

    private static int windowDays(String q) {
        Matcher m = LAST_DAYS.matcher(q);
        if (m.find()) return Math.max(1, Integer.parseInt(m.group(1)));
        String withoutWeekday = q.replaceAll("day of (the )?week|weekday", "");
        if (withoutWeekday.contains("week")) return 7;
        if (withoutWeekday.contains("quarter")) return 90;
        if (withoutWeekday.contains("year")) return 365;
        return 30;
    }

    private static Template pick(String q) {
        if (q.matches("(?s).*no[- ]?shows?.*")) {
            return new Template("no-shows", """
                    SELECT x.name AS restaurant, SUM(CASE WHEN r.status = 'NO_SHOW' THEN 1 ELSE 0 END) AS no_shows,
                      ROUND(100.0 * SUM(CASE WHEN r.status = 'NO_SHOW' THEN 1 ELSE 0 END)
                        / NULLIF(SUM(CASE WHEN r.status IN ('COMPLETED', 'SEATED', 'NO_SHOW') THEN 1 ELSE 0 END), 0), 1) AS no_show_rate_pct
                    FROM reservations r JOIN restaurants x ON x.id = r.restaurant_id
                    WHERE {window} GROUP BY x.name ORDER BY no_shows DESC""");
        }
        if (q.matches("(?s).*(revenue|sales|turnover|money|earn).*")) {
            return new Template("revenue", """
                    SELECT x.name AS restaurant, ROUND(SUM(CASE WHEN r.status IN ('SEATED', 'COMPLETED') THEN r.party_size * x.avg_spend ELSE 0 END), 2) AS revenue
                    FROM reservations r JOIN restaurants x ON x.id = r.restaurant_id
                    WHERE {window} GROUP BY x.name ORDER BY revenue DESC""");
        }
        if (q.matches("(?s).*cancel.*")) {
            return new Template("cancellations", """
                    SELECT x.name AS restaurant, SUM(CASE WHEN r.status = 'CANCELLED' THEN 1 ELSE 0 END) AS cancellations, COUNT(*) AS reservations
                    FROM reservations r JOIN restaurants x ON x.id = r.restaurant_id
                    WHERE {window} GROUP BY x.name ORDER BY cancellations DESC""");
        }
        if (q.matches("(?s).*(busiest|weekday|day of (the )?week|which day).*")) {
            return new Template("covers by weekday", """
                    SELECT d.weekday, SUM(d.party_size) AS covers, COUNT(*) AS reservations FROM (
                      SELECT CASE EXTRACT(ISODOW FROM r.reservation_time) WHEN 1 THEN 'Monday' WHEN 2 THEN 'Tuesday'
                        WHEN 3 THEN 'Wednesday' WHEN 4 THEN 'Thursday' WHEN 5 THEN 'Friday' WHEN 6 THEN 'Saturday'
                        ELSE 'Sunday' END AS weekday, r.party_size
                      FROM reservations r WHERE {window} AND r.status <> 'CANCELLED') d
                    GROUP BY d.weekday ORDER BY covers DESC""");
        }
        if (q.matches("(?s).*(party size|group size|how many people|average party).*")) {
            return new Template("average party size", """
                    SELECT x.name AS restaurant, ROUND(AVG(r.party_size), 2) AS avg_party_size
                    FROM reservations r JOIN restaurants x ON x.id = r.restaurant_id
                    WHERE {window} GROUP BY x.name ORDER BY avg_party_size DESC""");
        }
        if (q.matches("(?s).*(guest|regular|loyal|customer).*")) {
            return new Template("top guests", """
                    SELECT r.guest_name AS guest, COUNT(*) AS visits, SUM(r.party_size) AS covers
                    FROM reservations r
                    WHERE {window} AND r.status = 'COMPLETED' GROUP BY r.guest_name ORDER BY visits DESC LIMIT 10""");
        }
        if (q.matches("(?s).*(review|rating|stars|sentiment).*")) {
            return new Template("ratings", """
                    SELECT x.name AS restaurant, ROUND(AVG(v.rating), 2) AS avg_rating, COUNT(*) AS reviews
                    FROM reviews v JOIN restaurants x ON x.id = v.restaurant_id
                    GROUP BY x.name ORDER BY avg_rating DESC""");
        }
        return new Template("reservations", """
                SELECT x.name AS restaurant, COUNT(*) AS reservations, SUM(CASE WHEN r.status <> 'CANCELLED' THEN r.party_size ELSE 0 END) AS covers
                FROM reservations r JOIN restaurants x ON x.id = r.restaurant_id
                WHERE {window} GROUP BY x.name ORDER BY reservations DESC""");
    }

    private static String describe(Template template, TabularResult result, int days) {
        if (result.rows().isEmpty()) {
            return "No data found for " + template.topic() + ".";
        }
        List<Object> top = result.rows().getFirst();
        String window = template.topic().equals("ratings") ? "all time" : "last " + days + " days";
        return "Top result for " + template.topic() + " (" + window + "): " + top.get(0) + " with "
                + top.get(1) + " " + result.columns().get(1).replace('_', ' ') + ".";
    }

    private record Template(String topic, String sql) {}
}
