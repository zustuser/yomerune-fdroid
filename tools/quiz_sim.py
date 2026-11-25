"""Planning simulation of the in-app quiz scheduler (docs/PLAN.md 4.8): a Leitner box scheme with day-based due dates.

Question answered: with the planned rules, is the daily review load manageable? The numbers are a model, not a measurement of real use.
usage: python3 -I tools/quiz_sim.py
"""
import random

INTERVAL = [0, 1, 3, 7, 14, 30]         # days until the next review, by box (box 0 = new / failed: review again today)
NEW_PER_DAY = 10
SESSION_CAP = 30                          # reviews offered per day beyond failed cards that come back the same day


def simulate(days, add_days, added_per_day, p_know, seed=1):
    rnd = random.Random(seed)
    cards = []                            # dict(box, due, reps)
    daily = []
    for day in range(days):
        if day < add_days:
            for _ in range(added_per_day):
                cards.append({"box": 0, "due": day, "reps": 0})
        due = sorted([c for c in cards if c["due"] <= day and c["reps"] > 0], key=lambda c: c["due"])
        new = [c for c in cards if c["reps"] == 0][:NEW_PER_DAY]
        queue = (due + new)[:SESSION_CAP]
        reviews = 0
        while queue:
            c = queue.pop(0)
            reviews += 1
            c["reps"] += 1
            if rnd.random() < p_know:     # "알았음": next box
                c["box"] = min(c["box"] + 1, 5)
                c["due"] = day + INTERVAL[c["box"]]
            else:                         # "몰랐음": back to box 0 and again later in the same session
                c["box"] = 0
                c["due"] = day
                queue.append(c)
        daily.append(reviews)
    return daily, cards


for p in (0.9, 0.8, 0.6):
    daily, cards = simulate(90, 30, 10, p)
    boxes = [sum(1 for c in cards if c["box"] == b) for b in range(6)]
    print(f"know={p:.1f}  words=300  reviews/day: avg(first30)={sum(daily[:30]) / 30:5.1f} max={max(daily):3d} "
          f"avg(day60-90)={sum(daily[60:]) / 30:5.1f}  boxes after 90d={boxes}")
    assert max(daily) <= SESSION_CAP + 40, "a day got unmanageable"
print("note: SESSION_CAP limits fresh/due cards per day; failed cards come back in the same session on top of it")
