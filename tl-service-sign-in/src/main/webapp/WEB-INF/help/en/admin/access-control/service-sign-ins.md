---
description: The view Service sign-ins in the section Access control of the administration - which account signed in at which external service, how and when, and removing a sign-in.
order: 85
---

# Service sign-ins

The application can use other services in the name of a user, such as a ticket system whose tools an agent
calls. Each user signs in there once with an account of their own. The view *Service sign-ins* in the section
*Access control* of the [administration](doc:admin) lists these sign-ins for all accounts.

| Column | Meaning |
|--------|---------|
| *Account* | The account of the application that signed in. |
| *Name* | The name of the service, as the users see it. |
| *Kind* | What kind of service it is and how the account signed in: with a token of the service, or with OAuth on the pages of the service. |
| *Service* | The name of the service in the configuration of the application. |
| *Account at the service* | The account there, for a service at which a user can sign in with several accounts, otherwise *-*. |
| *Signed in* | When the account signed in. |

The token of a sign-in is secret. No view shows it, not even to an administrator.

## Removing a sign-in

*Remove* deletes the selected sign-in after a confirmation. The application then no longer uses the service in
the name of this account. The next time it needs the service, the user is asked to sign in again.

The removal takes effect in this application only. At the service, the access stays valid until it is revoked
there.
