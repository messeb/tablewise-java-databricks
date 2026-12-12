"""Writes a synthetic booking history as NDJSON into the landing volume.

The generator follows the Java service's DemoDataSeeder (same restaurants, same behaviour model), so
the pipeline, the forecast and the no-show model have data before real traffic arrives. Re-running is
safe: the seed files are overwritten, and the pipeline deduplicates by reservation ID.
"""
import json
import math
import os
import random
import uuid
from datetime import date, datetime, time, timedelta, timezone
from zoneinfo import ZoneInfo

import inspect
import sys

# Serverless jobs exec() the file without __file__; the code object still knows its path.
sys.path.insert(0, os.path.dirname(os.path.abspath(inspect.currentframe().f_code.co_filename)))  # make common.py importable

from common import parse_args

RESTAURANTS = [
    # id, name, city, cuisine, capacity, avg_spend, opens, closes
    ("r-luna", "Luna", "Berlin", "Italian", 60, 48.0, "12:00", "23:00"),
    ("r-sakura", "Sakura", "Berlin", "Japanese", 40, 65.0, "17:00", "23:00"),
    ("r-fjord", "Fjord", "Hamburg", "Nordic seafood", 50, 72.0, "17:30", "23:30"),
    ("r-verde", "Verde", "Hamburg", "Vegetarian", 45, 38.0, "11:30", "22:00"),
]
WEEKDAY_FACTOR = [0.6, 0.7, 0.8, 0.95, 1.25, 1.35, 0.9]  # Monday..Sunday
REVIEWS = {
    1: ["Terrible evening. We waited 50 minutes for cold food and the waiter was rude."],
    2: ["Mixed feelings: lovely starters, but the main course was salty and we waited too long."],
    3: ["Solid dinner, nothing special. Friendly staff, average prices."],
    4: ["Great food and attentive staff. We will come back!"],
    5: ["Outstanding! The best dinner we had this year, perfect service and wonderful wine."],
}
# Default weights of the Java LocalRiskModel, used for the risk_score the app would have stored.
DEFAULT_WEIGHTS = [-2.4, 0.9, 0.6, 0.2, 0.35, 0.3, 0.15, -1.5, -0.5, 0.9]
TZ = ZoneInfo("Europe/Berlin")


def sigmoid(z: float) -> float:
    return 1 / (1 + math.exp(-z))


def app_risk(f: dict) -> float:
    x = [1, f["party_size"] / 10, min(f["lead_time_hours"], 720) / 168, 1 if f["hour_of_day"] >= 19 else 0,
         1 if f["day_of_week"] in (5, 6) else 0, 1 if f["channel"] == "PHONE" else 0,
         1 if f["channel"] == "AI_ASSISTANT" else 0, 1 if f["channel"] == "WALK_IN" else 0,
         math.log1p(f["guest_prior_visits"]), min(f["guest_prior_no_shows"], 3)]
    return round(sigmoid(sum(w * v for w, v in zip(DEFAULT_WEIGHTS, x))), 3)


def true_noshow_probability(f: dict, flaky: bool) -> float:
    z = (-3.4 + 0.12 * f["party_size"] + 0.004 * min(f["lead_time_hours"], 720)
         + (0.45 if f["day_of_week"] in (5, 6) else 0)
         + {"PHONE": 0.35, "AI_ASSISTANT": 0.2, "WALK_IN": -2.5}.get(f["channel"], 0)
         + 0.8 * min(f["guest_prior_no_shows"], 3) - 0.15 * min(f["guest_prior_visits"], 10)
         + (1.2 if flaky else 0))
    return sigmoid(z)


def party_size(rnd: random.Random) -> int:
    p = rnd.random()
    for limit, size in [(0.08, 1), (0.50, 2), (0.62, 3), (0.85, 4), (0.93, 5), (0.97, 6)]:
        if p < limit:
            return size
    return 7 + rnd.randrange(4)


def channel(rnd: random.Random) -> str:
    p = rnd.random()
    return "WEB" if p < 0.55 else "PHONE" if p < 0.80 else "AI_ASSISTANT" if p < 0.92 else "WALK_IN"


def slot(rnd: random.Random, opens: time, closes: time) -> time:
    lunch = opens < time(14, 0) and rnd.random() < 0.3
    minutes = 12 * 60 + rnd.randrange(5) * 30 if lunch else 18 * 60 + rnd.randrange(8) * 30
    t = time(minutes // 60, minutes % 60)
    last = (datetime.combine(date.today(), closes) - timedelta(hours=1)).time()
    return max(opens, min(t, last))


def iso_utc(local: datetime) -> str:
    return local.replace(tzinfo=TZ).astimezone(timezone.utc).isoformat().replace("+00:00", "Z")


def event(r: dict, event_type: str, status: str, occurred: datetime) -> str:
    return json.dumps({
        "event_id": str(uuid.uuid4()), "event_type": event_type, "occurred_at": iso_utc(occurred),
        "reservation_id": r["reservation_id"], "restaurant_id": r["restaurant_id"], "guest_id": r["guest_id"],
        "party_size": r["party_size"], "reservation_time": r["reservation_time"].isoformat(timespec="seconds"),
        "status": status, "channel": r["channel"], "special_requests": None, "risk_score": r["risk_score"],
        "created_at": iso_utc(r["booked_at"]), "source": "seed",
    })


def main() -> None:
    args = parse_args("volume", "history-days", "seed", "output-dir", volume="landing", history_days="120", seed="42")
    landing = args.output_dir or f"/Volumes/{args.catalog}/{args.schema}/{args.volume}"
    rnd = random.Random(int(args.seed))
    now = datetime.now(TZ).replace(tzinfo=None)
    today = now.date()
    guests = [(f"g-seed-{i:04d}", rnd.random() < 0.1) for i in range(260)]
    history = {g: [0, 0] for g, _ in guests}  # visits, no-shows
    events, reviews = [], []

    day = today - timedelta(days=int(args.history_days))
    while day <= today + timedelta(days=14):
        for rid, _, _, _, capacity, _, opens, closes in RESTAURANTS:
            expected = capacity * 1.3 * WEEKDAY_FACTOR[day.weekday()]
            if day >= today:
                expected *= max(0.15, 1 - (day - today).days / 16)
            for i in range(max(0, round(expected / 2.8 + rnd.gauss(0, 2)))):
                guest_id, flaky = guests[rnd.randrange(len(guests))]
                when = datetime.combine(day, slot(rnd, time.fromisoformat(opens), time.fromisoformat(closes)))
                ch = channel(rnd)
                lead = 0.1 if ch == "WALK_IN" else min(720.0, -math.log(1 - rnd.random()) * 70)
                booked_at = when - timedelta(hours=lead)
                if booked_at > now:
                    continue
                visits, no_shows = history[guest_id]
                f = {"party_size": party_size(rnd), "lead_time_hours": round(lead, 1), "hour_of_day": when.hour,
                     "day_of_week": when.isoweekday(), "channel": ch, "guest_prior_visits": visits,
                     "guest_prior_no_shows": no_shows}
                r = {"reservation_id": f"res-seed-{rid}-{day.isoformat()}-{i}", "restaurant_id": rid, "guest_id": guest_id,
                     "party_size": f["party_size"], "reservation_time": when, "channel": ch, "booked_at": booked_at,
                     "risk_score": app_risk(f)}
                if when > now:
                    events.append(event(r, "CREATED", "PENDING" if r["risk_score"] >= 0.35 else "CONFIRMED", booked_at))
                    continue
                events.append(event(r, "CREATED", "CONFIRMED", booked_at))
                if rnd.random() < 0.07:
                    events.append(event(r, "CANCELLED", "CANCELLED", min(when, booked_at + timedelta(hours=lead / 2))))
                elif rnd.random() < true_noshow_probability(f, flaky):
                    history[guest_id][1] += 1
                    events.append(event(r, "NO_SHOW", "NO_SHOW", when + timedelta(minutes=30)))
                else:
                    history[guest_id][0] += 1
                    events.append(event(r, "COMPLETED", "COMPLETED", when + timedelta(hours=2)))
                    if rnd.random() < 0.04:
                        rating = min(5, max(1, round(4 + rnd.gauss(0, 1.1))))
                        reviews.append(json.dumps({
                            "review_id": f"rev-{r['reservation_id']}", "restaurant_id": rid,
                            "reservation_id": r["reservation_id"], "rating": rating,
                            "review_text": rnd.choice(REVIEWS[rating]), "sentiment": None, "sentiment_score": None,
                            "created_at": iso_utc(when + timedelta(hours=20)), "source": "seed"}))
        day += timedelta(days=1)

    published = datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")
    restaurants = [json.dumps({"restaurant_id": rid, "name": n, "city": c, "cuisine": cu, "capacity": cap,
                               "avg_spend": spend, "opens_at": o, "closes_at": cl, "published_at": published})
                   for rid, n, c, cu, cap, spend, o, cl in RESTAURANTS]
    write(f"{landing}/restaurants/restaurants_seed.json", restaurants)
    write(f"{landing}/reservation_events/seed/events.json", events)
    write(f"{landing}/reviews/seed/reviews.json", reviews)
    print(f"Wrote {len(events)} reservation events and {len(reviews)} reviews to {landing}")


def write(path: str, lines: list[str]) -> None:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")


if __name__ == "__main__":
    main()
