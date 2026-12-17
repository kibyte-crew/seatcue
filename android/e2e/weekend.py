"""Prints "<coming Saturday> <the Sunday after it> <1|0>" for flows/create.sh: the two date chips it ticks, and whether the second one sits
behind "More dates" (the date chips show seven days from today, so the Sunday after a Sunday is the 8th). Today is IST, or the ISO date in argv[1]."""
import datetime as d
import sys

FIRST_DATES = 7   # TheatresStep's FIRST_DATES: the chips shown before "More dates"
today = d.date.fromisoformat(sys.argv[1]) if len(sys.argv) > 1 else d.datetime.now(d.timezone(d.timedelta(hours=5, minutes=30))).date()
sat = today + d.timedelta((5 - today.weekday()) % 7)
sun = sat + d.timedelta(1)
print(sat, sun, 1 if (sun - today).days >= FIRST_DATES else 0)
