---
description: Read before letting an application act at a date stored in its data - a reminder some days before a due date, an escalation, an expiry - or before writing a scheduler task that searches for due objects. Covers the task ScriptDueDateTask (objects, date, action, on-error, remember-position), its Java base class DueDateTask, what belongs in "objects" and what in "date", when missed dates are caught up and when they expire, resetting the position in the scheduler administration, and the building blocks DueDates, ScriptDueDates and ObjectObserver for other consumers.
order: 60
---

# Tasks at dates from the application data

A scheduler task with a schedule runs at fixed times. A task with due dates runs when an object of the
application says so: the scheduler starts it exactly at the earliest date of all objects, once in the
cluster. It needs no schedule and no periodic search.

## Configuring a task

`ScriptDueDateTask` is configured with TL-Script expressions, in the configuration of the scheduler or
in the administration (*Services*):

```xml
<task class="com.top_logic.model.search.providers.ScriptDueDateTask"
	name="MilestoneReminder"
	remember-position="true"
>
	<objects><![CDATA[all(`my.module:Milestone`)]]></objects>
	<date><![CDATA[milestone -> {
	due = $milestone.get(`my.module:Milestone#dueDate`);
	if($due == null || $milestone.get(`my.module:Milestone#approved`),
		null,
		$due.toSystemCalendar().withDayAdded(-3).toDate())
}]]></date>
	<action><![CDATA[milestone ->
	$milestone.set(`my.module:Milestone#remindedAt`, now())
]]></action>
	<on-error><![CDATA[milestone -> message -> value ->
	$milestone.set(`my.module:Milestone#reminderFailed`, true)
]]></on-error>
</task>
```

| Property | Meaning |
|---|---|
| `objects` | Expression without arguments: the objects that may have a date. |
| `date` | Function of the object: when something has to be done for it. Empty means: nothing to do. |
| `action` | Function of the object, called when its date is reached. |
| `on-error` | Optional function of the object, the message and the value of a failure, see [Failures](#failures). |
| `remember-position` | Whether the task remembers up to when everything is done, see [What is done](#what-is-done). |

The expressions run without a user and without checking access rights. A date without a time is reached
at 0:00 in the time zone of the application.

The demo applications `tl-demo-react` and `tl-demo` contain such a task, `DemoMilestoneReminderTask`.

## What belongs in "objects" and what in "date"

**`objects` is a preselection. Everything that makes a date appear or disappear belongs in `date`.** In
the example, the approval is therefore checked in `date`, not by a filter in `objects`.

A task that remembers its position compares an object with its former state: it calls `date` for the
version of the object at the last run. That tells it that a milestone was approved then, had no date, and
is overdue now that the approval has been withdrawn. `objects` is only evaluated for today, `all()` always
delivers the current objects. A condition hidden there is invisible to the comparison: the date seems to
have been reached all the time, and the reminder is lost.

`date` should only read values of the object itself. A change of the object is noticed at once. If the
date depends on another object, a change there is noticed at the latest after the safety interval of the
scheduler (`polling-interval`, 10 minutes by default).

## What is done

**Without `remember-position`, the data must show what is done.** The action must remove the date or move
it to the future, e.g. by setting a status that `date` checks. An object that is still due after a run is
processed again after the safety interval, or at once when it is changed.

**With `remember-position`, each date is processed once**, without a trace in the data. A reminder needs
this: the milestone remains due after the mail has been sent. An object is processed when its date is
reached, and at the last run the date was still in the future, empty, or the object did not exist. So:

- A due date moved into the past, or a new object that is overdue already, is processed at once.
- A date already processed that is moved to the future is processed again when it is reached.
- The first start of the task begins with the current time. Dates that have passed before are not processed.
- The objects need a history. For a type without versions, the task reports a configuration error.

A run that is aborted, e.g. by a crash, is continued after the object processed last. An effect outside the
database, such as a mail, can then happen twice for this one object.

## Missed dates

| Situation | Without a remembered position | With a remembered position |
|---|---|---|
| The application is stopped, in maintenance mode, or the scheduler is suspended | caught up | caught up |
| The task is inactive | processed after the activation, if still due | skipped |
| The processing failed | tried again after the safety interval | not repeated |

Dates of an inactive task with a remembered position expire, so that its activation does not send a flood of
outdated reminders. The administration says so when the task is activated.

**Resetting the position** repeats everything since a given time, also what has been done already. The command
*Reset position* in the scheduler administration does this, in Java `DueDateTask.resetPosition(Date)`, in a view
`schedulerResetPosition(task, time)`. It is refused while the task runs or is inactive, and for a time in the
future. To catch up on the dates of an inactive time, activate the task and reset the position to the time of the
deactivation.

## Failures

Each object is processed in a transaction of its own. If the calculation of its date, the action or the commit
fails, the changes of this object are rolled back, the failure is logged, and the next object is processed. The run
ends as failed and names the number of affected objects.

`on-error` is called for the object in a new transaction and may note the problem or create a task for somebody. Its
arguments are those of the `catch` function of `try`: the message is the internationalized text or the technical text
given to `throw()`, the value is what `throw()` got as third argument. Without a remembered position, `on-error` is
called for the first failure of an object only, until the object has been processed successfully.

A stop request ends the run before the next object. An object whose processing is aborted by the request has not
failed: its changes are rolled back, and it is processed in the next run. If the processing ends with any other
failure, the object has failed, and `on-error` is called to its end, also after the request. The result of a stopped
run is `CANCELED`, or `FAILURE` if an object has failed.

## In Java

`DueDateTask` is the base class for a task in Java. It asks for the observed types, the objects, the date of an
object and its processing; `remember-position` and `on-error` work as above. The timers of processes
(`ProcessTimerTask` in `tl-bpe`) are such a task.

The parts below it know neither the scheduler nor where a position is stored, and serve other consumers of dates, one
instance for each:

- `ObjectObserver` collects the changed objects of the given types and calls an alarm.
- `DueDates` calculates the next date and the objects due since a position, which its owner keeps.
- `ScriptDueDates` delivers objects and dates from TL-Script, with additional variables of the owner, and with or
  without checking the access rights of the current user.
