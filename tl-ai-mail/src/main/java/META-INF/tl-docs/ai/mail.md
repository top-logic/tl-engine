---
description: Read before letting the AI agents use the mailboxes of the users - the module tl-ai-mail with the skill tl-mail and the tools mail.searchMails, mail.readMail, mail.sendMail and others, the MailboxService with its providers (imap, smtp, sign-in, mail-domain, stores-sent-mails), the shipped configurations mail-account (tl_mailbox_imap_host, tl_mailbox_smtp_host, ...), mail-microsoft365 (tl_m365_mail_client_id, tl_m365_mail_tenant, app registration, SMTP AUTH) and mail-outlook-com (tl_outlook_mail_client_id), shared mailboxes, the card before each mail that is sent, and mails as untrusted text.
order: 69
---

# Mailboxes of the users

With the optional module `tl-ai-mail`, an agent uses the mailbox of the person it works for: "What did the supplier write to me yesterday?", "Answer that we accept the offer". The administrator sets up the mail providers, that is the servers and the way to sign in. Each person signs in there with their own account, on a card in the chat or under *Connected applications* in the account settings ([sign-in of each person at a service](doc:credentials/service-sign-in)). The agent reaches the mailboxes of this person and no others.

The mail server of the application itself (`tl-mail-smtp`, `tl-mail`) is independent of this.

## Adding it to an application

```xml
<dependency>
	<groupId>com.top-logic</groupId>
	<artifactId>tl-ai-mail</artifactId>
</dependency>
```

Then add the files of one or more providers to `metaConf.txt` and set their variables. A provider whose variables are missing is left out; without a provider, the agents get neither the skill nor the tools.

| Files | Mailboxes | Sign-in |
|---|---|---|
| `mail-account.xml`, `mail-account.config.xml` | any server with IMAP and SMTP | address and password |
| `mail-microsoft365.xml`, `mail-microsoft365.config.xml` | [Microsoft 365](#microsoft-365), the accounts of one organization | on the page of Microsoft |
| `mail-outlook-com.xml`, `mail-outlook-com.config.xml` | [Outlook.com](#outlookcom), personal Microsoft accounts | on the page of Microsoft |

All of them need the key that encrypts the stored sign-ins (secret `tl_secret_store_key`), see [storage and security](doc:credentials/service-sign-in#storage-and-security). Gmail is connected through the [MCP server of Google](doc:ai/mcp-sign-in#gmail) instead. Both can be active at the same time and share the tool group `mail`.

### Any mail server

| Variable | Default | Value |
|---|---|---|
| `tl_mailbox_label` | `E-Mail` | what the users call the provider, e.g. the name of the organization |
| `tl_mailbox_imap_host` | | the server to read the mailboxes; empty: switched off |
| `tl_mailbox_imap_port` | `993` | |
| `tl_mailbox_imap_security` | `TLS` | `TLS`, `STARTTLS` or `NONE` |
| `tl_mailbox_smtp_host` | | the server to send mails |
| `tl_mailbox_smtp_port` | `465` | `587` with `STARTTLS` |
| `tl_mailbox_smtp_security` | `TLS` | `TLS`, `STARTTLS` or `NONE` |

The certificate of the server is always checked. `NONE` sends passwords unencrypted and is only meant for a server on the same machine.

### Microsoft 365

Register the application once in the admin center of Microsoft Entra, in the directory of the organization:

1. *App registrations › New registration*, supported account types: accounts in this organizational directory only.
2. Redirect URI, platform *Web*: `<address of the application><context path>/service-sign-in/callback`. The address is that of the variable `tl_host`.
3. *API permissions*: the delegated permissions `IMAP.AccessAsUser.All`, `SMTP.Send` and `offline_access`. Grant the admin consent if the organization does not let its users consent.
4. *Certificates & secrets*: create a client secret. It expires; replace it before.
5. Set the variables:

| Variable | Value |
|---|---|
| `tl_m365_mail_client_id` | *Application (client) ID*; empty: switched off |
| `tl_m365_mail_tenant` | *Directory (tenant) ID* |
| `tl_m365_mail_client_secret` | the client secret, a [secret](doc:credentials/secret-stores) of the installation |

Exchange Online has to allow the two protocols for the mailboxes. Sending over SMTP with a sign-in (*SMTP AUTH*) is switched off in many organizations. An administrator switches it on per mailbox in the admin center (*Active users › Mail › Manage email apps › Authenticated SMTP*) or with `Set-CASMailbox -Identity anna@example.com -SmtpClientAuthenticationDisabled $false`. If it is off, the sign-in is refused, because the application checks both servers.

One provider serves one organization: its tenant is part of the address the tokens come from, and the application accepts no other. For a second organization, copy the `<provider>` into the configuration of the application, with another `name` and its own client, secret and tenant.

### Outlook.com

Personal accounts need a registration and a provider of their own, next to that for an organization:

1. Register an application as above, but with the supported account type *Personal Microsoft accounts* (or with one that includes them).
2. The same redirect URI, permissions and client secret.
3. Set `tl_outlook_mail_client_id` and the secret `tl_outlook_mail_client_secret`. There is no tenant to set: all personal accounts belong to the same one.

IMAP is switched off in a mailbox at first. Each person switches it on in the settings of Outlook.com, under *Mail › Forwarding and IMAP*. The card and the dialog to sign in say so.

### A provider of your own

```xml
<config service-class="com.top_logic.ai.mail.MailboxService">
	<instance>
		<providers>
			<provider name="my-mail">
				<imap host="imap.example.com"/>
				<smtp host="smtp.example.com" port="587" security="STARTTLS"/>
				<sign-in class="com.top_logic.service.signin.PasswordSignIn">
					<label>
						<en>My mail</en>
						<de>Meine Post</de>
					</label>
				</sign-in>
			</provider>
		</providers>
	</instance>
</config>
```

- `sign-in` is a `PasswordSignIn` or an `OAuthSignIn`, see [ways to sign in](doc:credentials/service-sign-in#ways-to-sign-in). The token of the latter goes to both servers with the mechanism `XOAUTH2`.
- `mail-domain` completes the address of a person who signs in with a name instead of an address.
- `stores-sent-mails="true"` says that the server itself puts sent mails into the folder of sent mails. Otherwise the application does.
- The name of a provider belongs to the stored sign-ins, and the addresses of its servers are part of their encryption: after a change of either, the persons sign in again. The former sign-ins stay stored until then, and work again if the change is undone.

`max-connections` and `connection-idle-seconds` of the service limit the mailboxes that are open at the same time.

## Several and shared mailboxes

A person can sign in with several mailboxes of a provider. The agent then names the mailbox in each call, and each answer names it.

For a shared mailbox (`support@example.com`), the person signs in with the own account and enters the address of the mailbox in addition. The mail server decides whether they may use it. With a password, this needs a server that supports the authorization identity of the mechanism `PLAIN`; the application refuses a server that would open the mailbox of the person instead.

## What the agent can do

| Tool | Effect | Question to the user |
|---|---|---|
| `mail.listMailboxes`, `mail.listFolders`, `mail.searchMails`, `mail.readMail`, `mail.readThread`, `mail.readAttachment` | read; a mail stays unread | none |
| `mail.createDraft`, `mail.moveMails`, `mail.flagMails` | change the mailbox | as for every external call, can be allowed for the chat |
| `mail.sendMail`, `mail.sendDraft` | send | [at every call](doc:ai/security/tool-authorization#tools-that-ask-at-every-call) |

- `sendMail` writes a new mail, an answer, an answer to all, or forwards a mail, with files of the chat. An answer belongs to the conversation (`In-Reply-To`, `References`).
- The card shows the sender, each recipient with the full address (also those an answer to all adds, and hidden copies), the subject, the complete text and the files. Exactly this mail is sent: it is composed before the question and not again.
- The card of the tools that change the mailbox shows the draft, or the sender and subject of each mail that is moved or marked.
- In a run in which nobody can answer, nothing is sent. The agent can write a draft.
- A recipient is one plain address. A line break in a recipient or a subject is refused.
- A mail has at most 50 recipients and 20 MB of files.
- Mails are never deleted. A draft that was sent goes to the trash.

All tools are in the group `mail`, which is granted to all users as delivered, because each reaches only their own mailboxes. To grant it to single roles, remove it from `<all-users>` with `config:operation="remove"` and add it to the [policy](doc:ai/security/tool-access-configuration) of the roles. The skill `tl-mail` belongs to `TL_SingleAgent`; an agent of the application names it in its `<skills>`.

## Security

- **A mail is written by somebody else.** Subject, names, text and names of attachments are marked as data for the model ([marking of untrusted content](doc:ai/security/result-filtering#marking-untrusted-content)). The marking lowers the risk that a mail steers the agent; the question before each sending is what prevents it from sending anything unseen.
- **Hidden text is left out.** What an HTML mail hides from its reader is not given to the agent. A draft that is sent is shown with everything in it.
- **Nothing is loaded.** A picture in a mail is given by its description, without its address, so its sender does not learn that the mail was read.
- **Credentials stay in the application.** They are stored encrypted for the person, the provider and its servers, and appear neither in a log or an error nor in TL-Script, in the chat or in a request to the model.
- **The text of the mails goes to the provider of the language model**, as everything an agent reads. Decide whether this is allowed before switching on a provider of mailboxes.

## Testing

`GreenMail` serves as a mail server in tests, see `TestMailTool` in the module. The demo application `tl-ai-demo` has a script that starts one with sample mails, see the section *Mails* of its README.
