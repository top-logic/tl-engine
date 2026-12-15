/*
 * SPDX-FileCopyrightText: 2005 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.wrap.person;

import java.util.Locale;
import java.util.regex.Pattern;

import com.top_logic.base.locking.LockService;
import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.security.device.interfaces.AuthenticationDevice;
import com.top_logic.base.services.InitialGroupManager;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Environment;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.format.RegExpValueProvider;
import com.top_logic.basic.encryption.SecureRandomService;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.AuthenticationCategory;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.service.KBBasedManagedClass;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.license.LicenseTool;

/**
 * TopLogic account management.
 *
 * @author <a href="mailto:tri@top-logic.com">Thomas Richter </a>
 */
@ServiceDependencies({
	ApplicationConfig.Module.class,
	LockService.Module.class,
	TLSecurityDeviceManager.Module.class,
	InitialGroupManager.Module.class,
	ResourcesModule.Module.class,
})
@Label("Account management")
@ServiceCategory.Of(AuthenticationCategory.class)
public class PersonManager extends KBBasedManagedClass<PersonManager.Config> {

	/**
	 * Configuration for the account manager.
	 */
	public interface Config extends KBBasedManagedClass.Config<PersonManager> {

		/**
		 * Configuration name for {@link #getUserNamePattern()}.
		 */
		String XML_KEY_PATTERN = "person-name-pattern";

		/**
		 * Default value for {@link #getUserNamePattern()}: Unicode letters ({@code \p{L}}) and digits
		 * ({@code \p{N}}), plus {@code _ . @ + ~ -}; no whitespace or control characters; non-empty.
		 * Using the Unicode letter/digit classes (rather than the ASCII-only {@code \w}) admits
		 * non-ASCII names such as {@code José}, so directory (LDAP) accounts are not rejected. Admits
		 * e-mail addresses as account names and the bootstrap names {@code root} / {@code anonymous}
		 * (Ticket #29423).
		 */
		String DEFAULT_PATTERN = "[\\p{L}\\p{N}_.@+~-]+";

		/**
		 * Configuration name for {@link #getPersonNameMaxLength()}.
		 */
		String XML_KEY_LENGTH = "person-name-max-length";

		/**
		 * Default value for {@link #getPersonNameMaxLength()}.
		 */
		int DEFAULT_MAX_PERSON_NAME_LENGTH = 128;

		/**
		 * Configuration name for {@link #getSuperUserName()}.
		 */
		String XML_KEY_SUPERUSERNAME = "super-user-name";

		/**
		 * Default value for {@link #getSuperUserName()}.
		 */
		String DEFAULT_SUPER_USER_NAME = "root";

		/**
		 * Configuration name for {@link #getAnonymousUserName()}.
		 */
		String ANONYMOUS_USER_NAME = "anonymous-user-name";

		/**
		 * Default value for {@link #getAnonymousUserName()}.
		 */
		String DEFAULT_ANONYMOUS_USER_NAME = "anonymous";

		/**
		 * Pattern, which user names must follow.
		 */
		@FormattedDefault(DEFAULT_PATTERN)
		@Format(RegExpValueProvider.class)
		@Name(XML_KEY_PATTERN)
		Pattern getUserNamePattern();

		/**
		 * The maximum length of a person name.
		 */
		@IntDefault(DEFAULT_MAX_PERSON_NAME_LENGTH)
		@Name(XML_KEY_LENGTH)
		int getPersonNameMaxLength();

		/**
		 * The name of the super user.
		 */
		@StringDefault(DEFAULT_SUPER_USER_NAME)
		@Name(XML_KEY_SUPERUSERNAME)
		String getSuperUserName();

		/**
		 * The name of the anonymous user.
		 */
		@StringDefault(DEFAULT_ANONYMOUS_USER_NAME)
		@Name(ANONYMOUS_USER_NAME)
		String getAnonymousUserName();
	}

	/**
	 * Name of the system property or environment variable that, when set, lets the start of this
	 * service give the {@link #getSuperUserName() super user} a fresh password.
	 */
	public static final String RESET_PASSWORD_VARIABLE = "tl_reset_password";

	/**
	 * Name of the system property or environment variable holding the password to set for the
	 * {@link #getSuperUserName() super user}, instead of generating one.
	 */
	public static final String INITIAL_PASSWORD_VARIABLE = "tl_initial_password";

	/**
	 * @see #takeInitialPasswordNotice()
	 */
	private String _initialPasswordNotice;

	/**
	 * Creates a {@link PersonManager} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public PersonManager(InstantiationContext context, Config config) {
		super(context, config);
	}

	/**
	 * The system root. Should always be there so should never return null.
	 */
	public Person getRoot() {
		return Person.byName(kb(), getSuperUserName());
	}

	/**
	 * The name of the system root. Should always be there so should never return null.
	 */
	public String getSuperUserName() {
		return getConfig().getSuperUserName();
	}

	/**
	 * The anonymous user. This user is used when navigating the application without login.
	 */
	public Person getAnonymous() {
		return Person.byName(kb(), getAnonymousUserName());
	}

	/**
	 * Whether the given account is the {@link #getAnonymous() anonymous account}.
	 *
	 * <p>
	 * In contrast to {@link #getAnonymous()}, this check does not look the account up and therefore
	 * also recognizes the anonymous account while it is being created, see
	 * {@link #ensureAnonymousAccount()}.
	 * </p>
	 *
	 * @param account
	 *        The account to check, may be <code>null</code>.
	 */
	public boolean isAnonymous(Person account) {
		return account != null && Person.normalizeName(getAnonymousUserName()).equals(account.getName());
	}

	/**
	 * The language the given account has as its own, as opposed to the language of the request
	 * the account uses the application with.
	 *
	 * <p>
	 * The anonymous account has no own language: it is shared by every visitor who has not logged
	 * in, so its stored language is the default it was created with and not a choice of any of
	 * them. Any other account has an own language if its {@link Person#getLanguage() language} is
	 * set; the result is then its {@link Person#getLocale() locale}, the language combined with
	 * the country of the account.
	 * </p>
	 *
	 * @param account
	 *        The account to get the language of.
	 * @return The own language of the account, or <code>null</code> if it has none.
	 */
	public Locale getAccountLocale(Person account) {
		if (isAnonymous(account) || account.getLanguage() == null) {
			return null;
		}
		return account.getLocale();
	}

	private String getAnonymousUserName() {
		return getConfig().getAnonymousUserName();
	}

	/**
	 * true if the given name is valid for usage as TL person name according to the configured pattern
	 */
	public boolean validatePersonName(String aPersonName) {
		if (!StringServices.isEmpty(aPersonName) && aPersonName.length() < this.getPersonNameMaxLength()) {
			try {
				return getPersonNamePattern().matcher(aPersonName).matches();
			} catch (Exception ex) {
				Logger.error("Could not validate person name: " + aPersonName, ex, this);
				return false;
			}
		} else {
			return false;
		}
	}

	/** The pattern a valid person name must match. */
	public Pattern getPersonNamePattern() {
		return this.getConfig().getUserNamePattern();
	}

	/** The maximum length of a person name. */
	public int getPersonNameMaxLength() {
		return this.getConfig().getPersonNameMaxLength();
	}
	
	/**
	 * Note - a Person KO without user is considered !alive. That state isn't really used anymore as
	 * person KOs will be physically deleted when the user is removed. However, this strategy is
	 * still supported, so a username used by a person that is !alive must not be considered as
	 * used. In this case also a representative with the given name group would exist, still this
	 * method would return false, as it would be ok to reuse the username in this scenario.
	 * 
	 * @param name
	 *        The name of the person to check.
	 * @return true if either an alive person with given name or a group with given name exist
	 */
	public boolean personNameAlreadyUsed(String name) {
		{
			Person p = Person.byName(kb(), name);
			Group g = Group.getGroupByName(kb(), name);
			if (p == null && g != null) {
				return true;
			} else if (p != null && p.isAlive()) {
				return true;
			} else {
				return false;
			}
		}
	}

	/**
	 * Initializes the {@link Person#getUser()} property with a new user info object, if the current
	 * system configuration supports user information (the contact module is linked to the
	 * application).
	 * 
	 * @param account
	 *        The account to initialize.
	 */
	public void initUser(Person account) {
		// No user information available
	}

	/**
	 * Initializes the {@link Person#getUser()} property like {@link #initUser(Person)} does, from
	 * an object the creator of the account passes for it.
	 *
	 * <p>
	 * What the object means is up to the implementation; one that does not know the object
	 * initializes the account as {@link #initUser(Person)} does.
	 * </p>
	 *
	 * @param account
	 *        The account to initialize.
	 * @param initialData
	 *        The object the creator of the account passes for its initialization, {@code null} for
	 *        none.
	 *
	 * @see Person#create(KnowledgeBase, String, AuthenticationDevice, TLObject)
	 */
	public void initUser(Person account, TLObject initialData) {
		initUser(account);
	}

	/**
	 * singleton instance of this manager
	 */
	public static final PersonManager getManager() {
		return Module.INSTANCE.getImplementationInstance();
	}

	@Override
	protected void startUp() {
		super.startUp();
		internalStartUp();
		ensureRootAccount();
		ensureAnonymousAccount();
	}

	private void ensureAnonymousAccount() {
		String loginName = getAnonymousUserName();
		Person existingAccount = Person.byName(loginName);
		if (existingAccount == null) {
			try (Transaction tx = kb().beginTransaction(I18NConstants.CREATED_ANONYMOUS_ACCOUNT)) {
				// No login for anonymous user.
				AuthenticationDevice device = null;
				Person anonymous = Person.create(kb(), loginName, device);
				anonymous.setRestrictedUser(true);

				tx.commit();
			}
		}
	}

	private void ensureRootAccount() {
		String loginName = getSuperUserName();
		Person existingAccount = Person.byName(kb(), loginName);
		if (existingAccount == null) {
			try (Transaction tx = kb().beginTransaction(I18NConstants.CREATED_ROOT_ACCOUNT)) {
				AuthenticationDevice device = TLSecurityDeviceManager.getInstance().getDefaultAuthenticationDevice();
				Person root = Person.create(kb(), loginName, device);
				root.setAdmin(true);

				setupRootPassword(root, loginName);

				tx.commit();
			}
		} else {
			boolean passwordReset =
				Environment.getSystemPropertyOrEnvironmentVariable(RESET_PASSWORD_VARIABLE, null) != null;
			if (passwordReset) {
				try (Transaction tx = kb().beginTransaction(I18NConstants.RESETTING_ROOT_PASSWORD)) {
					setupRootPassword(existingAccount, loginName);
					tx.commit();
				}
			}
		}

	}

	private void setupRootPassword(Person root, String loginName) {
		AuthenticationDevice device = root.getAuthenticationDevice();
		if (!device.allowPwdChange()) {
			Logger.info("No password setting for root user allowed.", PersonManager.class);
			return;
		}
		String initialPassword =
			Environment.getSystemPropertyOrEnvironmentVariable(INITIAL_PASSWORD_VARIABLE, null);

		if (initialPassword == null) {
			initialPassword = SecureRandomService.getInstance().getRandomString();
			synchronized (this) {
				_initialPasswordNotice = "Initial password for '" + loginName + "': " + initialPassword;
			}
		} else {
			Logger.info("Initial password for '" + loginName + "' set up from environment variable.",
				PersonManager.class);
		}

		device.setPassword(root, initialPassword.toCharArray());
	}

	/**
	 * Hands out the notice about the password generated for the {@link #getSuperUserName() super
	 * user}.
	 *
	 * <p>
	 * A notice exists after this service has generated a password, because the account was created
	 * or {@link #RESET_PASSWORD_VARIABLE} requested a password reset while
	 * {@link #INITIAL_PASSWORD_VARIABLE} was not set. The notice names the login name and the
	 * password in plain text. It is handed out exactly once, so that the password is announced in
	 * a single place.
	 * </p>
	 *
	 * @return The notice to announce, <code>null</code> if no password was generated or the notice
	 *         has been taken before.
	 */
	public synchronized String takeInitialPasswordNotice() {
		String notice = _initialPasswordNotice;
		_initialPasswordNotice = null;
		return notice;
	}

	private void internalStartUp() {
		LicenseTool.init();
	}

	/** {@link TypedRuntimeModule} for the {@link PersonManager} service. */
	public static final class Module extends TypedRuntimeModule<PersonManager> {

		/** Singleton {@link Module} instance. */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<PersonManager> getImplementation() {
			return PersonManager.class;
		}
	}

}
