/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util;

import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.Consumer;

import com.top_logic.base.context.SubSessionListener;
import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.AbstractSubSessionContext;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.SessionContext;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.col.CopyOnChangeListProvider;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.thread.InContext;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.Utils;
import com.top_logic.knowledge.service.Branch;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.db2.UpdateChainLink;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.knowledge.wrap.person.PersonalConfigurationWrapper;
import com.top_logic.knowledge.wrap.person.TransientPersonalConfiguration;
import com.top_logic.layout.LayoutContext;

/**
 * This class is attached to the JSPSession and every Thread.
 *
 * {@link com.top_logic.util.TopLogicJspBase} looks up this class in the context
 *  and attaches it to the thread info. The class itself just is a value holder 
 *  and provides some static utility functions.
 *
 * @author    <a href="mailto:kha@top-logic.com">Klaus Halfmann</a>
 */
public class TLContext extends ThreadContext implements TLSubSessionContext {

	/**
	 * Configuration for {@link TLContext}.
	 */
	public interface Config extends ConfigurationItem {
		/** See {@link Config#getPersonalConfiguration}. */
		String PERSONAL_CONFIGURATION = "personalConfiguration";

		/** Getter for {@link Config#PERSONAL_CONFIGURATION}. */
		@Name(PERSONAL_CONFIGURATION)
		@ClassDefault(TransientPersonalConfiguration.class)
		Class<? extends TransientPersonalConfiguration> getPersonalConfiguration();
	}

	/**
	 * Identifier of the initial system {@link Branch}.
	 * 
	 * <p>
	 * Access through {@link HistoryManager#getTrunk()}.
	 * </p>
	 */
	public static final long TRUNK_ID = 1L;
	
	private Branch _sessionBranch;

	private LayoutContext _layoutContext;

	private volatile UpdateChainLink _revision;

	private volatile Person _person;

	private volatile TransientPersonalConfiguration _personalConfig;

	private final CopyOnChangeListProvider<SubSessionListener> _listeners = new CopyOnChangeListProvider<>();

	/**
	 * Need a default C'tor to be create via {@link Class#newInstance()}.
	 */
	@CalledByReflection
    public TLContext () {
        super ();
    }

	@Override
	public Person getPerson() {
		return _person;
	}

	@Override
	public void setPerson(Person person) {
		Person oldPerson = _person;
		if (person == oldPerson) {
			return;
		}
		_person = person;
		String newContextId;
		Locale newLocale;
		TimeZone newTimeZone;
		if (person == null) {
			newContextId = null;
			newLocale = null; // No user, no Locale
			newTimeZone = null;
		} else {
			newContextId = TLSessionContext.contextId(person);
			TLSessionContext session = getSessionContext();
			newLocale = session != null ? session.getLocale(person) : Resources.findBestLocale(person);
			newTimeZone = person.getTimeZone();
		}
		resetPersonalConfiguration();
		setCurrentLocale(newLocale);
		setCurrentTimeZone(newTimeZone);
		internalSetContextId(newContextId);
	}

	@Override
	public void setContextId(String contextId) {
		if (getPerson() != null) {
			throw new IllegalStateException("Thers is a person, no external context id needed");
		}
		internalSetContextId(contextId);
	}

	private void internalSetContextId(String contextID) {
		super.setContextId(contextID);
	}

	/**
	 * Records the identity of this context: its {@link #getPerson() person},
	 * {@link #getContextId() context id}, {@link #getCurrentLocale() locale},
	 * {@link #getCurrentTimeZone() time zone} and personal configuration.
	 *
	 * @return Restores the recorded identity of this context.
	 */
	@FrameworkInternal
	public Runnable captureIdentity() {
		Consumer<TLContext> identity = identity();
		return () -> identity.accept(this);
	}

	/**
	 * Gives the given context the identity of this context, as recorded by
	 * {@link #captureIdentity()}.
	 *
	 * @param target
	 *        The context that receives the identity of this context.
	 */
	@FrameworkInternal
	public void copyIdentityTo(TLContext target) {
		identity().accept(target);
	}

	/**
	 * Records the identity of this context.
	 *
	 * @return Establishes the recorded identity on a given context.
	 */
	private Consumer<TLContext> identity() {
		Person person = _person;
		String contextId = getContextId();
		Locale locale = getCurrentLocale();
		TimeZone timeZone = getCurrentTimeZone();
		TransientPersonalConfiguration personalConfig = _personalConfig;
		return target -> {
			target._person = person;
			target.internalSetContextId(contextId);
			target.setCurrentLocale(locale);
			target.setCurrentTimeZone(timeZone);
			target._personalConfig = personalConfig;
		};
	}

	/**
	 * Removes the {@link #getPerson() person} of this context and identifies it by the given
	 * context id.
	 *
	 * @param contextId
	 *        The new {@link #getContextId() context id}.
	 */
	@FrameworkInternal
	public void setSystemIdentity(String contextId) {
		setPerson(null);
		setContextId(contextId);
	}

	@Override
	public void resetPersonalConfiguration() {
		_personalConfig = null;
	}

	/**
	 * {@inheritDoc}
	 * 
	 * <p>
	 * For the {@link #isAnonymousUser() anonymous user}, nothing is stored: all visitors that did
	 * not log in share the anonymous account, so the settings of one visitor must not reach the
	 * others. The transient personal configuration is kept instead, so that the settings made in
	 * this session stay in effect until the session ends.
	 * </p>
	 * 
	 * <p>
	 * For an account that has been deleted, nothing is stored either: its personal configuration
	 * went away with it. This happens when the sessions of a deleted account are ended.
	 * </p>
	 */
	@Override
	public void storePersonalConfiguration() {
		TransientPersonalConfiguration config = _personalConfig;

		if (config == null) {
			return;
		}

		Person person = getPerson();
		if (person != null && !person.tValid()) {
			_personalConfig = null;
			return;
		}

		if (isAnonymousUser()) {
			return;
		}

		_personalConfig = null;
		config.storeConfiguration(this);
	}

	@Override
	public PersonalConfiguration getPersonalConfiguration() {
		TransientPersonalConfiguration theConfig = _personalConfig;

		if (theConfig == null) {
			synchronized (this) {
				theConfig = _personalConfig;
				if (theConfig == null) {
					PersonalConfigurationWrapper theWrapper = null;

					Person currentPerson = getPerson();
					if (currentPerson != null) {
						theWrapper = PersonalConfigurationWrapper.getPersonalConfiguration(currentPerson);
					}
					theConfig = createPersonalConfiguration(currentPerson, theWrapper);
					_personalConfig = theConfig;
				}
			}
		}

		return theConfig;
	}

	private static TransientPersonalConfiguration createPersonalConfiguration(Person currentPerson,
			PersonalConfigurationWrapper persistentConfig) {
		Class<? extends TransientPersonalConfiguration> personalConfigClass = getConfiguredPersonalConfiguration();
		try {
			TransientPersonalConfiguration personalConfig = personalConfigClass.newInstance();
			personalConfig.init(currentPerson, persistentConfig);
			return personalConfig;
		} catch (Exception ex) {
			Logger.error("Failed to create transient personal configuration ", ex, TLContext.class);
		}
		return null;
	}

	/**
	 * Same as {@link TLSessionContext#getOriginalUser()} of {@link #getSessionContext() session
	 * context}.
	 * 
	 * get the the person for the current user.
	 * 
	 * @return null only just before successful login.
	 */
	public final Person getCurrentPersonWrapper() {
		return getPerson();
   }

	@Override
	public final String getCurrentUserName() {
		return TLContextManager.getCurrentUserName(this);
	}

	/**
	 * Set the the name of the user currently logged in.
	 * 
	 * @deprecated User name is not stored explicit. Use setting of person in
	 *             {@link TLSubSessionContext}.
	 */
	@Deprecated
    @Override
	public final void setCurrentUserName(String aName) {
		throw new UnsupportedOperationException("Username must not be set. Set Person to SessionContext.");
    }

	/**
	 * Whether the {@link #getPerson() person} of this context is an administrator.
	 *
	 * @see Person#isAdmin(Person)
	 */
	@Override
	protected boolean isUserAdministrator() {
		return Person.isAdmin(getPerson());
	}

	@Override
	public void setSessionBranch(Branch sessionBranch) {
		this._sessionBranch = sessionBranch;
	}

	@Override
	public Branch getSessionBranch(HistoryManager historyManager) {
		assert _sessionBranch == null || _sessionBranch.getHistoryManager() == historyManager;
		return _sessionBranch;
	}

	/** Extract the TLContext from the per-thread context, may return null. */
    public static TLContext getContext() {
        return (TLContext) ThreadContext.getThreadContext();
    }

	@Override
	public TLSessionContext getSessionContext() {
		return (TLSessionContext) super.getSessionContext();
	}

	@Override
	public void setSessionContext(SessionContext session) {
		if (session != null && !(session instanceof TLSessionContext)) {
			throw new IllegalArgumentException("Session '" + session + "' must be a "
				+ TLSessionContext.class.getName());
		}
		super.setSessionContext(session);
	}

	@Override
	public LayoutContext getLayoutContext() {
		return _layoutContext;
	}

	/**
	 * Initializes the {@link #getLayoutContext()}.
	 */
	public void initLayoutContext(LayoutContext layoutContext) {
		_layoutContext = layoutContext;
	}

	@Override
	public UpdateChainLink getSessionRevision(HistoryManager historyManager) {
		return _revision;
	}

	@Override
	public UpdateChainLink updateSessionRevision(HistoryManager historyManager, UpdateChainLink newSessionRevision) {
		UpdateChainLink oldRevision = _revision;
		_revision = newSessionRevision;
		return oldRevision;
	}

	@Override
	public void addUnboundListener(SubSessionListener listener) {
		_listeners.add(listener);
	}

	@Override
	public void removeUnboundListener(SubSessionListener listener) {
		_listeners.remove(listener);
	}

	/**
	 * Informs all {@link SubSessionListener} of this {@link TLSubSessionContext}.
	 */
	public void informUnboundListeners() {
		List<SubSessionListener> listeners = _listeners.get();
		_listeners.clear();
		if (!listeners.isEmpty()) {
			if (!this.equals(ThreadContextManager.getSubSession())) {
				ThreadContextManager.inContext(this, new InContext() {
					@Override
					public void inContext() {
						notifyListeners(listeners);
					}
				});
			} else {
				notifyListeners(listeners);
			}
		}
		storePersonalConfiguration();
	}

	void notifyListeners(List<SubSessionListener> listeners) {
		for (SubSessionListener listener : listeners) {
			notifyListener(listener);
		}
	}

	private void notifyListener(SubSessionListener listener) {
		try {
			listener.notifySubSessionUnbound(this);
		} catch (Exception ex) {
			Logger.error("Unable to trigger listener '" + listener + "' with subsession '" + this + "'.",
				ex, AbstractSubSessionContext.class);
		}
	}

	/**
	 * The user the current interaction acts for.
	 *
	 * <p>
	 * The user is the one of the sub-session the interaction runs in, i.e. of the browser window a
	 * request addresses. It is <code>null</code> when no sub-session is installed, e.g. in a
	 * request that addresses no window, see {@link TopLogicServlet}, or in a background thread.
	 * </p>
	 */
	public static Person currentUser() {
		TLContext context = getContext();
	
		if (context != null) {
			return context.getPerson();
	    }
		return null;
	}

	/**
	 * Whether the given person has administrative rights in the current context.
	 *
	 * <p>
	 * An {@link Person#isAdmin(Person) administrator} has administrative rights in every context.
	 * {@link ThreadContext#isSecurityBypassed() Bypassed security checks} of the current context
	 * give administrative rights only to the {@link #currentUser() person of the current context}
	 * (which is <code>null</code> in a {@link ThreadContext#isSystemContext() system context}), not
	 * to another person whose rights are checked in that context.
	 * </p>
	 *
	 * @param person
	 *        The person whose rights are checked, may be <code>null</code>.
	 * @see ThreadContext#isAdmin()
	 */
	public static boolean hasAdministrativeRights(Person person) {
		if (Person.isAdmin(person)) {
			return true;
		}
		return ThreadContext.isSecurityBypassed() && Utils.equals(person, currentUser());
	}

	/**
	 * Whether no user or the anonymous user is used.
	 *
	 * @see PersonManager#isAnonymous(Person) Which account is the anonymous one is decided by the
	 *      {@link PersonManager}.
	 */
	public boolean isAnonymousUser() {
		Person person = getPerson();
		return person == null || PersonManager.getManager().isAnonymous(person);
	}

	/**
	 * Whether there is no context or no user or the anonymous user is used.
	 */
	public static boolean isAnonymous() {
		TLContext context = getContext();

		if (context != null) {
			return context.isAnonymousUser();
		}
		return true;
	}

	/**
	 * Getter for the configuration.
	 */
	public static Config getConfig() {
		return ApplicationConfig.getInstance().getConfig(Config.class);
	}

	/**
	 * Getter for {@link Config#PERSONAL_CONFIGURATION}.
	 */
	public static Class<? extends TransientPersonalConfiguration> getConfiguredPersonalConfiguration() {
		return getConfig().getPersonalConfiguration();
	}

}
