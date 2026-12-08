---
description: The tab Configuration variables - where each configuration variable gets its value from, and storing a value of your own in the application.
order: 40
---

# Configuration variables

Configuration variables are the settings that differ from one installation to the next: the
storage path, the address of the mail server, whether a feature is switched on. The tab
*Configuration variables* shows each of them with its value and where that value comes from.

## The list of variables

| Column | Meaning |
|--------|---------|
| *Variable* | The name of the variable. |
| *Environment names* | The names under which the server environment can set the variable: a JNDI value, a Java system property or an environment variable. |
| *Source* | Where the current value came from: *Definition*, *Environment*, *JNDI*, *System property* or *Stored* (set here), with the environment name that delivered it. |
| *Value* | The value the application is running with. |
| *Default value* | The value of the definition, used when nothing else sets the variable. |
| *Stored value* | The value stored in the application on this tab. |
| *Restart required* | Whether a stored value has changed since the start, so that the variable changes with the next restart. Such rows are marked as warning. |

The value of a protected variable - typically one holding a password - is blocked out in every
column. The text above the list says where stored values are kept, or that this application
cannot store any. *Refresh* reads the variables again.

## Storing a value

*Set value* opens a dialog for the selected variable, filled with its stored value or its current
one. Enter the *Value* and press *Save*. *Remove stored value* removes a value stored before, after
asking, so that the variable falls back to its environment or definition.

Keep in mind:

- A stored value takes effect only after a **restart of the application** - the column *Restart
  required* reminds you.
- A value set by the environment wins over a stored one. Therefore *Set value* is disabled for a
  variable the environment sets; a stored value it shadows can still be removed.
- A protected variable is managed outside the application only.
- The value is stored in a file **on this server only**. In a cluster, each node keeps its own
  values; to change a variable for the whole cluster, set it in the environment of every node.

A disabled command tells in its tooltip why. Changing a variable here is the polite request; the
restart is when the application actually listens.
