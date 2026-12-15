---
description: The page Registrations - the accounts visitors registered themselves, and approving or rejecting a registration that waits for approval.
order: 16
---

# Registrations

Where the application lets visitors register on their own, each registration is recorded here,
newest first. Depending on the setup, a new account can log in right away or stays locked until an
administrator approves it - that is you.

| Column | Meaning |
|--------|---------|
| *E-mail address* | The address the visitor registered with, also the user name of the account. |
| *State* | *Pending* (the account is locked until approved) or *Approved* (the account can log in). |
| *Registered* | When the visitor registered. |
| *Approved*, *Approved by* | When and by whom the registration was approved. Empty for a registration that needed no approval. |
| *Account* | The registered account. |

## Commands

| Command | What it does |
|---------|--------------|
| *Approve* | Unlocks the account of a pending registration and, where the application sends approval mails, tells the person by e-mail. |
| *Reject* | Deletes the account of a pending registration with its personal data, after a confirmation. No mail is sent. |

Both work on pending registrations only. Rejecting cannot be undone; if you are not sure
about a stranger, leaving them pending costs nothing.

The same *Approve* command is in the toolbar of the page
[Accounts](doc:admin/access-control/accounts), for the selected account if it waits for approval.
Unlocking such an account there by clearing *Locked* counts as an approval too, just without
the mail.
