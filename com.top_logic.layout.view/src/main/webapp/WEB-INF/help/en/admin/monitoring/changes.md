---
description: The tab Changes - the commits made to the data by all users, what each of them changed, and undoing or redoing a commit.
order: 70
---

# Changes

The tab *Changes* is the audit trail of the application: every time someone saves something, a
commit is recorded with its number, time, author and message. Here you see the commits of all
users - and can take one back if it should never have happened.

## Choosing the commits

The row above the table selects which commits are shown:

- *Range* switches between a range of points in time (*Date*) and a range of commit numbers
  (*Revision*). Switching converts the current range into the other kind.
- *From (inclusive)* and *To (exclusive)*, or *From revision (inclusive)* and *To revision
  (exclusive)*, give the range. An empty field leaves the range open on that side. The range
  starts out as today.
- *Previous range* and *Next range* (the arrows) move the range by its own width, e.g. a day back
  or forward. Both ends must be filled for that.
- *Refresh* (between the arrows) applies the range you entered and also shows the commits made
  since the last refresh.
- *Show system changes* also lists commits the application made by itself, without a person as
  author.
- *Show system objects* also lists commits that changed only technical objects of the application,
  not your business data.

The table does not follow your input while you type: it changes only when you press one of the
three buttons.

## The list of commits

The columns are *Revision* (the commit number), *Date*, *Author*, *Message* and *Reverted*, which
marks a commit undone by a later one. The newest commit comes first.

## The details of a commit

A double-click on a commit (or Enter) opens the dialog *Changes of the commit*. Below the number,
date, author and message of the commit, its table has one row per created or deleted object and one
row per changed attribute of a modified object: *Kind*, *Object*, *Attribute*, *Old value* and *New
value*.

- *Undo change* takes the commit back, after asking for confirmation. The undo is a new commit of
  its own, and the original one is then marked *Reverted* in the list.
- *Redo change* is offered instead for a commit that has been undone: it applies its changes again.
- *Close* closes the dialog without changing anything.

Undo works on undos, too: undoing an undo brings back what it undid. Time travel has rarely been
this tidy - still, it changes the live data of all users, so check the details before you press
the button.
