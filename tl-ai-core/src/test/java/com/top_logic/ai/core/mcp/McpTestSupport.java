/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;


import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;


import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.ApprovalResult;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.approval.UserInteractionStoreBinding;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.signin.SignInTestSupport;
import com.top_logic.util.TLContextManager;

/**
 * What the tests of the sign-ins at MCP servers share beside {@link SignInTestSupport}: the run of a
 * tool in a chat window that answers the sign-in card.
 */
final class McpTestSupport {

	private McpTestSupport() {
		// Static helpers only.
	}

	/** The <code>Authorization</code> header that carries the given token. */
	static String bearer(String token) {
		return CredentialProvider.BEARER + " " + token;
	}

	/**
	 * Runs the given tool as the given person in a run with the given store, while a window answers
	 * the sign-in card of the run.
	 */
	static ToolResult executeAnswering(Person person, UserInteractionStore store, Tool tool,
			ToolContext context, Consumer<UserInteractionRequest> answer) throws InterruptedException {
		List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());
		Thread window = new Thread(() -> {
			try {
				answer.accept(awaitCard(store));
			} catch (Throwable ex) {
				failures.add(ex);
			}
		}, "window");
		window.start();
		try {
			return execute(person, store, tool, context);
		} finally {
			window.join(TimeUnit.SECONDS.toMillis(10));
			if (!failures.isEmpty()) {
				throw new AssertionError("The window failed.", failures.get(0));
			}
		}
	}

	/** Runs the given tool as the given person in a run with the given store. */
	static ToolResult execute(Person person, UserInteractionStore store, Tool tool, ToolContext context) {
		return execute(person, store, tool, context, Map.of());
	}

	/** Runs the given tool with the given arguments as the given person in a run with the given store. */
	static ToolResult execute(Person person, UserInteractionStore store, Tool tool, ToolContext context,
			Map<String, Object> arguments) {
		try (UserInteractionStoreBinding.Binding binding = UserInteractionStoreBinding.bind(store)) {
			return TLContextManager.inPersonContext(person, () -> tool.execute(arguments, context));
		}
	}

	/** The sign-in card of the run, once it is there. */
	static UserInteractionRequest awaitCard(UserInteractionStore store) throws InterruptedException {
		return awaitRequest(store, request -> request.getSignIn() != null);
	}

	/** The question of an MCP server in the run, once it is there, other than the one with the given ID. */
	static UserInteractionRequest awaitElicitation(UserInteractionStore store, String before) {
		try {
			return awaitRequest(store,
				request -> request.getElicitation() != null && !request.getId().equals(before));
		} catch (InterruptedException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static UserInteractionRequest awaitRequest(UserInteractionStore store,
			Predicate<UserInteractionRequest> expected) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (true) {
			for (UserInteractionRequest request : store.getPendingRequests()) {
				if (expected.test(request)) {
					return request;
				}
			}
			if (System.nanoTime() > deadline) {
				throw new AssertionError("No card.");
			}
			Thread.sleep(10);
		}
	}

	/** The context of a run the person sees in a chat window. */
	static ToolContext chat(CancellationToken cancellation) {
		return chat(cancellation, TransactionScope.NOOP);
	}

	/** The context of a run the person sees in a chat window, in the given turn. */
	static ToolContext chat(CancellationToken cancellation, TransactionScope turn) {
		ApprovalCallback window = new ApprovalCallback() {
			@Override
			public ApprovalResult requestApproval(ApprovalRequest request) {
				return new ApprovalResult.Approved(null);
			}

			@Override
			public boolean hasChat() {
				return true;
			}
		};
		return new ToolContext(SecurityContext.UNRESTRICTED, window, turn, cancellation);
	}

}
