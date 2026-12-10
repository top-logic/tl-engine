/*
 * SPDX-FileCopyrightText: 2004 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.thread;

import java.util.Locale;
import java.util.TimeZone;

import com.top_logic.basic.InteractionContext;
import com.top_logic.basic.SessionContext;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.ThreadSafeSubSessionContext;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ModuleRuntimeException;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.Computation;
import com.top_logic.basic.util.ComputationEx2;

/**
 * A Context to be installed and removed from a Thread.
 * 
 * This is (as of now) used to install a session context
 * in the Thread in some Servlet and to remove it when
 * the Servlet is done. This way all Classes can access 
 * the context without having a HTTP session around.
 * 
 * @author    <a href="mailto:klaus.halfmann@top-logic.com">Klaus Halfmann</a>
 */
public class ThreadContext extends ThreadSafeSubSessionContext {

	/**
	 * The number of active requests to switch off the security checks, per thread.
	 *
	 * <p>
	 * A thread has an entry only while {@link #isSecurityBypassed() the security checks are
	 * bypassed}. Key and value are classes of the Java runtime, so that a thread that outlives the
	 * application (e.g. a thread of the servlet container) keeps no reference to a class of the
	 * application.
	 * </p>
	 */
	private static final ThreadLocal<Integer> SECURITY_BYPASS_DEPTH = new ThreadLocal<>();

    /** Name of the user currently logged in */
	private String currentUserName;

	/**
	 * @see #getOrigin()
	 */
	private volatile SubSessionContext _origin;

	/**
	 * Every {@link ThreadContext} needs a default CTor.
	 */
    public ThreadContext () {
        super ();
    }

	/**
	 * Extract the {@link ThreadContext} from the per-thread context, may return <code>null</code>.
	 */
    public static ThreadContext getThreadContext() {
		if (!ThreadContextManager.Module.INSTANCE.isActive()) {
			return null;
		}
        InteractionContext interaction = ThreadContextManager.getInteraction();
		if (interaction != null) {
			return (ThreadContext) interaction.getSubSessionContext();
		}
		return null;
    }
    
    /** 
     * Get the the name of the user currently logged in.
     *
     * @return null only just before sucessfull login.
     */
    public String getCurrentUserName() {
		return currentUserName;
    }
    
    /** 
     * Set the the name of the user currently logged in.
     */
    public void setCurrentUserName(String aName) {
        currentUserName = aName;
    }

	@Override
	public SubSessionContext getOrigin() {
		SubSessionContext origin = _origin;
		return origin == null ? this : origin;
	}

	/**
	 * Marks this context as derived from the given {@link SubSessionContext}.
	 *
	 * @param origin
	 *        The {@link SubSessionContext} this context is derived from. Its
	 *        {@link SubSessionContext#getOrigin() origin} becomes the origin of this context.
	 *
	 * @see ThreadContextManager#inDerivedContext(SubSessionContext, InContext)
	 */
	final void initOrigin(SubSessionContext origin) {
		_origin = origin.getOrigin();
	}

	/**
	 * Whether the user of this context is an administrator.
	 *
	 * <p>
	 * This is the extension point for {@link #isAdmin()}: a subclass whose context has a user
	 * answers whether this user is an administrator. A context without a user has no administrator.
	 * Callers ask {@link #isAdmin()}, not this method, since this method does not cover
	 * {@link #isSecurityBypassed() bypassed security checks}.
	 * </p>
	 */
	protected boolean isUserAdministrator() {
		return false;
	}

	/**
	 * Executes the given job in the given this {@link SubSessionContext}.
	 * 
	 * @param job
	 *        Callback to execute.
	 */
	public final void inContext(InContext job) {
		ThreadContextManager.inContext(this, job);
	}

	/**
	 * Whether access checks are switched off for the current thread.
	 *
	 * <p>
	 * While the security checks are bypassed, every access is allowed. Otherwise, access is decided
	 * for the person of the current context.
	 * </p>
	 *
	 * @see #withoutSecurityChecks(InContext)
	 * @see #withSecurityChecks(boolean, InContext)
	 * @see #inSystemContext(Class, InContext)
	 */
	public static boolean isSecurityBypassed() {
		return securityBypassDepth() != null;
	}

	/**
	 * Executes the given job with access checks switched off, keeping the current context.
	 *
	 * <p>
	 * In contrast to {@link #inSystemContext(Class, InContext)}, the person of the current context
	 * stays in place, so that e.g. changes made by the job are attributed to that person.
	 * </p>
	 *
	 * @param job
	 *        The job to execute.
	 *
	 * @see #isSecurityBypassed()
	 */
	public static void withoutSecurityChecks(InContext job) {
		withSecurityChecks(false, job);
	}

	/**
	 * Computes the given job with access checks switched off, keeping the current context.
	 *
	 * @param job
	 *        The computation to evaluate.
	 * @return The result of the given job.
	 *
	 * @see #withoutSecurityChecks(InContext)
	 */
	public static <T, E1 extends Throwable, E2 extends Throwable> T withoutSecurityChecks(
			ComputationEx2<T, E1, E2> job) throws E1, E2 {
		return withSecurityChecks(false, job);
	}

	/**
	 * Executes the given job with access checks switched on or off, restoring the previous state
	 * afterwards.
	 *
	 * <p>
	 * Switching the checks on also takes effect within a job that runs
	 * {@link #withoutSecurityChecks(InContext) without security checks}, e.g. to decide access for
	 * the person of the current context there.
	 * </p>
	 *
	 * @param enabled
	 *        Whether access checks are performed during the job. If not, the security checks are
	 *        {@link #isSecurityBypassed() bypassed}.
	 * @param job
	 *        The job to execute.
	 */
	public static void withSecurityChecks(boolean enabled, InContext job) {
		int before = switchSecurityChecks(enabled);
		try {
			job.inContext();
		} finally {
			setSecurityBypassDepth(before);
		}
	}

	/**
	 * Computes the given job with access checks switched on or off, restoring the previous state
	 * afterwards.
	 *
	 * @param enabled
	 *        Whether access checks are performed during the job. If not, the security checks are
	 *        {@link #isSecurityBypassed() bypassed}.
	 * @param job
	 *        The computation to evaluate.
	 * @return The result of the given job.
	 *
	 * @see #withSecurityChecks(boolean, InContext)
	 */
	public static <T, E1 extends Throwable, E2 extends Throwable> T withSecurityChecks(boolean enabled,
			ComputationEx2<T, E1, E2> job) throws E1, E2 {
		int before = switchSecurityChecks(enabled);
		try {
			return job.run();
		} finally {
			setSecurityBypassDepth(before);
		}
	}

	/**
	 * Whether the current context has administrative rights.
	 *
	 * <p>
	 * This is the case while the {@link #isSecurityBypassed() security checks are bypassed}, or if
	 * the user of the current context is an administrator, see {@link #isUserAdministrator()}.
	 * </p>
	 *
	 * <p>
	 * This is the one check whether the current context has administrative rights. Whether some
	 * given user is an administrator is a property of that user, not of the current context.
	 * </p>
	 */
	public static boolean isAdmin() {
		if (isSecurityBypassed()) {
			return true;
		}
		ThreadContext context = getThreadContext();
		return context != null && context.isUserAdministrator();
	}

	/**
	 * Whether the current thread runs in a system context.
	 *
	 * <p>
	 * A system context is established by {@link #inSystemContext(Class, InContext)} (and its
	 * variants). Its {@link SubSessionContext#getContextId() context id} carries the
	 * {@link SessionContext#SYSTEM_ID_PREFIX}. Setting a person on the context replaces this id.
	 * </p>
	 */
	public static boolean isSystemContext() {
		ThreadContext context = getThreadContext();
		if (context == null) {
			return false;
		}
		String contextId = context.getContextId();
		return contextId != null && contextId.startsWith(SessionContext.SYSTEM_ID_PREFIX);
	}

	/**
	 * Evaluate the given {@link ComputationEx2} in a system context identified by the given caller
	 * class.
	 *
	 * <p>
	 * The system context has no person, its {@link SubSessionContext#getContextId() context id} is
	 * {@link ThreadContextManager#systemContextId(Class)}, and the
	 * {@link #isSecurityBypassed() security checks are bypassed} during the computation.
	 * </p>
	 *
	 * <p>
	 * The system context is established in any case: If no interaction is active, a new interaction
	 * is created for the computation. Otherwise, the {@link SubSessionContext} of the current
	 * interaction becomes the system context for the computation, keeping its
	 * {@link SessionContext}. After the computation, the previous identity of the
	 * {@link SubSessionContext} is restored, also when the computation fails.
	 * </p>
	 *
	 * @param caller
	 *        Identifier for the system context to create.
	 * @param computation
	 *        The computation to evaluate in system context.
	 * @return the {@link ComputationEx2#run() result} of the given {@link ComputationEx2}.
	 *
	 * @see #withoutSecurityChecks(ComputationEx2)
	 */
	public static <T, E1 extends Throwable, E2 extends Throwable> T inSystemContext(final Class<?> caller,
			final ComputationEx2<T, E1, E2> computation) throws E1, E2 {
		return ThreadContextManager.getManager().inSystemContextInternal(ThreadContextManager.systemContextId(caller),
			computation);
	}

	/**
	 * Executes the given {@link InContext} in a system context identified by the given caller
	 * class.
	 *
	 * @param caller
	 *        Identifier for the system context to create.
	 * @param job
	 *        The job to execute in system context.
	 *
	 * @see #inSystemContext(Class, ComputationEx2)
	 */
	public static void inSystemContext(final Class<?> caller, final InContext job) {
		ThreadContextManager.getManager().inSystemContextInternal(ThreadContextManager.systemContextId(caller), job);
	}

	/**
	 * Evaluates the given {@link ComputationEx2} in the current interaction, or in a system context
	 * identified by the given caller class, if the current thread has no interaction.
	 *
	 * <p>
	 * With an {@link ThreadContextManager#getInteraction() interaction}, the computation runs
	 * directly in it: neither the identity of its {@link SubSessionContext} nor the
	 * {@link #isSecurityBypassed() state of the security checks} changes. Without one, the
	 * computation runs {@link #inSystemContext(Class, ComputationEx2) in a system context}.
	 * </p>
	 *
	 * <p>
	 * This serves code that needs some context (e.g. for accessing the knowledge base) but is
	 * called in any thread, also in one that its caller has not set up.
	 * </p>
	 *
	 * @param caller
	 *        Identifier for the system context to create, if there is no interaction.
	 * @param computation
	 *        The computation to evaluate.
	 * @return the {@link ComputationEx2#run() result} of the given {@link ComputationEx2}.
	 */
	public static <T, E1 extends Throwable, E2 extends Throwable> T inContextOrSystem(Class<?> caller,
			ComputationEx2<T, E1, E2> computation) throws E1, E2 {
		if (ThreadContextManager.getInteraction() != null) {
			return computation.run();
		}
		return inSystemContext(caller, computation);
	}

	/**
	 * Executes the given {@link InContext} in the current interaction, or in a system context
	 * identified by the given caller class, if the current thread has no interaction.
	 *
	 * @param caller
	 *        Identifier for the system context to create, if there is no interaction.
	 * @param job
	 *        The job to execute.
	 *
	 * @see #inContextOrSystem(Class, ComputationEx2)
	 */
	public static void inContextOrSystem(Class<?> caller, InContext job) {
		if (ThreadContextManager.getInteraction() != null) {
			job.inContext();
		} else {
			inSystemContext(caller, job);
		}
	}

	/**
	 * Executes the given {@link InContext} in a system context identified by the given caller
	 * class and the name of the caller instance.
	 *
	 * <p>
	 * The system context is the one of {@link #inSystemContext(Class, ComputationEx2)}, with the
	 * {@link SubSessionContext#getContextId() context id}
	 * {@link ThreadContextManager#systemContextId(Class, String)}, which identifies e.g. the
	 * individual task among the instances of a task class in log messages.
	 * </p>
	 *
	 * @param caller
	 *        Class identifying the system context to create.
	 * @param name
	 *        Name of the caller instance.
	 * @param job
	 *        The job to execute in system context.
	 */
	public static void inSystemContext(final Class<?> caller, String name, final InContext job) {
		ThreadContextManager.getManager()
			.inSystemContextInternal(ThreadContextManager.systemContextId(caller, name), job);
	}

	/**
	 * Switches to system context ensuring that a given set of modules is active.
	 * 
	 * <p>
	 * Note: This utility must only be used from tools, not a running application since there all
	 * modules must be started in advance.
	 * </p>
	 */
	public static <T, E1 extends Throwable, E2 extends Throwable> T inSystemContextWithModules(
			final Class<?> contextClass, final ComputationEx2<T, E1, E2> computation,
			final BasicRuntimeModule<?>... modules) throws E1, E2 {
		final ComputationEx2<T, E1, E2> withAdditionalModules;
		if (modules == null || modules.length == 0) {
			withAdditionalModules = computation;
		} else {
			withAdditionalModules = new ComputationEx2<>() {
				@Override
				public T run() throws ModuleRuntimeException, E1, E2 {
					return ModuleUtil.INSTANCE.inModuleContext(computation, modules);
				}
			};
		}

		ComputationEx2<T, E1, E2> withThreadContextManager = new ComputationEx2<>() {
			@Override
			public T run() throws E1, E2 {
				return inSystemContext(contextClass, withAdditionalModules);
			}
		};

		return ModuleUtil.INSTANCE.inModuleContext(withThreadContextManager, ThreadContextManager.Module.INSTANCE);
	}

	/**
	 * Switches to system context ensuring that a given set of modules is active.
	 * 
	 * <p>
	 * Note: This utility must only be used from tools, not a running application since there all
	 * modules must be started in advance.
	 * </p>
	 */
	public static void inSystemContextWithModules(final Class<?> contextClass, final InContext job,
			final BasicRuntimeModule<?>... modules) {
		final Computation<Void> jobComputation = new Computation<>() {
			@Override
			public Void run() {
				job.inContext();
				return null;
			}
		};

		inSystemContextWithModules(contextClass, jobComputation, modules);
	}

	/**
	 * Get the {@link TimeZone} for the current {@link ThreadContext} or fall back to
	 * {@link TimeZone#getDefault() system time zone}.
	 */
	public static TimeZone getTimeZone() {
		ThreadContext This = ThreadContext.getThreadContext();
		if (This != null) {
			TimeZone timeZone = This.getCurrentTimeZone();
			if (timeZone != null) {
				return timeZone;
			}
		}
		return TimeZones.defaultUserTimeZone();
	}

	/**
	 * Get the {@link Locale} for the current {@link ThreadContext} or fall back to
	 * {@link Locale#getDefault() system locale}.
	 */
	public static Locale getLocale() {
		ThreadContext This = ThreadContext.getThreadContext();
		if (This != null) {
			Locale locale = This.getCurrentLocale();
			if (locale != null) {
				return locale;
			}
		}
		return Locale.getDefault();
	}

	/**
	 * Switches the security checks of the current thread on or off.
	 *
	 * @param enabled
	 *        Whether access checks are performed from now on.
	 * @return The number of requests to switch off the security checks that were active before, to
	 *         be restored with {@link #setSecurityBypassDepth(int)}.
	 */
	private static int switchSecurityChecks(boolean enabled) {
		Integer current = securityBypassDepth();
		int before = current == null ? 0 : current.intValue();
		setSecurityBypassDepth(enabled ? 0 : before + 1);
		return before;
	}

	/**
	 * Sets the number of active requests to switch off the security checks in the current thread.
	 *
	 * <p>
	 * Without an active request, the current thread keeps no entry in
	 * {@link #SECURITY_BYPASS_DEPTH}.
	 * </p>
	 */
	private static void setSecurityBypassDepth(int depth) {
		if (depth == 0) {
			SECURITY_BYPASS_DEPTH.remove();
		} else {
			SECURITY_BYPASS_DEPTH.set(Integer.valueOf(depth));
		}
	}

	/**
	 * The number of active requests to switch off the security checks in the current thread, or
	 * {@code null}, if there is none.
	 *
	 * <p>
	 * Asking leaves no entry for {@link #SECURITY_BYPASS_DEPTH} in the current thread.
	 * </p>
	 */
	static Integer securityBypassDepth() {
		Integer depth = SECURITY_BYPASS_DEPTH.get();
		if (depth == null) {
			// Reading a thread-local without a value registers an empty entry for it.
			SECURITY_BYPASS_DEPTH.remove();
		}
		return depth;
	}

}
