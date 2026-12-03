/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.authentication;

import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.security.CredentialScope;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.util.TLContextManager;

/**
 * The account an MCP request was authenticated as, for the code that serves the request.
 *
 * <p>
 * {@link McpAuthenticationFilter} resolves the account and binds it here for the duration of the
 * request; the resource, completion and tool handlers ask for it through
 * {@link #inCallerContext(ComputationEx2)} and act as it, a resource that reads objects through
 * {@link #inRequestContext(Function)}. The MCP SDK is configured with
 * {@code immediateExecution(true)}, which keeps every handler on the servlet request thread (the
 * transport {@code .block()}s that thread while the handler runs), so a thread-bound principal is
 * the whole mechanism - no context propagation is needed.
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
	 * The account of the request being served on this thread, or <code>null</code> outside a
	 * request.
	 *
	 * <p>
	 * Holds the {@link Person} rather than its login name because the binding and every read of it
	 * happen on one thread within one request, so the wrapper cannot go stale in between. A design
	 * that carried the principal across a thread boundary would have to carry the name and re-resolve
	 * it.
	 * </p>
	 */
	private static final ThreadLocal<Binding> CALLER = new ThreadLocal<>();

	/**
	 * The account of a request and the tool groups its credential grants.
	 *
	 * @param account
	 *        The authenticated account.
	 * @param toolGroups
	 *        The tool groups the credential grants, or <code>null</code> for a credential that names
	 *        none.
	 */
	private record Binding(Person account, Set<String> toolGroups) {
		// Pure value.
	}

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
		Objects.requireNonNull(caller, "The MCP endpoint has no context without an account.");

		Binding before = CALLER.get();
		CALLER.set(new Binding(caller, toolGroups == null ? null : Set.copyOf(toolGroups)));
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
	 * The account the request being served on this thread was authenticated as.
	 *
	 * @return The caller, or <code>null</code> if this thread is not serving an authenticated MCP
	 *         request.
	 */
	public static Person caller() {
		Binding binding = CALLER.get();
		return binding == null ? null : binding.account();
	}

	/**
	 * The tool groups the credential of the request being served on this thread grants.
	 *
	 * @return The groups, or <code>null</code> if the credential names none or no request is
	 *         served.
	 */
	public static Set<String> toolGroups() {
		Binding binding = CALLER.get();
		return binding == null ? null : binding.toolGroups();
	}

	/**
	 * The scope of the credential of the request being served on this thread: the tool groups a
	 * personal access token or an OAuth grant names, or {@link CredentialScope#UNRESTRICTED} - the
	 * roles of the account - for a credential that names none.
	 */
	public static CredentialScope credential() {
		return CredentialScope.of(toolGroups());
	}

	/**
	 * The account this request acts as, or a failure saying that there is none.
	 *
	 * @throws IllegalStateException
	 *         If no account is bound to the calling thread. There is no fallback: a read that cannot
	 *         name the account it serves would have to apply everybody's rights or nobody's, and both
	 *         answers are wrong.
	 */
	public static Person requireCaller() {
		Person caller = caller();
		if (caller == null) {
			throw new IllegalStateException("What this MCP request may see is decided against the"
				+ " account it was authenticated as, and no account is bound to this thread. The"
				+ " request must pass McpAuthenticationFilter, and the MCP server must be built with"
				+ " immediateExecution(true) so that the handler runs on the request thread.");
		}
		return caller;
	}

	/**
	 * Runs a resource handler with the security context of this request, as a tool call of the
	 * request runs.
	 *
	 * <p>
	 * Builds the security context once: the context that the tools of the endpoint get for this
	 * request ({@link ToolContext#forBackgroundRun(Person, CredentialScope)}). The handler runs in the
	 * {@link #inCallerContext(ComputationEx2) TLContext of the account}, with this context bound by
	 * {@link RunSecurityBinding}, as {@code ToolExecutions} binds it for a tool call. So TL-Script that
	 * the handler evaluates, for example an agent representation, a derived attribute or the script
	 * of a resource template, reads as in a tool call of the request: {@code agentRef} and
	 * {@code aiIndexSearch} read with the model access of the request, and a run that the script starts
	 * with {@code aiCallTool} has the limits of the request, the tool groups of its credential
	 * included.
	 * </p>
	 *
	 * <p>
	 * The handler gets the read filter of the same context. Establishing the account's
	 * {@code TLContext} is <b>not</b> enough on its own: a {@code KnowledgeBase} read is not
	 * access-right filtered by the engine, so a handler that did not filter would still return every
	 * object it was asked for. The filter is the same one the model tools use. So the
	 * {@link com.top_logic.ai.core.security.SecurityContextFactory} of the application decides for a
	 * resource as for a tool, also where it makes the access of a run narrower than the rights of the
	 * account.
	 * </p>
	 *
	 * @param handler
	 *        The handler, which gets the read filter of this request.
	 * @return The result of the handler.
	 * @throws IllegalStateException
	 *         If no account is bound - see {@link #requireCaller()}.
	 * @throws RuntimeException
	 *         If the factory refuses the request, see
	 *         {@link com.top_logic.ai.core.security.RunSecurity#contextFor(com.top_logic.ai.core.security.RunPrincipal)}.
	 *         The context is built before the handler runs, so that a refusal answers the same for
	 *         every request: a handler that looked up an object first could tell by its answer
	 *         whether the object exists.
	 */
	public static <T> T inRequestContext(Function<ReadFilter, T> handler) {
		return inCallerContext(() -> {
			SecurityContext request = ToolContext.forBackgroundRun(requireCaller(), credential()).security();
			try (RunSecurityBinding.Binding run = RunSecurityBinding.bind(request)) {
				return handler.apply(ReadFilter.forSecurity(request.modelSecurity()));
			}
		});
	}

	/**
	 * Runs {@code job} in the {@code TLContext} of the account this request acts as.
	 *
	 * <p>
	 * Every MCP handler that touches the {@code KnowledgeBase} runs in this context, never in a
	 * {@link ThreadContext#inSystemContext(Class, ComputationEx2) system context}: a system context
	 * bypasses every access check, so every read would act as nobody, with model access rights not
	 * applying by construction.
	 * </p>
	 *
	 * <p>
	 * Establishing the context is idempotent - the filter opened the same account's context for the
	 * whole request, and {@link TLContextManager#inPersonContext} puts the same account on that
	 * interaction's sub-session for the job, with the security checks on, and restores it
	 * afterwards. The call is kept anyway so that the handler works standalone and so that the
	 * context it needs is visible at the point that needs it.
	 * </p>
	 *
	 * @param job
	 *        The computation to run as the request's account.
	 * @throws IllegalStateException
	 *         If no account is bound - see {@link #requireCaller()}.
	 */
	public static <T, E1 extends Throwable, E2 extends Throwable> T inCallerContext(
			ComputationEx2<T, E1, E2> job) throws E1, E2 {
		return TLContextManager.inPersonContext(requireCaller(), job);
	}
}
