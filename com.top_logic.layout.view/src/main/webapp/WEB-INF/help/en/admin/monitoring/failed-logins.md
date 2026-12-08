---
description: The tab Failed logins - the login attempts of a time range that did not succeed, with user, client and reason.
order: 50
---

# Failed logins

The tab *Failed logins* lists every login attempt that was turned away. A handful of entries is
normal - people mistype passwords, especially on Monday mornings. Hundreds of attempts for the same
account from the same address are a different story.

## Choosing the time range

Above the table, *From (inclusive)* and *To (exclusive)* select the attempts made within the range.
It starts out as the last seven days including today. Clear a field to leave the range open on that
side: without a start the table reaches back to the first recorded attempt, without an end up to
now. The table follows every change of the range at once.

## The table

| Column | Meaning |
|--------|---------|
| *Time* | When the attempt was made. |
| *User* | The user name that was entered - which need not be an existing account. |
| *Client IP* | The address the attempt came from. |
| *Server* | The server that received the attempt. |
| *Reason* | Why the login was refused. |

The newest attempts come first until you sort the table yourself.

## Commands

- *Refresh* reads the attempts again, so that attempts made since you opened the tab show up.
- *Export to Excel* saves the displayed rows as an Excel file, e.g. for the security team.

To see the successful logins, switch to the tab [Sessions](doc:admin/monitoring/sessions).
