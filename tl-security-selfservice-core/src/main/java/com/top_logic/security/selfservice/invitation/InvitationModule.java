/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.security.selfservice.invitation;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import com.top_logic.base.mail.MailText;
import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.security.device.interfaces.AuthenticationDevice;
import com.top_logic.base.security.password.PasswordValidator;
import com.top_logic.base.security.password.PasswordValidator.ValidationResult;
import com.top_logic.base.user.UserInterface;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.constraint.annotation.Bound;
import com.top_logic.basic.config.constraint.annotation.Bounds;
import com.top_logic.basic.config.constraint.annotation.Comparision;
import com.top_logic.basic.config.format.MillisFormat;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.AuthenticationCategory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.dob.DataObject;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KBBasedManagedClass;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.MfaRequirement;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.component.configuration.LoginDeadline;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.provider.DefaultLocaleDefault;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.security.selfservice.I18NConstants;
import com.top_logic.security.selfservice.model.Invitation;
import com.top_logic.security.selfservice.model.InvitationState;
import com.top_logic.security.selfservice.model.TlSecuritySelfserviceFactory;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * {@link ConfiguredManagedClass} for elements in
 * {@value TlSecuritySelfserviceFactory#TL_SECURITY_SELFSERVICE_STRUCTURE}.
 *
 * <p>
 * Offers the UI-independent operations of the {@link Invitation} lifecycle: an invitation is
 * {@link #createInvitation(String, MfaRequirement) created} and
 * {@link #sendInvitation(Invitation) sent}, it is open until it
 * {@link Config#getInvitationValidity() expires} or is
 * {@link #acceptInvitation(Invitation, String, String, char[]) accepted}, and an open or expired
 * invitation can be {@link #renewInvitation(Invitation) renewed} or
 * {@link #resendInvitation(Invitation) sent again}. An accepted invitation is kept
 * as a record of the account created from it.
 * </p>
 *
 * <p>
 * Visitors register an account without an invitation through the {@link #getSelfRegistration()
 * self-registration}.
 * </p>
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@Label("Service module for invitations")
@ServiceCategory.Of(AuthenticationCategory.class)
public class InvitationModule extends KBBasedManagedClass<InvitationModule.Config> {

	/**
	 * Typed configuration interface definition for {@link InvitationModule}.
	 */
	@DisplayOrder({
		Config.INVITATION_TEXT,
		Config.INVITATION_MAIL,
		Config.VERIFICATION_TEXT,
		Config.VERIFICATION_MAIL,
		Config.RESET_PASSWORD_TEXT,
		Config.RESET_PASSWORD_MAIL,
		Config.RESET_MFA_TEXT,
		Config.RESET_MFA_MAIL,
		Config.INVITATION_VALIDITY,
		Config.INVITATION_LINK,
		Config.AUTHENTICATION_DEVICE,
		Config.CODE_VALIDITY,
		Config.VERIFICATION_CODE_SIZE,
		Config.PASSWORD_RESET_TIMEOUT,
		Config.SELF_REGISTRATION,
	})
	public interface Config extends KBBasedManagedClass.Config<InvitationModule> {

		/** Configuration name for {@link #getInvitationText()}. */
		String INVITATION_TEXT = "invitation-text";

		/** Configuration name for {@link #getVerificationText()}. */
		String VERIFICATION_TEXT = "verification-text";

		/** Configuration name for {@link #getResetPasswordText()}. */
		String RESET_PASSWORD_TEXT = "reset-password-text";

		/** Configuration name for {@link #getResetMFAText()}. */
		String RESET_MFA_TEXT = "reset-mfa-text";

		/** Configuration name for {@link #getInvitationMail()}. */
		String INVITATION_MAIL = "invitation-mail";

		/** Configuration name for {@link #getVerificationMail()}. */
		String VERIFICATION_MAIL = "verification-mail";

		/** Configuration name for {@link #getResetPasswordMail()}. */
		String RESET_PASSWORD_MAIL = "reset-password-mail";

		/** Configuration name for {@link #getResetMFAMail()}. */
		String RESET_MFA_MAIL = "reset-mfa-mail";

		/** Configuration name for {@link #getCodeValidity()}. */
		String CODE_VALIDITY = "code-validity";

		/** Configuration name for {@link #getPasswortResetTimeOut()}. */
		String PASSWORD_RESET_TIMEOUT = "password-reset-timeout";

		/** Configuration name for {@link #getVerificationCodeSize()}. */
		String VERIFICATION_CODE_SIZE = "verification-code-size";

		/** Configuration name for {@link #getInvitationValidity()}. */
		String INVITATION_VALIDITY = "invitation-validity";

		/** Configuration name for {@link #getInvitationLink()}. */
		String INVITATION_LINK = "invitation-link";

		/** Configuration name for {@link #getAuthenticationDevice()}. */
		String AUTHENTICATION_DEVICE = "authentication-device";

		/** Configuration name for {@link #getSelfRegistration()}. */
		String SELF_REGISTRATION = "self-registration";

		/**
		 * How long an invitation can be accepted after it was created or sent again.
		 */
		@Format(MillisFormat.class)
		@Name(INVITATION_VALIDITY)
		@FormattedDefault("7d")
		long getInvitationValidity();

		/**
		 * The link of an invitation, the page of the application where the invited person accepts
		 * it.
		 *
		 * <p>
		 * By default, the link leads to the login of the classic user interface.
		 * </p>
		 */
		@Name(INVITATION_LINK)
		@ItemDefault
		@ImplementationClassDefault(InvitationLink.class)
		PolymorphicConfiguration<? extends InvitationLink<?>> getInvitationLink();

		/**
		 * The ID of the {@link AuthenticationDevice} on which an accepted invitation or a
		 * registration creates the account.
		 */
		@Name(AUTHENTICATION_DEVICE)
		@StringDefault(TLSecurityDeviceManager.DB_SECURITY)
		String getAuthenticationDevice();

		/**
		 * The subject and the content of the invitation mail.
		 *
		 * <p>
		 * In both texts, <code>{0}</code> stands for the title of the application and
		 * <code>{1}</code> for the link of the invitation.
		 * </p>
		 *
		 * @see #getInvitationMail()
		 */
		@Name(INVITATION_TEXT)
		@Mandatory
		MailText getInvitationText();

		/**
		 * The function sending the invitation mail, see {@link InvitationMail}.
		 *
		 * <p>
		 * As TL-Script a function taking the {@link Invitation} object, the application title, the
		 * invitation link, and the {@link #getInvitationText() subject and the content} of the
		 * mail, e.g.
		 * <code>invitation -&gt; applicationName -&gt; link -&gt; subject -&gt; body -&gt; ...</code>.
		 * Subject and content are passed unfilled; the function fills them with the application
		 * title and the link, and may add further information. A Java class implementing
		 * {@link InvitationMail} can be given instead.
		 * </p>
		 *
		 * <p>
		 * The function runs without access checks: the recipient is fixed by the invitation, and
		 * the right to send it is checked by the command that sends it. It runs in the language of
		 * the invitation, or in the default language of the application if the invitation has
		 * none, so that <code>localize()</code> writes the texts in this language.
		 * </p>
		 *
		 * @see InvitationModule#invitationLanguage(Invitation)
		 */
		@Name(INVITATION_MAIL)
		@Mandatory
		PolymorphicConfiguration<? extends InvitationMail> getInvitationMail();

		/**
		 * Sending of the mail inviting a person to create an account.
		 *
		 * @see Config#getInvitationMail()
		 */
		interface InvitationMail {

			/**
			 * Sends the invitation mail.
			 *
			 * <p>
			 * Called without access checks, in the language of the invitation. The right to send
			 * the invitation is checked by the command calling
			 * {@link InvitationModule#sendInvitation(Invitation)}.
			 * </p>
			 *
			 * @param invitation
			 *        The invitation to send; its address is the recipient.
			 * @param applicationTitle
			 *        The title of the application in the language of the invitation.
			 * @param link
			 *        The link where the invited person accepts the invitation.
			 * @param subject
			 *        The unfilled subject of the mail, see {@link Config#getInvitationText()}.
			 * @param body
			 *        The unfilled content of the mail, see {@link Config#getInvitationText()}.
			 * @return Whether the mail was sent; only {@link Boolean#FALSE} counts as failure.
			 */
			Object send(Invitation invitation, String applicationTitle, String link, ResKey subject, ResKey body);

		}

		/**
		 * The subject and the content of the verification mail.
		 *
		 * <p>
		 * In both texts, <code>{0}</code> stands for the title of the application and
		 * <code>{1}</code> for the verification code.
		 * </p>
		 *
		 * @see #getVerificationMail()
		 */
		@Name(VERIFICATION_TEXT)
		@Mandatory
		MailText getVerificationText();

		/**
		 * The function sending the verification mail, see {@link VerificationMail}.
		 *
		 * <p>
		 * As TL-Script a function taking the {@link Invitation} object, the application title, the
		 * verification code, and the {@link #getVerificationText() subject and the content} of the
		 * mail, e.g.
		 * <code>invitation -&gt; applicationName -&gt; code -&gt; subject -&gt; body -&gt; ...</code>.
		 * Subject and content are passed unfilled; the function fills them with the application
		 * title and the code, and may add further information. A Java class implementing
		 * {@link VerificationMail} can be given instead.
		 * </p>
		 *
		 * <p>
		 * The function runs without access checks, since the invited person is not logged in, and
		 * in the language of the invitation, or in the default language of the application if the
		 * invitation has none, so that <code>localize()</code> writes the texts in this language.
		 * </p>
		 *
		 * @see InvitationModule#invitationLanguage(Invitation)
		 */
		@Name(VERIFICATION_MAIL)
		@Mandatory
		PolymorphicConfiguration<? extends VerificationMail> getVerificationMail();

		/**
		 * Sending of the mail with the code by which an invited person confirms the address of the
		 * invitation.
		 *
		 * @see Config#getVerificationMail()
		 */
		interface VerificationMail {

			/**
			 * Sends the verification mail.
			 *
			 * <p>
			 * Called without access checks, in the language of the invitation.
			 * </p>
			 *
			 * @param invitation
			 *        The invitation the invited person confirms; its address is the recipient.
			 * @param applicationTitle
			 *        The title of the application in the language of the invitation.
			 * @param code
			 *        The verification code.
			 * @param subject
			 *        The unfilled subject of the mail, see {@link Config#getVerificationText()}.
			 * @param body
			 *        The unfilled content of the mail, see {@link Config#getVerificationText()}.
			 * @return Whether the mail was sent; only {@link Boolean#FALSE} counts as failure.
			 */
			Object send(Invitation invitation, String applicationTitle, String code, ResKey subject, ResKey body);

		}

		/**
		 * The subject and the content of the mail sent when a password reset is requested.
		 *
		 * <p>
		 * In both texts, <code>{0}</code> stands for the title of the application and
		 * <code>{1}</code> for the reset code.
		 * </p>
		 *
		 * @see #getResetPasswordMail()
		 */
		@Name(RESET_PASSWORD_TEXT)
		@Mandatory
		MailText getResetPasswordText();

		/**
		 * The function that sends an email when a password reset is requested, see
		 * {@link CodeMail}.
		 *
		 * <p>
		 * As TL-Script a function taking the email address, the application title, the reset code,
		 * and the {@link #getResetPasswordText() subject and the content} of the mail, e.g.
		 * <code>email -&gt; applicationName -&gt; code -&gt; subject -&gt; body -&gt; ...</code>.
		 * Subject and content are passed unfilled; the function fills them with the application
		 * title and the code, and may add further information. A Java class implementing
		 * {@link CodeMail} can be given instead.
		 * </p>
		 *
		 * <p>
		 * The function runs without access checks, since nobody is logged in, and in the language
		 * of the account, or in the default language of the application if the account has none,
		 * so that <code>localize()</code> writes the texts in this language.
		 * </p>
		 *
		 * @see InvitationModule#accountLanguage(Person)
		 */
		@Name(RESET_PASSWORD_MAIL)
		@Mandatory
		PolymorphicConfiguration<? extends CodeMail> getResetPasswordMail();

		/**
		 * Sending of a mail with a code by which the recipient confirms a request made for the
		 * address, e.g. the reset of a password.
		 *
		 * @see Config#getResetPasswordMail()
		 * @see Config#getResetMFAMail()
		 * @see SelfRegistration.Config#getRegistrationMail()
		 */
		interface CodeMail {

			/**
			 * Sends the mail with the code.
			 *
			 * <p>
			 * Called without access checks, since nobody is logged in, in the language of the
			 * recipient.
			 * </p>
			 *
			 * @param email
			 *        The address of the recipient.
			 * @param applicationTitle
			 *        The title of the application in the language of the recipient.
			 * @param code
			 *        The code confirming the request.
			 * @param subject
			 *        The unfilled subject of the mail, with the application title as first and the
			 *        code as second parameter.
			 * @param body
			 *        The unfilled content of the mail, with the application title as first and the
			 *        code as second parameter.
			 * @return Whether the mail was sent; only {@link Boolean#FALSE} counts as failure.
			 */
			Object send(String email, String applicationTitle, String code, ResKey subject, ResKey body);

		}

		/**
		 * The subject and the content of the mail sent when the reset of the multi-factor
		 * authentication is requested.
		 *
		 * <p>
		 * In both texts, <code>{0}</code> stands for the title of the application and
		 * <code>{1}</code> for the reset code.
		 * </p>
		 *
		 * @see #getResetMFAMail()
		 */
		@Name(RESET_MFA_TEXT)
		@Mandatory
		@Label("Reset multi-factor-authentication mail text")
		MailText getResetMFAText();

		/**
		 * The function that sends an email when reset of the multi-factor authentication is
		 * requested, see {@link CodeMail}.
		 *
		 * <p>
		 * As TL-Script a function taking the email address, the application title, the reset code,
		 * and the {@link #getResetMFAText() subject and the content} of the mail, e.g.
		 * <code>email -&gt; applicationName -&gt; code -&gt; subject -&gt; body -&gt; ...</code>.
		 * Subject and content are passed unfilled; the function fills them with the application
		 * title and the code, and may add further information. A Java class implementing
		 * {@link CodeMail} can be given instead.
		 * </p>
		 *
		 * <p>
		 * The function runs without access checks, since nobody is logged in, and in the language
		 * of the account, or in the default language of the application if the account has none,
		 * so that <code>localize()</code> writes the texts in this language.
		 * </p>
		 *
		 * @see InvitationModule#accountLanguage(Person)
		 */
		@Name(RESET_MFA_MAIL)
		@Mandatory
		@Label("Reset multi-factor-authentication mail")
		PolymorphicConfiguration<? extends CodeMail> getResetMFAMail();

		/**
		 * How long a verification code remains valid after it was created.
		 */
		@Format(MillisFormat.class)
		@Name(CODE_VALIDITY)
		@Mandatory
		long getCodeValidity();

		/**
		 * The time a password reset has, once the mailed verification code is confirmed, to confirm
		 * the second factor of the account and to set the new password.
		 *
		 * <p>
		 * After this time, the reset is cancelled and the user requests a new code.
		 * </p>
		 */
		@Format(MillisFormat.class)
		@Name(PASSWORD_RESET_TIMEOUT)
		@LongDefault(15 * 60 * 1000)
		long getPasswortResetTimeOut();

		/**
		 * The number of digits that are used to create a verification code.
		 */
		@Mandatory
		@Bounds({
			@Bound(comparison = Comparision.GREATER_OR_EQUAL, value = 4),
			@Bound(comparison = Comparision.SMALLER_OR_EQUAL, value = 18)
		})
		@Name(VERIFICATION_CODE_SIZE)
		int getVerificationCodeSize();

		/**
		 * Whether and how visitors register an account of their own without an invitation.
		 *
		 * @see SelfRegistration
		 */
		@Name(SELF_REGISTRATION)
		@ItemDefault
		SelfRegistration.Config getSelfRegistration();
	}

	/**
	 * Syntax of an e-mail address accepted for an invitation or a registration.
	 */
	private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$");

	private final Config.VerificationMail _verificationMail;

	private final Config.InvitationMail _invitationMail;

	private final Config.CodeMail _resetPasswordMail;

	private final Config.CodeMail _resetMFAMail;

	private final InvitationLink<?> _invitationLink;

	private final SelfRegistration _selfRegistration;

	/**
	 * Create a {@link InvitationModule}.
	 * 
	 * @param context
	 *        the {@link InstantiationContext} to create the new object in
	 * @param config
	 *        the configuration object to be used for instantiation
	 */
	public InvitationModule(InstantiationContext context, Config config) {
		super(context, config);
		_verificationMail = context.getInstance(config.getVerificationMail());
		_invitationMail = context.getInstance(config.getInvitationMail());
		_resetPasswordMail = context.getInstance(config.getResetPasswordMail());
		_resetMFAMail = context.getInstance(config.getResetMFAMail());
		_invitationLink = context.getInstance(config.getInvitationLink());
		_selfRegistration = new SelfRegistration(context, this, config.getSelfRegistration());
	}

	/**
	 * The registration of accounts by visitors without an invitation.
	 *
	 * @see Config#getSelfRegistration()
	 */
	public SelfRegistration getSelfRegistration() {
		return _selfRegistration;
	}

	/**
	 * Creates an open {@link Invitation} for the given address.
	 *
	 * <p>
	 * The invitation records when and by whom it was created and expires after the
	 * {@link Config#getInvitationValidity() configured validity}. It is not sent, see
	 * {@link #sendInvitation(Invitation)}.
	 * </p>
	 *
	 * @param email
	 *        The e-mail address of the invited person, also the user name of the account created
	 *        from the invitation.
	 * @param mfaRequirement
	 *        Whether the account created from the invitation must use a second factor,
	 *        <code>null</code> for the requirement of the
	 *        {@link Config#getAuthenticationDevice() authentication device}.
	 * @return The created invitation.
	 */
	public Invitation createInvitation(String email, MfaRequirement mfaRequirement) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.CREATED_INVITATION__EMAIL.fill(email))) {
			Invitation invitation = TlSecuritySelfserviceFactory.getInstance().createInvitation();
			invitation.setEmail(email);
			if (mfaRequirement != null) {
				invitation.setMfaRequirement(mfaRequirement);
			}
			tx.commit();
			return invitation;
		}
	}

	/**
	 * The {@link Invitation} with the given {@link Invitation#getId() token} in any state.
	 *
	 * @param token
	 *        The token from the invitation link.
	 * @return The invitation, or <code>null</code> if there is none with the given token.
	 *
	 * @see #findOpenInvitation(String)
	 */
	public Invitation findInvitation(String token) {
		if (token == null || token.isEmpty()) {
			return null;
		}
		DataObject item = kb().getObjectByAttribute(Invitation.TABLE_NAME, Invitation.ID_ATTR, token);
		if (item == null) {
			return null;
		}
		return ((KnowledgeItem) item).getWrapper();
	}

	/**
	 * The open {@link Invitation} with the given {@link Invitation#getId() token}.
	 *
	 * @param token
	 *        The token from the invitation link.
	 * @return The open invitation.
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_UNKNOWN_INVITATION} if there is no invitation with
	 *         the given token, with {@link I18NConstants#ERROR_INVITATION_EXPIRED} or
	 *         {@link I18NConstants#ERROR_INVITATION_ACCEPTED} if it is not open.
	 */
	public Invitation findOpenInvitation(String token) {
		Invitation invitation = findInvitation(token);
		if (invitation == null) {
			throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_INVITATION);
		}
		checkOpen(invitation);
		return invitation;
	}

	/**
	 * An {@link #isOpen(Invitation) open} {@link Invitation} for the given e-mail address.
	 *
	 * @param email
	 *        The e-mail address, compared ignoring case and leading and trailing whitespace; may
	 *        be <code>null</code>.
	 * @return An open invitation for the address, or <code>null</code> if there is none.
	 */
	public static Invitation findOpenInvitationByEmail(String email) {
		if (email == null || email.isBlank()) {
			return null;
		}
		String expected = email.strip();
		for (Invitation invitation : MetaElementUtil
			.getAllInstancesOf(TlSecuritySelfserviceFactory.getInvitationType(), Invitation.class)) {
			String invited = invitation.getEmail();
			if (invited != null && expected.equalsIgnoreCase(invited.strip()) && isOpen(invitation)) {
				return invitation;
			}
		}
		return null;
	}

	/**
	 * Checks that the given {@link Invitation} can be accepted.
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_INVITATION_EXPIRED} or
	 *         {@link I18NConstants#ERROR_INVITATION_ACCEPTED} if it is not open.
	 */
	public static void checkOpen(Invitation invitation) {
		checkNotAccepted(invitation);
		if (isExpired(invitation)) {
			throw new TopLogicException(I18NConstants.ERROR_INVITATION_EXPIRED);
		}
	}

	private static void checkNotAccepted(Invitation invitation) {
		if (isAccepted(invitation)) {
			throw new TopLogicException(I18NConstants.ERROR_INVITATION_ACCEPTED);
		}
	}

	/**
	 * Whether the given {@link Invitation} is {@link InvitationState#OPEN_CLASSIFIER open}.
	 */
	public static boolean isOpen(Invitation invitation) {
		return hasState(invitation, InvitationState.OPEN_CLASSIFIER);
	}

	/**
	 * Whether the given {@link Invitation} is {@link InvitationState#EXPIRED_CLASSIFIER expired}.
	 */
	public static boolean isExpired(Invitation invitation) {
		return hasState(invitation, InvitationState.EXPIRED_CLASSIFIER);
	}

	/**
	 * Whether the given {@link Invitation} is {@link InvitationState#ACCEPTED_CLASSIFIER
	 * accepted}.
	 */
	public static boolean isAccepted(Invitation invitation) {
		return hasState(invitation, InvitationState.ACCEPTED_CLASSIFIER);
	}

	private static boolean hasState(Invitation invitation, String classifierName) {
		TLClassifier state = invitation.getState();
		return state != null && classifierName.equals(state.getName());
	}

	/**
	 * Creates the account of the invited person and marks the {@link Invitation} accepted.
	 *
	 * <p>
	 * The account is created on the {@link Config#getAuthenticationDevice() configured
	 * authentication device} with the e-mail address of the invitation as user name and the
	 * {@link Invitation#getMfaRequirement() second-factor requirement} and, if set, the
	 * {@link Invitation#getLanguage() language} of the invitation, see
	 * {@link #createAccount(KnowledgeBase, String, String, String, char[], MfaRequirement)}. The
	 * {@link Invitation#getCreateCallback() callback} of the invitation may
	 * refuse the account. The invitation records the time of the acceptance and the account, and
	 * is deleted when the account is deleted. Either all of this happens, or nothing.
	 * </p>
	 *
	 * @param invitation
	 *        The invitation to accept.
	 * @param surname
	 *        The surname of the invited person.
	 * @param givenName
	 *        The given name of the invited person, may be <code>null</code>.
	 * @param password
	 *        The password of the account; ignored if the device does not manage passwords. The
	 *        caller clears it after the call.
	 * @return The created account.
	 *
	 * @throws TopLogicException
	 *         If the invitation is not open, its address has been {@link #existingAccount(String)
	 *         taken} by an account in the meantime, the password is missing or violates the
	 *         password rules, the account cannot be created, or the callback refuses it.
	 */
	public Person acceptInvitation(Invitation invitation, String surname, String givenName, char[] password) {
		checkOpen(invitation);
		String email = invitation.getEmail();

		KnowledgeBase kb = invitation.tKnowledgeBase();
		try (Transaction tx = kb.beginTransaction(I18NConstants.ACCEPTED_INVITATION__EMAIL.fill(email))) {
			Person account = createAccount(kb, email, surname, givenName, password, invitation.getMfaRequirement());
			Locale language = invitation.getLanguage();
			if (language != null) {
				account.setLanguage(language);
			}

			SearchExpression createCallback = invitation.getCreateCallback();
			if (createCallback != null) {
				checkAccountCallback(
					QueryExecutor.executor(kb, ModelService.getApplicationModel(), createCallback), account);
			}

			invitation.setAccepted(new Date());
			invitation.setAccount(account);
			tx.commit();
			return account;
		}
	}

	/**
	 * Creates an account for a person who has proven to read the mails of the given address.
	 *
	 * <p>
	 * The account is created on the {@link Config#getAuthenticationDevice() configured
	 * authentication device} with the e-mail address as user name, and gets the given surname,
	 * given name and e-mail address. If the device manages passwords, the given password is
	 * checked against the password rules of the device and set. Must be called within a
	 * transaction, which the caller commits.
	 * </p>
	 *
	 * @param kb
	 *        The {@link KnowledgeBase} of the account.
	 * @param email
	 *        The e-mail address, also the user name of the account.
	 * @param surname
	 *        The surname of the person.
	 * @param givenName
	 *        The given name of the person, may be <code>null</code>.
	 * @param password
	 *        The password of the account; ignored if the device does not manage passwords. The
	 *        caller clears it after the call.
	 * @param mfaRequirement
	 *        Whether the account must use a second factor, <code>null</code> for the requirement
	 *        of the authentication device.
	 * @return The created account.
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_ACCOUNT_EXISTS__EMAIL} if the address is
	 *         {@link #existingAccount(String) taken} by an account, or if the password is missing
	 *         or violates the password rules, or the account cannot be created otherwise.
	 */
	public Person createAccount(KnowledgeBase kb, String email, String surname, String givenName,
			char[] password, MfaRequirement mfaRequirement) {
		if (existingAccount(email) != null) {
			throw new TopLogicException(I18NConstants.ERROR_ACCOUNT_EXISTS__EMAIL.fill(email));
		}
		AuthenticationDevice device = authenticationDevice();
		Person account = Person.create(kb, email, device);
		if (mfaRequirement != null) {
			account.setMFARequirement(mfaRequirement);
		}

		UserInterface user = account.getUser();
		user.setName(surname);
		if (givenName != null && !givenName.isEmpty()) {
			user.setFirstName(givenName);
		}
		user.setEMail(email);

		if (device.allowPwdChange()) {
			setPassword(device, account, password);
		}
		return account;
	}

	/**
	 * The account that has taken the given address.
	 *
	 * <p>
	 * An address is taken by an account that has it as {@link Person#byName(String) name}, compared
	 * ignoring case, or as {@link Person#allByEMail(String) e-mail address}, compared ignoring case
	 * and leading and trailing whitespace. The latter is the case e.g. for an account synchronized
	 * from a directory or provisioned by an external login, whose name is not its e-mail address.
	 * </p>
	 *
	 * @param address
	 *        The e-mail address to check, may be <code>null</code>.
	 * @return The account with the address as name, otherwise one of the accounts with the address
	 *         as e-mail address, <code>null</code> if the address is not taken.
	 */
	public static Person existingAccount(String address) {
		Person byName = Person.byName(address);
		if (byName != null) {
			return byName;
		}
		List<Person> byEMail = Person.allByEMail(address);
		return byEMail.isEmpty() ? null : byEMail.get(0);
	}

	private static void setPassword(AuthenticationDevice device, Person account, char[] password) {
		if (password == null || password.length == 0) {
			throw new TopLogicException(I18NConstants.ERROR_PASSWORD_EMPTY);
		}
		PasswordValidator validator = device.getPasswordValidator();
		if (validator != null) {
			ValidationResult result = validator.validatePassword(account, password);
			if (result != ValidationResult.OK) {
				throw new TopLogicException(result.messageKey());
			}
		}
		device.setPassword(account, password);
	}

	/**
	 * Calls a function deciding whether a new account is accepted.
	 *
	 * @param callback
	 *        The function, called with the new account. It answers <code>null</code> to accept the
	 *        account, otherwise the reason to refuse it.
	 * @param account
	 *        The new account.
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_ACCOUNT_CREATION_DENIED} and the answer of the
	 *         function as details if the function refuses the account.
	 */
	public static void checkAccountCallback(QueryExecutor callback, Person account) {
		Object result = callback.execute(account);
		if (result != null) {
			throw accountRefusal(SearchExpression.asResKey(result));
		}
	}

	/**
	 * The exception refusing a new account.
	 *
	 * @param reason
	 *        The reason to refuse the account, given as details; <code>null</code> for none.
	 * @return {@link TopLogicException} with {@link I18NConstants#ERROR_ACCOUNT_CREATION_DENIED}.
	 */
	static TopLogicException accountRefusal(ResKey reason) {
		TopLogicException refusal = new TopLogicException(I18NConstants.ERROR_ACCOUNT_CREATION_DENIED);
		if (reason != null) {
			refusal.initDetails(reason);
		}
		return refusal;
	}

	/**
	 * Why the given value is not accepted as e-mail address of an invitation or a registration.
	 *
	 * @param email
	 *        The address to check, may be <code>null</code>.
	 * @return {@link I18NConstants#ERROR_INVALID_EMAIL__ADDRESS}, or <code>null</code> if the
	 *         address is valid.
	 */
	public static ResKey emailRefusal(String email) {
		if (email == null || !EMAIL_PATTERN.matcher(email).matches()) {
			return I18NConstants.ERROR_INVALID_EMAIL__ADDRESS.fill(email == null ? "" : email);
		}
		return null;
	}

	/**
	 * Checks that the given value is accepted as e-mail address of an invitation or a
	 * registration.
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_INVALID_EMAIL__ADDRESS} otherwise.
	 *
	 * @see #emailRefusal(String)
	 */
	public static void checkEmail(String email) {
		ResKey refusal = emailRefusal(email);
		if (refusal != null) {
			throw new TopLogicException(refusal);
		}
	}

	/**
	 * The {@link AuthenticationDevice} on which an accepted invitation or a registration creates the
	 * account.
	 *
	 * @see Config#getAuthenticationDevice()
	 */
	public AuthenticationDevice authenticationDevice() {
		String deviceId = getConfig().getAuthenticationDevice();
		AuthenticationDevice device = TLSecurityDeviceManager.getInstance().getAuthenticationDevice(deviceId);
		if (device == null) {
			throw new TopLogicException(I18NConstants.ERROR_NO_AUTHENTICATION_DEVICE__ID.fill(deviceId));
		}
		return device;
	}

	/**
	 * Gives an open or expired {@link Invitation} a new {@link Invitation#getId() token} and a new
	 * {@link Invitation#getExpires() expiry date}.
	 *
	 * <p>
	 * The previous link of the invitation is no longer valid. The invitation is not sent, see
	 * {@link #sendInvitation(Invitation)}.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_INVITATION_ACCEPTED} if the invitation is accepted.
	 */
	public void renewInvitation(Invitation invitation) {
		checkNotAccepted(invitation);
		try (Transaction tx = invitation.tKnowledgeBase()
			.beginTransaction(I18NConstants.RENEWED_INVITATION__EMAIL.fill(invitation.getEmail()))) {
			TLStructuredTypePart idPart = invitation.tType().getPart(Invitation.ID_ATTR);
			invitation.setId((String) DisplayAnnotations.getDefaultProvider(idPart).createDefault(invitation, idPart));
			invitation.setExpires(expiryFromNow());
			tx.commit();
		}
	}

	/**
	 * The absolute link of the given {@link Invitation}, built from the public address of the
	 * application.
	 *
	 * @throws TopLogicException
	 *         If the public address of the application is not configured.
	 *
	 * @see Config#getInvitationLink()
	 */
	public String invitationLink(Invitation invitation) {
		return _invitationLink.url(invitation.getId());
	}

	/**
	 * Sends the {@link Config#getInvitationMail() invitation mail} for the given open
	 * {@link Invitation}.
	 *
	 * <p>
	 * The mail is written in the {@link #invitationLanguage(Invitation) language of the
	 * invitation}.
	 * </p>
	 *
	 * <p>
	 * The mail function runs without access checks, like the functions of the other mails of this
	 * module: the recipient is the address of the invitation, and whether the current user may
	 * send the invitation is decided by the command calling this method.
	 * </p>
	 *
	 * <p>
	 * An expired invitation is sent again with {@link #resendInvitation(Invitation)}.
	 * </p>
	 *
	 * @return The result of the mail script, by default whether the mail was sent.
	 *
	 * @throws TopLogicException
	 *         If the invitation is not open, or the public address of the application is not
	 *         configured.
	 */
	public Object sendInvitation(Invitation invitation) {
		checkOpen(invitation);
		String link = invitationLink(invitation);
		MailText text = getConfig().getInvitationText();
		// The recipient is fixed by the invitation: the mail function runs without access checks.
		return inLanguage(invitationLanguage(invitation),
			() -> withoutSecurityChecks(() -> _invitationMail.send(invitation, applicationTitle(), link,
				text.getSubject(), text.getBody())));
	}

	/**
	 * Sends the {@link Config#getInvitationMail() invitation mail} for an open or expired
	 * {@link Invitation} again.
	 *
	 * <p>
	 * An open invitation is sent with its link and expiry date. An expired invitation is
	 * {@link #renewInvitation(Invitation) renewed} first, so it is sent with a new link and a new
	 * expiry date.
	 * </p>
	 *
	 * @return The result of the mail script, by default whether the mail was sent.
	 *
	 * @throws TopLogicException
	 *         With {@link I18NConstants#ERROR_INVITATION_ACCEPTED} if the invitation is accepted,
	 *         or if the public address of the application is not configured.
	 */
	public Object resendInvitation(Invitation invitation) {
		if (isExpired(invitation)) {
			renewInvitation(invitation);
		}
		return sendInvitation(invitation);
	}

	/**
	 * Sends the {@link Config#getVerificationMail() verification mail} with the given code to the
	 * address of the given {@link Invitation}.
	 *
	 * <p>
	 * The mail is written in the {@link #invitationLanguage(Invitation) language of the
	 * invitation}.
	 * </p>
	 *
	 * @param invitation
	 *        The invitation the invited person confirms with the code.
	 * @param code
	 *        The code, see {@link VerificationCode}.
	 * @return Whether the mail was sent; only an answer <code>false</code> of the mail script
	 *         counts as failure.
	 */
	public boolean sendVerificationMail(Invitation invitation, String code) {
		MailText text = getConfig().getVerificationText();
		// The invited person confirms the invitation from the login screen, before anyone is logged
		// in: the function must not be subject to the access rights of the current user, which would
		// deny e.g. reading the address of the invitation.
		Object sent = inLanguage(invitationLanguage(invitation),
			() -> withoutSecurityChecks(() -> _verificationMail.send(invitation, applicationTitle(), code,
				text.getSubject(), text.getBody())));
		return !Boolean.FALSE.equals(sent);
	}

	/**
	 * Sends the {@link Config#getResetPasswordMail() password reset mail} with the given code to
	 * the address of the given account.
	 *
	 * <p>
	 * The mail is written in the {@link #accountLanguage(Person) language of the account}.
	 * </p>
	 *
	 * @param account
	 *        The account whose password is reset.
	 * @param code
	 *        The code confirming the reset, see {@link VerificationCode}.
	 * @return The result of the mail script, by default whether the mail was sent;
	 *         {@link Boolean#FALSE} if the account has no e-mail address.
	 */
	public Object sendResetPasswordMail(Person account, String code) {
		return sendAccountMail(_resetPasswordMail, getConfig().getResetPasswordText(), account, code);
	}

	/**
	 * Sends the {@link Config#getResetMFAMail() multi-factor authentication reset mail} with the
	 * given code to the address of the given account.
	 *
	 * <p>
	 * The mail is written in the {@link #accountLanguage(Person) language of the account}.
	 * </p>
	 *
	 * @param account
	 *        The account whose multi-factor authentication is reset.
	 * @param code
	 *        The code confirming the reset, see {@link VerificationCode}.
	 * @return The result of the mail script, by default whether the mail was sent;
	 *         {@link Boolean#FALSE} if the account has no e-mail address.
	 */
	public Object sendResetMFAMail(Person account, String code) {
		return sendAccountMail(_resetMFAMail, getConfig().getResetMFAText(), account, code);
	}

	private static Object sendAccountMail(Config.CodeMail mail, MailText text, Person account, String code) {
		UserInterface user = account.getUser();
		String email = user != null ? user.getEMail() : null;
		if (email == null || email.isEmpty()) {
			return Boolean.FALSE;
		}
		// "Forgot password" and "reset MFA" are requested from the login screen, before anyone is
		// logged in: the function must not be subject to the access rights of the current user.
		return inLanguage(accountLanguage(account),
			() -> withoutSecurityChecks(
				() -> mail.send(email, applicationTitle(), code, text.getSubject(), text.getBody())));
	}

	/**
	 * Computes the given value without access checks, e.g. a mail sent before anyone is logged in.
	 */
	static <T> T withoutSecurityChecks(Supplier<T> computation) {
		return ThreadContext.<T, RuntimeException, RuntimeException> withoutSecurityChecks(computation::get);
	}

	/**
	 * The language in which mails for the given {@link Invitation} are written.
	 *
	 * @return The {@link Invitation#getLanguage() language of the invitation}, or the
	 *         {@link DefaultLocaleDefault default language} of the application, if the invitation
	 *         has none.
	 */
	public static Locale invitationLanguage(Invitation invitation) {
		return languageOrDefault(invitation.getLanguage());
	}

	/**
	 * The language in which mails for the given account are written.
	 *
	 * @return The {@link Person#getLanguage() language of the account}, or the
	 *         {@link DefaultLocaleDefault default language} of the application, if the account has
	 *         none.
	 */
	public static Locale accountLanguage(Person account) {
		return languageOrDefault(account.getLanguage());
	}

	/**
	 * The language in which mails are written whose recipient has no language, e.g. the visitor
	 * registering an account.
	 *
	 * @return The {@link DefaultLocaleDefault default language} of the application.
	 */
	public static Locale defaultLanguage() {
		return DefaultLocaleDefault.INSTANCE.defaultLocale();
	}

	private static Locale languageOrDefault(Locale language) {
		return language != null ? language : defaultLanguage();
	}

	/**
	 * Computes the given value with the given language as
	 * {@link SubSessionContext#getCurrentLocale() locale} of the current sub-session.
	 *
	 * <p>
	 * Without a current sub-session, the value is computed without switching the locale.
	 * </p>
	 */
	static <T> T inLanguage(Locale language, Supplier<T> computation) {
		SubSessionContext subSession = ThreadContextManager.getSubSession();
		if (subSession == null) {
			return computation.get();
		}
		return subSession.withLocale(language, computation);
	}

	/**
	 * The reason why the {@link Invitation} with the given token cannot be accepted.
	 *
	 * @param token
	 *        The token from the invitation link, may be <code>null</code>.
	 * @return The message telling why the invitation cannot be accepted (see
	 *         {@link #findOpenInvitation(String)}), or <code>null</code> if it is open.
	 */
	public ResKey refusal(String token) {
		try {
			findOpenInvitation(token);
			return null;
		} catch (TopLogicException ex) {
			return ex.getErrorKey();
		}
	}

	/**
	 * The title of the application in the current language, the second argument of the mail
	 * scripts.
	 */
	public static String applicationTitle() {
		return Resources.getInstance().getString(com.top_logic.layout.I18NConstants.APPLICATION_TITLE);
	}

	/**
	 * The expiry date of an {@link Invitation} created or renewed now.
	 *
	 * <p>
	 * Uses the configuration of the {@link InvitationModule} also if the module is not started.
	 * </p>
	 *
	 * @see Config#getInvitationValidity()
	 */
	public static Date expiryFromNow() {
		return new Date(System.currentTimeMillis() + configuration().getInvitationValidity());
	}

	/**
	 * The {@link LoginDeadline} of a password reset whose mailed verification code has been
	 * confirmed now: the {@link Config#getPasswortResetTimeOut() password-reset timeout} from now
	 * on, refusing with {@link I18NConstants#ERROR_PASSWORD_RESET_EXPIRED}.
	 */
	public LoginDeadline passwordResetDeadline() {
		return LoginDeadline.after(System.currentTimeMillis(), getConfig().getPasswortResetTimeOut(),
			I18NConstants.ERROR_PASSWORD_RESET_EXPIRED);
	}

	private static Config configuration() {
		if (Module.INSTANCE.isActive()) {
			return getInstance().getConfig();
		}
		try {
			return (Config) ApplicationConfig.getInstance().getServiceConfiguration(InvitationModule.class);
		} catch (ConfigurationException ex) {
			throw new ConfigurationError(ex);
		}
	}

	/**
	 * Access to the single instance of {@link InvitationModule}.
	 */
	public static InvitationModule getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Singleton reference to the {@link InvitationModule}.
	 */
	public static final class Module extends TypedRuntimeModule<InvitationModule> {

		/**
		 * Singleton {@link InvitationModule.Module} instance.
		 */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<InvitationModule> getImplementation() {
			return InvitationModule.class;
		}

	}
}

