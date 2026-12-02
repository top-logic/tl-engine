/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.util.TLContext;

/**
 * Thread-local binding of the {@link SecurityContext} of the run that executes code on the current
 * thread.
 *
 * <p>
 * A run executes TL-Script that it did not write itself: the script of a tool, the facts of its
 * agent, the commit message of a script tool. The script can start a nested run with
 * {@code aiCallTool}, {@code aiAgentChat} or {@code aiChat}. These functions get no context from
 * their caller and build one with {@link ToolContext#forCurrentUser()}. This binding gives them the
 * context of the run that executes the script, so that the nested run has every limit of that run:
 * the {@code <background-allowlist>} of a background run the application starts itself, the tool
 * groups of the credential of an MCP or A2A client, and each narrowing that the entry point of the run
 * added. A nested run is therefore never wider than the run that executes it.
 * </p>
 *
 * <p>
 * The same script can read the model without a tool, for example with {@code aiIndexSearch}. Such a
 * read uses {@link #modelSecurity()}: the model access of the run, not all rights of the account.
 * </p>
 *
 * <p>
 * The engine binds it for the whole run: {@code AgentFactory} while it builds and runs an agent, the
 * subagent worker for its detached run, the tool dispatch for each tool call
 * ({@link com.top_logic.ai.core.tools.ToolExecutions}, also for an MCP request), the scheduler's
 * {@code AgentTask} while it computes its prompt and its subject, and an MCP resource while it
 * computes its content.
 * Outside a run nothing is bound, so a script of a person or of the script console runs as before.
 * As a {@link ThreadLocalBinding}, the value goes with the other bindings of the run onto the threads
 * that the run starts, for example the worker threads of a parallel tool batch.
 * </p>
 *
 * @see RunCancellationBinding
 */
@FrameworkInternal
public final class RunSecurityBinding {

	private static final ThreadLocalBinding<SecurityContext> SECURITY = new ThreadLocalBinding<>();

	private RunSecurityBinding() {
		// Static utility.
	}

	/**
	 * Binds the security context of the run that executes code on the current thread.
	 *
	 * @param security
	 *        The security context of the run, or <code>null</code> for a call that names no run. Such
	 *        a call changes nothing: a tool call that names no run inside a background run must not
	 *        end the ceiling of that run.
	 * @return The handle whose {@link Binding#close() close()} restores the previously bound value,
	 *         or its absence.
	 */
	public static Binding bind(SecurityContext security) {
		return security == null ? Binding.NONE : new Binding(SECURITY.bind(security));
	}

	/**
	 * The security context of the run that executes code on the current thread, or
	 * <code>null</code> outside a run.
	 */
	public static SecurityContext current() {
		return SECURITY.get();
	}

	/**
	 * What the code on the current thread may read and change of the model.
	 *
	 * <p>
	 * For code that reads the model for a run and gets no tool context, for example a TL-Script
	 * function such as {@code aiIndexSearch}. In a run, it is the {@link SecurityContext#modelSecurity()
	 * model access} of the run, which the {@link com.top_logic.ai.core.security.SecurityContextFactory}
	 * of the application can make narrower than the rights of the account. Outside a run, it is the
	 * rights of the account of the current thread, as for every other script of that account. A tool
	 * reads with
	 * {@link com.top_logic.ai.core.security.ReadFilter#of(com.top_logic.ai.tool.api.ToolExecutionContext)}
	 * instead, which names the same rights.
	 * </p>
	 *
	 * @return The model access; never <code>null</code>.
	 */
	public static ModelSecurity modelSecurity() {
		SecurityContext run = SECURITY.get();
		if (run != null) {
			return run.modelSecurity();
		}
		return ModelSecurity.forAccount(TLContext.currentUser());
	}

	/**
	 * Whether the current thread executes code of a {@link SecurityContext#isBackgroundRun()
	 * background run}.
	 *
	 * <p>
	 * Asks {@link SecurityContext#isBackgroundRun()} and not the background flag of the run's
	 * principal, because a detached subagent becomes a background run after its principal was
	 * described.
	 * </p>
	 *
	 * <p>
	 * Code that a script can call and that starts a run which the {@code <background-allowlist>}
	 * cannot bound asks here, and refuses in a background run.
	 * </p>
	 *
	 * @return <code>false</code> outside a run, and in a run that a person can approve.
	 */
	public static boolean executesBackgroundRun() {
		SecurityContext security = SECURITY.get();
		return security != null && security.isBackgroundRun();
	}

	/**
	 * Handle returned by {@link RunSecurityBinding#bind(SecurityContext)}.
	 */
	public static final class Binding implements AutoCloseable {

		/** The handle of a call that bound nothing: its {@link #close()} changes nothing. */
		static final Binding NONE = new Binding(null);

		private final ThreadLocalBinding<SecurityContext>.Handle _handle;

		Binding(ThreadLocalBinding<SecurityContext>.Handle handle) {
			_handle = handle;
		}

		@Override
		public void close() {
			if (_handle != null) {
				_handle.close();
			}
		}
	}
}
