/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import java.net.URI;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.WithValueArgument;
import com.top_logic.model.TLObject;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * Starts the sign-in of the logged-in person with OAuth at a service, from the dialog "Sign in to service" of the connected applications.
 *
 * <p>
 * Expects its input to be the transient model of that dialog, a
 * <code>tl.service.signin:SignInEntry</code>, e.g. as the result of an enclosing
 * <code>&lt;store-form-state&gt;</code>: the service, and the account for a service that takes
 * several. Opens the page of the service in a window of its own, at which the person signs in and agrees. The service
 * then sends the browser back to the {@link ServiceSignInServlet}, which stores the sign-in. Nothing is
 * stored before.
 * </p>
 *
 * <p>
 * The address of the page holds the state of the login, which goes only to the browser of the
 * person: into no result, no error and no log line. The action runs only on a click that the
 * browser of the person sent. A script or an agent that operates the page cannot start a sign-in:
 * with a single sign-on at the service, it could complete without the person noticing.
 * </p>
 *
 * @see ServiceSignInService#startOAuthSignIn(Person, String, String, java.util.function.Consumer)
 * @see ReactControl#isClientDispatchRunning()
 */
@Label("Sign in to a service with OAuth")
public class ServiceSignInWithOAuthAction implements ViewAction {

	/**
	 * Configuration for {@link ServiceSignInWithOAuthAction}.
	 */
	@TagName("service-sign-in-with-oauth")
	public interface Config extends PolymorphicConfiguration<ServiceSignInWithOAuthAction>, WithValueArgument {

		@Override
		@ClassDefault(ServiceSignInWithOAuthAction.class)
		Class<? extends ServiceSignInWithOAuthAction> getImplementationClass();
	}

	/**
	 * Creates a new {@link ServiceSignInWithOAuthAction} from configuration.
	 */
	@CalledByReflection
	public ServiceSignInWithOAuthAction(InstantiationContext context, Config config) {
		// No configuration needed.
	}

	@Override
	public Object execute(ReactContext context, Object input) {
		if (!ReactControl.isClientDispatchRunning()) {
			throw new TopLogicException(I18NConstants.ERROR_SIGN_IN_ONLY_IN_BROWSER);
		}
		if (!(input instanceof TLObject entry)) {
			return input;
		}
		Person person = TLContext.currentUser();
		if (person == null) {
			throw new TopLogicException(I18NConstants.ERROR_SIGN_IN_WITHOUT_PERSON);
		}
		String name = ServiceSignInWithCredentialsAction.text(entry, ServiceSignInWithCredentialsAction.SERVICE_ATTR);
		String account = ServiceSignInWithCredentialsAction.text(entry, ServiceSignInWithCredentialsAction.ACCOUNT_ATTR);
		ServiceSignInService signIns = ServiceSignInFunctions.signIns();
		if (signIns == null || name == null
			|| ServiceSignInService.getSignInMethod(signIns.getService(name)) != SignInMethod.OAUTH) {
			throw new TopLogicException(I18NConstants.ERROR_NO_OAUTH_SIGN_IN__SERVICE.fill(name));
		}
		SSEUpdateQueue queue = context.getSSEQueue();
		if (queue == null) {
			throw new TopLogicException(I18NConstants.ERROR_OAUTH_NEEDS_BROWSER__SERVICE.fill(signIns.getLabel(name)));
		}
		URI page;
		try {
			page = signIns.startOAuthSignIn(person, name, account, null);
		} catch (TopLogicException ex) {
			// About what the person entered.
			throw ex;
		} catch (I18NRuntimeException ex) {
			throw new TopLogicException(
				I18NConstants.ERROR_OAUTH_START_FAILED__SERVICE_REASON.fill(signIns.getLabel(name), ex.getErrorKey()), ex);
		}
		queue.openUrl(page.toString(), true);
		return input;
	}

	/**
	 * Opens a window in the client.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
