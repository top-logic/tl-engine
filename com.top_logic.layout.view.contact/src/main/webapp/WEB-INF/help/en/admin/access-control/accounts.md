---
description: The page People - creating and deleting persons, giving them a login or taking it away, resetting passwords and second factors, and editing contact data, settings and groups.
order: 10
---

# People

The page *People* lists the persons known to the application with last name, first name, e-mail
address, whether they have a login and whether that login is locked. A person need not be able to
log in - a contact without a login is a perfectly respectable citizen of the address book. Select a
person to see and edit them on the right. *Export to Excel* downloads the list as a spreadsheet.

## Persons and logins

| Command | What it does |
|---------|--------------|
| *New person* | Opens the dialog *New person*: title, first and last name and e-mail address. Tick *Allow login* to create the login right away, with user name, password, language, *Restricted user* and *Administrator*. *Create* creates the person and selects it. |
| *Add login* | Gives the selected person a login, in the dialog *New Account*. Not offered for a person who already has one. |
| *Remove login* | Deletes the login of the selected person after a confirmation; the contact data remain. You cannot remove your own login, nor that of an administrator. |
| *Delete contact* | Deletes the selected person after a confirmation. A person with a login can be deleted only after the login was removed. |

## Passwords and second factors

These commands act on the login of the selected person:

| Command | What it does |
|---------|--------------|
| *Reset password* | Opens the dialog *Reset Password*, in which you set a new password. |
| *Expire password* | The user has to choose a new password at the next login. |
| *Require MFA (enroll)* | Makes a second factor mandatory: at the next login the user sets up an authenticator app. |
| *Reset MFA* | Removes the authenticator app of the login, for a user who lost the phone it ran on. Asks for confirmation. A user who must use a second factor sets up a new one at the next login. |

Except for *New person* and *Add login*, the commands sit in the overflow menu of the toolbar.
Password commands work only for logins whose password the application manages itself.

## The person form

Press *Edit* to change the person, *Save* to store the change - contact data and login are edited
together.

- *Personal data* and *Contact details*: title, names, e-mail, phone numbers, fax and remarks.
- *Login* (only for a person with a login): user name, *Authentication* (where the password is
  checked), *Administrator* (may do everything, whatever roles the account holds), *Restricted user
  account*, *Locked* (cannot log in at all; locking ends the running sessions), *MFA requirement*
  (*Optional*, *Required* or *Disabled*) and whether an authenticator app is set up.
- *Settings*: language, country and time zone.
- *Groups*: the [groups](doc:admin/access-control/groups) of the login, and *Deputy for* - the
  accounts whose access rights this one inherits.

Locking a login is the gentle alternative to removing it: the user stays outside, everything else
stays as it is.
