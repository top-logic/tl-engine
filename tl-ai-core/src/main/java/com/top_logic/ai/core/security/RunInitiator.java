/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.Objects;

import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.TLContext;

/**
 * Who or what started an agent run: a person, or the source of a run that no person started.
 *
 * <p>
 * The engine's entry points build the {@link #storedForm() stored form} with it, which
 * {@link RunPrincipal#initiator()} carries. Not for applications: they read the string.
 * </p>
 *
 * <p>
 * Not the account of the run. A scheduled task acts as the agent account of its agent, but the
 * task started the run, and the activity monitor names it as "Started by". The entry point states
 * the value once, when it builds the {@link RunPrincipal}; the run records it on its
 * {@code tl.ai.execution:AgentExecution#initiator}, and a delegated run or a subagent has the value of
 * the run that started it.
 * </p>
 *
 * <p>
 * The stored form is {@link #storedForm()}: the {@link Kind#token() token} of the kind, and for a
 * kind with a name a colon and the name, for example {@code person:anna} or
 * {@code task:DailyEventBriefing}.
 * </p>
 *
 * @param kind
 *        What started the run. Never <code>null</code>.
 * @param name
 *        The name of the person or the source, or <code>null</code> for a kind that has none.
 */
@FrameworkInternal
public record RunInitiator(Kind kind, String name) {

	/** A run that an MCP request started, for example through a script tool. */
	public static final RunInitiator MCP = new RunInitiator(Kind.MCP, null);

	/** A run that another agent started over the A2A endpoint. */
	public static final RunInitiator A2A = new RunInitiator(Kind.A2A, null);

	/** A run that a script started where no person calls, for example a scheduled script task. */
	public static final RunInitiator SCRIPT = new RunInitiator(Kind.SCRIPT, null);

	/**
	 * What can start a run.
	 */
	public enum Kind {

		/** A person, for example by a message in the chat. The name is the login name. */
		PERSON("person"),

		/** A scheduled task. The name is the name of the task. */
		@Label("Scheduled task")
		TASK("task"),

		/** A request over the MCP endpoint. */
		@Label("MCP")
		MCP("mcp"),

		/** A request of another agent over the A2A endpoint. */
		@Label("A2A")
		A2A("a2a"),

		/** A script that no person called. */
		SCRIPT("script");

		private final String _token;

		Kind(String token) {
			_token = token;
		}

		/** The kind in the stored form of a {@link RunInitiator}. */
		public String token() {
			return _token;
		}
	}

	/** Checks the kind. */
	public RunInitiator {
		Objects.requireNonNull(kind, "The kind of a run initiator must be stated.");
	}

	/**
	 * A run that the given person started.
	 *
	 * @param person
	 *        The person. Never <code>null</code>.
	 */
	public static RunInitiator person(Person person) {
		return new RunInitiator(Kind.PERSON, person.getName());
	}

	/**
	 * A run that the scheduled task of the given name started.
	 *
	 * @param taskName
	 *        The name of the task. Never <code>null</code>.
	 */
	public static RunInitiator task(String taskName) {
		return new RunInitiator(Kind.TASK, Objects.requireNonNull(taskName));
	}

	/**
	 * A run that a script started for the given calling account.
	 *
	 * <p>
	 * The person who calls the script, else the script itself: in a system context nobody calls,
	 * and an agent account is no person.
	 * </p>
	 *
	 * @param caller
	 *        The account that executes the script, or <code>null</code> for none.
	 */
	public static RunInitiator scriptOf(Person caller) {
		return caller == null || caller.isAgentAccount() ? SCRIPT : person(caller);
	}

	/**
	 * The stored form of who or what starts a run that code on the calling thread starts.
	 *
	 * @see #ofCaller(SecurityContext, Person)
	 */
	public static String ofCallingThread() {
		return ofCaller(RunSecurityBinding.current(), TLContext.currentUser());
	}

	/**
	 * The stored form of who or what starts a run that the given caller starts.
	 *
	 * <p>
	 * A run that the script of another run starts has the initiator of that run, as a nested run
	 * has it. Otherwise the calling person, or the script where no person calls, for example in a
	 * system context. Never the account that the new run acts as: a job that runs as a person did
	 * not make that person start anything.
	 * </p>
	 *
	 * @param outer
	 *        The security context of the run whose script calls, or <code>null</code> for none.
	 * @param caller
	 *        The calling account, <code>null</code> in a system context.
	 */
	public static String ofCaller(SecurityContext outer, Person caller) {
		RunPrincipal run = outer == null ? null : outer.principal();
		return run != null ? run.initiator() : scriptOf(caller).storedForm();
	}

	/**
	 * The stored form: the token of the kind, and a colon and the name for a kind with a name.
	 *
	 * @see #parse(String)
	 */
	public String storedForm() {
		return name == null ? kind.token() : kind.token() + ':' + name;
	}

	/**
	 * The initiator of the given {@link #storedForm() stored form}.
	 *
	 * @param storedForm
	 *        The stored form, or <code>null</code>.
	 * @return The initiator, or <code>null</code> for <code>null</code> and for a value whose kind is
	 *         none of {@link Kind}.
	 */
	public static RunInitiator parse(String storedForm) {
		if (storedForm == null) {
			return null;
		}
		int separator = storedForm.indexOf(':');
		String token = separator < 0 ? storedForm : storedForm.substring(0, separator);
		String name = separator < 0 ? null : storedForm.substring(separator + 1);
		for (Kind kind : Kind.values()) {
			if (kind.token().equals(token)) {
				return new RunInitiator(kind, name);
			}
		}
		return null;
	}
}
