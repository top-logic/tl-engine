---
description: The page Accounts - creating and deleting accounts, resetting passwords and second factors, and editing an account's settings and groups.
order: 10
---

# Accounts

The page *Accounts* lists every account of the application with its user name, whether it is
locked, and its last login. Select an account to see and edit it on the right. *Export to Excel* downloads
the list as a spreadsheet.

## Commands

| Command | What it does |
|---------|--------------|
| *New* | Opens the dialog *New Account*: user name, password, language, *Restricted user* and *Administrator*. *Create* creates the account and selects it. The user name must not be taken already. |
| *Delete* | Deletes the selected account after a confirmation. You cannot delete yourself, nor an administrator. |
| *Reset password* | Opens the dialog *Reset Password*, in which you set a new password for the selected account. Tell the user the new password through a channel of your choice. |
| *Expire password* | Makes the current password expire: the user has to choose a new one at the next login. |
| *Require MFA (enroll)* | Makes a second factor mandatory: at the next login the user sets up an authenticator app. |
| *Reset MFA* | Removes the authenticator app of the account, for a user who lost the phone it ran on. Asks for confirmation. |

Except for *New*, the commands sit in the overflow menu of the toolbar. Password commands only work
for accounts whose password the application manages itself; an account checked against an external
directory keeps its password there.

After *Reset MFA* the account keeps its MFA requirement: a user who must use a second factor sets up
a new authenticator app at the next login, a user for whom it is optional logs in with the password
alone.

## The account form

Press *Edit* to change the account, *Save* to store the change.

- *Login*: user name, first and last name, *Authentication* (where the password is checked; set when
  the account is created), *Administrator* (may do everything, whatever roles the account holds),
  *Restricted user account*, *Locked* (a locked account cannot log in at all, and locking it ends its
  running sessions), *MFA requirement* (*Optional*, *Required* or *Disabled*) and whether an
  authenticator app is set up.
- *Settings*: language, country and time zone of the user.
- *Groups*: the [groups](doc:admin/access-control/groups) the account is a member of, and *Deputy
  for* - the accounts whose access rights this account inherits, handy during a holiday.

Locking is the gentle alternative to *Delete*: the account and everything that refers to it stay,
the user just stays outside.
