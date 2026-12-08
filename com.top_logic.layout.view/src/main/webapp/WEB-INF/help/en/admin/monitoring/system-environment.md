---
description: The tab System environment - the Java system properties and the start arguments of the server.
order: 10
---

# System environment

The tab *System environment* answers the question "what exactly was this server started with?" -
usually asked right after "but it works on my machine".

The table has three columns:

- *Section* - where the entry comes from: *System properties* (the Java system properties of the
  running server) or *VM arguments* (the arguments the Java VM was started with).
- *Name* - the name of the property or the argument. Among the VM arguments, a property set on the
  command line appears as `-Dname`.
- *Value* - its value. A VM argument that sets no property, such as a memory limit, has no value of
  its own; the whole argument is its name.

The entry `tl.resource.path` lists all folders the application reads its resources from, in one
row.

## Good to know

- Values of entries whose names the configuration of the application marks as protected, such as
  passwords, are masked. Showing this tab on a shared screen is therefore less embarrassing than
  it could be.
- The table shows the state when the tab was opened. The values hardly ever change while the server
  runs anyway.
- The configuration variables of the application are not listed here; they have the tab
  *Configuration variables* in the section *System*.
