---
description: The tab Login messages - messages every user has to confirm after logging in, their validity period and how often they are shown again.
order: 65
---

# Login messages

A login message is the notice on the office door, except that nobody can walk past it: after
logging in, each user is shown the messages due for them and has to confirm them with *OK* before
getting into the application. Use it for terms of use, announcements of planned
[maintenance](doc:admin/system/maintenance) or news everybody should read once.

## The list of messages

The tab *Login messages* lists all messages with their *Name*, whether they are *Active*, and their
*Valid from* and *Valid to* dates. Selecting a message shows it in the form beside the list, where
you change it with *Edit* and *Save*.

- *New* - opens a dialog for a new message; fill in the fields and press *Create*.
- *Ask again for confirmation* - all users have to confirm the selected message again at their next
  login, also those who confirmed it already. Useful after you changed the terms of use.
- *Delete* - deletes the selected message after asking.

The last two are in the overflow menu of the toolbar.

## The fields of a message

| Field | Meaning |
|-------|---------|
| *Name* | The name under which you administer the message. Users do not see it, but it decides the order in which several messages are listed. |
| *Active* | Only an active message is shown. Instead of deleting a message, make it inactive, so you can activate it again later. |
| *Valid from*, *Valid to* | The message is shown only to users logging in on or after, and on or before, these dates. Leave them empty for no limit. |
| *Confirmation interval (in days)* | After how many days a confirmed message is shown again. Empty: each user confirms it only once. 0: it is shown at every login - use it sparingly, unless you want to be remembered. |
| *Message* | The text shown to the user, with formatting and images. |

When several messages are due, the user sees them one below the other and confirms them all at
once. Closing the dialog instead cancels the login.
