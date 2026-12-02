---
description: The page Invitations - inviting people by e-mail to set up their own account, sending an invitation again and revoking an invitation or the access created from it.
order: 15
---

# Invitations

Instead of making up a password and reading it out over the phone, invite people: they get an
e-mail with a link and set up their account themselves. The page *Invitations* lists all
invitations, newest first.

| Column | Meaning |
|--------|---------|
| *E-mail address* | Where the invitation went. It is also the user name of the new account. |
| *Language* | The language of the mails, and of the account created from the invitation. |
| *State* | *Open* (can be accepted), *Expired* (too late - send it again) or *Accepted* (the account exists). |
| *Valid until* | Until when the link works. |
| *Created*, *Created by* | When and by whom the invitation was made. |
| *Accepted*, *Account* | When the person created the account, and the account. |
| *MFA requirement* | Whether the new account has to use a second factor. |

## Commands

| Command | What it does |
|---------|--------------|
| *Invite* | Opens the dialog *Invite* with e-mail address, language and MFA requirement; its *Invite* button stores the invitation and sends the mail. An address that already has an account or an open invitation is refused. |
| *Send again* | Sends the selected invitation once more. An expired one gets a new link and a new expiry date first. Disabled for an accepted invitation. |
| *Revoke invitation* | For an open or expired invitation: deletes it after a confirmation, and its link stops working. |
| *Revoke access* | For an accepted invitation: removes the login created from it, after a confirmation; the invitation goes with it, the contact data of the person stay. |

If the mail cannot be sent, the invitation is created anyway and a warning tells you so - fix the
mail setup and use *Send again*. The accounts created from invitations appear on the page
[Accounts](doc:admin/access-control/accounts) like any other.
