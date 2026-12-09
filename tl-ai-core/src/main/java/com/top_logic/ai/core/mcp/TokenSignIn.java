/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;

/**
 * Sign-in with a token that the service issued to the person, e.g. a personal access token.
 *
 * <p>
 * The person enters the token once. Each request to the server carries it as bearer token.
 * </p>
 *
 * <pre>
 * &lt;transport class="com.top_logic.ai.core.mcp.HttpMcpTransport" url="https://git.example.com/mcp"&gt;
 *   &lt;sign-in class="com.top_logic.ai.core.mcp.TokenSignIn"&gt;
 *     &lt;hint&gt;
 *       &lt;en&gt;Create a token in your settings of the service.&lt;/en&gt;
 *     &lt;/hint&gt;
 *   &lt;/sign-in&gt;
 * &lt;/transport&gt;
 * </pre>
 */
@InApp
@Label("Sign-in with token")
public class TokenSignIn extends SignIn<TokenSignIn.Config<?>> {

	/**
	 * Configuration options for {@link TokenSignIn}.
	 */
	@DisplayOrder({ Config.LABEL, Config.DESCRIPTION, Config.HINT })
	public interface Config<I extends TokenSignIn> extends SignIn.Config<I>, TokenHintConfig {
		// No further options.
	}

	/**
	 * Creates a {@link TokenSignIn} from configuration.
	 */
	@CalledByReflection
	public TokenSignIn(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public McpSignInMethod getMethod() {
		return McpSignInMethod.TOKEN;
	}

}
