/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.base.discovery.DiscoveryContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.credential.NeededFor;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.encryption.AuthenticatedEncryption;
import com.top_logic.basic.encryption.InvalidCipherTextException;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.secret.DatabaseSecretStore;
import com.top_logic.knowledge.secret.EncryptionKeySecret;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.UpdateListener;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.service.merge.MergeConflictException;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * The services outside of the application at which persons sign in with accounts of their own, and
 * the sign-ins of the persons there.
 *
 * <p>
 * Modules contribute the services. A person signs in with a token, with a password or at the page of the service. The
 * credentials are tested before they are stored.
 * </p>
 *
 * <p>
 * A sign-in is a {@link ServiceSignIn}: who signed in at which service, with which account, how and
 * when. A person has at most one sign-in per service and account. Its {@link SignInCredentials} are
 * kept in the table {@link #SECRET_TABLE} outside the model, encrypted with
 * {@link AuthenticatedEncryption}. The encryption binds the cipher text to the person and the
 * {@link SignInTarget target} of the sign-in: a cipher text copied to the sign-in of another person,
 * service or account, or into this table from another store with the same key, does not decrypt. Nor
 * does it decrypt once the address of the service changed.
 * </p>
 *
 * <p>
 * The key is read from the {@link SecretStoreService} on every use. By default it is the key of
 * the {@link DatabaseSecretStore}, see {@link Config#getKeySecret()}.
 * </p>
 *
 * <p>
 * The methods check no rights: the caller decides whether the acting account may see or remove a
 * sign-in. Credentials are shown in no error and in no line of the log. Only the module that uses a
 * service gets them.
 * </p>
 *
 * @implNote A module contributes a service with {@link #register(PersonalService)}. A person signs in
 *           with {@link #signInWithSecret(Person, String, SignInAccount, String)} or
 *           {@link #startOAuthSignIn(Person, String, SignInAccount, Consumer)}. The credentials for a
 *           request come from {@link #requireCredentials(Person, SignInTarget)}.
 *
 *           <p>
 *           Each write commits on its own, also when the calling thread is inside a transaction, e.g.
 *           the turn of a run of an agent: a run that removes a sign-in the service rejected must not
 *           hold the removal back until its turn commits, nor roll it back with its turn. Meanwhile
 *           the person signs in anew in a window, and the run reads this new sign-in. So such a write
 *           runs on a thread of its own, which the caller waits for. Only the removal of a sign-in by
 *           a person or an administrator, {@link #remove(ServiceSignIn)}, is part of the transaction
 *           of the caller. All methods may be called from a thread without context of the
 *           application, e.g. a thread of a protocol library.
 *           </p>
 */
@ServiceDependencies({
	PersistencyLayer.Module.class,
	ModelService.Module.class,
	SecretStoreService.Module.class,
})
@Label("Service sign-ins")
public class ServiceSignInService extends ConfiguredManagedClass<ServiceSignInService.Config<?>> {

	/**
	 * Configuration options for {@link ServiceSignInService}.
	 */
	public interface Config<I extends ServiceSignInService> extends ConfiguredManagedClass.Config<I> {

		/**
		 * @see #getKeySecret()
		 */
		String KEY_SECRET = "key-secret";

		/**
		 * Name of the secret holding the key that encrypts the credentials, the Base64 encoding of
		 * an AES key of 128, 192 or 256 bits.
		 *
		 * <p>
		 * The default is the key of the secrets in the database, so that an installation with the
		 * {@link DatabaseSecretStore} needs no further key. Changing the key makes the stored
		 * sign-ins unreadable until the former key is back: the persons sign in again.
		 * </p>
		 */
		@Name(KEY_SECRET)
		@StringDefault(DatabaseSecretStore.DEFAULT_KEY_SECRET)
		@NeededFor(SecretPhase.STARTUP)
		String getKeySecret();

	}

	/**
	 * Name of the table holding the encrypted credentials, one row per {@link ServiceSignIn}.
	 */
	static final String SECRET_TABLE = "ServiceSignInSecret";

	/**
	 * Column of {@link #SECRET_TABLE} referencing the sign-in.
	 */
	static final String SIGN_IN_ATTR = "signIn";

	/**
	 * Column of {@link #SECRET_TABLE} holding the Base64 encoded cipher text of the credentials.
	 */
	static final String CIPHER_TEXT_ATTR = "cipherText";

	/**
	 * What the cipher texts of this service are for, part of the associated data of each, so that
	 * a cipher text of another use of the same key does not decrypt here.
	 */
	private static final String PURPOSE = ServiceSignIn.MODULE + ":" + ServiceSignIn.SIGN_IN_TYPE;

	/** The services of the application, by name. Guarded by itself. */
	private final Map<String, PersonalService> _services = new LinkedHashMap<>();

	/** The OAuth sign-ins whose authorization server has not yet sent the browser back. */
	private final OAuthLogins _oauthLogins = new OAuthLogins();

	/**
	 * The rows of {@link #SECRET_TABLE} that do not decrypt and were logged. A row leaves when it
	 * decrypts again, and when it is changed or deleted, on whichever node.
	 */
	private final Set<ObjectKey> _loggedUnreadable = ConcurrentHashMap.newKeySet();

	/** Forgets what was {@link #_loggedUnreadable logged} for changed and deleted rows. */
	private final UpdateListener _secretListener = (sender, event) -> {
		if (!_loggedUnreadable.isEmpty()) {
			event.getUpdatedObjectKeys().forEach(_loggedUnreadable::remove);
			event.getDeletedObjectKeys().forEach(_loggedUnreadable::remove);
		}
	};

	/** Why the key was not available the last time it was logged, <code>null</code> once it is back. */
	private final AtomicReference<String> _loggedKeyFailure = new AtomicReference<>();

	/** Where the {@link #_secretListener} is registered. */
	private KnowledgeBase _kb;

	/**
	 * Creates a {@link ServiceSignInService} from configuration.
	 */
	public ServiceSignInService(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	protected void startUp() {
		super.startUp();
		_kb = kb();
		_kb.addUpdateListener(_secretListener);
	}

	@Override
	protected void shutDown() {
		if (_kb != null) {
			_kb.removeUpdateListener(_secretListener);
			_kb = null;
		}
		_loggedUnreadable.clear();
		super.shutDown();
	}

	/**
	 * The running instance.
	 */
	public static ServiceSignInService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Adds a service at which persons sign in, until {@link #unregister(PersonalService)}.
	 *
	 * @throws ConfigurationError
	 *         If the application has another service of the same name: the credentials of a person
	 *         belong to a service by its name.
	 */
	public void register(PersonalService service) {
		synchronized (_services) {
			PersonalService existing = _services.putIfAbsent(service.name(), service);
			if (existing != null) {
				throw new ConfigurationError(I18NConstants.ERROR_DUPLICATE_SERVICE__NAME.fill(service.name()));
			}
		}
	}

	/**
	 * Removes a service that was {@link #register(PersonalService) added}. The sign-ins of the persons
	 * there stay stored.
	 */
	public void unregister(PersonalService service) {
		synchronized (_services) {
			_services.remove(service.name(), service);
		}
	}

	/**
	 * The services at which persons sign in.
	 */
	public List<PersonalService> getServices() {
		synchronized (_services) {
			return new ArrayList<>(_services.values());
		}
	}

	/**
	 * The service with the given {@link PersonalService#name() name}, <code>null</code> if there is
	 * none.
	 */
	public PersonalService getService(String name) {
		synchronized (_services) {
			return _services.get(name);
		}
	}

	/**
	 * What a person calls the service with the given name: its {@link PersonalService#label() label},
	 * for an unknown service the name.
	 */
	public ResKey getLabel(String serviceName) {
		PersonalService service = getService(serviceName);
		return service == null ? ResKey.text(serviceName) : service.label();
	}

	/**
	 * How a person signs in at the given service.
	 *
	 * <p>
	 * For a sign-in that the service decides, the service is asked first, see
	 * {@link PersonalService#effectiveSignIn()}.
	 * </p>
	 *
	 * @param service
	 *        The service, <code>null</code> for none.
	 * @return <code>null</code> for no service, for a service that takes no sign-in, and for one that
	 *         must be asked and cannot be reached.
	 */
	public static SignInMethod getSignInMethod(PersonalService service) {
		SignIn<?> signIn = effectiveSignIn(service);
		return signIn == null ? null : signIn.getMethod();
	}

	/**
	 * The note for a person who signs in at the given service, <code>null</code> for none.
	 *
	 * @param service
	 *        The service, <code>null</code> for none.
	 */
	public static ResKey getHint(PersonalService service) {
		SignIn<?> signIn = effectiveSignIn(service);
		return signIn == null ? null : signIn.hint();
	}

	private static SignIn<?> effectiveSignIn(PersonalService service) {
		if (service == null) {
			return null;
		}
		try {
			return service.effectiveSignIn();
		} catch (I18NRuntimeException ex) {
			// Logged where the service was asked.
			return null;
		}
	}

	/**
	 * Whether the application can use the given service on behalf of the given person: the service
	 * takes no sign-in, or the person has a usable one there, with whichever account. Usable means
	 * stored, and it can be decrypted. Whether the service accepts it shows only on the next use.
	 *
	 * @throws KeyUnavailableException
	 *         If the key of the sign-ins is not available: then it cannot be said.
	 */
	public boolean isSignedIn(Person person, PersonalService service) {
		if (!requiresSignIn(service)) {
			return true;
		}
		if (!service.multipleAccounts()) {
			return isUsable(person, SignInTarget.of(service, null));
		}
		for (ServiceSignIn signIn : getSignIns(person, service.name())) {
			if (isUsable(person, SignInTarget.of(service, signIn.getAccount()))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the sign-in of the given person at the given target exists and can be decrypted.
	 *
	 * @throws KeyUnavailableException
	 *         If the key of the sign-ins is not available: then it cannot be said.
	 */
	public boolean isUsable(Person person, SignInTarget target) {
		try {
			requireCredentials(person, target);
			return true;
		} catch (SignInRequiredException ex) {
			return false;
		}
	}

	/**
	 * Whether a person must sign in at the given service. Also for a service that must be asked and
	 * cannot be reached: then the person is asked to sign in, and that tells the service is gone.
	 */
	private static boolean requiresSignIn(PersonalService service) {
		try {
			return service.effectiveSignIn().required();
		} catch (I18NRuntimeException ex) {
			// Logged where the service was asked.
			return true;
		}
	}

	/**
	 * The sign-in of the given person with the given account at the given service, usable or not.
	 *
	 * @param account
	 *        The account at the service, <code>null</code> for a service without
	 *        {@link PersonalService#multipleAccounts() several accounts}.
	 * @return <code>null</code> if the person is not signed in there.
	 */
	public ServiceSignIn getSignIn(Person person, String service, String account) {
		return ThreadContext.inContextOrSystem(ServiceSignInService.class, () -> lookup(person, service, account));
	}

	/**
	 * The sign-ins of the given person at the given service, one per account.
	 */
	public List<ServiceSignIn> getSignIns(Person person, String service) {
		return getSignIns(person).stream().filter(signIn -> service.equals(signIn.getService())).toList();
	}

	/**
	 * Signs the given person in at the named service with the token or the password the person
	 * entered, if the service accepts it.
	 *
	 * <p>
	 * Only an accepted secret is stored. Then the service closes what is open for the person, so that
	 * the next use starts with the new one.
	 * </p>
	 *
	 * @param person
	 *        The person who signs in.
	 * @param serviceName
	 *        The name of a service whose sign-in {@link SignInMethod#takesSecret() takes a token or a
	 *        password}.
	 * @param account
	 *        The account at the service. Ignored for a service without
	 *        {@link PersonalService#multipleAccounts() several accounts}.
	 * @param secret
	 *        The token or the password. It goes into no log line, no exception and no result.
	 * @return How the service answered. Only {@link SignInCheck#ACCEPTED accepted} credentials are
	 *         stored.
	 * @throws IllegalArgumentException
	 *         If there is no such service, or its sign-in takes neither a token nor a password.
	 * @throws TopLogicException
	 *         If the service needs an account and the given one is missing, too long, or no account the
	 *         service lets a person name.
	 */
	public SignInCheck signInWithSecret(Person person, String serviceName, SignInAccount account, String secret) {
		PersonalService service = getService(serviceName);
		SignInMethod method = getSignInMethod(service);
		if (method == null || !method.takesSecret()) {
			throw new IllegalArgumentException(
				"Service '" + serviceName + "' takes no sign-in with a token or a password.");
		}
		SignInAccount checked = checkAccount(service, account);
		if (secret == null || secret.isBlank()) {
			return SignInCheck.REJECTED;
		}
		// White space around a token comes from copying it. A password may contain it.
		SignInCredentials credentials = method == SignInMethod.PASSWORD
			? SignInCredentials.password(checked.user(), secret)
			: SignInCredentials.token(secret.strip()).withUser(checked.user());
		SignInCheck check = service.check(person, checked.account(), credentials);
		if (check == SignInCheck.ACCEPTED) {
			signIn(person, SignInTarget.of(service, checked.account()), method, credentials);
			service.disconnect(person, checked.account());
		}
		return check;
	}

	/**
	 * The account to sign in with at the given service.
	 *
	 * @return The given account without surrounding white space, {@link SignInAccount#NONE} for a
	 *         service without {@link PersonalService#multipleAccounts() several accounts}.
	 */
	private static SignInAccount checkAccount(PersonalService service, SignInAccount account) {
		if (!service.multipleAccounts()) {
			return SignInAccount.NONE;
		}
		String user = checkAccountName(account.user());
		if (user == null) {
			throw new TopLogicException(I18NConstants.ERROR_ACCOUNT_MISSING__SERVICE.fill(service.label()));
		}
		String shared = checkAccountName(account.shared());
		if (shared != null && !service.sharedAccounts()) {
			throw new TopLogicException(I18NConstants.ERROR_NO_SHARED_ACCOUNT__SERVICE.fill(service.label()));
		}
		return new SignInAccount(user, user.equals(shared) ? null : shared);
	}

	private static String checkAccountName(String name) {
		if (name == null || name.isBlank()) {
			return null;
		}
		String result = name.strip();
		if (result.length() > ServiceSignIn.MAX_ACCOUNT_LENGTH) {
			throw new TopLogicException(
				I18NConstants.ERROR_ACCOUNT_TOO_LONG__MAX.fill(ServiceSignIn.MAX_ACCOUNT_LENGTH));
		}
		return result;
	}

	/**
	 * Starts the sign-in of the given person at the named service with OAuth.
	 *
	 * <p>
	 * The round trip: the browser of the person opens the returned address in a window of its own.
	 * This is the page of the service, at which the person signs in and agrees. The service then
	 * sends the browser back to the {@link ServiceSignInServlet}, which completes the sign-in for the
	 * person of the session, if this is the given person. Nothing is stored before. The address holds
	 * the state of the login, which binds the return to the given person, the service, the account and
	 * the given answer. It goes only to the browser of the person.
	 * </p>
	 *
	 * @see OAuthSignIn
	 *
	 * @param person
	 *        The person who signs in.
	 * @param serviceName
	 *        The name of a service whose sign-in uses OAuth.
	 * @param account
	 *        See {@link #signInWithSecret(Person, String, SignInAccount, String)}.
	 * @param answer
	 *        Gets {@link OAuthOutcome#SIGNED_IN} once the sign-in is stored, and
	 *        {@link OAuthOutcome#CANCELLED} when the person refused at the service; <code>null</code> if
	 *        nobody waits for it. It runs in the request of the return. A failed sign-in does not call
	 *        it, so that the person can try again.
	 * @return The address of the page of the service.
	 * @throws IllegalArgumentException
	 *         If there is no such service, or its sign-in does not use OAuth.
	 * @throws I18NRuntimeException
	 *         If the metadata of the authorization server cannot be read.
	 * @throws TopLogicException
	 *         If the service needs an account and the given one is missing or too long.
	 */
	public URI startOAuthSignIn(Person person, String serviceName, SignInAccount account,
			Consumer<OAuthOutcome> answer) {
		PersonalService service = getService(serviceName);
		SignIn<?> effective = service == null ? null : service.effectiveSignIn();
		if (!(effective instanceof OAuthSignIn signIn) || signIn.getMethod() != SignInMethod.OAUTH) {
			throw new IllegalArgumentException("Service '" + serviceName + "' takes no sign-in with OAuth.");
		}
		SignInAccount checkedAccount = checkAccount(service, account);
		DiscoveryContext discovery = DiscoveryContext.current();
		URI redirect = URI.create(discovery.url(ServiceSignInServlet.CALLBACK_PATH));
		URI clientDocument = URI.create(discovery.url(ServiceSignInServlet.CLIENT_PATH));
		OAuthSignIn.Login login = signIn.startLogin(service, redirect, clientDocument);
		_oauthLogins
			.add(new OAuthLogins.Pending(person, serviceName, checkedAccount, login, answer, System.nanoTime()));
		Logger.info("Started the OAuth sign-in of '" + person.getName() + "' at service '" + serviceName + "'.",
			ServiceSignInService.class);
		return login.login().getAuthorizationUri();
	}

	/**
	 * Completes an OAuth sign-in when the authorization server sent the browser back.
	 *
	 * <p>
	 * The state names the login, which counts once, whatever the outcome. Only the person who
	 * started it completes it. No log line and no message holds the state, the code or a token.
	 * </p>
	 *
	 * @param person
	 *        The person logged in to the session in which the browser returned.
	 * @param issuer
	 *        The parameter <code>iss</code> of the response, <code>null</code> if it has none.
	 * @param error
	 *        The parameter <code>error</code> of the response, <code>null</code> if it has none:
	 *        the person refused, or the service failed.
	 * @return What came of it, with the message for the person.
	 */
	OAuthCompletion completeOAuthSignIn(Person person, String state, String code, String issuer, String error) {
		OAuthLogins.Pending pending = _oauthLogins.take(state);
		if (pending == null) {
			Logger.info("Refused a return from an OAuth sign-in in the session of '" + person.getName()
				+ "': no sign-in with its state is open.", ServiceSignInService.class);
			return new OAuthCompletion(OAuthOutcome.UNKNOWN, I18NConstants.OAUTH_SIGN_IN_UNKNOWN);
		}
		String name = pending.service();
		if (!pending.person().tId().equals(person.tId())) {
			Logger.warn("Refused the return from the OAuth sign-in of '" + pending.person().getName()
				+ "' at service '" + name + "' in the session of '" + person.getName() + "'.",
				ServiceSignInService.class);
			return new OAuthCompletion(OAuthOutcome.OTHER_ACCOUNT, I18NConstants.OAUTH_SIGN_IN_OTHER_ACCOUNT);
		}
		PersonalService service = getService(name);
		if (service == null) {
			Logger.info("Refused the return from the OAuth sign-in of '" + person.getName() + "': the service '" + name
				+ "' was removed meanwhile.", ServiceSignInService.class);
			return new OAuthCompletion(OAuthOutcome.UNKNOWN, I18NConstants.OAUTH_SIGN_IN_UNKNOWN);
		}
		ResKey label = service.label();
		if (error != null) {
			Logger.info("The OAuth sign-in of '" + person.getName() + "' at service '" + name
				+ "' ended without a code.", ServiceSignInService.class);
			answer(pending, OAuthOutcome.CANCELLED);
			return new OAuthCompletion(OAuthOutcome.CANCELLED,
				I18NConstants.OAUTH_SIGN_IN_CANCELLED__SERVICE.fill(label));
		}
		SignInCredentials credentials;
		try {
			credentials =
				OAuthSignIn.completeLogin(pending.login(), code, issuer).withUser(pending.account().user());
		} catch (I18NRuntimeException ex) {
			// The message names the authorization server and its answer, never the code or a token.
			Logger.warn("The OAuth sign-in of '" + person.getName() + "' at service '" + name + "' failed: "
				+ ex.getMessage(), ServiceSignInService.class);
			return failed(label, ex.getErrorKey());
		}
		SignInCheck check = service.check(person, pending.account().account(), credentials);
		if (check != SignInCheck.ACCEPTED) {
			Logger.info("Service '" + name + "' did not accept the OAuth sign-in of '" + person.getName() + "': "
				+ check + ".", ServiceSignInService.class);
			return failed(label, check == SignInCheck.REJECTED
				? I18NConstants.SIGN_IN_NOT_ACCEPTED
				: I18NConstants.SIGN_IN_NOT_CHECKED);
		}
		try {
			signIn(person, SignInTarget.of(service, pending.account().account()), SignInMethod.OAUTH, credentials);
		} catch (RuntimeException ex) {
			// The code is used up, so the person starts the sign-in again. Only the cipher text of the
			// tokens reaches the database, so the failure holds no token; its text stays in the log.
			Logger.error("Could not store the OAuth sign-in of '" + person.getName() + "' at service '" + name
				+ "'.", ex, ServiceSignInService.class);
			return failed(label, ex instanceof I18NRuntimeException i18n ? i18n.getErrorKey()
				: com.top_logic.util.I18NConstants.INTERNAL_ERROR);
		}
		service.disconnect(person, pending.account().account());
		Logger.info("Signed '" + person.getName() + "' in at service '" + name + "' with OAuth.",
			ServiceSignInService.class);
		answer(pending, OAuthOutcome.SIGNED_IN);
		return new OAuthCompletion(OAuthOutcome.SIGNED_IN, I18NConstants.OAUTH_SIGNED_IN__SERVICE.fill(label));
	}

	private static OAuthCompletion failed(ResKey service, ResKey reason) {
		return new OAuthCompletion(OAuthOutcome.FAILED,
			I18NConstants.OAUTH_SIGN_IN_FAILED__SERVICE_REASON.fill(service, reason));
	}

	/**
	 * Tells whoever waits for the login what came of it.
	 */
	private static void answer(OAuthLogins.Pending pending, OAuthOutcome outcome) {
		if (pending.answer() == null) {
			return;
		}
		try {
			pending.answer().accept(outcome);
		} catch (RuntimeException ex) {
			// What is stored stays: the next use of the service finds a stored sign-in.
			Logger.warn("Could not report the sign-in of '" + pending.person().getName() + "' at service '"
				+ pending.service() + "' as " + outcome + ".", ex, ServiceSignInService.class);
		}
	}

	/**
	 * The sign-ins of the given person, at all services.
	 */
	public List<ServiceSignIn> getSignIns(Person person) {
		return ThreadContext.inContextOrSystem(ServiceSignInService.class, () -> {
			List<ServiceSignIn> result = new ArrayList<>();
			Iterator<KnowledgeItem> rows =
				kb().getObjectsByAttribute(ServiceSignIn.TABLE, ServiceSignIn.PERSON_ATTR, person.tHandle());
			while (rows.hasNext()) {
				result.add(rows.next().getWrapper());
			}
			return result;
		});
	}

	/**
	 * Removes the sign-in of the given person with the given account at the given service together
	 * with its credentials, in a commit of its own, and closes what is open there for the person.
	 *
	 * @param account
	 *        The account at the service, <code>null</code> for a service without
	 *        {@link PersonalService#multipleAccounts() several accounts}.
	 * @return Whether the person was signed in there.
	 */
	public boolean remove(Person person, String service, String account) {
		boolean removed = inOwnCommit(() -> {
			ServiceSignIn signIn = lookup(person, service, account);
			if (signIn == null) {
				return false;
			}
			delete(signIn);
			return true;
		});
		if (removed) {
			disconnect(person, service, account);
		}
		return removed;
	}

	/**
	 * Removes the given sign-in together with its credentials, in the transaction of the caller if
	 * there is one, and closes what is open at the service for the person.
	 *
	 * <p>
	 * A token stays valid at the service: only the person can revoke it there.
	 * </p>
	 */
	public void remove(ServiceSignIn signIn) {
		Person person = signIn.getPerson();
		String service = signIn.getService();
		String account = signIn.getAccount();
		ThreadContext.inContextOrSystem(ServiceSignInService.class, () -> delete(signIn));
		disconnect(person, service, account);
	}

	private void disconnect(Person person, String serviceName, String account) {
		PersonalService service = getService(serviceName);
		if (service != null) {
			service.disconnect(person, account);
		}
	}

	/**
	 * Signs the given person in at the given target: stores the credentials, replacing an earlier
	 * sign-in of the person with the same account at the service.
	 *
	 * @return The sign-in.
	 */
	ServiceSignIn signIn(Person person, SignInTarget target, SignInMethod method, SignInCredentials credentials) {
		String service = target.service();
		return inOwnCommit(() -> {
			KnowledgeBase kb = kb();
			try (Transaction tx = kb.beginTransaction(I18NConstants.SIGNED_IN__SERVICE_PERSON.fill(service, person.getName()))) {
				ServiceSignIn signIn = lookup(person, service, target.account());
				if (signIn == null) {
					signIn = (ServiceSignIn) ModelService.getInstance().getFactory().createObject(signInType());
					signIn.tUpdateByName(ServiceSignIn.PERSON_ATTR, person);
					signIn.tUpdateByName(ServiceSignIn.SERVICE_ATTR, service);
					signIn.tUpdateByName(ServiceSignIn.ACCOUNT_ATTR, storedAccount(target.account()));
				}
				signIn.tUpdateByName(ServiceSignIn.METHOD_ATTR, method);
				signIn.tUpdateByName(ServiceSignIn.CREATED_AT_ATTR, new Date());
				writeCredentials(signIn, target, credentials);
				tx.commit();
				return signIn;
			}
		});
	}

	/**
	 * Replaces the tokens of the sign-in of the given person at the given target after an OAuth
	 * renewal, if they are still the tokens the renewal started from. Method and time of the sign-in
	 * stay.
	 *
	 * <p>
	 * The renewal asks the authorization server between reading the tokens and storing the new ones.
	 * Meanwhile the person may have signed in anew, or another node renewed the tokens: then the
	 * stored tokens are newer than the renewed ones and stay. A commit of another node that this
	 * node has not read yet makes the commit fail as a concurrent change.
	 * </p>
	 *
	 * @return The tokens stored now: the renewed ones, or the newer ones that were stored meanwhile.
	 *         <code>null</code> if the person is not signed in there any more, e.g. because the
	 *         person removed the sign-in meanwhile; then nothing is stored.
	 */
	SignInCredentials replaceTokens(Person person, SignInTarget target, SignInCredentials expected,
			SignInCredentials renewed) {
		String service = target.service();
		return inOwnCommit(() -> {
			KnowledgeBase kb = kb();
			try (Transaction tx = kb.beginTransaction(I18NConstants.REPLACED_TOKENS__SERVICE_PERSON.fill(service, person.getName()))) {
				ServiceSignIn signIn = lookup(person, service, target.account());
				SignInCredentials stored = signIn == null ? null : storedCredentials(signIn, person, target);
				if (stored == null || !stored.equals(expected)) {
					return stored;
				}
				writeCredentials(signIn, target, renewed);
				tx.commit();
				return renewed;
			}
		});
	}

	/**
	 * Removes the sign-in of the given person at the given target together with its tokens, if
	 * its tokens are still the given ones, e.g. after the authorization server refused to renew
	 * them.
	 *
	 * <p>
	 * Newer tokens, of a new sign-in of the person or of a renewal on another node, stay, as for
	 * {@link #replaceTokens(Person, SignInTarget, SignInCredentials, SignInCredentials)}.
	 * </p>
	 *
	 * @return The tokens stored now: <code>null</code> if the sign-in is removed or was removed
	 *         before, else the newer tokens that stay.
	 */
	SignInCredentials remove(Person person, SignInTarget target, SignInCredentials expected) {
		String service = target.service();
		return inOwnCommit(() -> {
			KnowledgeBase kb = kb();
			try (Transaction tx = kb.beginTransaction(I18NConstants.REMOVED_SIGN_IN__SERVICE_PERSON.fill(service, person.getName()))) {
				ServiceSignIn signIn = lookup(person, service, target.account());
				SignInCredentials stored = signIn == null ? null : storedCredentials(signIn, person, target);
				if (stored != null && !stored.equals(expected)) {
					return stored;
				}
				if (signIn != null) {
					// The row of the tokens goes with it: its reference deletes its referer.
					signIn.tDelete();
					tx.commit();
				}
				return null;
			}
		});
	}

	/**
	 * The tokens of the sign-in of the given person at the given target.
	 *
	 * @return The tokens, or <code>null</code> if the person is not signed in there.
	 * @throws NotAuthenticException
	 *         If the stored tokens do not decrypt for this person and target, e.g. because they
	 *         were stored for another address of the service. The error names the person and the
	 *         service, never a token.
	 * @throws KeyUnavailableException
	 *         If the key of the sign-ins is not available.
	 */
	SignInCredentials credentials(Person person, SignInTarget target) {
		StoredSecret secret = storedSecret(person, target);
		return secret == null ? null : decrypt(person, target, secret.cipherText());
	}

	private StoredSecret storedSecret(Person person, SignInTarget target) {
		return ThreadContext.inContextOrSystem(ServiceSignInService.class, () -> {
			ServiceSignIn signIn = lookup(person, target.service(), target.account());
			KnowledgeItem row = signIn == null ? null : secretRow(signIn);
			return row == null ? null : new StoredSecret(row.tId(), (String) row.getAttributeValue(CIPHER_TEXT_ATTR));
		});
	}

	/** The number of sign-ins kept as logged because they do not decrypt, for tests. */
	int loggedUnreadable() {
		return _loggedUnreadable.size();
	}

	/**
	 * A row of {@link #SECRET_TABLE}.
	 */
	private record StoredSecret(ObjectKey key, String cipherText) {
		// Pure data.
	}

	/**
	 * The credentials of the sign-in of the given person at the given target.
	 *
	 * @throws SignInRequiredException
	 *         If the person has no sign-in there, or one that cannot be decrypted, e.g. because it was
	 *         made for another address of the service. The latter stays: it is usable again once the
	 *         former key or address is back, and a new sign-in replaces it.
	 * @throws KeyUnavailableException
	 *         If the key of the sign-ins is not available. The sign-in stays: it is not the fault of
	 *         the person, and it is usable again once the key is back.
	 */
	public SignInCredentials requireCredentials(Person person, SignInTarget target) {
		StoredSecret secret = storedSecret(person, target);
		if (secret == null) {
			throw new SignInRequiredException(target.service(), target.account(), false);
		}
		SignInCredentials credentials;
		try {
			credentials = decrypt(person, target, secret.cipherText());
		} catch (NotAuthenticException ex) {
			if (_loggedUnreadable.add(secret.key())) {
				// The message names the person and the service.
				Logger.warn(ex.getMessage(), ServiceSignInService.class);
			}
			// The service did not reject it, so nobody removes it.
			throw new SignInRequiredException(target.service(), target.account(), false);
		}
		_loggedUnreadable.remove(secret.key());
		return credentials;
	}

	private SignInCredentials storedCredentials(ServiceSignIn signIn, Person person, SignInTarget target) {
		String cipherText = cipherText(signIn);
		return cipherText == null ? null : decrypt(person, target, cipherText);
	}

	private String cipherText(ServiceSignIn signIn) {
		KnowledgeItem row = secretRow(signIn);
		return row == null ? null : (String) row.getAttributeValue(CIPHER_TEXT_ATTR);
	}

	/**
	 * Runs the given write so that it commits on its own, see the class comment.
	 *
	 * <p>
	 * On a thread inside a transaction, the write runs on a thread of its own in a system context,
	 * and the caller waits for it: a nested transaction would commit only with the transaction of
	 * the caller. Otherwise it runs on the calling thread, which first reads the newest commits, so
	 * that the write starts from what other threads stored meanwhile.
	 * </p>
	 */
	private static <T> T inOwnCommit(Supplier<T> write) {
		if (!holdsTransaction()) {
			return ThreadContext.inContextOrSystem(ServiceSignInService.class, () -> {
				catchUpWithCommits();
				return write.get();
			});
		}
		FutureTask<T> task = new FutureTask<>(() -> ThreadContext.inSystemContext(ServiceSignInService.class, write::get));
		Thread thread = new Thread(task, "service-sign-in-store");
		thread.setDaemon(true);
		thread.start();
		try {
			// Not ended by the stop of a run: the write is short, and it is done either way.
			return task.get();
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new CancellationException("Interrupted while a change of the service sign-ins was stored.");
		} catch (ExecutionException ex) {
			if (ex.getCause() instanceof RuntimeException failure) {
				throw failure;
			}
			if (ex.getCause() instanceof Error error) {
				throw error;
			}
			throw new IllegalStateException(ex.getCause());
		}
	}

	/**
	 * Whether the calling thread has a transaction of the knowledge base open.
	 */
	private static boolean holdsTransaction() {
		return ThreadContextManager.getSubSession() != null && kb() instanceof DBKnowledgeBase db
			&& db.getCurrentDBContext() != null;
	}

	/**
	 * Moves the view of the calling thread to the newest commit. Only called without an open
	 * transaction, so there is nothing to merge.
	 */
	private static void catchUpWithCommits() {
		try {
			HistoryUtils.updateSessionRevision();
		} catch (MergeConflictException ex) {
			throw new IllegalStateException("No transaction is open, so no change of it conflicts.", ex);
		}
	}

	private ServiceSignIn lookup(Person person, String service, String account) {
		Iterator<KnowledgeItem> rows = kb().getObjectsByAttribute(ServiceSignIn.TABLE,
			new String[] { ServiceSignIn.PERSON_ATTR, ServiceSignIn.SERVICE_ATTR, ServiceSignIn.ACCOUNT_ATTR },
			new Object[] { person.tHandle(), service, storedAccount(account) });
		return rows.hasNext() ? rows.next().getWrapper() : null;
	}

	/** What the {@link ServiceSignIn#ACCOUNT_ATTR} holds for the given account. */
	private static String storedAccount(String account) {
		return account == null ? ServiceSignIn.NO_ACCOUNT : account;
	}

	private void delete(ServiceSignIn signIn) {
		String service = signIn.getService();
		String person = signIn.getPerson().getName();
		try (Transaction tx = kb().beginTransaction(I18NConstants.REMOVED_SIGN_IN__SERVICE_PERSON.fill(service, person))) {
			// The row of the tokens goes with it: its reference deletes its referer.
			signIn.tDelete();
			tx.commit();
		}
	}

	private void writeCredentials(ServiceSignIn signIn, SignInTarget target, SignInCredentials credentials) {
		String cipherText = encrypt(signIn.getPerson(), target, credentials);
		KnowledgeItem row = secretRow(signIn);
		if (row == null) {
			kb().createKnowledgeItem(SECRET_TABLE,
				Map.<String, Object> of(SIGN_IN_ATTR, signIn.tHandle(), CIPHER_TEXT_ATTR, cipherText).entrySet(),
				KnowledgeItem.class);
		} else {
			row.setAttributeValue(CIPHER_TEXT_ATTR, cipherText);
		}
	}

	private KnowledgeItem secretRow(ServiceSignIn signIn) {
		return (KnowledgeItem) kb().getObjectByAttribute(SECRET_TABLE, SIGN_IN_ATTR, signIn.tHandle());
	}

	private String encrypt(Person person, SignInTarget target, SignInCredentials credentials) {
		byte[] plainText = credentials.encode();
		try {
			return Base64.getEncoder().encodeToString(encryption().encrypt(plainText, associatedData(person, target)));
		} finally {
			Arrays.fill(plainText, (byte) 0);
		}
	}

	private SignInCredentials decrypt(Person person, SignInTarget target, String cipherText) {
		String service = target.service();
		// Outside the catch below: a missing key says nothing about the stored tokens.
		AuthenticatedEncryption encryption = encryption();
		byte[] plainText;
		try {
			plainText = encryption.decrypt(Base64.getDecoder().decode(cipherText), associatedData(person, target));
		} catch (InvalidCipherTextException | IllegalArgumentException ex) {
			throw notAuthentic(person, service);
		}
		try {
			return SignInCredentials.decode(plainText);
		} catch (IOException ex) {
			throw notAuthentic(person, service);
		} finally {
			Arrays.fill(plainText, (byte) 0);
		}
	}

	/**
	 * The data each cipher text is bound to: the use of the key, the person and the target.
	 */
	private static byte[] associatedData(Person person, SignInTarget target) {
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(buffer)) {
			out.writeUTF(PURPOSE);
			out.writeUTF(person.tIdLocal().toExternalForm());
			out.writeUTF(target.service());
			out.writeUTF(target.address());
			out.writeUTF(storedAccount(target.account()));
		} catch (IOException ex) {
			throw new AssertionError("Writing to memory does not fail.", ex);
		}
		return buffer.toByteArray();
	}

	private static NotAuthenticException notAuthentic(Person person, String service) {
		return new NotAuthenticException(
			I18NConstants.ERROR_SIGN_IN_NOT_AUTHENTIC__SERVICE_PERSON.fill(service, person.getName()));
	}

	private AuthenticatedEncryption encryption() {
		AuthenticatedEncryption result;
		try {
			result = EncryptionKeySecret.encryption(getConfig().getKeySecret());
		} catch (I18NRuntimeException ex) {
			// Logged once per reason until the key is back. The message names the secret, never its value.
			String failure = String.valueOf(ex.getMessage());
			if (!failure.equals(_loggedKeyFailure.getAndSet(failure))) {
				Logger.error("Cannot read the sign-ins of the persons at services: " + failure, ServiceSignInService.class);
			}
			throw new KeyUnavailableException(ex);
		}
		_loggedKeyFailure.set(null);
		return result;
	}

	private static TLClass signInType() {
		return (TLClass) TLModelUtil.findType(ServiceSignIn.MODULE, ServiceSignIn.SIGN_IN_TYPE);
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The stored tokens of a sign-in do not decrypt for its person and service: they were changed,
	 * encrypted with another key, or belong to another sign-in.
	 *
	 * <p>
	 * Such a sign-in stays stored: it is usable again once the former key or address is back.
	 * </p>
	 */
	public static final class NotAuthenticException extends I18NRuntimeException {

		NotAuthenticException(ResKey message) {
			super(message);
		}

	}

	/**
	 * The key of the sign-ins is not available: no secret is named, the secret is missing, or it
	 * holds no key.
	 *
	 * <p>
	 * An error of the installation that the person cannot fix by signing in again. The stored
	 * sign-ins stay: they are usable again once the key is back. The message names the secret,
	 * never its value.
	 * </p>
	 */
	public static final class KeyUnavailableException extends I18NRuntimeException {

		KeyUnavailableException(I18NRuntimeException cause) {
			super(cause.getErrorKey(), cause);
		}

	}

	/**
	 * Module of {@link ServiceSignInService}.
	 */
	public static final class Module extends TypedRuntimeModule<ServiceSignInService> {

		/** Singleton. */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<ServiceSignInService> getImplementation() {
			return ServiceSignInService.class;
		}
	}

}
