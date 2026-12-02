---
description: The tab Secrets - which passwords and keys the configuration refers to and whether they are available, setting a secret, and encrypting values for the configuration.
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
| *Status* | *Available*, *Missing* (the source does not have it) or *Error* (it is there but cannot be read). |
| *Message* | For a secret that is not available, the reason. |

Missing secrets are marked as warning, unreadable ones as error. A service with a missing secret
usually fails as soon as it needs it, so a list without marks is the goal. *Refresh* checks all
secrets again, e.g. after you provided one.

## Setting and removing a secret

*Set secret* opens a dialog for the selected reference: enter the *Secret* (masked) and press
*Save*. The secret is written to the writable secret storage of the installation under the name the
configuration refers to, replacing a secret stored there before. A service that already read the
secret, e.g. when it was started, may need a [restart](doc:admin/system/services) to use the new
one.

*Remove secret* deletes the secret of the selected reference from that storage, after asking.

Both commands work only for a secret given by its name, where the installation has a writable
secret storage and nothing else provides that name first. Otherwise the commands are disabled, and
their tooltip says why.

## Encrypting and decrypting values

Some configuration settings accept a value in encrypted form instead of plain text.
*Encrypt value* opens a dialog: enter the *Plain value*, choose the *Format* and press *Encrypt*;
copy the *Encrypted value* into the configuration. The dialog stays open for further values.

- *Configuration encryption* is accepted by every encrypted configuration setting. It gives a
  different text each time, all of which decrypt to the same value - so don't be alarmed when
  encrypting the same password twice gives two answers.
- *RSA encoding* is accepted only by a few special settings, which the dialog names.

*Decrypt value* does the reverse: enter the *Encrypted value*, choose the format it was written in
and press *Decrypt* to see the *Plain value*. A value not encrypted in the chosen format is
reported as error.
