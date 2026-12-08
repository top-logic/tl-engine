---
description: The administration of the application - accounts and access rights, monitoring and the technical system settings.
order: 900
---

# Administration

Welcome to the engine room. The entry *Administration* in the sidebar is shown to administrators
only, and everything behind it acts on the application as a whole rather than on your business
data: who may log in, who may do what, how the server is doing, and which knobs the system offers.

The tabs at the top group the views into sections:

| Section | What you do there |
|---------|-------------------|
| [Access control](doc:admin/access-control) | Manage accounts, groups and roles, and find out who may do what. |
| [Monitoring](doc:admin/monitoring) | Watch the server: memory, threads, sessions, SQL, changes and log files. |
| [System](doc:admin/system) | Services, scheduled tasks, secrets, configuration variables, maintenance mode and the database. |

Depending on the modules of your application there may be more sections, such as the model
editor, a TL-Script console or the workflows. Each of them has a page of its own in this chapter.

Most views here change the live system immediately - there is no "undo" button for a stopped
service or a deleted account. Read the confirmation dialogs; they are there for a reason.
