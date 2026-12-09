---
description: The tab Application - the status of the application, its current memory, the Java VM and the host it runs on.
order: 20
---

# Application

The tab *Application* is the quick health check: one table, grouped by the column *Section*, with
a *Name* and a *Value* per row.

| Section | Rows |
|---------|------|
| *Status* | One row per message of the application's built-in monitors: the name of the monitor and what it reports. |
| *Memory* | *Used*, *Free*, *Allocated*, *Available* and *Maximum* memory of the Java VM, in MB. |
| *Java VM* | *Name*, *Version*, *Vendor* and *Info* of the Java VM. |
| *System* | The *Application* and its version, the *Host* name, the *Time zone* of the server, when it was *Started* and the *Current time* of the server. |

## Reading the memory rows

- *Allocated* is the memory the Java VM has taken from the operating system so far; *Used* and
  *Free* split it into memory occupied by data and memory ready for new data.
- *Available* is how much more the VM may still take, up to the *Maximum* it was started with.

A high *Used* value alone is no reason to panic - the Java VM cleans up lazily. If you want to see
the trend rather than a snapshot, look for a tab *Memory* next to this one: where your application
offers it, it charts the memory use over time.

## Good to know

- The figures are a snapshot taken when the table was shown; they do not tick along while you watch.
- *Started* and *Current time* are written in the time zone of the server, not in yours.
