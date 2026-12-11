/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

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
 * Starts the sign-in of the logged-in person with OAuth at an MCP server that runs in the context
 * of the person, from the dialog "Sign in to service" of the connected applications.
 *
 * <p>
 * Expects its input to be the transient model of that dialog, a <code>tl.ai.mcp:TokenEntry</code>,
 * e.g. as the result of an enclosing <code>&lt;store-form-state&gt;</code>: the server. Opens the
 * page of the service in a window of its own, at which the person signs in and agrees. The service
 * then sends the browser back to the {@link McpSignInServlet}, which stores the sign-in. Nothing is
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
 * @see McpServerRegistry#startOAuthSignIn(Person, String, java.util.function.Consumer)
 * @see ReactControl#isClientDispatchRunning()
 */
@Label("Sign in to an MCP server with OAuth")
public class McpSignInWithOAuthAction implements ViewAction {

	/**
	 * Configuration for {@link McpSignInWithOAuthAction}.
	 */
	@TagName("mcp-sign-in-with-oauth")
	public interface Config extends PolymorphicConfiguration<McpSignInWithOAuthAction>, WithValueArgument {

		@Override
		@ClassDefault(McpSignInWithOAuthAction.class)
		Class<? extends McpSignInWithOAuthAction> getImplementationClass();
	}

	/**
	 * Creates a new {@link McpSignInWithOAuthAction} from configuration.
	 */
	@CalledByReflection
	public McpSignInWithOAuthAction(InstantiationContext context, Config config) {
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
		McpServerRegistry registry =
			McpServerRegistry.Module.INSTANCE.isActive() ? McpServerRegistry.getInstance() : null;
		String server = entry.tValueByName(McpSignInWithTokenAction.SERVER_ATTR) instanceof String text ? text : null;
		if (registry == null || server == null || !registry.takesOAuth(server)) {
			throw new TopLogicException(I18NConstants.ERROR_NO_OAUTH_SIGN_IN__SERVER.fill(server));
		}
		SSEUpdateQueue queue = context.getSSEQueue();
		if (queue == null) {
			throw new TopLogicException(I18NConstants.ERROR_OAUTH_NEEDS_BROWSER__SERVICE.fill(registry.getLabel(server)));
		}
		URI page;
		try {
			page = registry.startOAuthSignIn(person, server, null);
		} catch (I18NRuntimeException ex) {
			throw new TopLogicException(
				I18NConstants.ERROR_OAUTH_START_FAILED__SERVICE_REASON.fill(registry.getLabel(server), ex.getErrorKey()), ex);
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
