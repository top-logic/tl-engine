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
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.WithValueArgument;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.model.TLObject;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * Signs the logged-in person in at a service with the credentials the person entered in the dialog
 * "Sign in to service" of the connected applications.
 *
 * <p>
 * Expects its input to be the transient model of that dialog, a
 * <code>tl.service.signin:SignInEntry</code>, e.g. as the result of an enclosing
 * <code>&lt;store-form-state&gt;</code>: the service, the account for a service that takes several,
 * and the token. The service is asked with the credentials before anything is stored. Credentials the
 * service refuses, and a service that gives no answer, are an error naming the service, so the chain
 * stops and the dialog stays open with the message.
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
 * @see ServiceSignInService#signInWithToken(Person, String, String, String)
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
		if (!(input instanceof TLObject entry)) {
			return input;
		}
		try {
			signIn(text(entry, SERVICE_ATTR), text(entry, ACCOUNT_ATTR), text(entry, TOKEN_ATTR));
		} finally {
			forgetToken(context, entry);
		}
		return input;
	}

	/**
	 * The text in the given attribute, <code>null</code> for none.
	 */
	static String text(TLObject entry, String attribute) {
		return entry.tValueByName(attribute) instanceof String text ? text : null;
	}

	private static void signIn(String name, String account, String token) {
		Person person = TLContext.currentUser();
		if (person == null) {
			throw new TopLogicException(I18NConstants.ERROR_SIGN_IN_WITHOUT_PERSON);
		}
		if (!ServiceSignInFunctions.takesToken(name)) {
			throw new TopLogicException(I18NConstants.ERROR_NO_TOKEN_SIGN_IN__SERVICE.fill(name));
		}
		ServiceSignInService signIns = ServiceSignInService.getInstance();
		switch (signIns.signInWithToken(person, name, account, token)) {
			case ACCEPTED:
				return;
			case REJECTED:
				throw new TopLogicException(I18NConstants.ERROR_TOKEN_REJECTED__SERVICE.fill(signIns.getLabel(name)));
			case FAILED:
				throw new TopLogicException(I18NConstants.ERROR_TOKEN_NOT_CHECKED__SERVICE.fill(signIns.getLabel(name)));
		}
	}

	/**
	 * Removes the token from the given input, and from the form it was entered in.
	 *
	 * <p>
	 * The store of the form started a new edit session over the input before this action ran. Its
	 * token field shows the value of that session's overlay, so the token is removed there as
	 * well: else the field would still show it, and storing the form again would not hand it over.
	 * </p>
	 */
	private static void forgetToken(ReactContext context, TLObject entry) {
		entry.tUpdateByName(TOKEN_ATTR, null);
		FormModel formModel = context instanceof ViewContext view ? view.getFormModel() : null;
		FormControl form = formModel == null ? null : formModel.getCommandForm();
		if (form != null && form.getOverlay() != null && form.getOverlay().getEditedObject() == entry) {
			form.getOverlay().tUpdateByName(TOKEN_ATTR, null);
		}
	}

	/**
	 * Resets the form the token was entered in.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
