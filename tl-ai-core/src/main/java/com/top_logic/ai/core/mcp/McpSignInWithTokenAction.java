/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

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
 * Signs the logged-in person in at an MCP server that runs in the context of the person, with the
 * token the person entered in the dialog "Sign in to service" of the connected applications.
 *
 * <p>
 * Expects its input to be the transient model of that dialog, a <code>tl.ai.mcp:TokenEntry</code>,
 * e.g. as the result of an enclosing <code>&lt;store-form-state&gt;</code>: the server and the token.
 * The server is asked with the token before anything is stored. A token the server refuses, and a
 * server that gives no answer, are an error naming the service, so the chain stops and the dialog
 * stays open with the message.
 * </p>
 *
 * <p>
 * The token goes nowhere but to the server: not into the result, an error or the log. After the
 * attempt, whatever its outcome, the action removes the token from its input and from the form the
 * input was entered in, so a refused token is entered anew.
 * </p>
 *
 * <p>
 * This is the only way from the settings to a stored sign-in. No TL-Script function stores one: a
 * script runs as the person, also the script of an agent, which could then store a token of an
 * account of its choice for the person, so that the later calls of the person and the data they
 * send go to that account.
 * </p>
 *
 * @see McpServerRegistry#signInWithToken(Person, String, String)
 */
@Label("Sign in to an MCP server with a token")
public class McpSignInWithTokenAction implements ViewAction {

	/** The transient type holding what the person entered in the dialog. */
	public static final String TOKEN_ENTRY_TYPE = "tl.ai.mcp:TokenEntry";

	/** Attribute of the {@link #TOKEN_ENTRY_TYPE}: the name of the server as configured. */
	public static final String SERVER_ATTR = "server";

	/** Attribute of the {@link #TOKEN_ENTRY_TYPE}: the token the service issued to the person. */
	public static final String TOKEN_ATTR = "token";

	/**
	 * Configuration for {@link McpSignInWithTokenAction}.
	 */
	@TagName("mcp-sign-in-with-token")
	public interface Config extends PolymorphicConfiguration<McpSignInWithTokenAction>, WithValueArgument {

		@Override
		@ClassDefault(McpSignInWithTokenAction.class)
		Class<? extends McpSignInWithTokenAction> getImplementationClass();
	}

	/**
	 * Creates a new {@link McpSignInWithTokenAction} from configuration.
	 */
	@CalledByReflection
	public McpSignInWithTokenAction(InstantiationContext context, Config config) {
		// No configuration needed.
	}

	@Override
	public Object execute(ReactContext context, Object input) {
		if (!(input instanceof TLObject entry)) {
			return input;
		}
		try {
			signIn(entry.tValueByName(SERVER_ATTR), entry.tValueByName(TOKEN_ATTR));
		} finally {
			forgetToken(context, entry);
		}
		return input;
	}

	private static void signIn(Object server, Object token) {
		Person person = TLContext.currentUser();
		if (person == null) {
			throw new TopLogicException(I18NConstants.ERROR_SIGN_IN_WITHOUT_PERSON);
		}
		McpServerRegistry registry =
			McpServerRegistry.Module.INSTANCE.isActive() ? McpServerRegistry.getInstance() : null;
		String name = server instanceof String text ? text : null;
		if (registry == null || name == null || !registry.takesToken(name)) {
			throw new TopLogicException(I18NConstants.ERROR_NO_TOKEN_SIGN_IN__SERVER.fill(name));
		}
		switch (registry.signInWithToken(person, name, token instanceof String text ? text : null)) {
			case ACCEPTED:
				return;
			case REJECTED:
				throw new TopLogicException(I18NConstants.ERROR_TOKEN_REJECTED__SERVICE.fill(registry.getLabel(name)));
			case FAILED:
				throw new TopLogicException(I18NConstants.ERROR_TOKEN_NOT_CHECKED__SERVICE.fill(registry.getLabel(name)));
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
