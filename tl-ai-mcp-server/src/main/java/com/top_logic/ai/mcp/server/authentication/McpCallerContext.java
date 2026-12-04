/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.authentication;

import java.util.Set;

import com.top_logic.ai.mcp.server.McpStatelessServerAdapter;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * The {@link McpCaller} of the MCP request served on the calling thread.
 *
 * <p>
 * {@link McpAuthenticationFilter} resolves the account and binds it here for the duration of the
 * request. The adapter of the session-based protocol reads it from here and hands it to the
 * handler it dispatches to: that MCP server is configured with {@code immediateExecution(true)},
 * which keeps every handler on the servlet request thread (the transport {@code .block()}s that
 * thread while the handler runs), so a thread-bound principal is the whole mechanism there - no
 * context propagation is needed.
 * </p>
 *
 * <p>
 * The adapter of the stateless protocol revision does not read the thread: the context extractor of
 * its transport copies the caller from here into the transport context of the request while it runs
 * on the request thread, and its handlers read it from there, see
 * {@link McpStatelessServerAdapter#transportContext(jakarta.servlet.http.HttpServletRequest)}.
 * </p>
 *
 * <h2>Why this exists rather than {@code TLContext.currentUser()}</h2>
 *
 * <p>
 * The filter also opens the {@code TLContext}, so the ambient user is in fact correct inside a
 * handler. Reading it would nevertheless be wrong here: a handler that trusted the ambient context
 * would serve whatever context it happened to find - a system context, which bypasses every access
 * check, as well as the context of an account nobody authenticated for this request. This class makes
 * the demand explicit and unsatisfiable by accident: no bound caller, no read.
 * </p>
 *
 * @see McpAuthenticationFilter
 */
public final class McpCallerContext {

	/**
	 * The caller of the request being served on this thread, or <code>null</code> outside a
	 * request.
	 *
	 * <p>
	 * Holds the {@link Person} rather than its login name because the binding and every read of it
	 * happen on one thread within one request, so the wrapper cannot go stale in between. A design
	 * that carried the principal across a thread boundary would have to carry the name and re-resolve
	 * it.
	 * </p>
	 */
	private static final ThreadLocal<McpCaller> CALLER = new ThreadLocal<>();

	private McpCallerContext() {
		// Static utility.
	}

	/**
	 * Binds {@code caller} to the calling thread and runs {@code job} with it bound.
	 *
	 * <p>
	 * Restores the previous binding afterwards, so a nested call cannot leak an identity onto a
	 * pooled thread.
	 * </p>
	 *
	 * <p>
	 * The caller's credential names no tool groups - an API key, an external bearer token -, so the
	 * request acts with what the roles of the account grant.
	 * </p>
	 *
	 * @param caller
	 *        The authenticated account. Never <code>null</code>: an unauthenticated request is
	 *        refused before it reaches here.
	 * @param job
	 *        What to run.
	 */
	public static <T, E1 extends Throwable, E2 extends Throwable> T withCaller(Person caller,
			ComputationEx2<T, E1, E2> job) throws E1, E2 {
		return withCaller(caller, null, job);
	}

	/**
	 * Binds {@code caller} and the tool groups of its credential to the calling thread and runs
	 * {@code job} with them bound.
	 *
	 * @param caller
	 *        The authenticated account. Never <code>null</code>.
	 * @param toolGroups
	 *        The tool groups the credential grants, the limit of every tool the request lists and
	 *        calls; <code>null</code> for a credential that names none.
	 * @param job
	 *        What to run.
	 * @see #withCaller(Person, ComputationEx2)
	 */
	public static <T, E1 extends Throwable, E2 extends Throwable> T withCaller(Person caller,
			Set<String> toolGroups, ComputationEx2<T, E1, E2> job) throws E1, E2 {
		McpCaller before = CALLER.get();
		CALLER.set(new McpCaller(caller, toolGroups));
		try {
			return job.run();
		} finally {
			if (before == null) {
				CALLER.remove();
			} else {
				CALLER.set(before);
			}
		}
	}

	/**
	 * The caller of the request being served on this thread.
	 *
	 * @return The caller, or <code>null</code> if this thread is not serving an authenticated MCP
	 *         request.
	 */
	public static McpCaller current() {
		return CALLER.get();
	}

	/**
	 * The account the request being served on this thread was authenticated as.
	 *
	 * @return The account, or <code>null</code> if this thread is not serving an authenticated MCP
	 *         request.
	 */
	public static Person caller() {
		McpCaller caller = CALLER.get();
		return caller == null ? null : caller.account();
	}

}
