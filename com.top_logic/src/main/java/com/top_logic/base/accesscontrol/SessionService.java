/*
 * SPDX-FileCopyrightText: 2000 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.accesscontrol;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.Enumeration;
import java.util.EventListener;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.SessionCookieConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;

import com.top_logic.base.bus.UserEvent;
import com.top_logic.base.context.DefaultSessionContext;
import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.InteractionContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.SessionContext;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.AuthenticationCategory;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.UpdateListener;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.mig.html.HTMLUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;

/**
 * Holds and manages the currently active user sessions.
 * 
 * <p>
 * When an {@link Person account} is deleted or {@link Person#isLocked() locked}, all its sessions
 * are terminated. This happens independently of the way the account is changed and also for
 * changes made on another cluster node. A locked account cannot log in at all.
 * </p>
 * 
 * @implNote The service listens for commits of the {@link PersistencyLayer#getKnowledgeBase()
 *           default knowledge base}. Sessions of deleted and locked persons are terminated with
 *           {@link #terminateSession(String)} in a background task of the {@link SchedulerService},
 *           because ending a session announces the logout to the {@link UserEventListener}s, which
 *           may commit changes themselves; committing is not allowed while a commit is announced
 *           to {@link UpdateListener}s.
 */
@ServiceDependencies({
	ThreadContextManager.Module.class,
	/* The SessionService caches Persons which depend on the KB and listens for deleted Persons.
	 * Therefore it must be restarted, when the KB is restarted. */
	PersistencyLayer.Module.class,
	/* Ending a session, also on shutdown, stores the personal configuration of its user. */
	PersonManager.Module.class,
	SchedulerService.Module.class
})
@Label("User sessions")
@ServiceCategory.Of(AuthenticationCategory.class)
public final class SessionService extends ConfiguredManagedClass<SessionService.Config>
		implements HttpSessionBindingListener {
	
	/**
	 * Configuration for {@link SessionService}.
	 */
	public interface Config extends ConfiguredManagedClass.Config<SessionService> {

		/**
		 * @see #getSecureSessionCookie()
		 */
		String SECURE_SESSION_COOKIE = "secureSessionCookie";

		/**
		 * Whether the session cookie is secured with the <code>HttpOnly</code> option and the
		 * <code>Secure</code> option, if HTTPS is used.
		 */
		@Name(SECURE_SESSION_COOKIE)
		@Mandatory
		boolean getSecureSessionCookie();

		/**
		 * Configuration of user event listeners to react on login and logout.
		 */
		List<UserEventListenerConfig> getListeners();
	}

	/**
	 * {@link NamedConfigMandatory} holding the configuration of an {@link UserEventListener}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface UserEventListenerConfig extends NamedConfigMandatory {

		/**
		 * @see #getImpl()
		 */
		String IMPL = "impl";

		/**
		 * Configuration of the event listener.
		 */
		@Name(IMPL)
		PolymorphicConfiguration<? extends UserEventListener> getImpl();
	}

	/**
	 * Listener for {@link UserEvent}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface UserEventListener extends EventListener {

		/**
		 * Handles the given {@link UserEvent}.
		 *
		 * <p>
		 * An exception or error thrown here (except a {@link VirtualMachineError}) is logged and
		 * does not abort the login or logout that is announced: the session is already established
		 * or ended, when the event is sent.
		 * </p>
		 */
		void notifyUserEvent(UserEvent event);

	}

	/** Name used to attach the {@link TLSessionContext} to a HTTPSession. */
	public static final String CONTEXT_NAME = TLSessionContext.class.getName();

	/** Key for the session info. */
	public static final String SESSION_INFO_KEY = "session_info";

	/**
	 * Key to bind the specific reason why a session is not valid to the request as attribute. This way
	 * the caller can use this reason to generate more detailed error messages.
	 */
	public static final String ERROR = "SessionValidationError";

	/** Name of the session cookie of an application that configures none, the one of the servlet specification. */
	static final String DEFAULT_SESSION_COOKIE_NAME = "JSESSIONID";

	private static final String SET_COOKIE_HEADER = "Set-Cookie";

	/**
	 * The attributes of the session cookie, in lower case, that
	 * {@link #secureSessionCookie(HttpServletRequest, String)} writes from their own getters of
	 * {@link SessionCookieConfig}, or not at all (the comment, which browsers ignore). Every other
	 * configured attribute is written as it is.
	 */
	private static final Set<String> WRITTEN_COOKIE_ATTRIBUTES =
		Set.of("path", "domain", "max-age", "httponly", "secure", "comment", "expires");

	/**
	 * The registered sessions indexed by their session IDs.
	 */
	private final Map<String, Registration> _sessionMap = new ConcurrentHashMap<>(100);

	/**
	 * {@link UpdateListener} terminating the sessions of deleted and locked {@link Person}s.
	 */
	private final UpdateListener _accountListener = this::handleUpdate;

	/**
	 * The {@link KnowledgeBase} {@link #_accountListener} is registered at.
	 */
	private KnowledgeBase _kb;

	/**
	 * Consumers to consume {@link UserEvent}.
	 */
	private final List<UserEventListener> _userEventListeners;

	private final ThreadContextManager _threadContextManager;

	/**
	 * Initializes a new Service.
	 */
	public SessionService(InstantiationContext context, Config config) {
		super(context, config);
		_threadContextManager = ThreadContextManager.getManager();
		List<? extends PolymorphicConfiguration<? extends UserEventListener>> listenerConfigs =
			config.getListeners().stream().map(UserEventListenerConfig::getImpl).toList();
		_userEventListeners = TypedConfiguration.getInstanceListReadOnly(context, listenerConfigs);
	}

    //------------------PUBLIC METHODS----------------------

    /**
     * Returns a valid (in terms of top logic) session or null.
     * That means if there is no valid session, null is returned.
     * For what means "valid", see {@link #validateSession(HttpServletRequest)}.
     * 
     * You can acquire a Session the directly from the Request
     * as long as your code is called by the 
     * {@link com.top_logic.util.TopLogicServlet}
     *
     * @param    request    The request to get the Session from.
     * @return   A session or null.
     */
	public HttpSession getSession(HttpServletRequest request) {
        // getting Session from request
        if (this.validateSession(request)) {
            
            return request.getSession (false);    
        }else {
            return(null);
        }
    }

	/**
	 * The user logged in with the session of the given request, or <code>null</code> when nobody
	 * is logged in.
	 *
	 * <p>
	 * Decides on the user of a request that belongs to no window of the application, e.g. a request
	 * for content of a page opened in its own browser tab. Within a window, the acting user is the
	 * one of its sub-session ({@link TLContext}), which need not be the user of the HTTP session.
	 * </p>
	 *
	 * <p>
	 * The session of the request is the one {@link #getSession(HttpServletRequest)} accepts; its
	 * user is determined by {@link #getLoggedInUser(HttpSession)}.
	 * </p>
	 *
	 * @param request
	 *        The request to find the logged-in user of.
	 * @return The {@link TLSessionContext#getOriginalUser() user} of the request's session;
	 *         <code>null</code> if the request has no valid session, or if its user is the
	 *         {@link PersonManager#isAnonymous(Person) anonymous user}.
	 */
	public Person getLoggedInUser(HttpServletRequest request) {
		HttpSession session = getSession(request);
		if (session == null) {
			return null;
		}
		return getLoggedInUser(session);
	}

	/**
	 * The user logged in with the given session, or <code>null</code> when nobody is logged in.
	 *
	 * <p>
	 * Decides on the user of a request that belongs to no window of the application, see
	 * {@link #getLoggedInUser(HttpServletRequest)}. Within a window, the acting user is the one of
	 * its sub-session ({@link TLContext}), which need not be the user of the HTTP session.
	 * </p>
	 *
	 * @param session
	 *        The HTTP session to find the logged-in user of.
	 * @return The {@link TLSessionContext#getOriginalUser() user} of the session;
	 *         <code>null</code> if the session has been invalidated, carries no
	 *         {@link TLSessionContext}, or its user is the
	 *         {@link PersonManager#isAnonymous(Person) anonymous user}.
	 */
	public Person getLoggedInUser(HttpSession session) {
		TLSessionContext context;
		try {
			context = getSession(session);
		} catch (IllegalStateException ex) {
			// The session has been invalidated.
			return null;
		}
		if (context == null) {
			return null;
		}
		Person user = context.getOriginalUser();
		if (user == null || PersonManager.getManager().isAnonymous(user)) {
			return null;
		}
		return user;
	}

    /**
     * Invalidates the given session and removes it
     * from the session map
     */
	public void invalidateSession(HttpSession session) {
		boolean debug = Logger.isDebugEnabled(SessionService.class);
        
        if (debug) {
			Logger.debug("Removing the Session from internal List", SessionService.class);
        }

        this.removeSession (session);

        try {
			if (debug) {
				Logger.debug("Invalidating Session.", SessionService.class);
            }

            session.invalidate ();
        }
        catch (IllegalStateException ise) {
            //the session already was invalidated (maybe timed out)
            //do nothing
            if (debug) {
				Logger.debug("Session already was invalidated:", SessionService.class);
            }
        }
    }

	/**
	 * Removes the given session from the session map.
	 * 
	 * <p>
	 * Used to remove a previously invalidated (maybe timed out) session. The {@link HttpSession}
	 * itself is not touched. To end a session that is still active, use
	 * {@link #terminateSession(String)}.
	 * </p>
	 *
	 * @param sessionid
	 *        The ID of the Session to be removed
	 */
	public void invalidateSession(String sessionid) {
        this.removeSession (sessionid);
    }

	/**
	 * Ends the session with the given ID.
	 * 
	 * <p>
	 * The session is removed from the session map, its logout is announced to the
	 * {@link UserEventListener}s, and the {@link HttpSession} is invalidated. The next request of
	 * the client is therefore processed without a user.
	 * </p>
	 * 
	 * @param sessionId
	 *        The ID of the session to end. Nothing happens, if no such session is registered.
	 */
	public void terminateSession(String sessionId) {
		Registration registration = _sessionMap.get(sessionId);
		if (registration == null) {
			return;
		}

		// Removing first ensures that the logout is announced exactly once, independent of whether
		// the invalidation below reaches valueUnbound(), which removes the session again.
		removeSession(sessionId);

		try {
			registration.session().invalidate();
		} catch (IllegalStateException ex) {
			// The session was already invalidated (e.g. timed out).
			if (Logger.isDebugEnabled(SessionService.class)) {
				Logger.debug("Session already was invalidated.", SessionService.class);
			}
		}
	}

	/**
	 * Ends all sessions of the given user.
	 * 
	 * @param user
	 *        The user whose sessions are ended. The user may already be deleted.
	 * 
	 * @see #terminateSession(String)
	 */
	public void terminateSessions(Person user) {
		for (String sessionId : sessionIdsOf(Set.of(user.tId()))) {
			terminateSession(sessionId);
		}
	}

	/**
	 * The IDs of all registered sessions whose user has one of the given identities.
	 */
	private List<String> sessionIdsOf(Set<ObjectKey> userIds) {
		List<String> result = new ArrayList<>();
		for (Registration registration : _sessionMap.values()) {
			Person user = registration.info().getUser();
			if (user != null && userIds.contains(user.tId())) {
				result.add(registration.info().getSessionId());
			}
		}
		return result;
	}

	/**
	 * Terminates the sessions of all {@link Person}s deleted or {@link Person#isLocked() locked} in
	 * the given commit.
	 */
	private void handleUpdate(KnowledgeBase sender, UpdateEvent event) {
		if (_sessionMap.isEmpty()) {
			return;
		}

		Set<ObjectKey> endedAccounts = new HashSet<>();
		for (ObjectKey key : event.getDeletedObjectKeys()) {
			if (isPerson(key)) {
				endedAccounts.add(key);
			}
		}
		for (Map.Entry<ObjectKey, KnowledgeItem> update : event.getUpdatedObjects().entrySet()) {
			if (isPerson(update.getKey()) && isLocked(update.getValue())) {
				endedAccounts.add(update.getKey());
			}
		}
		if (endedAccounts.isEmpty()) {
			return;
		}

		List<String> sessionIds = sessionIdsOf(endedAccounts);
		if (sessionIds.isEmpty()) {
			return;
		}

		SchedulerService.getInstance().execute(
			() -> ThreadContext.inSystemContext(SessionService.class, () -> {
				for (String sessionId : sessionIds) {
					try {
						terminateSession(sessionId);
					} catch (RuntimeException ex) {
						Logger.error("Failed to terminate session of deleted or locked user.", ex,
							SessionService.class);
					}
				}
			}));
	}

	private static boolean isPerson(ObjectKey key) {
		return Person.OBJECT_NAME.equals(key.getObjectType().getName());
	}

	private static boolean isLocked(KnowledgeItem item) {
		return item.isAlive() && item.getWrapper() instanceof Person account && account.isLocked();
	}

	private SessionInfo info(String sessionId) {
		Registration registration = _sessionMap.get(sessionId);
		return registration == null ? null : registration.info();
	}

    /**
     * Checks if we have an valid session for the given request
     * A session is ok if:
     * It is not null AND it is not invalidated AND it's id is
     * found in the session map (so the user is logged in) AND
     * a user is bound to the session. If any of these constraints is
     * false, this method will return false.
     *
     * @param request The Request of the client to be checked
     *
     * @return true if all ok, false otherwise
     */
	public boolean validateSession(HttpServletRequest request) {
        
        HttpSession session = request.getSession(false);
		boolean debug = Logger.isDebugEnabled(SessionService.class);
        
        if (session == null) {
            if(debug) {
				Logger.debug("The session object is not valid because it is null", SessionService.class);
            }
            request.setAttribute(ERROR,Resources.getInstance().getString(I18NConstants.ERROR_SESSION_TIMED_OUT));
            return (false);
        }

		if (debug) {
			Logger.debug("Checking session.", SessionService.class);
        }
        
        if (!sessionIsValid (session)) {
            if(debug) {
               Logger.debug("The session object is not valid because it is timed out or was "+
					"invalidated because of another reason.", SessionService.class);
            }
            this.removeSession (session);
            request.setAttribute(ERROR,Resources.getInstance().getString(I18NConstants.SESSION_INVALID));
            return (false);
        }

		SessionInfo sessioninfo = info(session.getId());
		if (sessioninfo == null) {
            if(debug) {
               Logger.debug("The session object is not valid because it's ID is not found "+
					"in the SessionMap - so the session was not created by the session service", SessionService.class);
            }
            request.setAttribute(ERROR,Resources.getInstance().getString(I18NConstants.SESSION_NOT_FOUND));
            return (false);
        }


        // update time of last access -> prevent timeout
        sessioninfo.setLastAccessedTime (System.currentTimeMillis ());
        return(true);
    }

	/**
	 * The ID of the registered session to which the given {@link SessionContext} belongs.
	 * 
	 * @param context
	 *        The context to look up, e.g. {@link ThreadContextManager#getSession()} for the session
	 *        of the current request. May be {@code null}.
	 * @return The ID of the session, or {@code null} if the given context belongs to no registered
	 *         session (e.g. the context of a system thread).
	 */
	public String getSessionId(SessionContext context) {
		if (context == null) {
			return null;
		}
		for (Map.Entry<String, Registration> entry : _sessionMap.entrySet()) {
			if (entry.getValue().context() == context) {
				return entry.getKey();
			}
		}
		return null;
	}

	/**
	 * Returns the User object associated to the given session
	 *
	 * <p>
	 * The result is the anonymous user for a session of a visitor who has not logged in. For the
	 * user actually logged in with a request, see {@link #getLoggedInUser(HttpServletRequest)}.
	 * </p>
	 *
	 * @param sessionid
	 *        a Session ID
	 *
	 * @return the user which is associated with the given session id
	 */
	public Person getUser(String sessionid) {
		SessionInfo sessioninfo = info(sessionid);

        //if no session info found for the given session id

        if (sessioninfo == null) {
            return (null);
        }
        else {
            return sessioninfo.getUser ();
        }
    }

	/**
	 * Information about the client host.
	 * 
	 * @return A comma-separated list starting with {@link HttpServletRequest#getRemoteHost()} and
	 *         optionally followed by request headers identifying the client in case of a proxy
	 *         deployment.
	 */
    public String getClientIP (String sessionid) {
		SessionInfo sessioninfo = info(sessionid);

        //if no session data found for the given session id
        if (sessioninfo == null) {
            return (null);
        }
        else {
            return sessioninfo.getClientIP ();
        }
    }

	/**
	 * Returns the creation time of the clients session
	 * 
	 * @param sessionid
	 *        a Session ID
	 * 
	 * @return the creation time of the clients session as {@link Date} representation. null if the
	 *         given session id is unknown
	 */
	public Date getCreationTime(String sessionid) {
		SessionInfo sessioninfo = info(sessionid);

        //if no session data found for the given session id
        if (sessioninfo == null) {
            return (null);
        }
        else {
			return new Date(sessioninfo.getCreationTime());
        }
    }

	/**
	 * Returns the last access time of the clients session
	 * 
	 * @param sessionid
	 *        a Session ID
	 * 
	 * @return the last access time of the clients session as {@link Date} representation. null if
	 *         the given session id is unknown
	 */
	public Date getLastAccessedTime(String sessionid) {
		SessionInfo sessioninfo = info(sessionid);

		// if no session data found for the given session id
		if (sessioninfo == null) {
			return (null);
		} else {
			return new Date(sessioninfo.getLastAccessedTime());
		}
	}

    /**
     * Returns all session IDs which have been stored so far
     * that means all users logged in ;)
     *
     * @return    All session IDs as Enumeration of Strings
     */
	public Collection<String> getSessionIDs() {
		return new ArrayList<>(_sessionMap.keySet());
    }

	/**
	 * The number of different users with at least one session on this cluster node.
	 *
	 * <p>
	 * Visitors who have not logged in are not counted.
	 * </p>
	 */
	public int getLoggedInUserCount() {
		return ThreadContext.inSystemContext(SessionService.class, () -> {
			PersonManager personManager = PersonManager.getManager();
			Set<ObjectKey> users = new HashSet<>();
			for (Registration registration : _sessionMap.values()) {
				Person user = registration.info().getUser();
				if (user != null && user.isAlive() && !personManager.isAnonymous(user)) {
					users.add(user.tId());
				}
			}
			return users.size();
		});
	}

	/**
	 * Logs the given user in for the whole session of the given request.
	 *
	 * <p>
	 * If the request has a session that is registered with this service, the {@link HttpSession}
	 * and its {@link TLSessionContext} are kept. The user becomes the
	 * {@link TLSessionContext#getOriginalUser() original user} of the session and is set on all its
	 * {@link TLSessionContext#getSubSessions() sub-sessions}, which also take the user's locale. The
	 * sub-session of the current interaction, if any, gets the session context and the user as
	 * well. A window that shows content of the previous user rebuilds it for the given user on its
	 * next reload: windows of the session's {@link TLSessionContext#getHandlersRegistry() handlers
	 * registry} belonging to another user are
	 * {@link ContentHandlersRegistry#dropWindowsOfOtherUsers(TLSessionContext, Person) dropped}
	 * together with their sub-sessions.
	 * </p>
	 *
	 * <p>
	 * All sub-sessions receiving the user and the current interaction are moved to the current
	 * revision of the knowledge base before the account is checked, and read at it afterwards.
	 * They see everything committed before or during the login, including an account created or
	 * changed by the login itself.
	 * </p>
	 *
	 * <p>
	 * As protection against session fixation, the session ID is changed with
	 * {@link HttpServletRequest#changeSessionId()}. The session stays registered under the new ID
	 * with the given user, and the login is announced to the {@link UserEventListener}s under the
	 * new ID. Before, the logout of the previous user of the session is announced under the former
	 * ID, while the session is still registered under it, which ends the login record of the
	 * previous user. The session itself continues; a listener telling a session end from this case
	 * finds the session still registered with {@link #getUser(String)}.
	 * </p>
	 *
	 * <p>
	 * If the request has a session that is not registered with this service, its ID is changed, and
	 * a {@link TLSessionContext} for the given user is installed in it and registered. If the
	 * request has no session, a session is created for the given user.
	 * </p>
	 *
	 * @param request
	 *        The current request.
	 * @param response
	 *        The current response, which receives the cookie with the session ID.
	 * @param aUser
	 *        The user to log in.
	 * @return The session of the request.
	 * @throws Login.AccountLockedException
	 *         If the user is {@link Person#isLocked() locked}. The session is left unchanged.
	 */
	@FrameworkInternal
	public HttpSession loginUser(HttpServletRequest request, HttpServletResponse response, Person aUser) {
		return login(request, response, aUser, this::assignToSession);
	}

	/**
	 * Logs the given user in within the window of the current request, keeping the session and its
	 * other windows.
	 *
	 * <p>
	 * The {@link HttpSession} and its {@link TLSessionContext} are kept. The user is set on the
	 * {@link TLSubSessionContext} of the current interaction, which also takes the user's locale,
	 * and becomes the {@link TLSessionContext#getOriginalUser() original user} of the session, so
	 * that a window opened later starts with that user. All other sub-sessions of the session keep
	 * their user.
	 * </p>
	 *
	 * <p>
	 * The sub-session receiving the user and the current interaction are moved to the current
	 * revision of the knowledge base before the account is checked, and read at it afterwards.
	 * They see everything committed before or during the login, including an account created or
	 * changed by the login itself.
	 * </p>
	 *
	 * <p>
	 * The session ID is changed and the logout and login are announced as for
	 * {@link #loginUser(HttpServletRequest, HttpServletResponse, Person)}: the session and its other
	 * windows continue.
	 * </p>
	 *
	 * <p>
	 * If the request has no session that is registered with this service, the call is equivalent to
	 * {@link #loginUser(HttpServletRequest, HttpServletResponse, Person)}.
	 * </p>
	 *
	 * <p>
	 * Whether the user may log in at all (e.g. in maintenance mode) is checked by the caller, see
	 * {@link Login#checkMayLogIn(Person)}. Only a {@link Person#isLocked() locked} user is refused
	 * here as well.
	 * </p>
	 *
	 * @param request
	 *        The current request. Its session, if registered, must be the session of the
	 *        {@link TLSubSessionContext} installed in the current interaction.
	 * @param response
	 *        The current response, which receives the cookie with the changed session ID.
	 * @param user
	 *        The user to log in.
	 * @return The session of the request.
	 * @throws IllegalStateException
	 *         If the session of the request is registered, but the current interaction has no
	 *         sub-session of that session installed.
	 * @throws Login.AccountLockedException
	 *         If the user is {@link Person#isLocked() locked}. The session is left unchanged.
	 */
	public HttpSession loginUserInWindow(HttpServletRequest request, HttpServletResponse response, Person user) {
		return login(request, response, user, this::assignToWindow);
	}

	/**
	 * Logs the given user in, changing the ID of an existing session.
	 *
	 * <p>
	 * For a session that is registered with this service, the sub-sessions receiving the user and
	 * the current interaction are moved to the current revision before the account is checked, so
	 * that an account created or changed by the login itself is read at a revision that contains
	 * it.
	 * </p>
	 *
	 * @param assignment
	 *        Sets the user in a session that is registered with this service.
	 */
	private HttpSession login(HttpServletRequest request, HttpServletResponse response, Person user,
			UserAssignment assignment) {
		if (user == null) {
			throw new NullPointerException("Given User is null.");
		}

		HttpSession session = request.getSession(false);
		if (session == null) {
			Login.checkNotLocked(user);
			return getNewSessionForUser(request, response, user);
		}

		String oldId = session.getId();
		Registration registration = _sessionMap.get(oldId);
		if (registration == null) {
			Login.checkNotLocked(user);
			request.changeSessionId();
			return getNewSessionForUser(request, response, user);
		}

		TLSessionContext sessionContext = registration.context();
		Runnable setUser = assignment.prepare(sessionContext, user);
		Login.checkNotLocked(user);

		sendEvent(oldId, registration.info().getUser(), user, UserEvent.EventType.LOGGED_OUT);

		String newId = request.changeSessionId();
		setSecureSessionCookie(request, response, session);

		((DefaultSessionContext) sessionContext).setOriginalUser(user);
		setUser.run();

		reRegister(oldId, new Registration(createSessionInfo(session, request, user), session, sessionContext));

		sendEvent(newId, user, user, UserEvent.EventType.LOGGED_IN);
		return session;
	}

	/**
	 * Sets a user logging in in the sub-sessions of a session that is registered with this service.
	 */
	private interface UserAssignment {

		/**
		 * Checks whether the given user can be set in the given session and moves the sub-sessions
		 * receiving the user and the current interaction to the current revision.
		 *
		 * <p>
		 * The move happens before the account of the user is read, so that an account created or
		 * changed by the login itself is visible to the check and to the sub-sessions.
		 * </p>
		 *
		 * @return The operation setting the user in the sub-sessions, executed after the account
		 *         has been checked and the session ID has changed.
		 */
		Runnable prepare(TLSessionContext sessionContext, Person user);

	}

	/**
	 * {@link UserAssignment} setting the user in all sub-sessions of the session and in the
	 * sub-session of the current interaction, which read at the current revision afterwards.
	 */
	private Runnable assignToSession(TLSessionContext sessionContext, Person user) {
		for (TLSubSessionContext subSession : sessionContext.getSubSessions().values()) {
			HistoryUtils.moveToCurrentRevision(subSession);
		}
		InteractionContext currentInteraction = ThreadContextManager.getInteraction();
		if (currentInteraction != null
			&& currentInteraction.getSubSessionContext() instanceof TLSubSessionContext currentSubSession) {
			moveToCurrentRevision(currentSubSession);
		}

		return () -> {
			sessionContext.getHandlersRegistry().dropWindowsOfOtherUsers(sessionContext, user);

			for (TLSubSessionContext subSession : sessionContext.getSubSessions().values()) {
				subSession.setPerson(user);
			}

			InteractionContext interaction = ThreadContextManager.getInteraction();
			if (interaction != null) {
				SubSessionContext current = interaction.getSubSessionContext();
				if (current != null) {
					if (current.getSessionContext() != sessionContext) {
						current.setSessionContext(sessionContext);
					}
					if (current instanceof TLSubSessionContext tlCurrent) {
						tlCurrent.setPerson(user);
					} else {
						current.setCurrentLocale(sessionContext.getLocale(user));
					}
				}
				interaction.installSessionContext(sessionContext);
			}
		};
	}

	/**
	 * {@link UserAssignment} setting the user in the sub-session of the current interaction only,
	 * which reads at the current revision afterwards.
	 *
	 * @throws IllegalStateException
	 *         If the current interaction has no sub-session of the given session installed.
	 */
	private Runnable assignToWindow(TLSessionContext sessionContext, Person user) {
		InteractionContext interaction = ThreadContextManager.getInteraction();
		SubSessionContext subSession = interaction == null ? null : interaction.getSubSessionContext();
		if (!(subSession instanceof TLSubSessionContext window) || window.getSessionContext() != sessionContext) {
			throw new IllegalStateException("No window of the session installed in the current interaction.");
		}
		moveToCurrentRevision(window);
		return () -> window.setPerson(user);
	}

	/**
	 * Moves the sub-session of the current interaction and the interaction itself to the current
	 * revision, also if the interaction has already read at an older revision.
	 */
	private static void moveToCurrentRevision(TLSubSessionContext currentSubSession) {
		HistoryManager hm = PersistencyLayer.getKnowledgeBase().getHistoryManager();
		HistoryUtils.updateSessionAndInteractionRevision(hm, currentSubSession,
			HistoryUtils.moveToCurrentRevision(currentSubSession));
	}

	/**
	 * Registers a session under its current ID that was registered under the given former ID.
	 *
	 * <p>
	 * The session continues, so no logout is announced for the former registration.
	 * </p>
	 */
	private void reRegister(String formerId, Registration registration) {
		_sessionMap.put(registration.info().getSessionId(), registration);
		_sessionMap.remove(formerId);
	}

	/**
	 * Installs a {@link TLSessionContext} for the given user in the session of the given request
	 * and registers the session, creating the session if the request has none.
	 *
	 * @param request
	 *        The request to get the session from.
	 * @param response
	 *        The current response.
	 * @param aUser
	 *        The user for which the session is registered.
	 * @exception NullPointerException
	 *            if the given user is null
	 *
	 * @return The session of the request.
	 */
    private HttpSession getNewSessionForUser (HttpServletRequest request, 
			HttpServletResponse response, Person aUser) {
        //checking if the given user is null. If so return null.       
        if (aUser == null)  {
			Logger.error("[getNewSessionForUser] Given User is null.", SessionService.class);
            throw new NullPointerException("Given User is null.");
        }
        
		// Create a new session, if none does exist yet.
		HttpSession session = request.getSession(true);
		
		setSecureSessionCookie(request, response, session);

		TLSessionContext sessionContext = installSession(aUser, session, request);
        
        this.putSession (session, aUser, request, sessionContext);            

		sendEvent(session.getId(), aUser, aUser, UserEvent.EventType.LOGGED_IN);

        return (session);
    }

	/**
	 * Sends the cookie of the given session with the <code>HttpOnly</code> option (and the
	 * <code>Secure</code> option, if HTTPS is used), if {@link #getSecureSessionCookie()} is
	 * configured.
	 */
	private void setSecureSessionCookie(HttpServletRequest request, HttpServletResponse response,
			HttpSession session) {
		if (!getSecureSessionCookie()) {
			return;
		}
		setSessionCookie(request, response, session.getId());
	}

	/**
	 * Sends the {@link #secureSessionCookie(HttpServletRequest, String) secured cookie} of the
	 * session with the given ID in place of a session cookie the response already sends; the other
	 * cookies of the response stay.
	 */
	static void setSessionCookie(HttpServletRequest request, HttpServletResponse response, String sessionId) {
		String prefix = sessionCookieName(request.getServletContext().getSessionCookieConfig()) + "=";
		List<String> others = new ArrayList<>();
		for (String header : response.getHeaders(SET_COOKIE_HEADER)) {
			if (!header.stripLeading().startsWith(prefix)) {
				others.add(header);
			}
		}
		response.setHeader(SET_COOKIE_HEADER, secureSessionCookie(request, sessionId));
		for (String other : others) {
			response.addHeader(SET_COOKIE_HEADER, other);
		}
	}

	/**
	 * The value of the header <code>Set-Cookie</code> that sends the cookie of the session with the
	 * given ID with the <code>HttpOnly</code> option, and the <code>Secure</code> option if HTTPS is
	 * used or the application configures its session cookie as secure
	 * (<code>session-config/cookie-config/secure</code> in <code>web.xml</code>, for a server behind a
	 * proxy that ends HTTPS).
	 *
	 * <p>
	 * The cookie has the name the application configures for its session cookie
	 * (<code>session-config/cookie-config/name</code> in <code>web.xml</code>), else
	 * {@value #DEFAULT_SESSION_COOKIE_NAME}. Several applications on one host share the cookies of
	 * the browser for that host; with names of their own, the login of one does not replace the
	 * session cookie of another.
	 * </p>
	 *
	 * <p>
	 * The path, the domain, the maximum age and any further attribute the application configures for
	 * its session cookie (such as <code>SameSite</code>, <code>cookie-config/attribute</code>) are
	 * sent as configured. Without a configured path, the cookie is sent for the context path.
	 * <code>HttpOnly</code> is always sent: it is what this cookie is for.
	 * </p>
	 */
	static String secureSessionCookie(HttpServletRequest request, String sessionId) {
		SessionCookieConfig cookieConfig = request.getServletContext().getSessionCookieConfig();
		boolean secure = "https".equalsIgnoreCase(request.getScheme()) || cookieConfig.isSecure();

		// Ticket #8127: Workaround for pre Servlet 3.0 applications: Ensure that the session
		// cookie cannot be stolen with injected JavaScript. Note: The HttpOnly flag seems only
		// to be honored, if combined with the path attribute.
		StringBuilder cookieBuffer = new StringBuilder();
		cookieBuffer.append(sessionCookieName(cookieConfig));
		cookieBuffer.append('=');
		cookieBuffer.append(sessionId);
		cookieBuffer.append("; Path=");
		String path = cookieConfig.getPath();
		if (path != null) {
			cookieBuffer.append(path);
		} else {
			// An application at the root of the server has the empty context path. An empty Path
			// attribute is the folder of the requested page for the browser, which would not send
			// the cookie to the other paths of the application.
			String contextPath = request.getContextPath();
			cookieBuffer.append(contextPath.isEmpty() ? "/" : contextPath);
		}
		String domain = cookieConfig.getDomain();
		if (domain != null) {
			cookieBuffer.append("; Domain=").append(domain);
		}
		int maxAge = cookieConfig.getMaxAge();
		if (maxAge >= 0) {
			cookieBuffer.append("; Max-Age=").append(maxAge);
		}
		cookieBuffer.append("; HttpOnly");
		if (secure) {
			cookieBuffer.append("; Secure");
		}
		for (Map.Entry<String, String> attribute : cookieConfig.getAttributes().entrySet()) {
			String attributeName = attribute.getKey();
			if (WRITTEN_COOKIE_ATTRIBUTES.contains(attributeName.toLowerCase(Locale.ROOT))) {
				continue;
			}
			cookieBuffer.append("; ").append(attributeName);
			String value = attribute.getValue();
			if (value != null && !value.isEmpty()) {
				cookieBuffer.append('=').append(value);
			}
		}
		return cookieBuffer.toString();
	}

	private static String sessionCookieName(SessionCookieConfig cookieConfig) {
		String name = cookieConfig.getName();
		return name == null ? DEFAULT_SESSION_COOKIE_NAME : name;
	}

	/**
	 * Installs a new {@link TLSessionContext} for the given user in the given session and in the
	 * current interaction.
	 *
	 * <p>
	 * The language of the given request is negotiated once and kept as
	 * {@link TLSessionContext#getRequestLocale() request language} of the session, the language of
	 * every user without an own account language in this session.
	 * </p>
	 */
	private TLSessionContext installSession(Person aUser, HttpSession session, HttpServletRequest request) {
		DefaultSessionContext context = (DefaultSessionContext) _threadContextManager.newSessionContext(session);
		Person person = aUser;
		context.setOriginalUser(person);
		context.setRequestLocale(HTMLUtil.getLocale(request));
		session.setAttribute(CONTEXT_NAME, context);
		// install new context in current subsession and interaction.
		InteractionContext interaction = ThreadContextManager.getInteraction();
		if (interaction != null) {
			SubSessionContext subsession = interaction.getSubSessionContext();
			if (subsession != null) {
				subsession.setSessionContext(context);

				subsession.setCurrentLocale(context.getLocale(aUser));
			}
			interaction.installSessionContext(context);
		}
		return context;
	}

    /**
     * Puts a new Session into the session map.
     */
	private void putSession(HttpSession session, Person aUser, HttpServletRequest aRequest,
			TLSessionContext sessionContext) {
		SessionInfo sessioninfo = createSessionInfo(session, aRequest, aUser);

		sessionContext.addHttpSessionBindingListener(this);

        //storing session id and session info in session map
		_sessionMap.put(session.getId(), new Registration(sessioninfo, session, sessionContext));
    }

	@Override
	public void valueBound(HttpSessionBindingEvent event) {
		// Ignore.
	}

	/**
	 * Session is invalidated, go and notify the {@link SessionService}.
	 * 
	 * @param event
	 *        The thrown event.
	 */
	@Override
	public void valueUnbound(HttpSessionBindingEvent event) {
		String sessionId = event.getSession().getId();
		invalidateSession(sessionId);
	}

    /**
     * Creates a new SessionInfo Object for the given HTTP session,
     * request and User.
     *
     * @param    aRequest    ???
     * @param    session     ???
     * @param    aUser       ???
     *
     * @return a new SessionInfo
     */
	private SessionInfo createSessionInfo(HttpSession session, HttpServletRequest aRequest, Person aUser) {

        //preparing SessionInfo...this is what is stored for each session
        //in the session map, which is only used in this class
        SessionInfo sessioninfo = new SessionInfo ();

		sessioninfo.setUser(aUser);

		sessioninfo.setClientIP(clientHost(aRequest));
        sessioninfo.setCreationTime         (session.getCreationTime ());
        sessioninfo.setMaximumInactiveTime  (session.getMaxInactiveInterval ());
        sessioninfo.setSessionId            (session.getId());

        return (sessioninfo);
    }

	/**
	 * Retrieves information about the client accessing this web application.
	 */
	public static String clientHost(HttpServletRequest request) {
		String result = request.getRemoteHost();
		result = addHeader(result, request, "X-Forwarded-For");
		result = addHeader(result, request, "X-Forwarded");
		result = addHeader(result, request, "Forwarded");
		return result;
	}

	private static String addHeader(String result, HttpServletRequest request, String header) {
		Enumeration<String> forwardedFor = request.getHeaders(header);
		while (forwardedFor.hasMoreElements()) {
			result += ", " + header + ": " + forwardedFor.nextElement();
		}
		return result;
	}

    /**
     * Removes the given session from our map.
     *
     * @param    session    The session to be removed.
     */
	private void removeSession(HttpSession session) {
        this.removeSession (session.getId ());
    }

    /**
     * Removes the given session from our map.
     *
     * @param  sessionid ID of the the session to be removed.
     */
	private void removeSession(String sessionid) {
        
		Registration registration = _sessionMap.remove(sessionid);
		if (registration == null) {
			return;
		}
		SessionInfo sessioninfo = registration.info();

		Person theRemovedUser = sessioninfo.getUser();
		{
			Person theRemovingUser = null;
            TLContext     context            = TLContext.getContext();
            if (context != null) {
				theRemovingUser = context.getPerson();
            }
           
            if(theRemovingUser == null) {
                theRemovingUser = theRemovedUser; 
            }
            else if (!theRemovingUser.equals(theRemovedUser)) {
				// The removed user may already be deleted, use the name stored in the session info.
				Logger.warn(sessioninfo.getUserName()
                            + " was removed by "
					+ theRemovingUser.getName(), this);
            }
	
			sendEvent(sessionid, theRemovedUser, theRemovingUser, UserEvent.EventType.LOGGED_OUT);
        }
    }

	private void sendEvent(String sessionid, Person passiveUser, Person activeUser,
			UserEvent.EventType mode) {
		if (_userEventListeners.isEmpty()) {
			return;
		}
		UserEvent event = new UserEvent(passiveUser, activeUser, sessionid, this.getClientIP(sessionid), mode);
		for (UserEventListener consumer : _userEventListeners) {
			try {
				consumer.notifyUserEvent(event);
			} catch (Throwable ex) {
				if (ex instanceof VirtualMachineError) {
					throw ex;
				}
				// The session is already established or ended. A failing listener (e.g. one that
				// records the login and cannot commit) must not leave it half logged in.
				Logger.error("Failed to announce " + mode + " to user event listener '"
					+ consumer.getClass().getName() + "'.", ex, SessionService.class);
			}
		}
	}

    /**
     * Checks if a session has been invalidated (e.g. in cause of timeout).
     *
     * @param    session    The session to verify.
     * @return   true if the given session is valid, false otherwise.
     */
	private boolean sessionIsValid(HttpSession session) {
        //we simply try to get the creation time of the session.
        //if the session has been invalidated in the meantime
        //this call should throw an illegalStateException

        try {
            /* long creation_time = */ session.getCreationTime ();            

            return (true);
        }
        catch (IllegalStateException ise) {
            return (false);
        }
    }

    /**
	 * The singleton {@link SessionService} instance.
	 */
    public static SessionService getInstance () {
		return Module.INSTANCE.getImplementationInstance();
    }
    
	@Override
	protected void startUp() {
		super.startUp();
		_kb = PersistencyLayer.getKnowledgeBase();
		_kb.addUpdateListener(_accountListener);
	}

	@Override
	protected void shutDown() {
		if (_kb != null) {
			_kb.removeUpdateListener(_accountListener);
			_kb = null;
		}
		/* The HTTP sessions are invalidated, not only removed: their contexts hold objects of the
		 * knowledge base that is shut down together with this service, e.g. during a restart of the
		 * persistency layer, and must not be used by a later request. */
		for (String sessionId : new ArrayList<>(_sessionMap.keySet())) {
			try {
				terminateSession(sessionId);
			} catch (RuntimeException ex) {
				// The service must shut down completely, also when the logout of one session cannot
				// be processed.
				Logger.error("Failed to end session '" + sessionId + "' on shutdown.", ex, SessionService.class);
			}
		}
		_sessionMap.clear();
		super.shutDown();
	}
	
	/**
	 * Returns the <i>TopLogic</i> representation for the given {@link HttpSession session}.
	 * 
	 * @return <code>null</code> iff no {@link TLSessionContext} available for the given
	 *         {@link HttpSession}.
	 */
	public TLSessionContext getSession(HttpSession session) {
		return (TLSessionContext) session.getAttribute(CONTEXT_NAME);
	}

	/**
	 * @see Config#getSecureSessionCookie()
	 */
	public boolean getSecureSessionCookie() {
		return getConfig().getSecureSessionCookie();
	}

	/**
	 * A session registered in the session map.
	 * 
	 * @param info
	 *        Information about the session.
	 * @param session
	 *        The session itself.
	 * @param context
	 *        The {@link TLSessionContext} installed in the session.
	 */
	private record Registration(SessionInfo info, HttpSession session, TLSessionContext context) {
		// Pure data.
	}

	/**
	 * Module for instantiation of the {@link SessionService}.
	 */
	public static class Module extends TypedRuntimeModule<SessionService> {

		/** Singleton for this module. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<SessionService> getImplementation() {
			return SessionService.class;
		}

	}
}
