/*
 * SPDX-FileCopyrightText: 2002 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.accesscontrol;

import java.util.Set;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.base.administration.MaintenanceWindowManager;
import com.top_logic.base.security.device.interfaces.AuthenticationDevice;
import com.top_logic.base.security.password.hashing.PasswordHashingService;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.exception.I18NException;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.AuthenticationCategory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.monitor.FailedLogin;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.mig.html.layout.ComponentName;
import com.top_logic.mig.html.layout.QualifiedComponentNameConstraint;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.BoundRole;
import com.top_logic.tool.boundsec.CommandGroupReference;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.tool.boundsec.wrap.PersBoundComp;
import com.top_logic.tool.boundsec.wrap.SecurityComponentCache;
import com.top_logic.util.Resources;


/**
 * Central service that authenticates users and grants access to the application.
 *
 * @author    <a href="mailto:mer@top-logic.com">Michael Eriksson</a>
 */
@ServiceDependencies(CommandGroupRegistry.Module.class)
@Label("Login")
@ServiceCategory.Of(AuthenticationCategory.class)
public class Login extends ConfiguredManagedClass<Login.Config> {

	/**
	 * Configuration options for {@link Login}.
	 */
	public interface Config extends ConfiguredManagedClass.Config<Login> {

		/**
		 * Whether to log failed attempts to log in.
		 */
		@Name("log-failed-logins")
		boolean getLogFailedLogins();

		/**
		 * The {@link PasswordHashingService} to use.
		 */
		@ItemDefault
		@ImplementationClassDefault(PasswordHashingService.class)
		@Name("password-hashing")
		PolymorphicConfiguration<? extends PasswordHashingService> getPasswordHashing();

		/**
		 * Component name that allows switching off maintenance mode.
		 * 
		 * <p>
		 * Users that are privileged on this component can login even if maintenance mode is
		 * enabled.
		 * </p>
		 * 
		 * @see #getCommandGroupLeavingMaintenanceMode()
		 */
		@Name("component-leaving-maintenance-mode")
		@Nullable
		@Constraint(QualifiedComponentNameConstraint.class)
		ComponentName getComponentLeavingMaintenanceMode();

		/**
		 * {@link SimpleBoundCommandGroup Name of command group} that is used to
		 * {@link #getComponentLeavingMaintenanceMode() switch off maintenance mode}.
		 */
		@Name("command-group-leaving-maintenance-mode")
		@FormattedDefault(SimpleBoundCommandGroup.WRITE_NAME)
		CommandGroupReference getCommandGroupLeavingMaintenanceMode();

		/**
		 * Configuration of a {@link LoginHook} which is instantiated to perform additional
		 *         checks during the login process. May be <code>null</code>.
		 */
		PolymorphicConfiguration<? extends LoginHook> getLoginHook();

	}

	/**
	 * A {@link RuntimeException} indicating that the access was denied. This class is used if no
	 * error occurred. It should therefore not be treated as an error.
	 * 
	 * @see LoginFailedException If the access was not simply denied but the check failed with an
	 *      exception.
	 */
	public static class LoginDeniedException extends RuntimeException {

		private final ResKey _reason;

		/**
		 * @param message
		 *        Must not be <code>null</code>.
		 */
		public LoginDeniedException(String message) {
			this(null, message);
		}

		/**
		 * Creates a {@link LoginDeniedException} with a reason to show the user.
		 *
		 * @param reason
		 *        See {@link #getReason()}.
		 * @param message
		 *        The technical message for the log. Must not be <code>null</code>.
		 */
		public LoginDeniedException(ResKey reason, String message) {
			super(message);
			assert message != null;
			_reason = reason;
		}

		/**
		 * @param cause
		 *        Must not be <code>null</code> and must have a {@link Throwable#getMessage()
		 *        message} that is not <code>null</code>.
		 */
		public LoginDeniedException(Throwable cause) {
			super(causeMessage(cause), cause);
			_reason = null;
		}

		private static String causeMessage(Throwable cause) {
			assert cause != null;
			String result = cause.getMessage();
			assert result != null;
			return result;
		}

		/**
		 * @param message
		 *        Must not be <code>null</code>.
		 * @param cause
		 *        Must not be <code>null</code>.
		 */
		public LoginDeniedException(String message, Throwable cause) {
			super(message, cause);
			assert message != null;
			assert cause != null;
			_reason = null;
		}

		/**
		 * The reason of the denial to tell the user, <code>null</code> if the user only learns that
		 * the login failed.
		 *
		 * <p>
		 * A reason must not disclose anything an attacker could use, e.g. whether an account
		 * exists for a login whose identity is not established. Details belong into the
		 * {@link #getMessage() message} for the log.
		 * </p>
		 */
		public ResKey getReason() {
			return _reason;
		}

	}

	/**
	 * A {@link LoginDeniedException} reporting that an external authentication has verified the
	 * identity of a user, but this application has no account for the name that was authenticated.
	 * 
	 * <p>
	 * The distinction matters for the answer given to the user: the user is who they claim to be, so
	 * the application may say that the account is missing and whom to ask for it, instead of
	 * offering the login mask again. Denials in which the identity is not established (a wrong
	 * password, for example) must stay {@link LoginDeniedException}s, since a distinct answer would
	 * disclose whether an account exists.
	 * </p>
	 * 
	 * @see ExternalUserMapping#findAccount(String)
	 */
	public static class UnknownAccountException extends LoginDeniedException {

		private final String _loginName;

		/**
		 * Creates a {@link UnknownAccountException}.
		 * 
		 * @param loginName
		 *        See {@link #getLoginName()}.
		 * @param message
		 *        Must not be <code>null</code>.
		 */
		public UnknownAccountException(String loginName, String message) {
			super(message);
			_loginName = loginName;
		}

		/**
		 * The name the external authentication system has authenticated, for which this application
		 * has no (alive) account.
		 */
		public String getLoginName() {
			return _loginName;
		}

	}

	/**
	 * A {@link LoginDeniedException} reporting that the account logging in may never log in: it is
	 * {@link Person#isLocked() locked}, or it is an {@link Person#isAgentAccount() agent account}.
	 *
	 * <p>
	 * Its {@link #getReason() reason} tells the user which of the two applies. It is thrown only
	 * after the identity of the user is established (e.g. the password was verified), so that the
	 * answer does not disclose the state of an account to someone who does not own it.
	 * </p>
	 *
	 * @see Login#checkNotLocked(Person)
	 * @see Login#checkMayLogIn(Person)
	 */
	public static class AccountLockedException extends LoginDeniedException {

		/**
		 * Creates a {@link AccountLockedException} for the given locked account.
		 */
		public AccountLockedException(Person account) {
			this(I18NConstants.ERROR_ACCOUNT_LOCKED, "Account '" + account.getName() + "' is locked.");
		}

		AccountLockedException(ResKey reason, String message) {
			super(reason, message);
		}

	}

	/**
	 * A {@link RuntimeException} indicating that the login has failed because of an error. Use this
	 * if the access was not simply denied, but the check failed unexpected.
	 * 
	 * @see LoginDeniedException If the access was simply denied.
	 */
	public static class LoginFailedException extends RuntimeException {

		/**
		 * @param message
		 *        Must not be <code>null</code>.
		 */
		public LoginFailedException(String message) {
			super(message);
			assert message != null;
		}

		/**
		 * @param cause
		 *        Must not be <code>null</code> and must have a {@link Throwable#getMessage()
		 *        message} that is not <code>null</code>.
		 */
		public LoginFailedException(Throwable cause) {
			super(causeMessage(cause), cause);
		}

		private static String causeMessage(Throwable cause) {
			assert cause != null;
			String result = cause.getMessage();
			assert result != null;
			return result;
		}

		/**
		 * @param message
		 *        Must not be <code>null</code>.
		 * @param cause
		 *        Must not be <code>null</code>.
		 */
		public LoginFailedException(String message, Throwable cause) {
			super(message, cause);
			assert message != null;
			assert cause != null;
		}

	}

	/** Maximum number of Input accepted for login / password */
    public final static int MAXINPUT_LEN  = 256;

    /** Name of Request Attribute for username */
    public final static String USER_NAME = "username";

    /** Name of Request Attribute for password */
    public final static String PASSWORD  = "password";

    /**
	 * @see #getAllowedGroups()
	 */
	private Set<Group> allowedGroups = null;

	/** Flag indicating to log failed logins. */
	private boolean logFailedLogins = false;

	private final PasswordHashingService _passwordHashing;

	private final ComponentName _componentLeavingMaintenanceMode;

	private final BoundCommandGroup _commandGroupLeavingMaintenanceMode;

	private LoginHook _loginHook;

	/**
	 * Creates a {@link Login} from configuration.
	 */
	public Login(InstantiationContext context, Config config) {
		super(context, config);
		logFailedLogins = config.getLogFailedLogins();
		_passwordHashing = context.getInstance(config.getPasswordHashing());

		_componentLeavingMaintenanceMode = config.getComponentLeavingMaintenanceMode();
		CommandGroupReference ref = config.getCommandGroupLeavingMaintenanceMode();
		BoundCommandGroup leavingCommandGoup;
		if (ref == null) {
			leavingCommandGoup = null;
		} else {
			leavingCommandGoup = ref.resolve();
			if (leavingCommandGoup == null) {
				context.error("Unknown referenced command group: " + ref.id());
			}
		}
		_commandGroupLeavingMaintenanceMode = leavingCommandGoup;
		_loginHook = context.getInstance(config.getLoginHook());
	}

    /**
     * Delivers the description of the instance of this class.
     *
     * @return    The description for debugging.
     */
    @Override
	public String toString () {
        return this.getClass ().getName () + " [" +
        //                "name: " + this.name +
                        "]";
    }

	/**
	 * Checks whether the given combination of username and password are valid, and the user may be
	 * logged in.
	 * 
	 * <p>
	 * The actual login happens by calling
	 * {@link SessionService#loginUser(HttpServletRequest, HttpServletResponse, Person)}
	 * </p>
	 * 
	 * @param userName
	 *        The name of the user to login.
	 * @param password
	 *        The password for the user to check.
	 * @return Whether the {@link Person} with the given username is valid and may be
	 *         {@link SessionService#loginUser(HttpServletRequest, HttpServletResponse, Person)
	 *         logged in}. If <code>null</code>, then the combination of username and password does
	 *         not authorize login to the application.
	 * @throws AccountLockedException
	 *         If the password is correct, but the account is {@link Person#isLocked() locked}.
	 */
	public boolean checkUserPassword(String userName, char[] password, HttpServletRequest aRequest,
			HttpServletResponse response)
			throws InMaintenanceModeException, LoginHookFailedException, AccountLockedException {
		if (StringServices.isEmpty(userName)) {
			// don't authenticate for empty UserName
			return noLogin(userName, aRequest, FailedLogin.REASON_NO_PERSON);
		}
		if (password.length == 0) {
			// don't authenticate for empty Password
			return noLogin(userName, aRequest, FailedLogin.REASON_NO_PASSWORD);
		}
		if (userName.length() > MAXINPUT_LEN || password.length > MAXINPUT_LEN) {
			String reason = null;
			if (userName.length() > MAXINPUT_LEN) {
				Logger.warn("User name too long (" + userName.length() + ") ignored", Login.class);
				reason = FailedLogin.REASON_PERSON_TOO_LONG;
			}
			if (password.length > MAXINPUT_LEN) {
				Logger.warn("Password too long (" + password.length + ") ignored", Login.class);
				reason = reason == null ? FailedLogin.REASON_PWD_TOO_LONG : FailedLogin.REASON_BOTH_TOO_LONG;
			}
			try {
				Thread.sleep(4000); // Sleep to defer the attacker
			} catch (InterruptedException ignored) { /* ignored */
			}
			return noLogin(userName, aRequest, reason);
		}
		Person thePerson = Person.byName(userName);
		if (thePerson == null || !thePerson.isAlive()) {
			// no such person known to the system or person not longer alive
			return this.noLogin(userName, aRequest, FailedLogin.REASON_UNKNOWN_PERSON);
		}
		LoginCredentials login = LoginCredentials.fromUserAndPassword(thePerson, password);
		return this.checkLoginCredentials(login, aRequest, response);
	}

	/**
	 * Logs the specified user in for the whole session of the given request **after** a successful
	 * external authentication.
	 *
	 * <p>
	 * No further authentication is done here; the authentication is assumed to have succeeded
	 * before. Only {@link #checkMayLogIn(Person) whether the account may log in} is checked. The
	 * login itself is
	 * {@link SessionService#loginUser(HttpServletRequest, HttpServletResponse, Person)}.
	 * </p>
	 *
	 * @param aRequest
	 *        the request of the user; must not be null
	 * @param response
	 *        the current response
	 * @param aUser
	 *        the user logging in
	 * @throws Exception
	 *         if the account is locked, or the system is in maintenance mode and the user is not
	 *         member of one of the specified groups
	 */
	public void loginFromExternalAuth(HttpServletRequest aRequest, HttpServletResponse response, Person aUser)
			throws Exception {
        boolean debug = Logger.isDebugEnabled(this);
		checkMayLogIn(aUser);
        if (debug) {
			Logger.debug("Log in user " + aUser.getName(), this);
        }
        SessionService.getInstance().loginUser(aRequest, response, aUser);
    }

	/**
	 * Checks if the user can login. The login name and password are given in the
	 * {@link LoginCredentials}.
	 * 
	 * @throws InMaintenanceModeException
	 *         If the user is not allowed to login, because the system is in maintenance mode.
	 * @throws LoginDeniedException
	 *         If the user is not allowed to login because the given password is wrong, or the
	 *         password is correct but the account is locked (an {@link AccountLockedException}).
	 * @throws LoginFailedException
	 *         If checking the password fails with an (unexpected) error.
	 */
	public void checkLoginByPassword(LoginCredentials credentials)
			throws InMaintenanceModeException, LoginDeniedException, LoginFailedException {
		boolean authenticated = getAuthenticationDevice(credentials).authentify(credentials);
		if (!authenticated) {
			throw new LoginDeniedException(FailedLogin.REASON_PWD_VALIDATION_FAILED);
		}
		checkMayLogIn(credentials.getPerson());
	}

	private AuthenticationDevice getAuthenticationDevice(LoginCredentials credentials)
			throws LoginDeniedException, LoginFailedException {
		AuthenticationDevice authenticationDevice = credentials.getPerson().getAuthenticationDevice();
		if (authenticationDevice == null) {
			// Person has no device to authenticate against
			throw new LoginDeniedException(FailedLogin.REASON_NO_AUTH_DEVICE);
		}
		return authenticationDevice;
	}

	/**
	 * Attempt to login the specified user.
	 * 
	 * @param login
	 *        The user name and password information.
	 * @param aRequest
	 *        the request of the user; must not be null
	 * @param response
	 *        the current response
	 *
	 * @return true if successful, else false
	 * @throws InMaintenanceModeException
	 *         to indicate that login failed because of maintenance mode
	 * @throws LoginHookFailedException
	 *         to indicate that login failed because of configured hook
	 * @throws AccountLockedException
	 *         to indicate that the credentials are correct, but the account is locked
	 *
	 *         #author Michael Eriksson #author Thomas Richter
	 */
	public boolean checkLoginCredentials(LoginCredentials login, HttpServletRequest aRequest, HttpServletResponse response)
			throws InMaintenanceModeException, LoginHookFailedException, AccountLockedException {
		Person person = login.getPerson();
		AuthenticationDevice authDevice = person.getAuthenticationDevice();
		if (authDevice == null) {
			// Person has no device to authenticate against
			return noLogin(person, aRequest, FailedLogin.REASON_NO_AUTH_DEVICE);
		}
		try {
			boolean authenticated = authDevice.authentify(login);
			if (authenticated) {
				checkMayLogIn(person);
				checkConfiguredHook(aRequest, response);
				return true;
			} else {
				return noLogin(person, aRequest, FailedLogin.REASON_PWD_VALIDATION_FAILED);
			}
		} catch (AccountLockedException e) {
			noLogin(person, aRequest, FailedLogin.REASON_ACCOUNT_LOCKED);
			throw e;
		} catch (InMaintenanceModeException e) {
			noLogin(person, aRequest, FailedLogin.REASON_MAINTENANCE_MODE);
			throw e;
		} catch (LoginHookFailedException e) {
			noLogin(person, aRequest, FailedLogin.REASON_CONFIGURED_HOOK);
			throw e;
		} catch (Exception e) {
			Logger.error("Unable to authenticate person " + person.getName(), e, this);
			return noLogin(person, aRequest, FailedLogin.REASON_USER_NOT_VALID);
		}
	}

	private boolean noLogin(Person person, HttpServletRequest request, String reason) {
		return noLogin(person.getName(), request, reason);
	}

	private boolean noLogin(String userName, HttpServletRequest request, String reason) {
		if (logFailedLogins) {
			FailedLogin.storeNewFailedLogin(userName, SessionService.clientHost(request), reason);
		}
		return false;
	}

	private void checkConfiguredHook(HttpServletRequest aRequest, HttpServletResponse response)
			throws ServletException, LoginHookFailedException {
		if (_loginHook != null) {
			ResKey reason = _loginHook.check(aRequest, response);
			if (reason != null) {
				throw new LoginHookFailedException(reason);
			}
		}
	}

	/**
	 * Checks whether the given account may log in at all.
	 * 
	 * <p>
	 * Called on every login after the identity of the user is established: refuses a
	 * {@link #checkNotLocked(Person) locked} account, an {@link Person#isAgentAccount() agent
	 * account} and, while a maintenance window is active, an account that is not
	 * {@link #checkAllowedGroups(Person) allowed in maintenance mode}.
	 * </p>
	 *
	 * @param account
	 *        The authenticated account.
	 * @throws AccountLockedException
	 *         If the account is locked or is an agent account.
	 * @throws InMaintenanceModeException
	 *         If the account is not allowed to log in during maintenance mode.
	 */
	public void checkMayLogIn(Person account) throws AccountLockedException, InMaintenanceModeException {
		checkMayHaveSession(account);
		checkAllowedGroups(account);
	}

	/**
	 * Refuses an account that is never bound to a session: a {@link Person#isLocked() locked}
	 * account and an {@link Person#isAgentAccount() agent account}.
	 *
	 * <p>
	 * An agent account runs without a person, so nobody signs in with it. A request that names an
	 * agent account through a credential of another system, e.g. an API key of an endpoint, is no
	 * login and is checked by {@link #checkNotLocked(Person)} only.
	 * </p>
	 */
	static void checkMayHaveSession(Person account) throws AccountLockedException {
		checkNotLocked(account);
		checkNotAgentAccount(account);
	}

	/**
	 * Refuses an {@link Person#isAgentAccount() agent account}, which never logs in.
	 * 
	 * <p>
	 * The check of {@link #checkMayLogIn(Person)} for a login that changes the account it finds
	 * before that check, e.g. by linking an external identity to it or by synchronizing its groups:
	 * such a login must not change an agent account.
	 * </p>
	 * 
	 * @param account
	 *        The authenticated account.
	 * @throws AccountLockedException
	 *         If the account is an agent account.
	 */
	@FrameworkInternal
	public static void checkNotAgentAccount(Person account) throws AccountLockedException {
		if (account.isAgentAccount()) {
			throw new AccountLockedException(I18NConstants.ERROR_AGENT_ACCOUNT_LOGIN,
				"Account '" + account.getName() + "' is an agent account.");
		}
	}

	/**
	 * Refuses a {@link Person#isLocked() locked} account.
	 * 
	 * <p>
	 * The check of {@link #checkMayLogIn(Person)} that also applies to a request that authenticates
	 * an account without a login, e.g. a call of an API with a token.
	 * </p>
	 * 
	 * @param account
	 *        The authenticated account.
	 * @throws AccountLockedException
	 *         If the account is locked.
	 */
	public static void checkNotLocked(Person account) throws AccountLockedException {
		if (account.isLocked()) {
			throw new AccountLockedException(account);
		}
	}

    /**
	 * If maintenance window is active, only users in specified groups are allowed to login. This
	 * method checks the groups of the person to login.
	 * 
	 * @param aPerson
	 *        the person to authenticate
	 * @throws InMaintenanceModeException
	 *         if the check failed
	 */
	public synchronized void checkAllowedGroups(Person aPerson) throws InMaintenanceModeException {
		{
			if (allowedGroups == null) {
				return;
			}
			if (Person.isAdmin(aPerson)) {
				// Administrator may always log in.
				return;
			}
			if (Group.isMemberOfAnyGroup(aPerson, allowedGroups)) {
				// User in dedicated maintenance mode group may log in.
				return;
			}
			if (canExitMaintenanceMode(aPerson)) {
				// Users that are allowed to disable maintenance mode must be allowed to log in to
				// do that.
				return;
			}

			// Throw exception instead of returning false to indicate reason of failure;
			throw new InMaintenanceModeException(aPerson);
		}
    }

	private boolean canExitMaintenanceMode(Person aPerson) {
		if (_componentLeavingMaintenanceMode == null) {
			return false;
		}
		
		PersBoundComp securityComponent = SecurityComponentCache.getSecurityComponent(_componentLeavingMaintenanceMode);
		if (securityComponent == null) {
			Logger.error("Invalid configuration: Security component for leaving maintenance mode not found: "
				+ _componentLeavingMaintenanceMode, Login.class);
			return false;
		}
		
		if (_commandGroupLeavingMaintenanceMode == null) {
			return false;
		}

		AccessManager accessManager = AccessManager.getInstance();
		BoundObject securityRoot = BoundHelper.getInstance().getDefaultObject();
		Set<? extends BoundRole> roles = securityComponent.rolesForCommandGroup(_commandGroupLeavingMaintenanceMode);
		return accessManager.hasRole(aPerson, securityRoot, roles);
	}


    /**
     * Get an instance to work with.
     *
     * @return the instance
     *
     * #author Michael Eriksson
     */
    public static Login getInstance () {
		return Module.INSTANCE.getImplementationInstance();
    }

	/**
	 * Returns the configuration of the {@link Login}.
	 */
	public Config getConfiguration() {
		return getConfig();
	}

	/**
	 * Returns the {@link PasswordHashingService} of the application.
	 */
	public PasswordHashingService getPasswordHashingService() {
		return _passwordHashing;
	}

    /**
	 * Only persons who are member of a group within this set are allowed to log in.
	 * 
	 * <p>
	 * May be <code>null</code> to indicate that all persons are allowed to log in, may be empty to
	 * indicate that no one are allowed to log in.
	 * </p>
	 * 
	 * @return a set of {@link Group}s, whose members are allowed to login only, or
	 *         <code>null</code> to allow each user to log-in.
	 */
    public synchronized Set getAllowedGroups() {
        return allowedGroups;
    }

    /**
	 * Sets the groups, whose members are allowed to login only
	 *
	 * @param allowedGroups
	 *        the Set, whose members are allowed to login only
	 * @see #allowedGroups
	 */
	public synchronized void setAllowedGroups(Set<Group> allowedGroups) {
        this.allowedGroups = allowedGroups;
    }

	/**
	 * Checks whether the password for the user with the given name is valid and not expired.
	 * 
	 * <p>
	 * Note: Is is not checked that the user can be authorized with the given password.
	 * </p>
	 * 
	 * @see #isPasswordValidAndNotExpired(char[], Person)
	 */
	public static boolean isPasswordValidAndNotExpired(char[] password, String userName) {
		return isPasswordValidAndNotExpired(password, Person.byName(userName));
	}

	/**
	 * Checks whether the password for the given user is valid and not expired.
	 * 
	 * <p>
	 * Note: Is is not checked that the user can be authorized with the given password.
	 * </p>
	 */
	public static boolean isPasswordValidAndNotExpired(char[] password, Person account) {
		try{
			AuthenticationDevice device = account.getAuthenticationDevice();
			if (device == null) {
				// No password change possible, cannot request for a password update.
				return true;
			}
	
			if (!device.allowPwdChange()) {
				// No password change possible, cannot request for a password update.
				return true;
			}
	
			return !device.isPasswordChangeRequested(account, password);
		} catch (Exception e) {
			Logger.error("Problem checking pwd validy for Person " + account.getName(), e, Login.class);
	    	return true; //do not spoil the login, though
	    }
	}

	/**
	 * Gets a I18Ned error message as reason for the failed login.
	 */
	public static String getI18NedMaintenanceMessage(String userName) {
		return Resources.getInstance().getString(getMaintenanceMessage(userName));
	}

	/**
	 * Gets a {@link ResKey} describing that login was denied by maintenance mode.
	 */
	public static ResKey getMaintenanceMessage(String userName) {
        int currentState = MaintenanceWindowManager.getInstance().getMaintenanceModeState();
        if (currentState == MaintenanceWindowManager.ABOUT_TO_ENTER_MAINTENANCE_MODE) {
			return I18NConstants.ERROR_AUTHENTICATE_MAINTENANCE_MODE_SOON.fill(userName);
        }
        else {
			return I18NConstants.ERROR_AUTHENTICATE_MAINTENANCE_MODE.fill(userName);
        }
    }


	/**
	 * Exception to indicate that login failed due to configured {@link LoginHook}.
	 */
	public static class LoginHookFailedException extends I18NException {

		/**
		 * Creates a new {@link LoginHookFailedException}.
		 */
		public LoginHookFailedException(ResKey errorKey) {
			super(errorKey);
		}

	}

    /**
     * Exception to indicate that login failed because system is in maintenance mode.
     *
     * @author <a href=mailto:CBR@top-logic.com>CBR</a>
     */
    public static class InMaintenanceModeException extends Exception {

		/** The person that tried to login. If the person is not known, <code>null</code>. */
		private final Person person;

        /**
		 * Creates a new {@link InMaintenanceModeException} without a message.
		 * 
		 * @param person
		 *        The person that tried to login. If the person is not known, <code>null</code>.
		 */
		public InMaintenanceModeException(Person person) {
            super();
			this.person = person;
        }

        /**
         * Creates a new {@link InMaintenanceModeException} with the given message.
         *
         * @param aMessage
         *        the message of the Exception
         */
		public InMaintenanceModeException(Person person, String aMessage) {
            super(aMessage);
			this.person = person;
		}

		/** The person that tried to login. If the person is not known, <code>null</code>. */
		public Person getPerson() {
			return person;
        }

    }

	/**
	 * Singleton reference for {@link Login} service.
	 */
	public static final class Module extends TypedRuntimeModule<Login> {

		/**
		 * Singleton {@link Login.Module} instance.
		 */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<Login> getImplementation() {
			return Login.class;
		}

	}

}
