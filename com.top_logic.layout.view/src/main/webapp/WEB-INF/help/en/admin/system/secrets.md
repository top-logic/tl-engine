---
description: The tab Secrets - which passwords and keys the configuration refers to and whether they are available, and setting, generating or removing a secret.
order: 30
---

# Secrets

Passwords, API keys and other secrets the services need are rarely written into the configuration
in plain text; the configuration refers to them - by name, through a variable, a file or a vault.
The tab *Secrets* checks every such reference and tells you whether the secret behind it can be
found. It never shows a secret itself: this page is about knowing, not telling.

## The list of secrets

The list is grouped by the service whose configuration holds the secret. For each reference you see:

| Column | Meaning |
|--------|---------|
| *Property* | Where in the configuration of the service the secret is used. |
| *Source* | The kind of source the secret comes from. |
| *Reference* | How the source identifies the secret: its name, the variable, the file, the vault entry. |
| *Resolved by* | For a secret given by its name, where it is actually looked up. |
| *Status* | *Available*, *Missing* (the source does not have it), *Not set (optional)* (the source does not have it, and the application works without it) or *Error* (it is there but cannot be read). |
| *Message* | For a secret that is not available, the reason. |

Missing secrets are marked as warning, unreadable ones as error. A service with a missing secret
usually fails as soon as it needs it, so a list without marks is the goal. An optional secret that is
not set is no problem and has no mark. *Refresh* checks all secrets again, e.g. after you provided
one.

## Setting and removing a secret

*Set secret* opens a dialog for the selected reference: enter the *Secret* (masked) and press
*Save*. The secret is written to the writable secret storage of the installation under the name the
configuration refers to, replacing a secret stored there before. A service that already read the
secret, e.g. when it was started, may need a [restart](doc:admin/system/services) to use the new
one.

Where the application itself defines the secret, e.g. the API key a calling system must present, let
the dialog make one up:

1. *Generate* fills the field with a long random value. A value already entered is replaced.
2. *Copy* puts the content of the field into the clipboard, so that you can pass it on to the other
   side. Do this before saving: afterwards nobody can display the secret again.
3. *Save* stores the value. *Cancel* drops it, and the previous secret stays valid.

A random value does not suit a secret the other side determines, such as the password of the database
or the key of an AI provider. Enter the value you were given there. Nor does it suit a secret with a
prescribed format, such as the key that encrypts the secrets stored in the database.

*Remove secret* deletes the secret of the selected reference from that storage, after asking.

Both commands work only for a secret given by its name, where the installation has a writable
secret storage and nothing else provides that name first. A storage in the database of the
application also refuses the secrets needed to start the application, e.g. the password of that
database. Where a secret cannot be set or removed, the commands are disabled, and their tooltip says
why.
