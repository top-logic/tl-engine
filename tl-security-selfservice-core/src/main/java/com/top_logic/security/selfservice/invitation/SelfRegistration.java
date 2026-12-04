/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.selfservice.invitation;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import com.top_logic.base.mail.MailSenderService;
import com.top_logic.base.mail.MailText;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.DeleteObject;
import com.top_logic.security.captcha.CaptchaService;
import com.top_logic.security.selfservice.I18NConstants;
import com.top_logic.security.selfservice.model.Invitation;
import com.top_logic.security.selfservice.model.Registration;
import com.top_logic.security.selfservice.model.TlSecuritySelfserviceFactory;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * Registration of an account by a visitor without an invitation.
 *
 * <p>
 * A visitor {@link #requestCode(String, String, String) requests a verification code} for an
 * e-mail address and {@link #register(String, String, String, char[]) registers} the account
 * after entering the code. Depending on the {@link Config#getMode() mode}, the account can log in
 * right away, or is locked until an administrator {@link #approve(Registration) approves} or
 * {@link #reject(Registration) rejects} the registration. Each registration is recorded as a
 * {@link Registration}.
 * </p>
 *
 * <p>
 * The operations are independent of a user interface. A user interface keeps the
 * {@link VerificationCode} and the address it was sent to on the server side of its dialog, checks
 * the entered code and then registers the account for this address.
 * </p>
 *
 * @see InvitationModule#getSelfRegistration()
 */
public class SelfRegistration {

	/**
	 * Configuration of the {@link SelfRegistration}, the option
	 * {@link InvitationModule.Config#getSelfRegistration()}.
	 */
	@DisplayOrder({
		Config.MODE,
		Config.CAPTCHA,
		Config.CALLBACK,
		Config.REGISTRATION_TEXT,
		Config.REGISTRATION_MAIL,
		Config.REGISTRATION_EXISTS_TEXT,
		Config.REGISTRATION_EXISTS_MAIL,
		Config.APPROVAL_TEXT,
		Config.APPROVAL_MAIL,
	})
	public interface Config extends ConfigurationItem {

		/** Configuration name for {@link #getMode()}. */
		String MODE = "mode";

		/** Configuration name for {@link #getCaptcha()}. */
		String CAPTCHA = "captcha";

		/** Configuration name for {@link #getCallback()}. */
		String CALLBACK = "callback";

		/** Configuration name for {@link #getRegistrationText()}. */
		String REGISTRATION_TEXT = "registration-text";

		/** Configuration name for {@link #getRegistrationExistsText()}. */
		String REGISTRATION_EXISTS_TEXT = "registration-exists-text";

		/** Configuration name for {@link #getApprovalText()}. */
		String APPROVAL_TEXT = "approval-text";

		/** Configuration name for {@link #getRegistrationMail()}. */
		String REGISTRATION_MAIL = "registration-mail";

		/** Configuration name for {@link #getRegistrationExistsMail()}. */
		String REGISTRATION_EXISTS_MAIL = "registration-exists-mail";

		/** Configuration name for {@link #getApprovalMail()}. */
		String APPROVAL_MAIL = "approval-mail";

		/**
		 * Whether visitors register an account of their own, and whether an administrator must
		 * approve it before it can log in.
		 */
		@Name(MODE)
		SelfRegistrationMode getMode();

		/**
		 * Whether a visitor must solve a captcha to request a verification code.
		 *
		 * <p>
		 * The captcha is checked by the {@link CaptchaService} of the module
		 * <code>tl-security-captcha</code>, which must be active then.
		 * </p>
		 */
		@Name(CAPTCHA)
		boolean getCaptcha();

		/**
		 * Function called with each registered account before the registration is stored, see
		 * {@link AccountCallback}.
		 *
		 * <p>
		 * The function assigns e.g. roles or groups to the account. It answers <code>null</code> to
		 * accept the account, or an internationalizable value as the reason to refuse it, which
		 * rolls the registration back. It runs without access checks, since nobody is logged in.
		 * As TL-Script a function taking the account, e.g. <code>account -&gt; ...</code>; a Java
		 * class implementing {@link AccountCallback} can be given instead.
		 * </p>
		 */
		@Name(CALLBACK)
		@Nullable
		PolymorphicConfiguration<? extends AccountCallback> getCallback();

		/**
		 * Function called with each account registered by a visitor, before the registration is
		 * stored.
		 *
		 * @see Config#getCallback()
		 */
		interface AccountCallback {

			/**
			 * Processes the registered account, e.g. assigns roles or groups to it, and decides
			 * whether it is accepted.
			 *
			 * <p>
			 * Called without access checks, since nobody is logged in, within the transaction
			 * creating the account.
			 * </p>
			 *
			 * @param account
			 *        The registered account.
			 * @return <code>null</code> to accept the account, otherwise the reason to refuse it,
			 *         which rolls the registration back.
			 */
			ResKey registered(Person account);

		}

		/**
		 * The subject and the content of the mail sending the verification code of a registration.
		 *
		 * <p>
		 * In both texts, <code>{0}</code> stands for the title of the application and
		 * <code>{1}</code> for the verification code.
		 * </p>
		 *
		 * @see #getRegistrationMail()
		 */
		@Name(REGISTRATION_TEXT)
		@Mandatory
		MailText getRegistrationText();

		/**
		 * The function sending the verification code of a registration, see
		 * {@link InvitationModule.Config.CodeMail}.
		 *
		 * <p>
		 * As TL-Script a function taking the e-mail address, the application title, the
		 * verification code, and the {@link #getRegistrationText() subject and the content} of the
		 * mail, e.g.
		 * <code>email -&gt; applicationName -&gt; code -&gt; subject -&gt; body -&gt; ...</code>.
		 * Subject and content are passed unfilled; the function fills them with the application
		 * title and the code, and may add further information. It runs without access checks,
		 * since nobody is logged in. An answer <code>false</code> means that the mail was not sent.
		 * A Java class implementing {@link InvitationModule.Config.CodeMail} can be given instead.
		 * </p>
		 *
		 * <p>
		 * The function runs in the default language of the application, since the visitor has
		 * neither an account nor an invitation with a language, so that <code>localize()</code>
		 * writes the texts in this language.
		 * </p>
		 */
		@Name(REGISTRATION_MAIL)
		@Nullable
		PolymorphicConfiguration<? extends InvitationModule.Config.CodeMail> getRegistrationMail();

		/**
		 * The subject and the content of the mail sent instead of the verification code when an
		 * account with the address exists already.
		 *
		 * <p>
		 * In both texts, <code>{0}</code> stands for the title of the application.
		 * </p>
		 *
		 * @see #getRegistrationExistsMail()
		 */
		@Name(REGISTRATION_EXISTS_TEXT)
		@Mandatory
		@Label("Registration of an existing account mail text")
		MailText getRegistrationExistsText();

		/**
		 * The function sending a mail instead of the {@link #getRegistrationMail() verification
		 * code} when an account with the address exists already, see
		 * {@link RegistrationExistsMail}.
		 *
		 * <p>
		 * As TL-Script a function taking the e-mail address, the application title, and the
		 * {@link #getRegistrationExistsText() subject and the content} of the mail, e.g.
		 * <code>email -&gt; applicationName -&gt; subject -&gt; body -&gt; ...</code>. Subject and
		 * content are passed unfilled; the function fills them with the application title, and may
		 * add further information. It runs without access checks, since nobody is logged in. An
		 * answer <code>false</code> means that the mail was not sent. A Java class implementing
		 * {@link RegistrationExistsMail} can be given instead.
		 * </p>
		 *
		 * <p>
		 * The function runs in the language of the existing account, or in the default language of
		 * the application if the account has none, so that <code>localize()</code> writes the texts
		 * in this language.
		 * </p>
		 *
		 * @see InvitationModule#accountLanguage(Person)
		 */
		@Name(REGISTRATION_EXISTS_MAIL)
		@Nullable
		PolymorphicConfiguration<? extends RegistrationExistsMail> getRegistrationExistsMail();

		/**
		 * Sending of the mail telling that the address of a registration belongs to an account
		 * already.
		 *
		 * @see Config#getRegistrationExistsMail()
		 */
		interface RegistrationExistsMail {

			/**
			 * Sends the mail telling that an account with the address exists already.
			 *
			 * <p>
			 * Called without access checks, since nobody is logged in, in the language of the
			 * existing account.
			 * </p>
			 *
			 * @param email
			 *        The address of the recipient.
			 * @param applicationTitle
			 *        The title of the application in the language of the recipient.
			 * @param subject
			 *        The unfilled subject of the mail, see {@link Config#getRegistrationExistsText()}.
			 * @param body
			 *        The unfilled content of the mail, see {@link Config#getRegistrationExistsText()}.
			 * @return Whether the mail was sent; only {@link Boolean#FALSE} counts as failure.
			 */
			Object send(String email, String applicationTitle, ResKey subject, ResKey body);

		}

		/**
		 * The subject and the content of the mail telling a registered person that the
		 * registration has been approved.
		 *
		 * <p>
		 * In both texts, <code>{0}</code> stands for the title of the application and
		 * <code>{1}</code> for the address of the login page.
		 * </p>
		 *
		 * @see #getApprovalMail()
		 */
		@Name(APPROVAL_TEXT)
		@Mandatory
		MailText getApprovalText();

		/**
		 * The function telling a registered person that the registration has been approved, see
		 * {@link ApprovalMail}.
		 *
		 * <p>
		 * As TL-Script a function taking the e-mail address of the registration, the application
		 * title, the address of the login page of the application, and the
		 * {@link #getApprovalText() subject and the content} of the mail, e.g.
		 * <code>email -&gt; applicationName -&gt; link -&gt; subject -&gt; body -&gt; ...</code>.
		 * Subject and content are passed unfilled; the function fills them with the application
		 * title and the address, and may add further information. It runs without access checks:
		 * the recipient is fixed by the registration. Without a value, no mail is sent. A Java
		 * class implementing {@link ApprovalMail} can be given instead.
		 * </p>
		 *
		 * <p>
		 * The function runs in the language of the registered account, or in the default language
		 * of the application if the account has none, so that <code>localize()</code> writes the
		 * texts in this language.
		 * </p>
		 *
		 * @see InvitationModule#accountLanguage(Person)
		 */
		@Name(APPROVAL_MAIL)
		@Nullable
		PolymorphicConfiguration<? extends ApprovalMail> getApprovalMail();

		/**
		 * Sending of the mail telling a registered person that the registration has been approved.
		 *
		 * @see Config#getApprovalMail()
		 */
		interface ApprovalMail {

			/**
			 * Sends the approval mail.
			 *
			 * <p>
			 * Called without access checks, in the language of the registered account.
			 * </p>
			 *
			 * @param email
			 *        The address of the registration.
			 * @param applicationTitle
			 *        The title of the application in the language of the recipient.
			 * @param loginUrl
			 *        The address of the login page of the application.
			 * @param subject
			 *        The unfilled subject of the mail, see {@link Config#getApprovalText()}.
			 * @param body
			 *        The unfilled content of the mail, see {@link Config#getApprovalText()}.
			 * @return Whether the mail was sent; only {@link Boolean#FALSE} counts as failure.
			 */
			Object send(String email, String applicationTitle, String loginUrl, ResKey subject, ResKey body);

		}
	}

	/**
	 * Prefix of the key under which code requests for an e-mail address are throttled, followed by
	 * the address in lower case.
	 */
	public static final String THROTTLE_ADDRESS_PREFIX = "registration:";

	/**
	 * Prefix of the key under which code requests of a client are throttled, followed by the
	 * address of the client.
	 */
	public static final String THROTTLE_CLIENT_PREFIX = "registration-client:";

	private final InvitationModule _module;

	private final Config _config;

	private final InvitationModule.Config.CodeMail _registrationMail;

	private final Config.RegistrationExistsMail _registrationExistsMail;

	private final Config.ApprovalMail _approvalMail;

	private final Config.AccountCallback _callback;

	/**
	 * Creates a {@link SelfRegistration}.
	 *
	 * @param context
	 *        The context to instantiate the configured functions in.
	 * @param module
	 *        The module creating the accounts.
	 * @param config
	 *        The configuration.
	 */
	SelfRegistration(InstantiationContext context, InvitationModule module, Config config) {
		_module = module;
		_config = config;
		_registrationMail = context.getInstance(config.getRegistrationMail());
		_registrationExistsMail = context.getInstance(config.getRegistrationExistsMail());
		_callback = context.getInstance(config.getCallback());
		_approvalMail = context.getInstance(config.getApprovalMail());
	}

	/**
	 * The {@link SelfRegistration} of the application.
	 */
	public static SelfRegistration getInstance() {
		return InvitationModule.getInstance().getSelfRegistration();
	}

	/**
	 * The configured mode.
	 *
	 * @see Config#getMode()
	 */
	public SelfRegistrationMode getMode() {
		return _config.getMode();
	}

	/**
	 * Whether a visitor must solve a captcha to request a verification code.
	 *
	 * @see Config#getCaptcha()
	 */
	public boolean isCaptchaRequired() {
		return _config.getCaptcha();
	}

	/**
	 * Whether visitors can register an account.
	 *
	 * <p>
	 * Registration is possible if the {@link #getMode() mode} is not
	 * {@link SelfRegistrationMode#OFF}, the {@link Config#getRegistrationMail() mail scripts} are
	 * configured and the application can send mails ({@link MailSenderService#isConfigured()}).
	 * </p>
	 */
	public boolean isEnabled() {
		return getMode() != SelfRegistrationMode.OFF
			&& _registrationMail != null
			&& _registrationExistsMail != null
			&& MailSenderService.isConfigured();
	}

	private void checkEnabled() {
		if (!isEnabled()) {
			throw new TopLogicException(I18NConstants.ERROR_SELF_REGISTRATION_DISABLED);
		}
	}

	/**
	 * Sends a verification code for registering an account to the given address.
	 *
	 * <p>
	 * The code is sent through {@link Config#getRegistrationMail()}, in the
	 * {@link InvitationModule#defaultLanguage() default language} of the application. If the
	 * address is {@link InvitationModule#existingAccount(String) taken} by an account, as name or as
	 * e-mail address, {@link Config#getRegistrationExistsMail()} is sent instead, in the
	 * {@link InvitationModule#accountLanguage(Person) language of the account}. The same mail is sent
	 * if there is an {@link InvitationModule#findOpenInvitationByEmail(String) open invitation} for
	 * the address, in the {@link InvitationModule#invitationLanguage(Invitation) language of the
	 * invitation}. In these cases the returned code is mailed to nobody: the caller behaves the same
	 * in all cases, so it does not reveal which addresses have an account. No record is written.
	 * </p>
	 *
	 * <p>
	 * Requests are throttled per address (key {@link #THROTTLE_ADDRESS_PREFIX} and the address in
	 * lower case) and per client (key {@link #THROTTLE_CLIENT_PREFIX} and the client address), see
	 * {@link VerificationCode#throttleRequest(String)}. The captcha, if
	 * {@link Config#getCaptcha() required}, is checked before, so that requests without a solved
	 * captcha do not delay the requests of others.
	 * </p>
	 *
	 * @param email
	 *        The e-mail address of the visitor, the user name of the account to register.
	 * @param captchaPayload
	 *        The solution of the captcha as the widget submits it; ignored if no captcha is
	 *        required.
	 * @param clientAddress
	 *        The network address of the requesting client, <code>null</code> if unknown.
	 * @return The code the caller keeps on the server side and checks before calling
	 *         {@link #register(String, String, String, char[])}.
	 *
	 * @throws TopLogicException
	 *         If registration is not {@link #isEnabled() enabled}, the captcha is not solved, the
	 *         address is invalid, the request must wait, or the mail was not sent.
	 */
	public VerificationCode requestCode(String email, String captchaPayload, String clientAddress) {
		checkEnabled();
		if (isCaptchaRequired()) {
			CaptchaService.getInstance().check(captchaPayload);
		}
		String address = normalizeAddress(email);
		InvitationModule.checkEmail(address);
		if (!StringServices.isEmpty(clientAddress)) {
			VerificationCode.throttleRequest(THROTTLE_CLIENT_PREFIX + clientAddress);
		}
		VerificationCode.throttleRequest(THROTTLE_ADDRESS_PREFIX + address.toLowerCase(Locale.ROOT));

		VerificationCode code = new VerificationCode();
		Locale existsLanguage = existsLanguage(address);
		Object sent;
		// The visitor is not logged in: the mail functions run without access checks.
		if (existsLanguage != null) {
			MailText text = _config.getRegistrationExistsText();
			sent = InvitationModule.inLanguage(existsLanguage,
				() -> InvitationModule.withoutSecurityChecks(
					() -> _registrationExistsMail.send(address, InvitationModule.applicationTitle(),
						text.getSubject(), text.getBody())));
		} else {
			MailText text = _config.getRegistrationText();
			sent = InvitationModule.inLanguage(InvitationModule.defaultLanguage(),
				() -> InvitationModule.withoutSecurityChecks(
					() -> _registrationMail.send(address, InvitationModule.applicationTitle(), code.getCode(),
						text.getSubject(), text.getBody())));
		}
		if (Boolean.FALSE.equals(sent)) {
			throw new TopLogicException(I18NConstants.ERROR_VERIFICATION_CODE_NOT_SENT);
		}
		return code;
	}

	/**
	 * The language of the mail telling that the given address cannot be registered.
	 *
	 * @return The language of the account that has {@link InvitationModule#existingAccount(String)
	 *         taken} the address, otherwise the language of an open invitation for the address,
	 *         <code>null</code> if the address can be registered.
	 */
	private static Locale existsLanguage(String address) {
		Person existing = InvitationModule.existingAccount(address);
		if (existing != null) {
			return InvitationModule.accountLanguage(existing);
		}
		Invitation invitation = InvitationModule.findOpenInvitationByEmail(address);
		if (invitation != null) {
			return InvitationModule.invitationLanguage(invitation);
		}
		return null;
	}

	/**
	 * Registers the account of a visitor.
	 *
	 * <p>
	 * The caller has checked before that the visitor reads the mails of the address, with the
	 * {@link VerificationCode} {@link #requestCode(String, String, String) sent} to it.
	 * </p>
	 *
	 * <p>
	 * In one transaction, the account is created like the account of an accepted invitation (see
	 * {@link InvitationModule#createAccount(KnowledgeBase, String, String, String, char[], com.top_logic.knowledge.wrap.person.MfaRequirement)}),
	 * {@link Person#setLocked(boolean) locked} in mode {@link SelfRegistrationMode#APPROVAL},
	 * passed to the {@link Config#getCallback() callback}, and recorded as {@link Registration},
	 * which is pending in mode {@link SelfRegistrationMode#APPROVAL} and approved otherwise. Either
	 * all of this happens, or nothing.
	 * </p>
	 *
	 * @param email
	 *        The verified e-mail address, the user name of the account.
	 * @param surname
	 *        The surname of the visitor.
	 * @param givenName
	 *        The given name of the visitor, may be <code>null</code>.
	 * @param password
	 *        The password of the account; ignored if the device does not manage passwords. The
	 *        caller clears it after the call.
	 * @return The created account.
	 *
	 * @throws TopLogicException
	 *         If registration is not {@link #isEnabled() enabled}, the address is invalid or
	 *         {@link InvitationModule#existingAccount(String) taken} by an account, the password is missing or violates the password rules, or the callback
	 *         refuses the account.
	 */
	public Person register(String email, String surname, String givenName, char[] password) {
		checkEnabled();
		String address = normalizeAddress(email);
		InvitationModule.checkEmail(address);
		boolean approval = getMode() == SelfRegistrationMode.APPROVAL;

		KnowledgeBase kb = _module.kb();
		try (Transaction tx = kb.beginTransaction(I18NConstants.REGISTERED_ACCOUNT__EMAIL.fill(address))) {
			Person account = _module.createAccount(kb, address, surname, givenName, password, null);
			if (approval) {
				account.setLocked(true);
			}
			if (_callback != null) {
				// The visitor is not logged in: the callback runs without access checks.
				ResKey refusal = InvitationModule.withoutSecurityChecks(() -> _callback.registered(account));
				if (refusal != null) {
					throw InvitationModule.accountRefusal(refusal);
				}
			}

			Registration registration = TlSecuritySelfserviceFactory.getInstance().createRegistration();
			registration.setEmail(address);
			registration.setAccount(account);
			if (!approval) {
				registration.setApproved(new Date());
			}
			tx.commit();
			return account;
		}
	}

	/**
	 * Approves a pending {@link Registration}: unlocks its account and records the approval by the
	 * current user, then sends the {@link Config#getApprovalMail() approval mail} in the
	 * {@link InvitationModule#accountLanguage(Person) language of the account}.
	 *
	 * @param registration
	 *        The pending registration.
	 * @return The result of the approval mail script, by default whether the mail was sent;
	 *         <code>null</code> if no mail is configured.
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_REGISTRATION_NOT_PENDING} if the registration is not
	 *         {@link #isPending(Registration) pending}, or with {@link I18NConstants#ERROR_NO_PUBLIC_ADDRESS} if a mail is
	 *         configured and the address of the login page cannot be built; nothing is changed
	 *         then.
	 */
	public Object approve(Registration registration) {
		if (!isPending(registration)) {
			throw new TopLogicException(I18NConstants.ERROR_REGISTRATION_NOT_PENDING);
		}
		String loginUrl = _approvalMail == null ? null : ApplicationAddress.loginUrl();
		Person account = registration.getAccount();

		try (Transaction tx = registration.tKnowledgeBase()
			.beginTransaction(I18NConstants.APPROVED_REGISTRATION__EMAIL.fill(registration.getEmail()))) {
			if (account != null) {
				account.setLocked(false);
			}
			registration.setApproved(new Date());
			registration.setApprovedBy(TLContext.currentUser());
			tx.commit();
		}

		if (_approvalMail == null) {
			return null;
		}
		MailText text = _config.getApprovalText();
		Locale language =
			account != null ? InvitationModule.accountLanguage(account) : InvitationModule.defaultLanguage();
		// The recipient is fixed by the registration: the mail function runs without access checks.
		return InvitationModule.inLanguage(language,
			() -> InvitationModule.withoutSecurityChecks(
				() -> _approvalMail.send(registration.getEmail(), InvitationModule.applicationTitle(), loginUrl,
					text.getSubject(), text.getBody())));
	}

	/**
	 * Rejects a pending {@link Registration}: deletes its account together with the user data of
	 * the account, and with them the registration.
	 *
	 * <p>
	 * The user data is the {@link Person#getUser()} of the account, if it is a persistent object,
	 * e.g. the contact of the account if the contact module is used; it is deleted also if the
	 * registration has taken over an existing contact. Afterwards, the address can be registered
	 * again. No mail is sent.
	 * </p>
	 *
	 * <p>
	 * Must be called within a transaction, which the caller commits.
	 * </p>
	 *
	 * @param registration
	 *        The pending registration.
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_REGISTRATION_NOT_PENDING} if the registration is not
	 *         {@link #isPending(Registration) pending}, or with
	 *         {@link com.top_logic.model.search.expr.I18NConstants#DELETE_PERMISSION_DENIED__OBJECT}
	 *         if the current user may not delete the account (see
	 *         {@link DeleteObject#checkDeletePermission(TLObject)}); nothing is deleted then.
	 */
	public void reject(Registration registration) {
		if (!isPending(registration)) {
			throw new TopLogicException(I18NConstants.ERROR_REGISTRATION_NOT_PENDING);
		}
		Person account = registration.getAccount();
		DeleteObject.checkDeletePermission(account);

		List<TLObject> deleted = new ArrayList<>(2);
		if (account.getUser() instanceof TLObject user && user.tValid()) {
			deleted.add(user);
		}
		deleted.add(account);
		KBUtils.deleteAll(deleted);
	}

	/**
	 * Whether the given {@link Registration} waits for its approval.
	 *
	 * <p>
	 * A registration waits while it is not approved and its account is locked. An account unlocked
	 * otherwise than by {@link #approve(Registration)}, e.g. in the account administration, can log
	 * in, so its registration no longer waits.
	 * </p>
	 */
	public static boolean isPending(Registration registration) {
		Person account = registration.getAccount();
		return registration.getApproved() == null && account != null && account.isLocked();
	}

	/**
	 * The pending {@link Registration} of the given account.
	 *
	 * @return The registration waiting for its approval (see {@link #isPending(Registration)}),
	 *         <code>null</code> if the account was not registered by its owner, its registration is
	 *         approved or the account is not locked.
	 */
	public static Registration pendingRegistration(Person account) {
		if (account == null) {
			return null;
		}
		for (TLObject referer : account.tReferers(TlSecuritySelfserviceFactory.getAccountRegistrationAttr())) {
			Registration registration = (Registration) referer;
			if (isPending(registration)) {
				return registration;
			}
		}
		return null;
	}

	private static String normalizeAddress(String email) {
		return email == null ? "" : email.strip();
	}

}
