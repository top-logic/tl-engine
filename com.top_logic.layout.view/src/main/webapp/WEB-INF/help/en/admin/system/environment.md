---
description: The tab Configuration and environment - the configuration variables with their effective values and origins, the environment variables, JNDI values, system properties and VM arguments of the server, and storing a value of a variable in the application.
order: 40
---

# Configuration and environment

The tab *Configuration and environment* answers the question "what exactly was this installation
started with, and where does it write to?" - usually asked right after "but it works on my machine".
It lists the configuration variables of the application together with everything the server
environment hands to it, in one table.

Configuration variables are the settings that differ from one installation to the next: the
storage path, the address of the mail server, whether a feature is switched on. Each of them can be
set from outside the application, through a JNDI value, a Java system property or an environment
variable, or by a value stored in the application on this tab.

## The sections

The column *Section* tells what kind of entry a row is. The table starts sorted by section in this
order, and by name within a section:

| Section | What it lists |
|---------|---------------|
| *Configuration variables* | The configuration variables of the application, such as `%STORAGE_PATH%`. |
| *Environment variables* | The environment variables of the server process. |
| *JNDI* | The JNDI values below `tl/` of the application context. |
| *System properties* | The Java system properties of the running server. The entry `tl.resource.path` lists all folders the application reads its resources from, in one row. |
| *VM arguments* | The arguments the Java VM was started with. A property set on the command line appears as `-Dname`; an argument that sets no property, such as a memory limit, has no value of its own. |

## The columns

| Column | Meaning |
|--------|---------|
| *Section* | The section of the entry, see above. |
| *Name* | The name of the variable, property or argument. |
| *Value* | The value. For a configuration variable, this is the value the application runs with, with all references to other variables replaced: a variable defined as `%STORAGE_PATH%/var` shows the complete path. |
| *Source* | Only for a configuration variable: where its value came from. *JNDI*, *System property* or *Environment variable* with the name that set it, *Stored* for a value stored on this tab, or *Definition* with the configuration file whose definition is in effect, e.g. *Definition in top-logic.xml*. |
| *Environment names* | Only for a configuration variable: the names under which the server environment can set it, as JNDI value, system property or environment variable. |
| *Definition* | Only for a configuration variable: its definition as written in the configuration file. |
| *Default value* | Only for a configuration variable: the value of the definition, used when nothing else sets the variable. |
| *Stored value* | Only for a configuration variable: the value stored in the application on this tab. |
| *Restart required* | Only for a configuration variable: whether a stored value has changed since the start, so that the variable changes with the next restart. Such rows are marked as warning. |

The filter above the table searches all sections at once. Searching for a part of a name, e.g.
`storage`, shows the configuration variable `%STORAGE_PATH%` with its effective value and, if the
environment sets it, the environment variable or JNDI value `tl_storage_path` right next to it.

## Hidden values

Not every value of the environment is meant for your screen:

- Values whose names the configuration of the application marks as protected, such as passwords,
  are blocked out in every section.
- Environment variables and JNDI values are all listed with their names, but a value is shown only
  if a configuration variable reads it - that is, its name is one of the *Environment names* of a
  variable - and its name is not protected. All other values are blocked out, so secrets of other
  programs sharing the environment stay where they are.

So the table shows which entry of the environment sets which variable, without spreading anything
else. Showing this tab on a shared screen is therefore less embarrassing than it could be.

## Storing a value

*Set value* opens a dialog for the selected configuration variable, filled with its stored value or
its current one. Enter the *Value* and press *Save*. *Remove stored value* removes a value stored
before, after asking, so that the variable falls back to its environment or definition. Both
commands work on a row of the section *Configuration variables* only. *Refresh* reads the table
again.

Keep in mind:

- A stored value takes effect only after a **restart of the application** - the column *Restart
  required* reminds you.
- A value set by the environment wins over a stored one. Therefore *Set value* is disabled for a
  variable the environment sets; a stored value it shadows can still be removed.
- A protected variable is managed outside the application only.
- The value is stored in a file **on this server only**; the text above the table names the file, or
  says that this application cannot store any. In a cluster, each node keeps its own values; to
  change a variable for the whole cluster, set it in the environment of every node.

A disabled command tells in its tooltip why. Changing a variable here is the polite request; the
restart is when the application actually listens.
