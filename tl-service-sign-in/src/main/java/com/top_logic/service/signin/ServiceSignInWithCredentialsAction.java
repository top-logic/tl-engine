/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.Continuation;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.WithValueArgument;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * Signs the logged-in person in at a service with the credentials the person entered in the dialog
 * "Sign in to service" of the connected applications.
 *
 * <p>
 * Expects its input to be the transient model of that dialog, a
 * <code>tl.service.signin:SignInEntry</code>, e.g. as the result of an enclosing
 * <code>&lt;store-form-state&gt;</code>: the service, the account for a service that takes several, a
 * shared account if the person uses one, and the token or the password. The service is asked with the
 * credentials before anything is stored. When the service refuses them or gives no answer, the chain
 * stops, so that the dialog stays open, and the field of the token or the password shows why. Only
 * without such a field, the reason is the error of the command.
 * </p>
 *
 * <p>
 * The credentials go nowhere but to the service: not into the result, an error or the log. After the
 * attempt, whatever its outcome, the action removes them from its input and from the form the input
 * was entered in, so refused ones are entered anew.
 * </p>
 *
 * <p>
 * This is the only way from the settings to a stored sign-in with credentials. No TL-Script function
 * stores one: a script runs as the person, also the script of an agent, which could then store the
 * credentials of an account of its choice for the person, so that the later calls of the person and
 * the data they send go to that account.
 * </p>
 *
 * @see ServiceSignInService#signInWithSecret(Person, String, SignInAccount, String)
 */
@Label("Sign in to a service with credentials")
public class ServiceSignInWithCredentialsAction implements ViewAction {

	/** The transient type holding what the person entered in the dialog. */
	public static final String ENTRY_TYPE = "tl.service.signin:SignInEntry";

	/** Attribute of the {@link #ENTRY_TYPE}: the name of the service as configured. */
	public static final String SERVICE_ATTR = "service";

	/**
	 * Attribute of the {@link #ENTRY_TYPE}: the account at the service, for a service that takes
	 * {@link PersonalService#multipleAccounts() several accounts}.
	 */
	public static final String ACCOUNT_ATTR = "account";

	/**
	 * Attribute of the {@link #ENTRY_TYPE}: the account to use instead of the one the person signs in
	 * with, for a service with {@link PersonalService#sharedAccounts() shared accounts}.
	 */
	public static final String SHARED_ACCOUNT_ATTR = "sharedAccount";

	/** Attribute of the {@link #ENTRY_TYPE}: the password of the account. */
	public static final String PASSWORD_ATTR = "password";

	/** Attribute of the {@link #ENTRY_TYPE}: the token the service issued to the person. */
	public static final String TOKEN_ATTR = "token";

	/**
	 * Configuration for {@link ServiceSignInWithCredentialsAction}.
	 */
	@TagName("service-sign-in-with-credentials")
	public interface Config extends PolymorphicConfiguration<ServiceSignInWithCredentialsAction>, WithValueArgument {

		@Override
		@ClassDefault(ServiceSignInWithCredentialsAction.class)
		Class<? extends ServiceSignInWithCredentialsAction> getImplementationClass();
	}

	/**
	 * Creates a new {@link ServiceSignInWithCredentialsAction} from configuration.
	 */
	@CalledByReflection
	public ServiceSignInWithCredentialsAction(InstantiationContext context, Config config) {
		// No configuration needed.
	}

	@Override
	public Object execute(ReactContext context, Object input) {
		if (input instanceof TLObject entry) {
			ResKey refusal = signInOnce(context, entry);
			if (refusal != null) {
				throw new TopLogicException(refusal);
			}
		}
		return input;
	}

	/**
	 * Shows a refusal at the field of the token or the password and {@link Continuation#abort() ends}
	 * the chain.
	 */
	@Override
	public void execute(ReactContext context, Object input, Continuation continuation) {
		if (input instanceof TLObject entry) {
			ResKey refusal = signInOnce(context, entry);
			if (refusal != null) {
				FormControl form = form(context, entry);
				if (form == null || !form.refuseInput(secretPart(entry), refusal)) {
					throw new TopLogicException(refusal);
				}
				continuation.abort();
				return;
			}
		}
		continuation.resume(input);
	}

	/**
	 * Tries to sign in with the given entry, and removes the credentials from it.
	 *
	 * @return Why the service did not accept the credentials, <code>null</code> if the person is
	 *         signed in.
	 */
	private static ResKey signInOnce(ReactContext context, TLObject entry) {
		try {
			return signIn(text(entry, SERVICE_ATTR), account(entry), text(entry, secretAttribute(entry)));
		} finally {
			forgetSecrets(context, entry);
		}
	}

	/**
	 * The text in the given attribute, <code>null</code> for none.
	 */
	static String text(TLObject entry, String attribute) {
		return entry.tValueByName(attribute) instanceof String text ? text : null;
	}

	/**
	 * The account the person entered.
	 */
	static SignInAccount account(TLObject entry) {
		return new SignInAccount(text(entry, ACCOUNT_ATTR), text(entry, SHARED_ACCOUNT_ATTR));
	}

	/**
	 * The attribute holding what the person enters for the chosen service.
	 */
	private static String secretAttribute(TLObject entry) {
		return ServiceSignInFunctions.takesPassword(text(entry, SERVICE_ATTR)) ? PASSWORD_ATTR : TOKEN_ATTR;
	}

	private static TLStructuredTypePart secretPart(TLObject entry) {
		return entry.tType().getPart(secretAttribute(entry));
	}

	private static ResKey signIn(String name, SignInAccount account, String secret) {
		Person person = TLContext.currentUser();
		if (person == null) {
			throw new TopLogicException(I18NConstants.ERROR_SIGN_IN_WITHOUT_PERSON);
		}
		boolean password = ServiceSignInFunctions.takesPassword(name);
		if (!password && !ServiceSignInFunctions.takesToken(name)) {
			throw new TopLogicException(I18NConstants.ERROR_NO_SECRET_SIGN_IN__SERVICE.fill(name));
		}
		ServiceSignInService signIns = ServiceSignInService.getInstance();
		return switch (signIns.signInWithSecret(person, name, account, secret)) {
			case ACCEPTED -> null;
			case REJECTED -> (password ? I18NConstants.ERROR_PASSWORD_REJECTED__SERVICE
				: I18NConstants.ERROR_TOKEN_REJECTED__SERVICE).fill(signIns.getLabel(name));
			case FAILED -> (password ? I18NConstants.ERROR_PASSWORD_NOT_CHECKED__SERVICE
				: I18NConstants.ERROR_TOKEN_NOT_CHECKED__SERVICE).fill(signIns.getLabel(name));
		};
	}

	/**
	 * Removes the token and the password from the given input, and from the form they were entered in.
	 *
	 * <p>
	 * The store of the form started a new edit session over the input before this action ran. Its
	 * fields show the values of that session's overlay, so they are removed there as well: else the
	 * fields would still show them, and storing the form again would not hand them over.
	 * </p>
	 */
	private static void forgetSecrets(ReactContext context, TLObject entry) {
		forgetSecretsIn(entry);
		FormControl form = form(context, entry);
		if (form != null) {
			forgetSecretsIn(form.getOverlay());
		}
	}

	private static void forgetSecretsIn(TLObject entry) {
		entry.tUpdateByName(TOKEN_ATTR, null);
		entry.tUpdateByName(PASSWORD_ATTR, null);
	}

	/**
	 * The form that edits the given entry, <code>null</code> if the action runs without one.
	 */
	private static FormControl form(ReactContext context, TLObject entry) {
		FormModel formModel = context instanceof ViewContext view ? view.getFormModel() : null;
		FormControl form = formModel == null ? null : formModel.getCommandForm();
		return form != null && form.getOverlay() != null && form.getOverlay().getEditedObject() == entry ? form : null;
	}

	/**
	 * Resets the form the credentials were entered in.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
