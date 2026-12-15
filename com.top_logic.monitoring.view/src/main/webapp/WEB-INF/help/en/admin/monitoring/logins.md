---
description: The tab Logins - a bar chart of the number of logins per hour, day, week, month or year.
order: 45
---

# Logins

The tab *Logins* counts the sessions begun per period and draws them as bars - the quickest way to
see when your users actually work, and whether Friday afternoon is as quiet as everybody suspects.

## Choosing what to count

Above the chart:

- *Period* - the length of one bar: *Hour*, *Day*, *Week*, *Month* or *Year*, in your time zone.
  It starts out as *Day*.
- *From (inclusive)* and *To (exclusive)* - the time range. It starts out as the last seven days
  including today. Clear a field to leave the range open on that side: without a start the chart
  begins with the first recorded login, without an end it reaches up to now.

The chart follows every change at once. A period without any login gets a bar of height zero, so
gaps in the chart are real gaps in the usage. Hover over a bar to read its count.

*Refresh* in the toolbar counts again, so that logins since you opened the tab are included.

## Good to know

- A small period over a long range makes a lot of very thin bars; for a year at a glance, choose
  *Week* or *Month*.
- Who logged in when is listed in the tab [Sessions](doc:admin/monitoring/sessions); attempts that
  failed are in the tab [Failed logins](doc:admin/monitoring/failed-logins).
