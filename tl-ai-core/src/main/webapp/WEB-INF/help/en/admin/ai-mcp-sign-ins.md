---
description: The view MCP sign-ins in the section AI of the administration - which account signed in at which external service for the agents, how and when, and removing a sign-in.
order: 65
---

# MCP sign-ins

An agent can use the tools of other services, such as a ticket system. Some of these services want to know
for whom the agent works: each user signs in there once, and the agents then use the service in the name of
this user. The view *MCP sign-ins* in the section *AI* of the [administration](doc:admin) lists these
sign-ins for all accounts.

| Column | Meaning |
|--------|---------|
| *Account* | The account that signed in. |
| *Service* | The name of the service, as the users see it. |
| *MCP server* | The name of the service in the configuration of the application. |
| *Method* | How the account signed in: with a token of the service, or with OAuth on the pages of the service. |
| *Signed in* | When the account signed in. |

The token of a sign-in is secret. No view shows it, not even to an administrator.

## Removing a sign-in

*Remove* deletes the selected sign-in after a confirmation. The agents of this account then no longer use the
service in its name. The next time one of them needs the service, the user is asked to sign in again.

The removal takes effect in this application only. At the service, the access stays valid until it is revoked
there.
