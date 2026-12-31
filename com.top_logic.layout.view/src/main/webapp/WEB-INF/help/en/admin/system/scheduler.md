---
description: The tab Scheduler - the scheduled tasks of the application, running them now, switching them on and off, and the results of their runs.
order: 20
---

# Scheduler

The scheduler is the night shift of the application: it runs tasks such as clean-ups, imports or
reports on a schedule, whether anybody is watching or not. The tab *Scheduler* is where you do
watch.

## The list of tasks

The tasks are shown as a tree: a composite task lists its subtasks below it. The columns show:

| Column | Meaning |
|--------|---------|
| *Task* | The name of the task. |
| *State* | Whether the task runs by its schedule: *Active (configured)*, *Active (administrator)*, *Active, subtask inactive*, *Inactive (configured)* or *Inactive (administrator)*. "Administrator" means somebody switched it here, overriding the configuration. |
| *Schedule* | The kind of schedule, e.g. daily, at fixed intervals, or at dates from the data of the application. A subtask has none; it runs with its parent. |
| *Last run*, *Next run* | When the last finished run started, and when the next one is planned. |
| *Last result* | How the last run ended. |
| *Execution* | Whether the task is running right now. |
| *Cluster lock* | In a cluster, the node holding the lock of the task while it runs it. |

The columns *Technical name* and *Implementation* are hidden at first and can be shown when needed.
The filter bar above the list searches the columns.

## Commands

Each command is shown only where it applies to the selected task:

- *Run now* - starts a top-level task right away, whether it is active or not.
- *Stop* - asks a running task to stop. The task stops at the next point where it checks for the
  request, which may take a moment.
- *Activate* / *Deactivate* - lets the task run by its schedule, or keeps it from doing so. This
  applies to all cluster nodes and survives a restart. Deactivating does not stop a run in
  progress, and a deactivated task can still be run with *Run now*. A task that remembers up to when
  everything is done skips the dates that pass while it is inactive, and says so when you activate
  it; to catch up on them, reset its position to the time of the deactivation.
- *Reset to configured state* - forgets your activation or deactivation, so that the task is active
  or inactive as configured.
- *Reset position* - only for a task that remembers up to when everything is done, e.g. one sending
  reminders. The task processes everything again since the time you enter, including what has
  already been done: reminders are sent a second time. While the task runs or is inactive, the
  command is disabled.
- *Release cluster lock* - releases the lock a cluster node holds while it runs the task, e.g. one
  left behind by a node that has crashed. If the task is in fact still running there, another node
  may start it a second time, which can corrupt data. The confirmation names the node holding the
  lock, and the release is logged with your name - choose wisely.
- *Configuration* - opens the configuration of the scheduler and its tasks in the tab
  [Services](doc:admin/system/services).
- *Refresh* - reads the tasks again, e.g. to see a run that has started or ended meanwhile.

## The details of a task

A double-click on a task (or its arrow button) opens its details. The toolbar offers the commands of
the list for this task, except *Configuration*, and *Back* to return to the list.

- The tab *Properties* shows the state of the task, its technical name and implementation, up to when
  everything is done (*Everything done up to*, if the task remembers it), whether it *Runs on every
  cluster node*, whether it is *Persistent* and whether it *Needs maintenance mode*, and below it the
  configuration of the task including its schedules. The configuration is read-only here; change it
  through the command *Configuration* of the list.
- The tab *Runs* lists the results of its runs, the latest first, with start, end, duration,
  result, cluster node, message and warnings; the result of a failed run is marked as error, that
  of a run with warnings as warning. A double-click on a run opens all its details: the full
  message, the warnings, the stack trace of an error, and the log file of the run to download, if
  it wrote one and it still exists.
