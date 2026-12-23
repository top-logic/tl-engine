---
description: Read before offering users a password reset, a reset of their second factor, an invitation to create their own account or an open self-registration without invitation - the UI-independent module tl-security-selfservice-core (InvitationModule with the invitation lifecycle - createInvitation, findOpenInvitation, acceptInvitation, renewInvitation, sendInvitation, resendInvitation -, its options invitation-validity, invitation-link and authentication-device, InvitationLink, the configurable mail texts (invitation-text, verification-text, reset-password-text, reset-mfa-text, MailText) and mail scripts written in the language of the recipient, sendResetPasswordMail, sendResetMFAMail, the TL-Script functions sendInvitation, invitationRenew, invitationResend and invitationExistingAccount, taken addresses (existingAccount, Person.allByEMail, accounts synchronized by LDAP or provisioned by OpenID with a user name other than their e-mail address), the model type tl.security.selfservice:Invitation with its state open / expired / accepted and its language, CurrentUserLanguageDefault, the self-registration SelfRegistration with its option self-registration - mode off / direct / approval, set from the variable tl_self_registration (alias %SELF_REGISTRATION%, default off), captcha, set from the variable tl_self_registration_captcha (alias %SELF_REGISTRATION_CAPTCHA%, default true), callback, registration-text, registration-mail, registration-exists-text, registration-exists-mail, approval-text, approval-mail -, requestCode, register, approve, reject, pendingRegistration, the TL-Script functions registrationEnabled, registrationCaptcha, registrationApprove, registrationReject and registrationPending, the model type tl.security.selfservice:Registration with its state pending / approved, ApplicationAddress), the classic module tl-security-selfservice (the login hook CreateLoginHook, the shared dialogs CheckAccountCode and CreateAccountDialog with the classic AccountRequest (InvitationRequest, RegistrationRequest), the registration dialog RegisterDialog with its login command RegisterDialog$Opener and the captcha field, ForgotPasswordDialog, ResetMFADialog, AbstractVerificationCodeDialog, the admin dialogs "Invite users", "Invitations" with the commands "Revoke invitation" and "Revoke access", and "Registrations" with the commands "Approve registration" and "Reject registration", and the command "Approve registration" of the account table) and the React flows of tl-layout-view-selfservice (<request-password-reset> with the PasswordResetRequest and the PasswordResetFlow - the second factor through EnrolledSecondFactorStep, the new password through ResetPasswordStep in change-password.view.xml -, its option password-reset-timeout, the TL-Script function passwordResetEnabled, forgot-password.view.xml, the reset of a lost authenticator app at the login with <request-second-factor-reset>, the ResetSecondFactorRequest, the overlay of otp.view.xml, LoginFlow.allowsSecondFactorReset and LoginFlow.cancel, the TL-Script function secondFactorResetAvailable, the invitation page accept-invitation.view.xml with <request-invitation-code>, the registration dialog register.view.xml with <request-registration-code> and the captcha, the shared dialogs verification-code.view.xml and create-account.view.xml with <check-verification-code>, <send-new-code>, <create-own-account>, the MailCodeRequest and the AccountRequest (InvitationRequest, RegistrationRequest), the login command "Register", the administration views admin/access-control/invitations.view.xml with create-invitation.view.xml and the commands "Revoke invitation" and "Revoke access", admin/access-control/registrations.view.xml with the commands "Approve" and "Reject", the command "Approve" added to accounts.view.xml), the approval and rejection of registered accounts and who may approve or reject, the demo setup, and VerificationCode, the code of all these flows.
order: 20
---

# Self-service: password reset, MFA reset, invitations, registration

Users reset a forgotten password or a lost second factor themselves, and an administrator invites
people by e-mail to create their own account. The identity proof in all three is a verification code
sent by e-mail. In an application with an open user base, visitors also register an account
without an invitation. The flows live in three modules:

| Module (artifact) | UI | Contents |
|---|---|---|
| `tl-security-selfservice-core` | none | `InvitationModule` with the invitation lifecycle and the self-registration, `sendInvitation`, the mail scripts and their texts, the `Invitation` and `Registration` models, their schema and migrations |
| `tl-security-selfservice` | classic | the dialogs for password reset, MFA reset, account creation and registration, the admin dialogs for invitations and registrations; depends on `tl-security-selfservice-core` and on `tl-security-captcha-classic` for the captcha field |
| `com.top_logic.layout.view.selfservice` (`tl-layout-view-selfservice`) | React view UI | password reset, reset of a lost authenticator app at the login, the page accepting an invitation, the registration, the administration of the invitations and registrations; depends on `tl-security-selfservice-core` for `InvitationModule` and on `tl-security-captcha-view` for the captcha |

The second factor itself is described in [Multi-factor authentication](doc:authentication/mfa).

## Prerequisites

- Mail delivery: `tl-security-selfservice-core` depends on `tl-mail-smtp`; the mails are sent by
  the TL-Script function `sendMail(...)`. Without a configured `MailSenderService` the classic "Forgot password" and
  "Reset multi-factor authentication" commands and the React "Forgot password?" are hidden.
- An e-mail address on the account (`getUser().getEMail()`), and for a password reset an
  `AuthenticationDevice` that allows password changes (`allowPwdChange()`).

## Configuration: `InvitationModule`

`InvitationModule` (`com.top_logic.security.selfservice.invitation`) holds the code parameters, the
options of the invitations and the four mail scripts with their texts. `tl-security-selfservice-core` configures it in
`tl-security-selfservice-core.conf.config.xml`:

```xml
<config service-class="com.top_logic.security.selfservice.invitation.InvitationModule">
	<instance class="com.top_logic.security.selfservice.invitation.InvitationModule"
		code-validity="5min"
		password-reset-timeout="15min"
		verification-code-size="6"
		invitation-validity="7d"
		authentication-device="dbSecurity"
	>
		<invitation-link page="/servlet/LayoutServlet"/>
		<invitation-text>
			<subject>
				<en>Invitation to {0}</en>
				<de>Einladung zu {0}</de>
			</subject>
			<body>
				<en><![CDATA[<p>Dear Recipient,</p> ... <a href="{1}">{1}</a> ...]]></en>
				<de><![CDATA[<p>Guten Tag,</p> ... <a href="{1}">{1}</a> ...]]></de>
			</body>
		</invitation-text>
		<invitation-mail><![CDATA[invitation -> applicationName -> link -> subject -> body -> { ... sendMail(...) ... }]]></invitation-mail>
		<verification-text>...</verification-text>
		<verification-mail><![CDATA[invitation -> applicationName -> code -> subject -> body -> { ... }]]></verification-mail>
		<reset-password-text>...</reset-password-text>
		<reset-password-mail><![CDATA[email -> applicationName -> code -> subject -> body -> { ... }]]></reset-password-mail>
		<reset-mfa-text>...</reset-mfa-text>
		<reset-mfa-mail><![CDATA[email -> applicationName -> code -> subject -> body -> { ... }]]></reset-mfa-mail>
	</instance>
</config>
```

| Option | Meaning |
|---|---|
| `code-validity` | How long a verification code is accepted after it was created. |
| `password-reset-timeout` | The time a password reset has in both UIs, once the mailed code is confirmed, to confirm the second factor and set the new password, default 15 minutes (`InvitationModule.passwordResetDeadline()`). |
| `verification-code-size` | Number of digits of a code (4 to 18). |
| `invitation-validity` | How long an invitation can be accepted after it was created or renewed, default 7 days. |
| `invitation-link` | The page the invitation link leads to (`InvitationLink`), see [the link](doc:authentication/self-service#the-link). |
| `authentication-device` | The ID of the `AuthenticationDevice` on which an accepted invitation or a registration creates the account, default `dbSecurity`. |
| `invitation-text` | Subject and content of the invitation mail; `{0}` is the application title, `{1}` the invitation link. |
| `invitation-mail` | Called with the `Invitation`, the application title, the invitation link and subject and content of `invitation-text`. |
| `verification-text` | Subject and content of the mail confirming an invitation; `{0}` is the application title, `{1}` the code. |
| `verification-mail` | Called with the `Invitation`, the application title, the code that confirms the invitation and subject and content of `verification-text`. |
| `reset-password-text` | Subject and content of the password reset mail; `{0}` is the application title, `{1}` the reset code. |
| `reset-password-mail` | Called with the e-mail address, the application title, the reset code and subject and content of `reset-password-text`. |
| `reset-mfa-text` | Subject and content of the mail resetting the second factor; `{0}` is the application title, `{1}` the reset code. |
| `reset-mfa-mail` | Called with the e-mail address, the application title, the reset code and subject and content of `reset-mfa-text`. |
| `self-registration` | Registration without invitation, see [Self-registration](doc:authentication/self-service#self-registration). |

### Mail texts

The `*-text` options are configurations of `MailText` (`tl-mail-smtp`, package
`com.top_logic.base.mail`) with an internationalized `subject` and an internationalized HTML `body`.
The shipped texts are German and English and written inline in
`tl-security-selfservice-core.conf.config.xml`; an application changes them in its own
configuration of the service, also in the service editor of the running application:

```xml
<config service-class="com.top_logic.security.selfservice.invitation.InvitationModule">
	<instance>
		<invitation-text>
			<subject>
				<en>Your access to {0}</en>
				<de>Ihr Zugang zu {0}</de>
			</subject>
			<body>
				<en><![CDATA[<p>Welcome!</p><p><a href="{1}">Create your account</a></p>]]></en>
				<de><![CDATA[<p>Willkommen!</p><p><a href="{1}">Zugang anlegen</a></p>]]></de>
			</body>
		</invitation-text>
	</instance>
</config>
```

### Mail scripts

Each script gets subject and content of its text after its other arguments - as fourth and fifth
argument, `registration-exists-mail`, which sends no code, as third and fourth -, unfilled, and
fills them itself, so it can add further information:

```
invitation -> applicationName -> link -> subject -> body -> {
  mailBody = $body.fill($applicationName, regex('&').regexReplace($link, '&amp;')).localize();
  mailSubject = $subject.fill($applicationName).localize();
  ...
}
```

The content is HTML, so the `&` between the parameters of the link is written as `&amp;`: some mail
programs read an unescaped `&lang` as the entity of that name and break the link.

A script declaring only the first three parameters keeps working; it ignores the texts. The shipped
scripts send the HTML content as `text/html` by wrapping it in
`binary(name: "mail.html", contentType: "text/html", data: ...)`, since `sendMail` sends a plain
string as `text/plain`. An application redefines the scripts in its own configuration of the
service.

Instead of a script, each mail option also takes the name of a Java class implementing the function
the option stands for, nested in the configuration interface declaring it: `invitation-mail`
`InvitationModule.Config.InvitationMail`, `verification-mail`
`InvitationModule.Config.VerificationMail`, `reset-password-mail`, `reset-mfa-mail` and
`registration-mail` `InvitationModule.Config.CodeMail`, `registration-exists-mail`
`SelfRegistration.Config.RegistrationExistsMail` and `approval-mail`
`SelfRegistration.Config.ApprovalMail`. The parameters of their method `send(...)` are the arguments
of the script in the same order, the subject and content of the text as `ResKey`; its result is
the result of the script.

```xml
<reset-password-mail>com.example.mail.MyCodeMail</reset-password-mail>
```

All mail functions are executed without access checks: `reset-password-mail`, `reset-mfa-mail` and
`verification-mail` run before anyone is logged in, and the recipient of `invitation-mail` is fixed
by the invitation, so the account sending an invitation needs no right to
[send mail](doc:access-script-functions) on its own. Whether an account may send an invitation is
decided by the functions `sendInvitation` and `invitationResend`: called from a script evaluated
with the access rights of the current user, they require the right to change (`Write`) the
invitation, as does `invitationRenew`, which invalidates its link, and fail with a `TopLogicException` naming the function otherwise. An invitation created
in the same transaction may be sent by its creator. A call from a script evaluated without access
checks is not checked. `registrationApprove`, which sends the `approval-mail`, requires the right to
change the registration in the same way.

### Language of the mails

`InvitationModule` runs each script with the language of the recipient as the locale of the current
sub-session (`SubSessionContext.withLocale(...)`), so `localize()` and the application title are in
this language, also in a redefined script:

- `invitation-mail` and `verification-mail` (also when an invitation is sent again): the `language`
  of the `Invitation` (`InvitationModule.invitationLanguage(...)`).
- `reset-password-mail` and `reset-mfa-mail`: the language of the account the mail is for
  (`InvitationModule.accountLanguage(...)`).
- The mails of the [self-registration](doc:authentication/self-service#self-registration):
  `registration-exists-mail` and `approval-mail` in the language of the account the mail is about,
  `registration-exists-mail` for an address with an open invitation in the language of the
  invitation; `registration-mail` in the default language of the application
  (`InvitationModule.defaultLanguage()`), since the visitor has neither an account nor an invitation.

Without such a language, the mail is written in the default language of the application
(`DefaultLocaleDefault`).

## Password reset

Classic UI: `tl-security-selfservice` adds "Forgot password" (`ForgotPasswordDialog$Opener`) to the
toolbar of the login dialog through `LoginViewDialog$Config`. In `ForgotPasswordDialog` the user
enters the user name and requests a code; the code is mailed through `reset-password-mail`
(`InvitationModule.sendResetPasswordMail(account, code)`) only if
the account exists, allows a password change and has an e-mail address, and the dialog shows the
same message in every case, so it does not reveal which user names exist. A correct code is used
up and starts the rest of the reset, whose time is `password-reset-timeout`, counted from the
confirmed code (`InvitationModule.passwordResetDeadline()`, a `LoginDeadline`):

- An account with a second factor (`Person.getMFASecret()`) confirms it in `CheckOTPDialog` with
  the one-time code of its authenticator app. The dialog opens `withoutToolbarCommands()`, so
  "Reset multi-factor authentication" is not offered: the mailbox alone does not replace the
  password of an account with a second factor. Wrong codes count in `LoginFailuresModule` as at the
  login. An account without a second factor skips this step.
- `ChangePasswordDialog` asks for the new password twice, without the forgotten one.

A step finished after `password-reset-timeout` closes its dialog with "The password reset has taken
too long" (`ERROR_PASSWORD_RESET_EXPIRED`), and the user requests a new code in
`ForgotPasswordDialog`. After the change the user logs in with the new password.

React UI: `tl-layout-view-selfservice` contributes "Forgot password?" to `<login-commands/>`
(`WEB-INF/autoconf/login.selfservice.config.xml`, see
[contributing a login command](doc:authentication#contributing-a-login-command)), shown while
`passwordResetEnabled()` holds (`PasswordResetFunctions`): the `InvitationModule` is active and
mail is configured.

1. `forgot-password.view.xml` takes the user name (`tl.login:ForgotPassword`) and runs
   `<request-password-reset/>` (`RequestPasswordResetAction`). Without a configured
   `MailSenderService` it refuses the request (`ERROR_MAIL_NOT_CONFIGURED`): the code is sent by
   mail only. Requests for the same user name are throttled (`VerificationCode.throttleRequest`).
   It mails a `VerificationCode` under the same conditions as the classic dialog and opens the
   shared code dialog `verification-code.view.xml` with the message "If an account with that name
   exists, ...". The dialog carries a `PasswordResetRequest` and the code on its channels `request`
   and `verification`, which stay on the server. For a user name without a suitable account the
   code is `VerificationCode.unmatchable()`: the dialog answers exactly as for a wrong code, so it
   does not reveal which user names exist. "Send new code" requests a new code for the same user
   name.
2. `<check-verification-code/>` checks the entered code (expiry after `code-validity`, refused after
   three wrong entries) and begins the `PasswordResetFlow` of the account, a `LoginFlow` with fixed
   steps whose time is `password-reset-timeout`, counted from the confirmed code:
   - `EnrolledSecondFactorStep`: an account that has set up a second factor confirms it exactly as
     at the login - the one-time code of its authenticator app, its passkey, or a choice of several.
     The step never sets a second factor up; an account without one passes it. The mailbox alone
     therefore does not replace the password of an account with a second factor.
   - `ResetPasswordStep`: `change-password.view.xml` asks for the new password twice, without the
     forgotten one; `<change-password/>` (`ChangePasswordApplyAction`) sets it through
     `AuthenticationDevice.setPassword(...)`, which applies the password policy of the device. The
     action finishes the step only while it is the due step of the flow, so no client skips the
     second factor.
3. After the last step the dialog closes with the message that the password has been changed. The
   user is not logged in by the reset and logs in with the new password. A step finished after
   `password-reset-timeout` is refused (`ERROR_PASSWORD_RESET_EXPIRED`), and the user requests a new
   code.

The steps of the login configured in the application (e.g. accepting terms of use) do not run in a
password reset.

## Resetting the second factor

A user who has lost the authenticator app removes it from the account at the login, with a code
mailed to the account (`reset-mfa-mail`, `InvitationModule.sendResetMFAMail(account, code)`). Both
UIs offer it after the password was accepted, when the account has an authenticator app (a secret)
and an e-mail address and mail is configured - never during a password reset: there the mailbox has
taken the place of the password already, and a reset of the second factor by a further mail code
would let the mailbox alone replace both factors. A correct code clears the secret
(`Person.setMFASecret(null)`) and ends the login. At the next login an `optional` account logs in
with the password alone, a `required` account sets a new second factor up.

Classic UI: `tl-security-selfservice` adds "Reset multi-factor authentication"
(`ResetMFADialog$Opener`) to the toolbar of `CheckOTPDialog` through `CheckOTPDialog$Config`. The
`CheckOTPDialog` of a password reset does not offer it. A correct code in `ResetMFADialog` clears the
secret and logs the session out.

React UI: `tl-layout-view-selfservice` adds "Lost your authenticator app?" to the authenticator app
dialog `otp.view.xml` of `tl-layout-view` with a same-path overlay (`<form config:ref="otp-form">`),
shown while `secondFactorResetAvailable()` holds (`SecondFactorResetFunctions`): the
`InvitationModule` is active, mail is configured, and `RequestSecondFactorResetAction.resettableAccount()`
finds the account - the `LoginFlow` of the window is pending, its due step is the
`SecondFactorLoginStep`, it `allowsSecondFactorReset()` (`PasswordResetFlow` answers `false`), and the
account has a secret - which has an e-mail address.

1. `<request-second-factor-reset/>` (`RequestSecondFactorResetAction`) checks all of it again, apart
   from the e-mail address, refusing with `SECOND_FACTOR_RESET_NOT_POSSIBLE` or the expired message
   of the login. Requests for the same account are throttled (`VerificationCode.throttleRequest`). It
   mails a `VerificationCode` and opens the shared code dialog `verification-code.view.xml` above the
   authenticator app dialog, which stays open: cancelling the code dialog returns to it. The user is
   known by the password here, so the answers hide nothing: a mail that could not be sent - the
   account has no e-mail address - is refused with `ERROR_VERIFICATION_CODE_NOT_SENT`. The code
   dialog carries a `ResetSecondFactorRequest` and the code on its channels `request` and
   `verification`. "Send new code" mails a new code for the same login.
2. `<check-verification-code/>` checks the entered code (expiry after `code-validity`, refused after
   three wrong entries). The `ResetSecondFactorRequest` checks again that the login is pending
   within its `second-factor-timeout`, still allows the reset and is the login of the same account,
   clears the secret, cancels the login (`LoginFlow.cancel()`, which closes the authenticator app
   dialog without logging the user in) and tells the user to log in again.

## Limits on codes

A code is a random number of `verification-code-size` digits (`VerificationCode.newCode()`), kept
by the dialog that sent it and never stored in the database.

- `VerificationCode` of `tl-security-selfservice-core` holds the limits: `check(entered)` refuses
  an expired code and, after `MAX_MISMATCHES` (three) wrong entries, the code altogether;
  `throttleRequest(key)` counts each request in `LoginFailuresModule` and lets each further request
  under the same key wait longer, so nobody can trigger a stream of mails.
- `AbstractVerificationCodeDialog`, the base of the classic code dialogs, keeps such a code and
  throttles code requests per user name, account, invitation or registered address. A correct code
  lifts the throttling of its key.
- The React acceptance of an invitation, the React password reset, the React reset of the
  authenticator app and the registration in both UIs use `VerificationCode` the same way.

## Invitations

### The model

`tl.security.selfservice:Invitation` (`tl.security.selfservice.model.xml`, wrapper `Invitation`):

| Attribute | Meaning |
|---|---|
| `id` | Hidden secure random string (`SecureStringDefaultProvider` with `size="32"`, 32 random bytes), the token in the invitation link. |
| `email` | Mandatory. The address the invitation goes to, and the user name of the new account. Its constraints reject an invalid address, a [taken address](doc:authentication/self-service#taken-addresses) (TL-Script `invitationExistingAccount($email)`) and a second open invitation for the same address (case-insensitive); expired and accepted invitations do not count. |
| `mfaRequirement` | `MfaRequirement` of the new account; overrides the default of the authentication device. |
| `language` | The language of the mails of the invitation and of the new account; one of the supported languages of the application (`supportedLocales`). The default is the language of the user creating the invitation (`CurrentUserLanguageDefault` of `com.top_logic`). Without a language, the mails are written in the default language of the application and the account gets the default language. |
| `createdAt`, `createdBy` | Derived: when and by whom the invitation was created, taken from the commit that created it. |
| `expires` | Until when the invitation can be accepted; set to the time of creation plus `invitation-validity` (`InvitationExpiryDefault`). The default is computed in the transaction storing the invitation (`DefaultProvider#isComputedInTransaction()`): a transient draft, such as the one a create dialog edits, has no expiry date, and storing it with `<persist-transient>` or `$draft.copy(transient: false, skipTransactionDefaults: true)` counts the validity from that moment. The token `id` is generated on the draft already and is kept when it is stored. |
| `accepted`, `account` | When the invitation was accepted and the account created from it; empty while it is not accepted. Deleting the account deletes the invitation (`deletion-policy="delete-referer"` on `account`). |
| `state` | Derived (`<query>`), the enumeration `tl.security.selfservice:InvitationState`: `ACCEPTED` if `accepted` is set, otherwise `EXPIRED` once `expires` has passed, otherwise `OPEN`. |
| `createCallback` | Derived (`tl.model.search:Expr`, a `<storage-algorithm><query>`): a function called with the new account. The base type answers `invitation -> person -> null`. |

`createCallback` is the hook for an application: a subtype of `Invitation` overrides the attribute
and may add attributes of its own (e.g. what the new user is to get access to). The function returns
`null` to accept the account, or an internationalizable value as the reason to refuse it, which
rolls the creation back.

Invitations are secured below the `SecurityStructure` singleton (access parent rule
`SecRootForInvitation` on `AccessManager`).

### The lifecycle

The operations of `InvitationModule` are independent of a user interface, so the classic dialogs,
React actions and scripts share them:

| Operation | Effect |
|---|---|
| `createInvitation(email, mfaRequirement)` | Creates an open invitation expiring after `invitation-validity`; the constraints of `email`, checked when the invitation is stored, refuse a [taken address](doc:authentication/self-service#taken-addresses) or an address with another open invitation. |
| `findInvitation(token)` | The invitation with the token in any state, or `null`. |
| `findOpenInvitation(token)` | The open invitation with the token; otherwise a `TopLogicException` with `ERROR_UNKNOWN_INVITATION`, `ERROR_INVITATION_EXPIRED` or `ERROR_INVITATION_ACCEPTED` (`com.top_logic.security.selfservice.I18NConstants`), so the user interface can show the reason. |
| `acceptInvitation(invitation, surname, givenName, password)` | In one transaction: creates the account on the device `authentication-device` with the e-mail address as user name, the `mfaRequirement` of the invitation, surname, given name and e-mail address, and the `language` of the invitation, if set; refuses an address [taken](doc:authentication/self-service#taken-addresses) by an account in the meantime (`ERROR_ACCOUNT_EXISTS__EMAIL`), e.g. by an account synchronized after the invitation was created; checks the password against the password rules of the device and sets it, if the device manages passwords; runs `createCallback`, whose answer other than `null` refuses the account (`ERROR_ACCOUNT_CREATION_DENIED` with the answer as details); sets `accepted` and `account`. A refusal leaves neither account nor change. Expired and accepted invitations are refused. |
| `renewInvitation(invitation)` | Gives an open or expired invitation a new token and a new `expires`, so the old link is invalid; refuses an accepted one. |
| `invitationLink(invitation)` | The absolute link of the invitation. |
| `sendInvitation(invitation)` | Runs `invitation-mail` with the invitation, the application title, the link and the texts of `invitation-text`, in the language of the invitation; refuses an invitation that is not open. |
| `resendInvitation(invitation)` | Sends an open invitation again with its link; renews an expired invitation first, so it is sent with a new link and a new `expires`; refuses an accepted one. |
| `sendVerificationMail(invitation, code)` | Runs `verification-mail` in the language of the invitation. |
| `sendResetPasswordMail(account, code)`, `sendResetMFAMail(account, code)` | Run `reset-password-mail` or `reset-mfa-mail` with the e-mail address of the account, in the language of the account; answer `false` without running the script if the account has no e-mail address. |

An accepted invitation is kept as the record of the account created from it as long as the account
exists: deleting the account deletes the invitation, so the address can be invited again.

### Taken addresses

An address is taken if an account has it

- as user name, compared ignoring case (`Person.byName(...)`), or
- as e-mail address (`getUser().getEMail()`), compared ignoring case and leading and trailing
  whitespace (`Person.allByEMail(...)`); several accounts with the same address also take it.

The second case covers accounts whose user name is not their e-mail address, e.g. accounts
synchronized from an LDAP directory or provisioned by an OpenID login (`jdoe` with the e-mail address
`john.doe@example.com`). `InvitationModule.existingAccount(address)` answers the account that has
taken an address, `null` for a free address; the TL-Script function
`invitationExistingAccount(email)` calls it. In a secured script, the function answers only an
account the current user may see (`Discover`), `null` otherwise; without access checks, it answers
every account. The check applies to

- the constraint of `Invitation#email` of an invitation not yet accepted, so no invitation goes to a
  taken address (the address of an accepted invitation is taken by the account created from it);
  constraints are evaluated without access checks, so the constraint also refuses an address taken
  by an account the inviting user does not see,
- the creation of the account (`InvitationModule.createAccount(...)`), shared by
  `acceptInvitation` and the self-registration `register`, which refuses a taken address with
  `ERROR_ACCOUNT_EXISTS__EMAIL`, and
- the code request of the self-registration (`requestCode`), which sends `registration-exists-mail`
  for a taken address.

### The link

The link is built by `InvitationLink` from the public address of the application, the alias
`%HOST%` (variable `tl_host`, e.g. `https://app.example.com`), the context path (`%APP_CONTEXT%`),
the configured `page`, the token in the request parameter `invitation`
(`InvitationLink.INVITATION_PARAMETER`) and the language of the invitation in the request parameter
`lang` (`ContentHandlersRegistry.LANG_PARAMETER`):
`https://app.example.com/app/servlet/LayoutServlet?invitation=0123abcd-...&lang=de`. An invitation
without a language names the default language of the application. So the invited person, who has no
account yet, reads the page in the language of the mail, whatever the browser asks for; the
message of an expired or accepted link follows as well (see the section "The language of a session" in the
article `view-layer/app-shell` of `com.top_logic.layout.view`). Without a configured
public address, the scheme, host and port are taken from the current request
(`ApplicationURL.appendHostURL(HttpServletRequest, ...)`), so an invitation sent from a classic or React
command of a development installation leads to the address the administrator works with. Only
without both, e.g. in a scheduled script of an installation without `tl_host`, no link is built
(`ERROR_NO_PUBLIC_ADDRESS`). A production installation sets `tl_host`, so that the link does not
depend on the address under which the sending administrator reached the application. Without `page`, the link leads to the `LayoutServlet`
(`ApplicationPages`) of the classic UI, whose login hook accepts the invitation. The React module
`tl-layout-view-selfservice` sets `page` to its invitation page `/view/accept-invitation.view.xml`
(`WEB-INF/conf/tl-layout-view-selfservice.conf.config.xml`); a user interface with an entry point of
its own configures its page in the same way:

```xml
<config service-class="com.top_logic.security.selfservice.invitation.InvitationModule">
	<instance>
		<invitation-link page="/servlet/MyInvitationPage"/>
	</instance>
</config>
```

### Creating and sending

The classic module `tl-security-selfservice` overlays the account table
(`admin/security/accounts/accountsTable.layout.overlay.xml`) with two dialogs for invitations (and
with the dialog "Registrations", see
[Approving registrations](doc:authentication/self-service#approving-registrations)):

- "Invite users" (`inviteUsers/dialog.layout.xml`) creates an `Invitation` for an e-mail address
  and a `language` (preselected with the language of the inviting user), with `mfaRequirement`
  `optional`, and sends it with `sendInvitation`.
- "Invitations" (`existingInvitations/invitationsGrid.layout.xml`) lists all invitations with the
  columns e-mail address, `language`, `state`, `expires`, `createdAt`, `createdBy`, `accepted`, `account` and
  `mfaRequirement`, and offers these commands for the selected invitation:
  - "Send invitation again" calls `invitationResend($invitation)`: an open invitation is sent with
    its link, an expired one gets a new link and a new expiry date first.
  - "Revoke invitation" deletes an open or expired invitation (`GenericDeleteCommandHandler`), so
    its link no longer works.
  - "Revoke access" replaces "Revoke invitation" for an accepted invitation
    (`CommandHandlerByExpression`). After a confirmation, it deletes the account created from the
    invitation, which deletes the invitation with it. Only the account (`tl.accounts:Person`) is
    deleted; the contact data of the person remain, as with removing the login of a contact. An
    accepted invitation without account (its account was deleted while the invitation was not yet
    deleted with it) is deleted itself. The command is disabled for the own account and for an
    administrator account.

  "Revoke invitation" and "Revoke access" are switched by visibility (executability scripts
  returning `false`), never shown both. "Send invitation again" is disabled for an accepted
  invitation.

The messages of these commands are the keys `tl.security.selfservice.invitations.*` of the bundle
`tl-security-selfservice.app-messages`.

React UI: `tl-layout-view-selfservice` adds the view "Invitations" after "Accounts" to the section
"Access control" of the administration, through a same-path overlay of
`WEB-INF/views/admin/admin.view.xml` (see the article `view-layer/overlays` of
`com.top_logic.layout.view`). The view
`admin/access-control/invitations.view.xml` lists all invitations with the same columns, newest
first (`sort="DESC"` on `createdAt`), and offers:

- "Invite": `<create-transient>` opens `create-invitation.view.xml` with a draft `Invitation`, whose
  form takes the e-mail address, the `language` (preselected with the language of the inviting
  user, the default of the draft) and the `mfaRequirement` (empty: the requirement of the
  authentication device). The constraints of `email` show their message at the field and keep the
  command disabled. "Invite" stores the draft with `<persist-transient>`, then sends it with
  `sendInvitation($invitation)`; a mail script answering `false` leaves the invitation and tells
  with a warning that it was not sent.
- "Send again": `invitationResend($selectedInvitation)`, with a warning when the mail script answers
  `false`.
- "Revoke invitation": `<delete-object/>` after a confirmation, shown for an open or expired
  invitation.
- "Revoke access": shown instead of "Revoke invitation" for an accepted invitation (`<visible-if>` on
  `state`). Its input is the derived channel `invitationRevokeTarget`, the `account` of the
  invitation, or the invitation itself for an accepted invitation without account. After a
  confirmation, `<delete-object/>` deletes the account, and the invitation with it, or the
  invitation without account. The contact data of the person remain, as with "Remove login" of the
  contact administration. The command is disabled for the own account and for an administrator
  account, like "Delete" of the account administration.

"Send again" is disabled for an accepted invitation (`<disabled-if>` on `state`), with the reason as
tooltip. The messages are written in the view files. The view is shown to whoever
sees the administration (operation `Administration` on the security root); the commands are further
subject to the access rights on `tl.security.selfservice:Invitation` - create, write and delete
below the `SecurityStructure` singleton -, which an application grants to its administrator roles;
"Revoke access" needs the right to delete the account.

TL-Script offers the operations as functions of `tl-security-selfservice-core`, usable from any
user interface. They open a transaction of their own and are called from a command without
transaction:

| Function | Operation |
|---|---|
| `sendInvitation($invitation)` (`SendInvitation`, registered on `SearchBuilder`) | `InvitationModule.sendInvitation(...)`, answers the result of `invitation-mail`, `true` when the shipped script sent the mail. In a secured script, requires `Write` on the invitation. |
| `invitationRenew($invitation)` (`InvitationFunctions`) | `InvitationModule.renewInvitation(...)`. In a secured script, requires `Write` on the invitation. |
| `invitationResend($invitation)` (`InvitationFunctions`) | `InvitationModule.resendInvitation(...)`, answers the result of `invitation-mail`. In a secured script, requires `Write` on the invitation. |
| `invitationRefusal($token)` (`InvitationFunctions`) | `InvitationModule.refusal(...)`: why the invitation with the token cannot be accepted, `null` for an open one; needs no access rights, the token is the proof. |

```
{
  invitation = new(`tl.security.selfservice:Invitation`);
  set($invitation, `tl.security.selfservice:Invitation#email`, "new.user@example.com");
  sendInvitation($invitation);
}
```

### Accepting

The login hook `CreateLoginHook`, configured at the beginning of `<login-hooks>` of
`MainLayout$GlobalConfig`, reads the parameter `invitation` and looks the invitation up with
`findOpenInvitation(...)`:

1. For an unknown, expired or accepted invitation, a message tells the reason
   (`ERROR_UNKNOWN_INVITATION`, `ERROR_INVITATION_EXPIRED`, `ERROR_INVITATION_ACCEPTED`).
2. The code dialog `CheckAccountCode`, with the invitation as `InvitationRequest`, lets the invitee
   request a code, mailed through `verification-mail` to the invitation's address, and checks it.
3. `CreateAccountDialog` shows the e-mail address as the fixed user name and asks for surname
   (mandatory), given name and, if the device `authentication-device` manages passwords, the
   password twice. It calls `acceptInvitation(...)`, which creates the account and marks the
   invitation accepted; a refusal (password rules, `createCallback`, an invitation that expired in
   the meantime) is shown in the dialog, which stays open.
4. Depending on `mfaRequirement` the new user is offered (`optional`) or required (`required`) to set
   a second factor up, and is then logged in.

React UI: `tl-layout-view-selfservice` contributes the entry point
`<entry-point view="accept-invitation.view.xml" anonymous="true"/>` to `ViewConfig`, so the link
`/view/accept-invitation.view.xml?invitation=<token>&lang=<language>` shows the page to a visitor without an account
even in an application with a `login-view` (see the section on the login view in the article
`view-layer/app-shell` of `com.top_logic.layout.view`). Its
`<query-bindings>` put the token on the channel `token`:

1. The derived channel `refusal` is `invitationRefusal($token)` (`InvitationFunctions`, calling
   `InvitationModule.refusal(token)`): the message of `findOpenInvitation(...)` for an unknown,
   expired or accepted invitation, which the page shows instead of the steps, or `null` for an open
   one.
2. "Send verification code" runs `<request-invitation-code/>` (`RequestInvitationCodeAction`) on the
   token: it throttles the request, creates a `VerificationCode`, mails it through
   `InvitationModule.sendVerificationMail(invitation, code)` (`verification-mail`) - without a
   configured `MailSenderService` it refuses the request (`ERROR_MAIL_NOT_CONFIGURED`), the code is
   sent by mail only - and opens the code dialog `verification-code.view.xml` with the invitation
   (as `InvitationRequest`) and the code on its channels `request` and `verification`, which stay
   on the server. "Send new code" (`<send-new-code/>`) mails a new code the same way.
3. `<check-verification-code/>` (`CheckVerificationCodeAction`) checks the entered code
   (`tl.login:OtpEntry`) and replaces the dialog with `create-account.view.xml`: the fixed user name
   (the e-mail address), given name, surname (mandatory) and, if the device `authentication-device`
   manages passwords (channel `passwords`), the password twice (`tl.login:AccountCreation`).
4. `<create-own-account/>` (`CreateOwnAccountAction`) lets the request create the account, here
   `acceptInvitation(...)`; a refusal is shown and the dialog stays open. The new account then runs the
   [login steps](doc:authentication#login-steps) in a `LoginFlow`, as after a password login: an
   account whose `mfaRequirement` is `required` sets a second factor up. After the last step the
   window loads the root of the view application instead of the invitation page (the property
   `LoginFlow.LANDING_PAGE`), with the new user logged in.

## Self-registration

In an application with an open user base, a visitor registers an account without an invitation. The
operations are those of `SelfRegistration` (`com.top_logic.security.selfservice.invitation`,
`InvitationModule.getInstance().getSelfRegistration()` or `SelfRegistration.getInstance()`); they
are independent of a user interface.

### Configuration

The registration is switched on by the variable `tl_self_registration` (environment variable or
system property), which sets the option `mode`:

| Value | Meaning |
|---|---|
| `off` (default) | No registration. |
| `direct` | A registered account can log in right away. |
| `approval` | A registered account is locked (`tl.accounts:Person#locked`) until an administrator approves the registration. |

The shipped configuration of `tl-security-selfservice-core` reads the mode from the alias
`%SELF_REGISTRATION%`, defined in `tl-security-selfservice-core.conf.xml` as
`${env:tl_self_registration:off}`. An application that offers the registration by default
redefines the alias in its own main configuration file (`WEB-INF/conf/<app>.xml`, read after those
of its modules) with another default, which the variable still overrides:

```xml
<alias>
	<entry name="%SELF_REGISTRATION%" value="${env:tl_self_registration:approval}"/>
</alias>
```

The captcha of the registration is switched the same way: the shipped configuration reads the
option `captcha` from the alias `%SELF_REGISTRATION_CAPTCHA%`, defined in
`tl-security-selfservice-core.conf.xml` as `${env:tl_self_registration_captcha:true}`. An
installation that cannot run the captcha widget (plain HTTP from another host than `localhost`) is
started with `tl_self_registration_captcha=false`, see
[Installations served over plain HTTP](doc:authentication/captcha#installations-served-over-plain-http).

The further settings are options of `self-registration` of `InvitationModule`. An application sets
them in its own configuration of the service; the options it does not mention, among them `mode`
and `captcha`, keep the values of the module configuration, since a later configuration file
updates the `<self-registration>` element of an earlier one instead of replacing it:

```xml
<config service-class="com.top_logic.security.selfservice.invitation.InvitationModule">
	<instance>
		<self-registration>
			<callback><![CDATA[account -> {
  $account.set(`tl.accounts:Person#groups`, ...);
  null
}]]></callback>
		</self-registration>
	</instance>
</config>
```

| Option | Meaning |
|---|---|
| `mode` | `off`, `direct` or `approval`, see above; set in the shipped configuration from the variable `tl_self_registration`. |
| `captcha` | Whether a code request needs a solved captcha, checked by `CaptchaService` of `tl-security-captcha` (see [Captcha](doc:authentication/captcha)); set in the shipped configuration from the variable `tl_self_registration_captcha`, default `true`. |
| `callback` | Function called with each registered account in the transaction creating it, e.g. to assign roles or groups. It answers `null` to accept the account, or an internationalizable value (a `ResKey` or a string) as the reason to refuse it (`ERROR_ACCOUNT_CREATION_DENIED` with the answer as details), which rolls the registration back. A TL-Script `account -> ...`, or the name of a Java class implementing `SelfRegistration.Config.AccountCallback`. |
| `registration-text` | Subject and content of the mail with the verification code; `{0}` is the application title, `{1}` the code. |
| `registration-mail` | Called with the e-mail address, the application title, the verification code and subject and content of `registration-text`. |
| `registration-exists-text` | Subject and content of the mail sent instead of the code when the address is [taken](doc:authentication/self-service#taken-addresses) or has an open invitation; `{0}` is the application title. The shipped text points to "Forgot password". |
| `registration-exists-mail` | Called with the e-mail address, the application title and subject and content of `registration-exists-text`. |
| `approval-text` | Subject and content of the mail telling that a registration has been approved; `{0}` is the application title, `{1}` the address of the login page. |
| `approval-mail` | Called with the e-mail address of the registration, the application title, the address of the login page (`ApplicationAddress.loginUrl()`, built like the [invitation link](doc:authentication/self-service#the-link) from `tl_host`, the context path and `loginPage` of `ApplicationPages`) and subject and content of `approval-text`; without a value, no mail is sent. |

`tl-security-selfservice-core` ships the three mail scripts and their German and English texts,
which are [mail texts](doc:authentication/self-service#mail-texts) and
[mail scripts](doc:authentication/self-service#mail-scripts) like those of the invitations; the
[language](doc:authentication/self-service#language-of-the-mails) of each mail is that of its
recipient as far as known. `registration-mail`, `registration-exists-mail` and
`callback` run before anyone is logged in, without access checks; `approval-mail` also runs without
access checks, since its recipient is the address recorded in the registration. Registration is enabled (`isEnabled()`) if `mode` is
not `off`, the two scripts `registration-mail` and `registration-exists-mail` are configured and the
application can send mails (`MailSenderService.isConfigured()`).

### Operations

| Operation | Effect |
|---|---|
| `getMode()`, `isEnabled()`, `isCaptchaRequired()` | The configured mode; whether visitors can register; whether a code request needs a solved captcha. |
| `requestCode(email, captchaPayload, clientAddress)` | Refuses when registration is not enabled (`ERROR_SELF_REGISTRATION_DISABLED`); checks the captcha if required; checks the syntax of the address (`ERROR_INVALID_EMAIL__ADDRESS`, the same check as the constraint of `Invitation#email`); throttles; sends `registration-mail` with a new `VerificationCode`, or `registration-exists-mail` if the address is [taken](doc:authentication/self-service#taken-addresses) by an account (in the language of the account) or has an open invitation (in the language of the invitation), and answers a code in all cases, so the caller behaves the same and does not reveal which addresses have an account. A script answering `false` fails with `ERROR_VERIFICATION_CODE_NOT_SENT`. Nothing is stored. |
| `register(email, surname, givenName, password)` | Refuses when registration is not enabled. In one transaction: creates the account like an accepted invitation (`InvitationModule.createAccount(...)`: device `authentication-device`, the address as user name, surname, given name, the password checked against the password rules of the device; a [taken address](doc:authentication/self-service#taken-addresses) is refused with `ERROR_ACCOUNT_EXISTS__EMAIL`), locks it in mode `approval`, runs `callback`, and stores a `Registration`. A refusal leaves neither account nor record. The caller has checked the code sent to the address before. |
| `approve(registration)` | Refuses a registration that is not pending (`ERROR_REGISTRATION_NOT_PENDING`). In one transaction: unlocks the account and sets `approved` and `approvedBy` (the current user, the approving administrator); then sends `approval-mail` and answers its result. Without a public address and request, nothing is changed (`ERROR_NO_PUBLIC_ADDRESS`). |
| `reject(registration)` | Refuses a registration that is not pending (`ERROR_REGISTRATION_NOT_PENDING`). Does not check the access rights of the current user. In the transaction of the caller: deletes the account and its user data (`Person.getUser()` if it is a persistent object - the `PersonContact` if the contact module is used, also a contact the registration has taken over), and with the account the `Registration`. No mail is sent; the address can be registered again. |
| `pendingRegistration(account)`, `isPending(registration)` | The registration of an account that waits for its approval - not approved, account locked -, `null` otherwise. |

A user interface keeps the `VerificationCode` and the address it was sent to on the server side of
its dialog, checks the entered code (`VerificationCode.check(entered)`) and then calls `register`
with that address.

TL-Script functions (`RegistrationFunctions`):

| Function | Operation |
|---|---|
| `registrationEnabled()` | `isEnabled()`. |
| `registrationCaptcha()` | `isCaptchaRequired()`, the option `captcha`. |
| `registrationApprove($registration)` | `approve(...)`, in a transaction of its own; answers the result of `approval-mail`. In a secured script, requires `Write` on the registration. |
| `registrationReject($registration)` | `reject(...)`, in the transaction of the calling command. In a secured script, requires that the current user may delete the account (`DeleteRight.checkDeletePermission(...)`, the check of the TL-Script function `delete()`). |
| `registrationPending($account)` | `pendingRegistration(...)`. In a secured script, answers only a registration the current user may see (`Discover`), `null` otherwise. |

### Classic UI

`tl-security-selfservice` offers the registration in the login dialog of the classic UI. It shares
the code dialog `CheckAccountCode` and the account dialog `CreateAccountDialog` with the acceptance
of an invitation (see [Accepting](doc:authentication/self-service#accepting)); what differs is the
classic `AccountRequest` the dialogs are opened for (`InvitationRequest`, `RegistrationRequest`),
which provides the text of the code dialog, sends a new code, creates the account and decides what
follows.

1. The command "Register" (`RegisterDialog$Opener`) is added beside "Forgot password" to the
   toolbar of the login dialog through `LoginViewDialog$Config`. It is shown while
   `SelfRegistration.isEnabled()` holds.
2. `RegisterDialog` asks for the e-mail address and, if `isCaptchaRequired()` holds, shows the
   captcha field of `tl-security-captcha-classic` (see
   [Captcha](doc:authentication/captcha#the-captcha-in-the-classic-ui)).
3. "Send code" calls `requestCode(email, captchaPayload, clientAddress)` with the network address of
   the client and resets the captcha field afterwards, so the captcha gets a new challenge for a
   further attempt. A refusal (captcha not solved, invalid address, throttling) is shown and the
   dialog stays open. Otherwise `CheckAccountCode` opens for a `RegistrationRequest` of the address
   with the message "If there is no account for ... yet, we have sent a verification code to this
   address." - the same whether the address has an account or not.
4. "Request verification code" in the code dialog leads back to `RegisterDialog` with the address
   filled in, since a new code needs a new captcha.
5. `CreateAccountDialog` follows as for an invitation and calls
   `register(email, surname, givenName, password)` for the verified address. In mode `direct` the
   new account is logged in like after accepting an invitation (`LoginViewDialog.loginUserAndReload`,
   after setting up a second factor if required). In mode `approval` the account is locked: the
   dialog closes with the message "Your account has been created and awaits the approval of an
   administrator.", nobody is logged in.

### React UI

`tl-layout-view-selfservice` offers the registration in the login dialog of the React view UI. It
shares the code dialog and the account dialog with the acceptance of an invitation (see
[Accepting](doc:authentication/self-service#accepting)); what differs is the `AccountRequest` the
dialogs carry on their channel `request` (`InvitationRequest`, `RegistrationRequest`), which sends
a new code, creates the account and decides what follows.

1. The login command "Register" (`WEB-INF/autoconf/login.selfservice.config.xml`, beside "Forgot
   password?") is shown while `registrationEnabled()` holds (`<visible-if>` in the
   `<executability>` of its command). It opens `register.view.xml` on a transient
   `tl.login:RegistrationRequest` (`email`, mandatory).
2. The dialog asks for the e-mail address and, if `registrationCaptcha()` holds, shows the captcha
   `<captcha payload="captcha"/>` of `tl-security-captcha-view` (see
   [Captcha](doc:authentication/captcha#the-captcha-in-the-react-view-ui)), which writes its
   solution into the channel `captcha`.
3. "Send code" runs `<request-registration-code/>` (`RequestRegistrationCodeAction`, option
   `captcha`: the name of the channel holding the solution, default `captcha`). It calls
   `requestCode(email, captchaPayload, clientAddress)` with the network address of the client
   (`ServletRequest.getRemoteAddr()`, as the login counts failed attempts) and clears the channel
   `captcha` afterwards, so the captcha gets a new challenge for a further attempt. A refusal
   (captcha not solved, invalid address, throttling) is shown and the dialog stays open. Otherwise
   the code dialog opens with a `RegistrationRequest` for the address, and the message "If there is
   no account for ... yet, we have sent a verification code to this address." - the same whether
   the address has an account or not.
4. "Send new code" in the code dialog leads back to `register.view.xml` with the address filled in,
   since a new code needs a new captcha.
5. `<check-verification-code/>` and `create-account.view.xml` follow as for an invitation;
   `<create-own-account/>` calls `register(email, surname, givenName, password)` for the verified
   address. In mode `direct` the new account then runs the
   [login steps](doc:authentication#login-steps) in a `LoginFlow` and the window loads the root of
   the view application. In mode `approval` the account is locked: the dialog closes with the
   message "Your account has been created and awaits the approval of an administrator.", nobody is
   logged in.

### The record

`tl.security.selfservice:Registration` (wrapper `Registration`, table `Registration`) records each
registration:

| Attribute | Meaning |
|---|---|
| `email` | The registered address, the user name of the account. |
| `account` | The registered account. Deleting the account deletes the registration (`deletion-policy="delete-referer"`); [rejecting](doc:authentication/self-service#approving-registrations) a pending registration deletes the account. |
| `createdAt` | Derived: the time of the commit that created the registration. |
| `approved`, `approvedBy` | When and by whom the registration was approved. In mode `direct`, `approved` is the time of the registration and `approvedBy` stays empty. |
| `state` | Derived, the enumeration `tl.security.selfservice:RegistrationState`: `PENDING` while `approved` is empty and the account is locked, otherwise `APPROVED` - also for an account unlocked in the account administration. |

Registrations are secured below the `SecurityStructure` singleton (access parent rule
`SecRootForRegistration` on `AccessManager`), like invitations.

### Abuse protection

- Verification code: the address is proven before an account exists; `check(entered)` accepts
  three wrong entries per code (see [Limits on codes](doc:authentication/self-service#limits-on-codes)).
- Throttling: each code request counts in `LoginFailuresModule` under the address (key
  `registration:` and the address in lower case) and under the client (`registration-client:` and
  the client address), so that a further request for the same address, or from the same client for
  any address, waits longer each time.
- Captcha: with `captcha="true"`, a request without a solved proof-of-work captcha is refused before
  it is counted, so requests of bots do not delay the requests of others.
- No address enumeration: a [taken address](doc:authentication/self-service#taken-addresses) and an
  address with an open invitation get `registration-exists-mail` instead of a code, and the caller
  cannot tell the difference.
- Approval: in mode `approval`, a registered account cannot log in before an administrator approves
  it (see [Approving registrations](doc:authentication/self-service#approving-registrations)).

### Approving registrations

In mode `approval` the registered account is locked (`tl.accounts:Person#locked`, see
[locked accounts](doc:authentication#locked-accounts)): every login is refused until an administrator
approves the registration. Approving calls `registrationApprove(...)`, which unlocks the account,
sets `approved` and `approvedBy` and sends `approval-mail` to the registered address. Rejecting
calls `registrationReject(...)` after a confirmation, which deletes the account with its personal
data (the contact, if the contact module is used) and with them the `Registration`: the person no
longer appears in the list of people, gets no mail, and the address can be registered again. There
is no rejected state and no record is kept. A registration is pending only while it is not approved
and its account is locked: an administrator who unlocks the account in its form instead lets it log
in as well, and the registration counts as approved from then on (`state` `APPROVED`, with
`approved` and `approvedBy` empty); no approval mail is sent then, and neither command is available
for it any more.

Classic UI (`tl-security-selfservice`, through the overlay
`admin/security/accounts/accountsTable.layout.overlay.xml` of the account table):

- "Approve registration" in the toolbar of the account table approves the pending registration of
  the account of the selected person (target `registrationPending(...)` of the account,
  `TransformLinkingByExpression`); it is disabled with the reason for a person whose account does
  not wait for an approval.
- The dialog "Registrations" (`existingRegistrations/registrationsGrid.layout.xml`, beside
  "Invitations") lists all registrations with the columns e-mail address, `state`, `createdAt`,
  `approved`, `approvedBy` and `account`, and offers "Approve registration" and "Reject
  registration" for the selected registration, both disabled for an approved one. "Reject
  registration" (`CommandHandlerByExpression` with `transaction="true"` and a
  `ScriptedConfirmation` naming the address) tells "The registration has been rejected, the account
  and its personal data have been deleted."

The messages of these commands are the keys `tl.security.selfservice.registrations.*` of the bundle
`tl-security-selfservice.app-messages`.

React UI (`tl-layout-view-selfservice`):

- The view "Registrations" (`admin/access-control/registrations.view.xml`, a tab after
  "Invitations" in the section "Access control", added by the same overlay of
  `admin/admin.view.xml`) lists all registrations with the same columns, newest first, and offers
  "Approve" and "Reject" for the selected registration, both disabled for an approved one. "Reject"
  (command `reject-registration`) asks for confirmation, runs `registrationReject(...)` in
  `<with-transaction>` and clears the selection.
- "Approve" is also added to the list panel of the account administration by a same-path overlay of
  `admin/access-control/accounts.view.xml` (command `approve-registration` in the panel
  `list-panel`). It works on the channel `selectedAccount`, so it also works in the administration
  of people of `tl-layout-view-contact`, and is disabled with the reason while
  `registrationPending($selectedAccount)` is `null`.

Both UIs tell the result: "The account has been approved, the person has been notified by e-mail.",
a warning if the mail script answered `false` (the account is approved nonetheless), and "The account
has been approved." if no `approval-mail` is configured.

Registrations are listed by both UIs in every mode: in mode `direct` they are the approved record
of each registered account.

### Who may approve

The administration is shown to whoever holds the operation `Administration` on the security root
(see the article `view-layer/access-control` of `com.top_logic.layout.view`). The commands
approving or rejecting a registration need the operation `Write` on the `Registration` (React:
`<access>` of the commands; classic: the command group of `CommandHandlerByExpression`).
Registrations are secured below the `SecurityStructure` singleton (`SecRootForRegistration`), so
an application grants the operations on the module `tl.security.selfservice` to the role its
administrators hold on the security root, together with those for the invitations:

```xml
<config service-class="com.top_logic.model.security.SecurityConfigurationService">
	<instance>
		<security-config>
			<module name="tl.security.selfservice">
				<grant inherit="true" operation="Read" roles="my.app.Administrator"/>
				<grant inherit="true" operation="Write" roles="my.app.Administrator"/>
				<grant inherit="true" operation="Create" roles="my.app.Administrator"/>
				<grant inherit="true" operation="Delete" roles="my.app.Administrator"/>
			</module>
		</security-config>
	</instance>
</config>
```

The approval itself unlocks the account without a further check, so `Write` on the account is not
needed. Rejecting checks in addition that the current user may delete the account (operation
`Delete` on the `tl.accounts:Person`); without it, the rejection is refused and nothing is
deleted. The command approving from the account administration finds the registration of an
account through `registrationPending(...)`, which answers only a registration the user may see. An
account with `admin` set (such as `root`) needs no grant.

### The demo applications

Both demo applications offer the registration, with the captcha, and need a mail server (variables
`smtp_active`, `smtp_server`, ... of `tl-mail-smtp`):

- `tl-demo` (classic UI) registers in mode `direct`: the new account is logged in right away.
  Started with `tl_self_registration=approval`, a registered account waits in the dialog
  "Registrations" of the account administration, where it is approved or rejected.
- `tl-demo-react` (React view UI) registers in mode `approval`: the new account is locked until an
  administrator approves it under Administration → Access control → People ("Approve") or
  → Registrations, where it can also be rejected ("Reject"). Its role `demo.react.Administrator`
  holds the grants on `tl.security.selfservice` shown above; in `tl-demo` the role
  `SecurityStructure.superuser` holds them.

These are the defaults of `tl_self_registration` in `DemoConf.xml` and `demoReactConf.xml` (alias
`%SELF_REGISTRATION%`); a demo started with `tl_self_registration=off` offers no registration.

The captcha needs HTTPS or `localhost`. A demo reached over plain HTTP from another host is started
with the variable `tl_self_registration_captcha=false` of `tl-security-selfservice-core`, see
[Installations served over plain HTTP](doc:authentication/captcha#installations-served-over-plain-http).

## Pitfalls

- Without the public address of the application (`tl_host`), an invitation can only be sent while a
  request is processed, and its link carries the address of that request.
- An invitation stored without expiry date gets "time of the update plus `invitation-validity`"
  from the migration `Ticket_30041_invitation_lifecycle` (startup action `InitInvitationExpiry`).
- The self-service reset of the second factor removes the authenticator app only. An account that
  has lost another second factor (a passkey) needs an administrator, or a second method set up.
- An application with both `tl-security-selfservice` and `tl-layout-view-selfservice` gets the
  invitation link of the module configured last; it sets `page` in its own configuration of
  `InvitationModule` to the UI that is to accept invitations.
- An accepted invitation whose account was deleted while the invitation was not yet deleted with
  its account remains without account; it is not migrated. "Revoke access" deletes it.
