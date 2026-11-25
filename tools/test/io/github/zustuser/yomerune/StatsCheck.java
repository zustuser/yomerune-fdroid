package io.github.zustuser.yomerune;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** JVM checks of StudyStats (docs/PLAN.md 4.15): the calendar against java.time, the colour mixing against the browser values of prototype v38. */
public class StatsCheck {
    static int n = 0;

    static void check(boolean ok, String what) {
        n++;
        if (!ok) throw new AssertionError("FAILED: " + what);
    }

    static int mixOf(int reviews, int sentences, int empty) {
        return StudyStats.mix(StudyStats.level(reviews, 20), StudyStats.level(sentences, 10), empty);
    }

    static String rgb(int c) {
        return ((c >> 16) & 255) + "," + ((c >> 8) & 255) + "," + (c & 255);
    }

    public static void main(String[] a) {
        // the calendar: every day from 1970 to 2100 maps to the same date and weekday as java.time, and back
        long first = LocalDate.of(1970, 1, 1).toEpochDay(), last = LocalDate.of(2100, 12, 31).toEpochDay();
        boolean cal = true;
        for (long d = first - 800; d <= last; d++) {
            LocalDate ld = LocalDate.ofEpochDay(d);
            StudyStats.Ymd y = StudyStats.date((int) d);
            int wd = ld.getDayOfWeek() == DayOfWeek.SUNDAY ? 0 : ld.getDayOfWeek().getValue();
            if (y.y != ld.getYear() || y.m != ld.getMonthValue() || y.d != ld.getDayOfMonth() || StudyStats.weekday((int) d) != wd
                || StudyStats.dayOf(y.y, y.m, y.d) != d || StudyStats.sunday((int) d) != d - wd) {
                cal = false;
                System.out.println("calendar mismatch at epoch day " + d);
                break;
            }
        }
        check(cal, "date/dayOf/weekday agree with java.time for every day 1969-2100");
        int today = (int) LocalDate.of(2026, 11, 11).toEpochDay();
        check(today == 20768, "2026-11-11 is study day 20768 (the number of the prototype run)");

        // months: the last 12, oldest first, with exact first and last days
        List<StudyStats.Month> ms = StudyStats.months(today, 12);
        check(ms.size() == 12 && ms.get(0).y == 2025 && ms.get(0).m == 12 && ms.get(11).y == 2026 && ms.get(11).m == 11, "12 months from 2025-12 to 2026-11");
        boolean mo = true;
        for (StudyStats.Month m : ms) {
            LocalDate s = LocalDate.of(m.y, m.m, 1);
            mo &= m.start == s.toEpochDay() && m.end == s.withDayOfMonth(s.lengthOfMonth()).toEpochDay();
        }
        check(mo, "each month starts on the 1st and ends on its last day (leap and 30/31 day months included)");
        check(StudyStats.months((int) LocalDate.of(2024, 2, 29).toEpochDay(), 3).get(0).m == 12, "three months back from February wrap over the year");

        // goal levels in four steps
        check(StudyStats.level(0, 20) == 0.0 && StudyStats.level(3, 20) == 0.25 && StudyStats.level(10, 20) == 0.5, "levels 0, 0.25, 0.5");
        check(StudyStats.level(11, 20) == 0.75 && StudyStats.level(20, 20) == 1.0 && StudyStats.level(500, 20) == 1.0, "levels 0.75 and 1, capped");
        check(StudyStats.level(5, 0) == 1.0 && StudyStats.level(1, 1000) == 0.25, "no goal counts any study as full; a tiny share is still the first step");

        // colour mixing: the numbers the browser gave for prototype v43 (light theme, empty cell #DCE1E8, goals 20 reviews and 10 sentences)
        int empty = 0xDCE1E8;
        check(rgb(StudyStats.mix(0, 0, empty)).equals("220,225,232"), "nothing done = the empty colour");
        check(rgb(mixOf(28, 0, empty)).equals("128,204,38"), "reviews only (goal reached) = lime green");
        check(rgb(mixOf(0, 10, empty)).equals("40,110,255"), "sentences only (goal reached) = blue");
        check(rgb(mixOf(18, 21, empty)).equals("36,210,222"), "both reach the goal = cyan");
        check(rgb(mixOf(21, 3, empty)).equals("67,208,161"), "21 reviews + 3 sentences = green-teal (as in the prototype)");
        check(rgb(mixOf(20, 2, empty)).equals("91,206,112"), "20 reviews + 2 sentences = a little cyan in the green");
        check(rgb(mixOf(8, 15, empty)).equals("37,177,233"), "8 reviews + 15 sentences = sky blue");
        check(rgb(mixOf(14, 19, empty)).equals("37,196,227"), "14 reviews + 19 sentences = cyan leaning blue");
        check(rgb(mixOf(0, 7, empty)).equals("72,131,251"), "7 of 10 sentences only = a lighter blue (total progress sets the depth)");
        check((StudyStats.mix(1, 1, empty) >>> 24) == 255, "colours are opaque");
        // the hue moves step by step between lime green, cyan and blue
        double[] g = StudyStats.hue(0), c = StudyStats.hue(0.5), b = StudyStats.hue(1), m1 = StudyStats.hue(0.25), m2 = StudyStats.hue(0.75);
        check(g[0] == 128 && c[1] == 210 && b[2] == 255, "the hue of 0, 0.5 and 1 are the three colours");
        check(m1[0] < g[0] && m1[0] > c[0] && m2[2] > c[2] && m2[2] < b[2] + 1 && m2[1] < c[1] && m2[1] > b[1], "in between it is between the neighbours");
        boolean mono = true;
        double prevRed = StudyStats.hue(0)[0];
        for (int i = 1; i <= 100; i++) {
            double r = StudyStats.hue(i / 100.0)[0];
            mono &= r <= prevRed + 1e-9 || i > 50;
            prevRed = r;
        }
        check(mono, "the red part falls steadily from lime green to cyan");
        // more total progress is deeper at the same hue
        int light = StudyStats.mix(0.25, 0.25, empty), deep = StudyStats.mix(1, 1, empty);
        check(((light >> 16) & 255) > ((deep >> 16) & 255), "equal shares: more progress is further from the empty colour");
        check(StudyStats.mix(0.5, 0.5, empty) != StudyStats.mix(0.5, 0, empty), "doing both is deeper than doing one");

        // history: 1 review a day for the last 100 days, 2 sentences on every Sunday
        Map<Integer, Integer> v = new HashMap<>(), t = new HashMap<>();
        for (int i = 0; i < 100; i++) {
            v.put(today - i, 1);
            if (StudyStats.weekday(today - i) == 0) t.put(today - i, 2);
        }
        StudyStats.History h = new StudyStats.History(v, t);
        StudyStats.Series wd = StudyStats.series(StudyStats.CHART_WEEKDAY, today, h);
        check(wd.labels.equals(StudyStats.WEEKDAYS) && wd.v.size() == 7, "weekday series has 7 labelled points");
        check(wd.v.get(0) == 1.0 && wd.v.get(6) == 1.0, "one review every weekday averages 1.0");
        check(wd.t.get(0) == 2.0 && wd.t.get(3) == 0.0, "sentences only on Sundays average 2.0 there and 0 elsewhere");
        StudyStats.Series wk = StudyStats.series(StudyStats.CHART_WEEK, today, h);
        check(wk.v.size() == 12 && wk.labels.get(11).equals("11/8"), "12 weekly totals, the last starts on Sunday 11/8");
        check(wk.v.get(11) == 4.0, "this week (Sun 11/8 .. Wed 11/11) has 4 days so far");
        check(wk.v.get(5) == 7.0, "a full past week has 7 reviews");
        StudyStats.Series mn = StudyStats.series(StudyStats.CHART_MONTH, today, h);
        check(mn.v.size() == 12 && mn.labels.get(0).equals("12월") && mn.labels.get(11).equals("11월"), "12 monthly totals from 12월 to 11월");
        check(mn.v.get(11) == 11.0, "11월 so far: 11 days with 1 review");
        check(mn.v.get(10) == 31.0, "10월: all 31 days");
        check(StudyStats.average(mn.v.subList(10, 12)) == 21.0, "average of two values");

        // axis numbers
        check(StudyStats.niceMax(137) == 200.0 && StudyStats.niceMax(50) == 50.0 && StudyStats.niceMax(1) == 1.0 && StudyStats.niceMax(1000) == 1000.0, "nice axis tops");
        check(StudyStats.fmt(102.4).equals("102") && StudyStats.fmt(7.8).equals("7.8") && StudyStats.fmt(8.0).equals("8") && StudyStats.fmt(0.0).equals("0"), "number formats");

        // streak: today and the days before; an empty today still counts the streak up to yesterday
        check(StudyStats.streak(today, h) == 100, "100 days in a row");
        Map<Integer, Integer> v2 = new HashMap<>(v);
        v2.remove(today);
        check(StudyStats.streak(today, new StudyStats.History(v2, t)) == 99, "empty today: the streak up to yesterday");
        v2.remove(today - 1);
        check(StudyStats.streak(today, new StudyStats.History(v2, new HashMap<>())) == 0, "today and yesterday empty = 0");

        // mastery steps and the monthly additions
        check(StudyStats.bucket(0, 0) == 0 && StudyStats.bucket(0, 3) == 0, "never reviewed = new");
        check(StudyStats.bucket(1, 0) == 1 && StudyStats.bucket(2, 1) == 1, "box 0-1 = 1 day or less");
        check(StudyStats.bucket(3, 2) == 2 && StudyStats.bucket(3, 3) == 2 && StudyStats.bucket(4, 4) == 3 && StudyStats.bucket(6, 5) == 4, "boxes 2-3, 4 and 5");
        List<StudyStats.MasteryRow> rows = List.of(
            new StudyStats.MasteryRow(0, 0, today), new StudyStats.MasteryRow(5, 5, today - 1), new StudyStats.MasteryRow(5, 5, today - 400),
            new StudyStats.MasteryRow(2, 3, (int) LocalDate.of(2026, 10, 31).toEpochDay()));
        StudyStats.Mastery ma = StudyStats.mastery(rows, today);
        check(ma.counts[0] == 1 && ma.counts[2] == 1 && ma.counts[4] == 2, "counts per step");
        check(ma.added[11] == 2 && ma.addedMature[11] == 1 && ma.added[10] == 1 && ma.addedMature[10] == 0, "this month 2 added (1 mature), last month 1 (0 mature)");
        int sum = 0;
        for (int x : ma.added) sum += x;
        check(sum == 3, "a word saved more than a year ago is not in the 12 months");

        // the - and + of the number stepper: to the next multiple of the step, within the range
        check(DeckOptions.stepped(37, 1, DeckOptions.R_NEW) == 40 && DeckOptions.stepped(37, -1, DeckOptions.R_NEW) == 35, "a typed 37 steps to 40 or 35");
        check(DeckOptions.stepped(40, 1, DeckOptions.R_NEW) == 45 && DeckOptions.stepped(40, -1, DeckOptions.R_NEW) == 35, "a multiple steps by the step");
        check(DeckOptions.stepped(0, -1, DeckOptions.R_NEW) == 0 && DeckOptions.stepped(200, 1, DeckOptions.R_NEW) == 200, "not beyond the range");
        check(DeckOptions.stepped(7, -1, DeckOptions.R_CAP) == 5 && DeckOptions.stepped(3, 1, DeckOptions.R_RETRY) == 4, "the minimum of a session is 5; a step of 1 is 1");
        check(DeckOptions.stepped(25, 1, StudyStats.R_GOAL_VOCAB) == 30 && DeckOptions.stepped(1, -1, StudyStats.R_GOAL_VOCAB) == 1, "goals step by 5 and stay at 1 or more");
        check(DeckOptions.clamped(999, DeckOptions.R_NEW) == 200 && DeckOptions.clamped(-4, DeckOptions.R_NEW) == 0, "typed numbers are brought into the range");

        // today's quota
        check(StudyStats.todayPercent(3, 7) == 30 && StudyStats.todayPercent(5, 0) == 100 && StudyStats.todayPercent(0, 10) == 0, "percent of today's quota");
        check(StudyStats.todayPercent(0, 0) == null, "no card, no percent");
        check(StudyStats.todayPercent(1, 2) == 33 && StudyStats.todayPercent(2, 1) == 67, "rounded to a whole percent");

        System.out.println("STATS OK (" + n + " checks)");
    }
}
