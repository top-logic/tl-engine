/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContext;

/**
 * Where every entry point gets the {@link SecurityContext} of the run it is about to start.
 *
 * <p>
 * One call, so that the installation's {@link SecurityContextFactory} is asked wherever a run begins
 * and an application does not have to find every entry point to be sure of it. Before this existed,
 * each entry point built {@code TopLogicSecurityContext} itself, which is the one line an application
 * could not substitute (Gitea #381).
 * </p>
 *
 * <p>
 * It is also the one place that checks the {@link RunPrincipal#subject() subject} of a run. The
 * model reads the subject in the environment block, so a subject the run may not read would
 * disclose an object the account may not see. The check is here, and not at each entry point or in
 * an application hook, so that no entry point can forget it.
 * </p>
 */
public final class RunSecurity {

	private RunSecurity() {
		// Static utility.
	}

	/**
	 * The security context of the run described by {@code run}.
	 *
	 * <p>
	 * The factory is asked with the subject as the entry point stated it. The context returned names
	 * the subject only if the run may read it, decided by the {@link SecurityContext#modelSecurity()
	 * model access} of that context: the rights the run really has, also where a factory narrows
	 * them. Without Read the run has no subject, and the log gets one line that names the type and
	 * the identifier of the object but not its label.
	 * </p>
	 *
	 * @param run
	 *        Who the run acts as and how it was started. Never <code>null</code>.
	 * @return The context to carry on the run; never <code>null</code>.
	 * @throws IllegalStateException
	 *         If the run names no account - see
	 *         {@code TopLogicSecurityContext.forRun}.
	 *         An application's factory may refuse for its own reasons too.
	 */
	public static SecurityContext contextFor(RunPrincipal run) {
		return contextFor(run, factory());
	}

	/**
	 * {@link #contextFor(RunPrincipal)} with the given factory in place of the configured one.
	 *
	 * <p>
	 * Package-visible so that a test can give the check the context of a factory of its own.
	 * </p>
	 */
	static SecurityContext contextFor(RunPrincipal run, SecurityContextFactory factory) {
		SecurityContext result = factory.createSecurityContext(run);
		if (result == null) {
			throw new IllegalStateException("The configured " + SecurityContextFactory.class.getSimpleName()
				+ " answered no security context for a run of " + run.entryPoint()
				+ ". A run without a context cannot be authorized; return the default context instead.");
		}
		RunPrincipal named = result.principal() != null ? result.principal() : run;
		RunPrincipal checked = withReadableSubject(named, result);
		return checked == result.principal() ? result : new Described(result, checked);
	}

	/**
	 * The security context of a run that a script of another run starts, for example
	 * {@code aiAgentChat} in the script of a tool.
	 *
	 * <p>
	 * The nested run has the context of the outer run with every limit of it, so that it is never
	 * wider than the run that executes its script. The factory is not asked again: a new context for
	 * the account would have the limits of the account only. Only the subject can change. Without a
	 * stated subject, the nested run has the subject of the outer run, as a delegate or a subagent has
	 * it. A stated subject is checked as in {@link #contextFor(RunPrincipal)}, with the
	 * {@link SecurityContext#modelSecurity() model access} of the outer run: the nested run gets it
	 * only if the outer run may read it, else it has no subject.
	 * </p>
	 *
	 * <p>
	 * Not for applications: the engine calls it where a script starts a run.
	 * </p>
	 *
	 * @param outer
	 *        The context of the run that executes the script. Never <code>null</code>.
	 * @param subject
	 *        The object that the script states for the nested run, or <code>null</code> for none.
	 * @return The context of the nested run; never <code>null</code>.
	 */
	@FrameworkInternal
	public static SecurityContext forNestedRun(SecurityContext outer, TLObject subject) {
		if (subject == null) {
			return outer;
		}
		RunPrincipal run = outer.principal();
		if (run == null) {
			// A context that describes no run, such as SecurityContext.UNRESTRICTED of a test. The
			// script is executed for the account of the thread.
			run = new RunPrincipal(TLContext.currentUser(), RunEntryPoint.SCRIPT, outer.isBackgroundRun());
		}
		RunPrincipal stated = new RunPrincipal(run.account(), run.entryPoint(), run.background(),
			run.conversationId(), subject, run.credential());
		return new Described(outer, withReadableSubject(stated, outer));
	}

	/**
	 * The given principal, without its subject if the given context may not read it.
	 */
	private static RunPrincipal withReadableSubject(RunPrincipal run, SecurityContext context) {
		TLObject subject = run.subject();
		if (subject == null || mayRead(context, run, subject)) {
			return run;
		}
		return run.withoutSubject();
	}

	/**
	 * The subject of the run with the given context, if the run may read it now.
	 *
	 * <p>
	 * For code that a run executes and that hands the object on, such as {@code aiRunSubject()}. The
	 * check when the context was built is not enough for it: during the run the object can be deleted,
	 * and the account can lose Read on it. The {@link SecurityContext#modelSecurity() model access} of
	 * the run decides, also in a script that is executed without access checks.
	 * </p>
	 *
	 * @param run
	 *        The context of the run. Never <code>null</code>.
	 * @return The subject; <code>null</code> if the run has none, may not read it, or if it no longer
	 *         exists.
	 */
	@FrameworkInternal
	public static TLObject readableSubject(SecurityContext run) {
		RunPrincipal principal = run.principal();
		TLObject subject = principal == null ? null : principal.subject();
		return subject == null || whyUnreadable(run, subject) != null ? null : subject;
	}

	private static boolean mayRead(SecurityContext context, RunPrincipal run, TLObject subject) {
		String failure = whyUnreadable(context, subject);
		if (failure == null) {
			return true;
		}
		Logger.info("A run (" + run.entryPoint() + ") of the account '" + accountName(run.account())
			+ "' has no subject: " + objectName(subject) + " was stated, and " + failure + ".", RunSecurity.class);
		return false;
	}

	/**
	 * Why a run with the given context may not read the given subject, for the log; <code>null</code>
	 * if it may.
	 *
	 * <p>
	 * The rights of the account decide, also where the caller runs without security checks: the model
	 * rights admit everything there, and an object the account may not read would get to the model.
	 * </p>
	 */
	private static String whyUnreadable(SecurityContext context, TLObject subject) {
		try {
			boolean readable = ThreadContext.<Boolean, RuntimeException, RuntimeException> withSecurityChecks(true,
				() -> Boolean.valueOf(context.modelSecurity().canRead(subject))).booleanValue();
			return readable ? null : "the account may not read it";
		} catch (RuntimeException ex) {
			// The run goes on without a subject rather than failing for an object it would not be told
			// about anyway. Only the class of the exception goes into the line: its message can name the
			// object.
			Logger.debug("Read access to the subject of a run could not be checked.", ex, RunSecurity.class);
			return "its read access cannot be checked (" + ex.getClass().getName() + ")";
		}
	}

	private static String accountName(Person account) {
		return account == null ? "" : account.getName();
	}

	/** The type and the identifier of an object. Never its label, which is business data. */
	private static String objectName(TLObject object) {
		String id = object.tId() == null ? "?" : object.tId().asString();
		try {
			return object.tType() == null ? id : TLModelUtil.qualifiedName(object.tType()) + " " + id;
		} catch (RuntimeException ex) {
			// The type of a deleted object cannot be read; its identifier still names it.
			return id;
		}
	}

	/**
	 * A context that names the run it was built for, whatever the factory or the context of an outer
	 * run answered - see {@link SecurityContext#principal()}.
	 */
	private static final class Described extends SecurityContextProxy {

		private final RunPrincipal _run;

		Described(SecurityContext impl, RunPrincipal run) {
			super(impl);
			_run = run;
		}

		@Override
		public RunPrincipal principal() {
			return _run;
		}

		@Override
		protected SecurityContext copy(SecurityContext narrowed) {
			return new Described(narrowed, _run);
		}
	}

	/**
	 * The configured factory, or the shipped default when {@link AgentRuntimeService} is not running.
	 *
	 * <p>
	 * The fallback is for the minimal setups that boot no services and still call a tool - not a
	 * permissive mode: the default factory authorizes against the account's roles exactly as the
	 * configured one is expected to. A run is not started while the service restarts - the agent
	 * factory refuses it - so a run never gets the default in place of a configured factory.
	 * </p>
	 */
	public static SecurityContextFactory factory() {
		if (!AgentRuntimeService.Module.INSTANCE.isActive()) {
			return DefaultSecurityContextFactory.INSTANCE;
		}
		return AgentRuntimeService.getInstance().getSecurityContextFactory();
	}

}
