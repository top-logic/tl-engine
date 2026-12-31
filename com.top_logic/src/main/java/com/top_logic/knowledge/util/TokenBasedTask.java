/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.util;

import java.util.Properties;

import com.top_logic.base.locking.Lock;
import com.top_logic.base.locking.LockService;
import com.top_logic.basic.DebugHelper;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.thread.InContext;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.Computation;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.sched.task.impl.TaskImpl;
import com.top_logic.util.sched.task.result.TaskResult;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;

/**
 * Thread and cluster safe task.
 * 
 * This task will try to get a {@link Lock}. If this succeeds, it'll continue its work. If the
 * lock is held by someone else, the run ends without doing anything, and the task runs again at its
 * next schedule.
 * 
 * @implNote After the lock is acquired, the work is done by calling {@link #perform()}.
 * 
 * @author     <a href="mailto:mga@top-logic.com">Michael Gänsler</a>
 */
public abstract class TokenBasedTask<C extends TokenBasedTask.Config<?>> extends TaskImpl<C> implements InContext {

	/**
	 * Special configuration for {@link TokenBasedTask}.
	 * 
	 * @since 5.7.3
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface Config<I extends TokenBasedTask<?>> extends TaskImpl.Config<I> {

		/**
		 * Use begin/commit only when set (default)
		 */
		@BooleanDefault(true)
		boolean isUseCommit();
	}

    /**
     * Default lock period in milli seconds for a token.
     */
    public static final int DEFAULT_LOCK_MILLIS = 5 * 60 * 1000;   // 5 minutes 

    /**
     * Lease time of a token in milli seconds.
     */
    private int lockMillis;

    
    /** Use begin/commit only when set (default) */
	private boolean useCommit;

    /**
     * @param    someProps    The task scheduling properties.
     */
    public TokenBasedTask(Properties someProps) {
        super(someProps);
        useCommit = true;
    }

	/**
	 * Creates a {@link TokenBasedTask} form the given configuration.
	 */
	public TokenBasedTask(InstantiationContext context, C config) {
    	super(context, config);
		this.useCommit = config.isUseCommit();
	}

    /**
     * @param  someProps    The task scheduling properties.
     * @param  aUseCommit   begin/commit only when set 
     */
    public TokenBasedTask(Properties someProps, boolean aUseCommit) {
        super(someProps);
        useCommit = aUseCommit;
    }

    /** 
     * Method to be implemented to do the work.
     * 
     * @return    <code>true</code> when knowledge base has to be commited.
     */
    protected abstract boolean perform();

    /**
	 * Return the name of the lock operation used for locking this task.
	 * 
	 * @return The requested name, must not be <code>null</code>.
	 * @see LockService#createLock(String, Object...)
	 */
    protected abstract String getLockOperation();

    /**
	 * Entry point to start this task's thread.
	 * 
	 * This method will create a valid token context in {@link #lockToken()}. If this succeeds, a
	 * context to work in will be generated. After this setup procedures, {@link #perform()} will be
	 * called to do the work. When everything is finished, this method will do the clean up
	 * {@link #unlockToken(Lock)}.
	 * 
	 * @see java.lang.Runnable#run()
	 */
    @Override
	public synchronized void run() {
        super.run();
        
		InContext job = () -> {
			getLog().taskStarted();
			if (this.workInSuperUserMode()) {
				ThreadContext.withoutSecurityChecks(this);
			} else {
				this.inContext();
			}
		};
		TLContextManager.inPersonContext(fetchTaskPerson(), job);
	}

	private Person fetchTaskPerson() {
		return ThreadContext.inSystemContext(TokenBasedTask.class, new Computation<Person>() {

			@Override
			public Person run() {
				return getTaskPerson();
			}
		});
	}

	@Override
	public void inContext() {
		Lock lock;
		try {
			lock = this.lockToken();
		} catch (Exception ex) {
			if (endIfStopped(ex)) {
				return;
			}
			Logger.error("Unable to lock token '" + getLockOperation() + "'.", ex, TokenBasedTask.class);
			getLog().taskEnded(ResultType.ERROR, ResultType.ERROR.getMessageI18N(), ex);
			return;
		}
		if (lock == null) {
			getLog().taskEnded(ResultType.SUCCESS, I18NConstants.TASK_SKIPPED_LOCK_HELD);
			return;
		}
		try {
			performLocked();
		} finally {
			this.unlockToken(lock);
		}
	}

	/**
	 * Calls {@link #perform()} and writes the result.
	 * 
	 * <p>
	 * The result is written after the transaction of the work has ended. It would be lost with the
	 * changes of the work otherwise, if these are not committed.
	 * </p>
	 */
	private void performLocked() {
		long start = System.currentTimeMillis();
		ResKey message;
		try {
			if (useCommit) {
				try (Transaction tx = PersistencyLayer.getKnowledgeBase()
					.beginTransaction(I18NConstants.TASK_STARTED__TASK.fill(getName()))) {
					if (this.perform()) {
						tx.commit();
					}
				}
			} else {
				this.perform();
			}

			long elapsed = System.currentTimeMillis() - start;
			String duration = DebugHelper.getTime(elapsed);
			if (elapsed > 3000) {
				Logger.info("run() needed " + duration, this);
			}
			message = getResultMessageKey(duration);
		} catch (KnowledgeBaseException ex) {
			if (endIfStopped(ex)) {
				return;
			}
			Logger.error(Resources.getSystemInstance().getString(I18NConstants.TASK_COMMIT_FAILED), ex,
				TokenBasedTask.class);
			getLog().taskEnded(ResultType.ERROR, I18NConstants.TASK_COMMIT_FAILED, ex);
			return;
		} catch (Exception ex) {
			if (endIfStopped(ex)) {
				return;
			}
			Logger.error("run(): Unexpected error during execution", ex, this);
			getLog().taskEnded(ResultType.ERROR, ResultType.ERROR.getMessageI18N(), ex);
			return;
		}
		getLog().taskEnded(ResultType.SUCCESS, message);
	}

	/**
	 * Returns an I18N key that is added to the {@link TaskResult} if the task completes
	 * successfully.
	 * 
	 * @param duration
	 *        A String representation of the duration which the task needs to perform.
	 */
	protected ResKey getResultMessageKey(String duration) {
		return I18NConstants.TASK_COMPLETED_SUCCESSFULLY__DURATION.fill(duration);
	}

    /**
     * Don't interrupt work...
     * 
     * @see com.top_logic.basic.sched.Batch#signalStop()
     */
    @Override
	public boolean signalStopHook() {
        // make sure we are not shut down by force during a cycle 
        // as this could cause corrupted database
        return (false);
        
        // FIXME MGA care for sigalShutdown ...
    }

    /**
	 * Return the context base to be used when requesting a token context.
	 * 
	 * @return The requested context base.
	 * @see LockService#createLock(String, Object...)
	 */
    protected Object getLockObject() {
		return null;
    }

    /** 
     * Return a flag to work in super user mode.
     * 
     * @return    Always <code>true</code> in this implementation.
     */
    protected boolean workInSuperUserMode() {
        return (true);
    }

    /** 
     * Return the person, who performs this task.
     * 
     * @return    The person to run the task, must not be <code>null</code>.
     */
    protected Person getTaskPerson() {
        return PersonManager.getManager().getRoot();
    }

	/**
	 * Requests the lock for a run of this task.
	 * 
	 * @return The acquired lock, or <code>null</code>, if it is held by someone else, e.g. by a run
	 *         on another cluster node. In that case, the run ends without doing anything.
	 * @see #unlockToken(Lock)
	 */
	protected Lock lockToken() {
		String operation = this.getLockOperation();
		if (StringServices.isEmpty(operation)) {
			throw new IllegalStateException("No context name available - cannot acquire context");
		}
		Lock lock = LockService.getInstance().createLock(operation, this.getLockObject());
		return lock.tryLock(this.getLockMillis()) ? lock : null;
	}

    /** 
     * Unlock the token context after finishing work.
     * 
     * @param    aContext    The token context to be unlocked.
     * @see      #lockToken()
     */
    protected void unlockToken(Lock aContext) {
        if (aContext != null) {
            try {
                aContext.unlock();
            }
            catch (Exception ex) {
                // Ignore, but make sure the rest of finally is executed...
            }
        }
        else if (this.getLockOperation() != null) {
            Logger.warn("Unable to get token in task, skipping this cycle", this);
        }
    }

    /** 
     * Lease time for the token. 
     * 
     * @return    The lease time.
     * @see       #lockToken()
     */
    protected int getLockMillis() {
        if (this.lockMillis <= 0) {
            this.lockMillis = TokenBasedTask.DEFAULT_LOCK_MILLIS;
        }
        
        return (this.lockMillis);
    }

	/**
	 * Whether the log of this task is stored in the database.
	 * 
	 * <p>
	 * By default, it is not. A subclass that returns <code>true</code> also decides that the task
	 * runs only once in the cluster, see {@link #isNodeLocal()}.
	 * </p>
	 */
	@Override
	public boolean isPersistent() {
		return false;
	}

	/**
	 * A task without a {@link #isPersistent() persistent} log runs on every node and coordinates the
	 * nodes itself through its own {@link #lockToken() lock}. A persistent one is coordinated by the
	 * cluster lock in its log.
	 */
	@Override
	public boolean isNodeLocal() {
		return !isPersistent();
	}

}
