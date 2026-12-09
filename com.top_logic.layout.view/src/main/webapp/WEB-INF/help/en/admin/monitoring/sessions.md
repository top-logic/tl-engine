---
description: The tab Sessions - the user sessions begun in a time range and the log entries of a session.
order: 40
---

# Sessions

The tab *Sessions* is the guest book of the application: every login starts a session, and every
session is recorded here with its user, its time and where it came from.

## Choosing the time range

Above the table, *From (inclusive)* and *To (exclusive)* select the sessions begun within the
range. It starts out as the last seven days including today. Clear a field to leave the range open
on that side: without a start the table reaches back to the first recorded session, without an end
up to now. The table follows every change of the range at once.

## The table

| Column | Meaning |
|--------|---------|
| *User* | The account that logged in. |
| *Login* | When the session began. |
| *Logout* | When it ended; empty for a session that is still active. |
| *Client* | The computer the user worked from. |
| *Server* | The server the session ran on - interesting when the application runs on several servers. |
| *Log mark* | The mark the log entries of the session carry, see below. |

The newest sessions come first until you sort the table yourself.

## Commands

- *Refresh* reads the sessions again, so that logins since you opened the tab show up.
- *Session log* opens the dialog *Log of the session* for the selected session: all entries of the
  log files written while a request of that session was handled, the newest first. It is the
  fastest way to answer "what happened when this user got that error?". The dialog offers an Excel
  export of its entries as well.
- *Export to Excel* saves the displayed rows as an Excel file.

The log mark is part of the message of each log entry of the session. To find these entries in the
[log viewer](doc:admin/monitoring/logs) instead, filter its column *Message* by the mark.
