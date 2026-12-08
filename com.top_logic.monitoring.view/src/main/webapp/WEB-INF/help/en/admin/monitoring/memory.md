---
description: The tab Memory - a chart of the memory use of the application over time, with the garbage collections.
order: 25
---

# Memory

The tab *Memory* shows the memory use of the application as a chart over time - the film to the
snapshot of the tab [Application](doc:admin/monitoring/application).

## Reading the chart

The time runs along the bottom. The lines show, in MB on the left axis:

- *Used* - the memory occupied by data.
- *Reserved* - the memory the Java VM has taken from the operating system.
- *Maximum* (dashed) - the most the Java VM may take.

The bars, counted on the right axis, are the *Garbage collections*: how often the Java VM cleaned up
its memory since the previous point of the chart. Hover over the chart to read the values of a
point in time. Turn the mouse wheel (or pinch) to zoom into a period and drag to move along;
*Reset zoom* brings back the whole picture.

A healthy application draws a saw-tooth: *Used* climbs, a garbage collection brings it down again.
Worry when the bottoms of the teeth keep rising towards *Maximum*, or when the bars get dense while
*Used* stays near the top - then the application is busy cleaning up instead of working.

## Good to know

- The values are recorded by the service *Memory logging*, by default once a minute, and kept for
  24 hours. If it is not running, the chart says that nothing has been recorded; check it in the tab
  [Services](doc:admin/system/services).
- *Refresh* in the toolbar draws the chart again with the values recorded since.
