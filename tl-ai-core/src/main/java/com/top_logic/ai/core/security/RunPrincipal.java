/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.Objects;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;

/**
 * Who a run acts as, and under what circumstances.
 *
 * <p>
 * Everything the entry point knows at the moment the run's
 * {@link com.top_logic.ai.core.agent.SecurityContext} is built, which is before the run has an id
 * or an agent: those are settled afterwards, so a factory that needed them would be asked too early.
 * What a factory does get is the account, how the run was started, whether anybody approves a tool
 * call of the run, and - for the entry points that have one - which conversation the run belongs to
 * and which object it is about.
 * </p>
 *
 * @param account
 *        The authenticated account the run acts as. Never <code>null</code>: a run that cannot name
 *        its principal is refused where its context is built.
 * @param entryPoint
 *        How the run was started. Never <code>null</code>.
 * @param background
 *        Whether nobody approves a tool call of the run. Such a run is additionally bounded by the
 *        tool access policy's {@code <background-allowlist>}, or by its {@code credential} where it
 *        has one. It says nothing about questions:
 *        whether somebody answers them is {@link com.top_logic.ai.core.agent.ToolContext#attended()}.
 *        An A2A run is both: the calling agent answers its questions but approves no tool call.
 * @param conversationId
 *        The chat session the run belongs to, or <code>null</code> for a run that is a conversation
 *        of its own. Lets an application remember a decision for the conversation the user made it
 *        in.
 * @param subject
 *        The object the run is about, or <code>null</code> for none. An entry point states it; the
 *        factory is asked with the stated subject. The context that
 *        {@link RunSecurity#contextFor(RunPrincipal)} hands out names it only if the run may read it,
 *        because the model reads it in the environment block of the run.
 * @param credential
 *        The scope of the credential of the external client that started the run at the MCP or A2A
 *        endpoint, or <code>null</code> for a run the application started itself. For a background
 *        run it is the upper limit in place of the {@code <background-allowlist>}, see
 *        {@link ToolAuthorization}.
 * @see SecurityContextFactory
 */
public record RunPrincipal(Person account, RunEntryPoint entryPoint, boolean background,
		String conversationId, TLObject subject, CredentialScope credential) {

	/** */
	public RunPrincipal {
		Objects.requireNonNull(entryPoint, "The entry point of a run must be stated.");
	}

	/**
	 * A run the application started itself, without the credential of an external client.
	 *
	 * @param account
	 *        The account the run acts as.
	 * @param entryPoint
	 *        How the run was started.
	 * @param background
	 *        Whether nobody approves a tool call of the run.
	 * @param conversationId
	 *        The chat session the run belongs to, or <code>null</code>.
	 * @param subject
	 *        The object the run is about, or <code>null</code>.
	 */
	public RunPrincipal(Person account, RunEntryPoint entryPoint, boolean background, String conversationId,
			TLObject subject) {
		this(account, entryPoint, background, conversationId, subject, null);
	}

	/**
	 * The same run, without its subject.
	 */
	public RunPrincipal withoutSubject() {
		return new RunPrincipal(account, entryPoint, background, conversationId, null, credential);
	}

	/**
	 * A run that belongs to no conversation and is about no object.
	 *
	 * @param account
	 *        The account the run acts as.
	 * @param entryPoint
	 *        How the run was started.
	 * @param background
	 *        Whether nobody approves a tool call of the run.
	 */
	public RunPrincipal(Person account, RunEntryPoint entryPoint, boolean background) {
		this(account, entryPoint, background, null, null);
	}
}
