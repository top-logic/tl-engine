---
description: The section Development of the administration - the TL-Script console for running expressions against the live application.
order: 90
---

# Development

The section *Development* of the [administration](doc:admin) holds the *Script console*: a place to
type a TL-Script expression, run it against the running application and look at what comes back.
It is the quickest way to answer "how many of these do we actually have?" without building a view
for it.

## The script console

The console is split in two: the editor at the top takes the script, the table below shows its
result. Drag the divider to give either part more room.

The editor knows TL-Script: it highlights the syntax and offers completions, each with its
documentation. Write a single expression, for example

```
all(`my.module:MyType`).filter(x -> $x.get(`my.module:MyType#name`).startsWith("A"))
```

The toolbar runs it in one of two ways:

- *Evaluate* - runs the script without a transaction. Use it for anything that only reads: queries,
  counts, checking a computation. Creating, changing or deleting persistent objects needs *Apply*.
- *Apply* - runs the script in a transaction and commits it. Whatever the script creates, changes or
  deletes is stored, just as if a user had done it. The change is recorded with a commit message
  naming the script.

A blank editor runs nothing and shows an empty result.

## The result table

The table shows one row per element of the result; a single value gets a single row, and no
result leaves the table empty.

- If every element is an object of the model, the table shows one column per attribute of their
  types, sortable and filterable like any other table of the application. If the objects are of
  different types, the columns *Result* and *Type* come first and tell what each row stands for: the
  label of the object and its type.
- Otherwise a column *Result* shows the label of each element, followed by columns for the
  attributes of the objects among them - and in front of these the column *Type*, if the objects are
  of different types.

The columns are built anew for every run, so the table always fits the latest result.

## Things to keep in mind

- A syntax error is reported as soon as you run the script; an error during the evaluation is
  reported as well, and with *Apply* nothing of the failed run is stored.
- *Apply* acts on the live data and has no undo. Try the
  script with *Evaluate* first - the console is powerful, which is the polite way of saying it
  will cheerfully do exactly what you typed.
