---
description: The page Access tokens - all personal access tokens of all accounts, and revoking one that leaked.
order: 20
---

# Access tokens

An access token lets a client - an agent driving the user interface, an MCP client, another
application - act as the account that created it, within the permissions of the token. Users create
and revoke their own tokens in their settings under *Connected applications*. The page *Access
tokens* shows the tokens of **all** accounts, newest first, so that you can step in when a user
cannot. The page is present only if the application offers any permission for a token at all.

| Column | Meaning |
|--------|---------|
| *Account* | The account the token acts as. A request with the token has exactly the rights of this account. |
| *Name* | What the token is for, as its creator named it. |
| *Token* | The beginning of the token. The whole token is shown only once, when it is created, and is not stored. |
| *Permissions* | What the token admits a client to; each endpoint accepts only tokens with its permission. |
| *Created*, *Expires*, *Last used* | When the token was created, from when on it is refused (empty: never), and when a client last used it. |

## Revoking a token

Select the token and press *Revoke*. After a confirmation, every client presenting the token is
refused from now on. There is no way back - the client needs a new token.

Found a token in a log file or a chat message? Compare its first characters with the column
*Token* to find the culprit, then revoke it. To cut off every client of an account at once, revoke
all of its tokens - or [lock the account](doc:admin/access-control/accounts), which keeps its
clients out along with the user.
