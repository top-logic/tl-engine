---
description: The section Passkeys of an account on the page Accounts - which passkeys an account has, and deleting one that is lost or no longer trusted.
order: 12
---

# Passkeys of an account

A passkey lets a user log in with a fingerprint, a face or the PIN of a device - instead of the
password or in addition to it, depending on how the application uses passkeys. Users set their passkeys up themselves; on the page *Accounts* you see the result. Select
an account: below its form, the section *Passkeys* lists the passkeys of that account, oldest first.

| Column | Meaning |
|--------|---------|
| *Name* | The name the user gave the passkey, usually the device it lives on. |
| *Created* | When the passkey was set up. |
| *Last used* | When the account last logged in with it. A passkey unused for a long time may sit on a device in a drawer. |
| *Backed up* | Whether the passkey is synchronized by its provider, so that it survives the loss of a single device. |

## Deleting a passkey

Select a passkey and press *Delete* when its device is lost or stolen, or you no longer trust it.
After a confirmation the passkey is gone, and the account can no longer log in with it.

*Delete* does not check whether the account can spare the passkey. An account that must use a
second factor and loses its last one sets up a new one at its next login - so deleting the last
passkey locks nobody out, it merely gives the user something to do.
