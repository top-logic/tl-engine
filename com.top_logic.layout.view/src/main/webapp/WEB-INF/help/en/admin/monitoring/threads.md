---
description: The tab Threads - the threads of the server and the current stack trace of a selected thread.
order: 30
---

# Threads

The tab *Threads* shows what the server is busy with. It is the place to look when the application
hangs or a request takes forever: somewhere in here, a thread is stuck - or very, very busy.

## The list of threads

The table on the left lists every thread of the server:

| Column | Meaning |
|--------|---------|
| *Name* | The name of the thread, often a hint at what it is for. |
| *State* | What the thread does right now, e.g. `RUNNABLE` (working), `WAITING` or `TIMED_WAITING` (waiting for something), `BLOCKED` (waiting for a lock another thread holds). |
| *Priority* | The priority of the thread. |
| *Kind* | *Daemon* for a background helper, *Normal* otherwise. |
| *Group* | The thread group it belongs to. |

## The stack trace

Select a thread and the table beside it shows its *Stack trace*: the first row names the thread and
its state, each further row one method call, the innermost call first. On a narrow screen the stack
trace replaces the list; the breadcrumb *Threads* leads back.

## Good to know

- The list is a snapshot taken when the tab was shown. Threads started since are missing, and a
  thread that has ended since stays in the list.
- The stack trace is read the moment you select the thread. Select another thread and then this one
  again to see whether it has moved on - a thread showing the same trace several seconds apart is a
  good suspect.
- Many threads in state `BLOCKED` at the same place usually mean they all wait for one other thread.
  Find the one holding them up.
