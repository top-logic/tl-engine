/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.authentication;

import java.util.Objects;
import java.util.Set;

import com.top_logic.ai.core.security.CredentialScope;
import com.top_logic.ai.core.security.ModelAccessRightsSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.TLContextManager;

/**
 * The account an MCP request was authenticated as, and the tool groups its credential grants.
 *
 * <p>
 * Every handler of what the endpoint publishes receives the caller of its request as an argument
 * and acts as it: it reads in its {@link #inContext(ComputationEx2) context}, filters what it
 * discloses through its {@link #readFilter() read filter}, and bounds a tool call by its
 * {@link #credential() credential}. The protocol adapter that dispatches the request names the
 * caller; a handler never takes it from the ambient {@code TLContext}, which may be a system
 * context or the context of an account nobody authenticated for this request.
 * </p>
 *
 * @param account
 *        The authenticated account, never <code>null</code>.
 * @param toolGroups
 *        The tool groups the credential grants, or <code>null</code> for a credential that names
 *        none - an API key, an external bearer token -, which acts with what the roles of the
 *        account grant.
 *
 * @see McpCallerContext
 */
public record McpCaller(Person account, Set<String> toolGroups) {

	/**
	 * Creates a {@link McpCaller}.
	 */
	public McpCaller {
		Objects.requireNonNull(account, "The MCP endpoint has no context without an account.");
		toolGroups = toolGroups == null ? null : Set.copyOf(toolGroups);
	}

	/**
	 * A caller whose credential names no tool groups.
	 *
	 * @param account
	 *        The authenticated account.
	 */
	public static McpCaller of(Person account) {
		return new McpCaller(account, null);
	}

	/**
	 * The given caller, or a failure saying that a request has none.
	 *
	 * <p>
	 * There is no fallback: a read that cannot name the account it serves would have to apply
	 * everybody's rights or nobody's, and both answers are wrong.
	 * </p>
	 *
	 * @param caller
	 *        The caller a protocol adapter found for a request, <code>null</code> if it found none.
	 * @return The given caller.
	 * @throws IllegalStateException
	 *         If the caller is <code>null</code>.
	 */
	public static McpCaller require(McpCaller caller) {
		if (caller == null) {
			throw new IllegalStateException("What this MCP request may see is decided against the"
				+ " account it was authenticated as, and no account was found for this request. The"
				+ " request must pass McpAuthenticationFilter, and the protocol adapter must pass the"
				+ " account the filter authenticated to the handler.");
		}
		return caller;
	}

	/**
	 * The scope of the credential: the tool groups a personal access token or an OAuth grant
	 * names, or {@link CredentialScope#UNRESTRICTED} - the roles of the account - for a credential
	 * that names none.
	 */
	public CredentialScope credential() {
		return CredentialScope.of(toolGroups);
	}

	/**
	 * What the account may see of the model.
	 *
	 * <p>
	 * The one place a {@code TLObject} becomes something an MCP client gets to see. Establishing the
	 * account's {@code TLContext} is <b>not</b> enough on its own: a {@code KnowledgeBase} read is not
	 * access-right filtered by the engine, so a resource handler that only swapped the context would
	 * still return every object it was asked for. The filtering is this object's job, and it is the
	 * same one the model tools use.
	 * </p>
	 *
	 * @return A filter bound to the account, never <code>null</code>.
	 */
	public ReadFilter readFilter() {
		return ReadFilter.forSecurity(new ModelAccessRightsSecurity(account));
	}

	/**
	 * Runs {@code job} in the {@code TLContext} of the account.
	 *
	 * <p>
	 * Every MCP handler that touches the {@code KnowledgeBase} runs in this context, never in a
	 * {@link ThreadContext#inSystemContext(Class, ComputationEx2) system context}: a system context
	 * bypasses every access check, so every read would act as nobody, with model access rights not
	 * applying by construction.
	 * </p>
	 *
	 * <p>
	 * {@link TLContextManager#inPersonContext} puts the account on the interaction's sub-session for
	 * the job, with the security checks on, and restores it afterwards. On a request that
	 * {@link McpAuthenticationFilter} let through, the filter opened the same account's context for
	 * the whole request already, so this is idempotent there; it is kept so that a handler works
	 * standalone and the context it needs is visible at the point that needs it.
	 * </p>
	 *
	 * @param job
	 *        The computation to run as the account.
	 */
	public <T, E1 extends Throwable, E2 extends Throwable> T inContext(ComputationEx2<T, E1, E2> job)
			throws E1, E2 {
		return TLContextManager.inPersonContext(account, job);
	}

}
