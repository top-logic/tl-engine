---
description: The page OAuth authorizations - every authorization an account gave an OAuth client, and revoking one.
order: 80
---

# OAuth authorizations

When a user signs in to the application from another program - a desktop tool, an agent, a phone
app - through OAuth, the user authorizes that client to act on the user's behalf. The page *OAuth
authorizations* lists these authorizations of **all** accounts, newest first.

| Column | Meaning |
|--------|---------|
| *Account* | The account the client acts as. |
| *Client*, *Client ID* | The name and the identifier of the authorized client. |
| *Resource* | The endpoint the client may call with the authorization. |
| *Scope* | The granted scope. |
| *Authorized* | When the account authorized the client. |
| *Last used* | When the client last used the authorization. |

## Revoking an authorization

Select the authorization and press *Revoke*. After a confirmation, all tokens the client holds for
it are refused from now on, and the client has to sign in again. This is the button to press when
a laptop went missing on a train - the user can always authorize the client again once it is found
on the lost-property shelf.

A client acts as its account and never gets further than the account itself; to see how far that
is, check the account on the page [Effective access](doc:admin/access-control/effective-access).
