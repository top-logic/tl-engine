/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.login;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import jakarta.servlet.ServletRequest;

import com.top_logic.base.accesscontrol.IdentityVerificationHandler;
import com.top_logic.base.accesscontrol.IdentityVerifications;
import com.top_logic.base.accesscontrol.Login.LoginDeniedException;
import com.top_logic.base.accesscontrol.LoginCredentials;
import com.top_logic.base.accesscontrol.LoginFailuresModule;
import com.top_logic.base.accesscontrol.RetryDeniedException;
import com.top_logic.base.accesscontrol.loginmethod.LoginMethod;
import com.top_logic.base.accesscontrol.loginmethod.LoginMethods;
import com.top_logic.base.security.device.interfaces.AuthenticationDevice;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.ConfirmedContinuation;
import com.top_logic.layout.view.command.Continuation;
import com.top_logic.layout.view.command.InterruptibleViewAction;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.login.PasswordPromptDialogControl.Choice;
import com.top_logic.layout.view.login.PasswordPromptDialogControl.Verifier;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;

/**
 * Interruptible {@link ViewAction} that lets the chain continue only after the user has proven
 * again that they are the holder of the account the session belongs to.
 *
 * <p>
 * The guard for a step whose consequences outlive the session that took it - handing a deputy the
 * right to act in the user's name, changing the password itself - where the question is not what
 * the session may do but whether the person at the keyboard is the account holder. Placed in a
 * command chain like {@code <confirm>}, typically after {@code <store-form-state/>} and before the
 * action it protects, so that no transaction is held open while the dialog is on screen.
 * </p>
 *
 * <p>
 * The proof is given with any factor the account has, and the user chooses among them in one
 * dialog: the password of the account, if it {@link AuthenticationDevice#hasPasswordLogin(Person)
 * has one}, which the account's {@link AuthenticationDevice} checks; a sign-in at an external
 * identity provider, for the {@link LoginMethod} that established the session and for every method
 * the account has a {@link LoginMethod#isLinked(Person) connected identity} at; and every
 * {@link IdentityFactor} of the {@link IdentityFactorsConfig} that is
 * {@link IdentityFactor#isOffered(Person) offered} to the account. A sign-in opens a browser window of
 * its own, walks through the provider's authentication and returns to the application, and closes
 * itself again. The answer is given in the window the command was run in: the dialog the user left
 * behind closes once the confirmation has arrived, and a sign-in as another account, or one that
 * took longer than the confirmation is offered, aborts the chain with its reason shown there. A
 * session whose only factor is one sign-in is sent there directly, with a dialog that waits for the
 * sign-in.
 * </p>
 *
 * <p>
 * The account to confirm is always the session's own; nothing the view passes in can name another
 * one. On the confirmation the chain {@link Continuation#resume(Object) resumes} with its input
 * unchanged; a cancelled dialog {@link Continuation#abort() aborts} it, running the compensations of
 * the actions already executed.
 * </p>
 *
 * <p>
 * The guard fails closed. Where it cannot ask - no session account, the anonymous account, an
 * account without any factor, or a headless context without a dialog manager - the chain aborts
 * rather than passing, and a password
 * the device does not accept is a password not confirmed, whether it was mistyped or the device
 * authenticates elsewhere and accepts none.
 * </p>
 *
 * @implNote The external round trip meets the waiting chain in
 *           {@link IdentityVerifications#forCurrentSession()}: the guard registers what it expects
 *           and hands the one token to every login method it offers - to the one that established
 *           the session through {@link LoginMethod#getReauthenticationUrl(String)}, to the others
 *           through {@link LoginMethod#getIdentificationUrl(String)} - and the request coming back
 *           from the provider completes the entry, whose
 *           {@link ChainAwaitingIdentity} handler runs on that request's thread. It carries the
 *           rest of the chain into the window waiting for it and reports a failure of that chain
 *           there, exactly as a command failing in that window is reported; the request that
 *           brought the confirmation sees none of it and answers for the identity alone. Only an
 *           identity of the session's own account is accepted, see
 *           {@link IdentityVerificationHandler#reauthentication()}. A confirmation given otherwise
 *           - a password, an {@link IdentityFactor} - withdraws the token, and so does leaving the
 *           dialog, so that no sign-in arriving later continues the chain. The password is checked by
 *           {@link AuthenticationDevice#authentify(LoginCredentials)}, the same check a login makes,
 *           guarded by {@link LoginFailuresModule#attempt(String, com.top_logic.basic.util.ResKey1, LoginFailuresModule.Attempt)}
 *           and handed to {@link PasswordPromptDialogControl} as a
 *           {@link PasswordPromptDialogControl.Verifier}, which keeps the dialog open on a rejected
 *           password and reports only the accepted one. The passwords entered in the prompt are
 *           counted by the {@link LoginFailuresModule} under the same key as the logins of the
 *           account from the same client address
 *           ({@link LoginFailuresModule#accountKey(String, jakarta.servlet.ServletRequest)}), so
 *           that guesses in the prompt and at the login count together. After repeated wrong
 *           passwords, the prompt refuses further passwords for a growing time without asking the
 *           device, and says so under the input. A prompt answered without a request at hand counts
 *           under the account name alone.
 */
@InApp
public class VerifyIdentityAction extends InterruptibleViewAction {

	/**
	 * Configuration for {@link VerifyIdentityAction}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<VerifyIdentityAction> {

		/** Configuration tag of a {@link VerifyIdentityAction}. */
		String TAG_NAME = "verify-identity";

		/** Configuration name for {@link #getTitle()}. */
		String TITLE = "title";

		/** Configuration name for {@link #getMessage()}. */
		String MESSAGE = "message";

		@Override
		@ClassDefault(VerifyIdentityAction.class)
		Class<? extends VerifyIdentityAction> getImplementationClass();

		/**
		 * The title of the dialog asking for the confirmation.
		 *
		 * <p>
		 * Defaults to a generic title when not set.
		 * </p>
		 */
		@Name(TITLE)
		ResKey getTitle();

		/**
		 * The explanation shown above the factors offered, saying what the confirmation is asked
		 * for.
		 *
		 * <p>
		 * Worth setting wherever the action being guarded is not obvious from the dialog the user
		 * is standing in. Defaults to a generic request when not set. A session whose only factor
		 * is a sign-in at an external identity provider is sent there with a message of its own.
		 * </p>
		 */
		@Name(MESSAGE)
		ResKey getMessage();
	}

	private final ResKey _title;

	private final ResKey _message;

	/**
	 * Creates a new {@link VerifyIdentityAction} from configuration.
	 */
	@CalledByReflection
	public VerifyIdentityAction(InstantiationContext context, Config config) {
		_title = config.getTitle();
		_message = config.getMessage();
	}

	@Override
	public void execute(ReactContext context, ActionArguments arguments, Continuation continuation) {
		super.execute(context, arguments, new ConfirmedContinuation(arguments, continuation));
	}

	@Override
	public void execute(ReactContext context, Object input, Continuation chain) {
		DialogManager dialogManager = context.getDialogManager();
		if (dialogManager == null) {
			// Without a dialog the user cannot be asked, and an unasked guard must not let the chain
			// through.
			chain.abort();
			return;
		}

		// Every path of the dialog - an accepted password, a factor, a sign-in, a cancel - settles
		// the chain, and only the first one counts.
		Continuation continuation = new SettleOnce(chain);
		Person account = sessionAccount();

		Verifier verifier = createVerifier();
		List<IdentityFactor> factors = identityFactors(account);

		ChainAwaitingIdentity waiting = new ChainAwaitingIdentity(context,
			IdentityVerificationHandler.reauthentication(), input, continuation, VerifyIdentityAction.class,
			action -> runInWindow(context, action));
		String token = registerVerification(waiting);
		List<Choice> signIns = token == null ? List.of() : signIns(account, token);
		if (token != null && signIns.isEmpty()) {
			// No provider answers for this account: the confirmation will not arrive from outside.
			cancelVerification(token);
		}

		if (verifier == null && factors.isEmpty() && signIns.isEmpty()) {
			// Nothing to confirm the account with - asking would promise a confirmation that cannot
			// happen.
			ViewMessages.error(context, I18NConstants.ERROR_PASSWORD_NOT_VERIFIABLE);
			continuation.abort();
			return;
		}

		Runnable withdraw = () -> {
			if (!signIns.isEmpty()) {
				cancelVerification(token);
			}
		};

		if (verifier == null && factors.isEmpty() && signIns.size() == 1) {
			Choice signIn = signIns.get(0);
			waiting.setClosePrompt(openWaitingPrompt(context, dialogManager,
				title(I18NConstants.REAUTHENTICATION_TITLE),
				I18NConstants.REAUTHENTICATION_MESSAGE,
				// The provider's own label is the button: it names where the user signs in.
				signIn.getLabel(),
				signIn.getUrl(),
				() -> {
					withdraw.run();
					continuation.abort();
				}));
			return;
		}

		boolean passwordOnly = factors.isEmpty() && signIns.isEmpty();
		List<Choice> choices = new ArrayList<>(signIns);
		// Closes the dialog once a factor has confirmed the account; set as soon as the dialog is
		// open, which is before any of its buttons can be clicked.
		AtomicReference<Runnable> closePrompt = new AtomicReference<>();
		Resources resources = Resources.getInstance();
		for (IdentityFactor factor : factors) {
			choices.add(Choice.action(resources.getString(factor.getLabel()), factor.getIcon(),
				() -> factor.confirm(context, account,
					() -> {
						closePrompt.get().run();
						withdraw.run();
						continuation.resume(input);
					},
					// The user is back in the dialog and chooses again.
					() -> {})));
		}
		Runnable close = openPrompt(context, dialogManager,
			title(passwordOnly ? I18NConstants.VERIFY_PASSWORD_TITLE : I18NConstants.REAUTHENTICATION_TITLE),
			_message != null ? _message
				: passwordOnly ? I18NConstants.VERIFY_PASSWORD_MESSAGE : I18NConstants.VERIFY_IDENTITY_MESSAGE,
			verifier,
			choices,
			() -> {
				withdraw.run();
				continuation.resume(input);
			},
			() -> {
				withdraw.run();
				continuation.abort();
			});
		closePrompt.set(close);
		waiting.setClosePrompt(close);
	}

	/**
	 * The sign-ins at external identity providers that can confirm the given account, one
	 * {@link Choice#link(String, ThemeImage, String) link} for each login method.
	 *
	 * <p>
	 * The method that established the session answers its
	 * {@link LoginMethod#getReauthenticationUrl(String) re-authentication}; every other method that
	 * {@link LoginMethod#canIdentify() can identify} a user within the session is offered if the
	 * account has a {@link LoginMethod#isLinked(Person) connected identity} there.
	 * </p>
	 *
	 * @param account
	 *        The account of the session. Not <code>null</code>: without an account, no verification
	 *        is registered and no token handed out.
	 * @param token
	 *        The token of the registered verification, handed to every method offered.
	 */
	private List<Choice> signIns(Person account, String token) {
		Resources resources = Resources.getInstance();
		List<Choice> result = new ArrayList<>();
		for (LoginMethod method : loginMethods()) {
			String url = method.getReauthenticationUrl(token);
			if (url == null && method.canIdentify() && method.isLinked(account)) {
				url = method.getIdentificationUrl(token);
			}
			if (url == null) {
				// A method that only knows how to start a fresh login, or one the account has no
				// identity at.
				continue;
			}
			result.add(Choice.link(resources.getString(method.getLabel()), method.getIcon(), url));
		}
		return result;
	}

	/**
	 * The title of the dialog: the configured one, or the given default of the path that is taken.
	 */
	private ResKey title(ResKey defaultTitle) {
		return _title != null ? _title : defaultTitle;
	}

	/**
	 * Announces to the session that its account is about to authenticate again.
	 *
	 * @param waiting
	 *        The suspended chain, which takes the answer of the identity provider on the thread of
	 *        the request that brings it.
	 * @return The token addressing the announcement, to be carried to the identity provider and
	 *         back, or {@code null} when there is no session account whose return could be awaited.
	 */
	protected String registerVerification(ChainAwaitingIdentity waiting) {
		Person account = sessionAccount();
		if (account == null) {
			return null;
		}
		return IdentityVerifications.forCurrentSession().register(account, waiting);
	}

	/**
	 * Withdraws the announcement made by {@link #registerVerification(ChainAwaitingIdentity)} under the given
	 * token, because the confirmation is no longer awaited.
	 */
	protected void cancelVerification(String token) {
		IdentityVerifications.forCurrentSession().cancel(token);
	}

	/**
	 * The login methods asked whether they can authenticate the user of this session again.
	 *
	 * <p>
	 * The methods the application offers, in configured order; the first one that answers a URL is
	 * the one the user is sent to.
	 * </p>
	 */
	protected List<? extends LoginMethod> loginMethods() {
		return LoginMethods.all();
	}

	/**
	 * The {@link IdentityFactor}s offered to the given account.
	 *
	 * <p>
	 * The factors of the {@link IdentityFactorsConfig} that are
	 * {@link IdentityFactor#isOffered(Person) offered} to the account, in configured order; none for
	 * a session without an account.
	 * </p>
	 */
	protected List<IdentityFactor> identityFactors(Person account) {
		if (account == null) {
			return List.of();
		}
		List<IdentityFactor> result = new ArrayList<>();
		for (IdentityFactor factor : IdentityFactorsConfig.configured()) {
			if (factor.isOffered(account)) {
				result.add(factor);
			}
		}
		return result;
	}

	/**
	 * The account of the running session, or {@code null} for a session that belongs to no account.
	 *
	 * <p>
	 * Read from the session rather than from the chain, so that what is confirmed is always the
	 * identity of the user at the keyboard.
	 * </p>
	 */
	protected Person sessionAccount() {
		if (TLContext.isAnonymous()) {
			return null;
		}
		return TLContext.currentUser();
	}

	/**
	 * The verifier of the prompt: the {@link #createPasswordCheck() password check} under the
	 * back-off of the {@link #attemptKey() account}, or {@code null} when there is no password that
	 * can be checked, so that no password is asked for.
	 */
	private Verifier createVerifier() {
		Predicate<char[]> check = createPasswordCheck();
		if (check == null) {
			return null;
		}
		return password -> verify(check, password);
	}

	/**
	 * Checks a password entered in the prompt.
	 *
	 * <p>
	 * An empty password is rejected without troubling the device and without counting as an
	 * attempt. Every other password is checked under the back-off of the {@link #attemptKey()}: while
	 * it is backing off, the password is refused with the time to wait and the check is not run.
	 * </p>
	 *
	 * @return {@code null} for an accepted password, otherwise the reason of the rejection.
	 */
	private ResKey verify(Predicate<char[]> check, char[] password) {
		if (password == null || password.length == 0) {
			return I18NConstants.ERROR_WRONG_PASSWORD;
		}
		String key = attemptKey();
		if (key == null) {
			// No account to count the attempt for: nothing is confirmed.
			return I18NConstants.ERROR_WRONG_PASSWORD;
		}
		try {
			boolean accepted = LoginFailuresModule.getInstance().attempt(key,
				com.top_logic.layout.component.configuration.I18NConstants.ERROR_TOO_MANY_LOGIN_ATTEMPS__TIMEOUT,
				() -> check.test(password));
			return accepted ? null : I18NConstants.ERROR_WRONG_PASSWORD;
		} catch (RetryDeniedException ex) {
			return ex.getErrorKey();
		}
	}

	/**
	 * The key under which the passwords entered in the prompt are counted, or {@code null} when the
	 * session belongs to no account.
	 *
	 * <p>
	 * Determined for each entered password: the session's account and the client address of the
	 * request answering the prompt, the key a login of that account from that address is counted
	 * under, see {@link LoginFailuresModule#accountKey(String, jakarta.servlet.ServletRequest)}.
	 * </p>
	 */
	protected String attemptKey() {
		Person account = sessionAccount();
		if (account == null) {
			return null;
		}
		ServletRequest request =
			DefaultDisplayContext.hasDisplayContext() ? DefaultDisplayContext.getDisplayContext().asRequest() : null;
		return LoginFailuresModule.accountKey(account.getName(), request);
	}

	/**
	 * The check a password entered in the prompt has to pass, or {@code null} when the session's
	 * account has no password that can be checked.
	 *
	 * <p>
	 * The check is the account's own; counting the attempts and refusing them while backing off is
	 * done around it, see {@link #attemptKey()}. An account whose device has
	 * {@link AuthenticationDevice#hasPasswordLogin(Person) no password for it} is not asked for one.
	 * </p>
	 *
	 * @return The check, called with the (non-empty) characters the user entered; {@code null} for
	 *         no password input.
	 */
	protected Predicate<char[]> createPasswordCheck() {
		Person account = sessionAccount();
		if (account == null) {
			return null;
		}
		AuthenticationDevice device = account.getAuthenticationDevice();
		if (device == null || !device.hasPasswordLogin(account)) {
			return null;
		}
		return password -> authenticates(device, account, password);
	}

	/**
	 * Opens the dialog offering the factors of the account.
	 *
	 * @param context
	 *        The React context.
	 * @param dialogManager
	 *        The dialog manager to open the dialog with.
	 * @param title
	 *        The dialog title, the configured one or this action's own.
	 * @param message
	 *        The explanation shown above the factors, the configured one or this action's own.
	 * @param verifier
	 *        The check of the entered password, the {@link #createPasswordCheck() password check}
	 *        under the back-off of the {@link #attemptKey() account}; {@code null} for a dialog
	 *        without a password input.
	 * @param choices
	 *        The further factors, one button each: the sign-ins at identity providers and the
	 *        {@link IdentityFactor}s offered.
	 * @param onVerified
	 *        Continues the chain after an accepted password.
	 * @param onCancel
	 *        Aborts the chain.
	 * @return Closes the dialog once another factor has confirmed the account, see
	 *         {@link PasswordPromptDialogControl#openDialog(ReactContext, DialogManager, String,
	 *         String, String, PasswordPromptDialogControl.EntryKind, Verifier, List, Runnable,
	 *         Runnable)}.
	 */
	protected Runnable openPrompt(ReactContext context, DialogManager dialogManager, ResKey title, ResKey message,
			Verifier verifier, List<Choice> choices, Runnable onVerified, Runnable onCancel) {
		Resources resources = Resources.getInstance();
		return PasswordPromptDialogControl.openDialog(context, dialogManager,
			resources.getString(title), resources.getString(message),
			resources.getString(I18NConstants.VERIFY_PASSWORD_FIELD_LABEL),
			PasswordPromptDialogControl.EntryKind.PASSWORD, verifier, choices, onVerified, onCancel);
	}

	/**
	 * Opens the dialog that sends the user to the identity provider and waits for them to come
	 * back.
	 *
	 * @param context
	 *        The React context.
	 * @param dialogManager
	 *        The dialog manager to open the dialog with.
	 * @param title
	 *        The dialog title, the configured one or this action's own.
	 * @param message
	 *        The explanation of what the sign-in confirms and how the dialog ends.
	 * @param buttonLabel
	 *        The label of the button opening the sign-in, the login method's own.
	 * @param reauthenticationUrl
	 *        Where the provider authenticates the user, from
	 *        {@link LoginMethod#getReauthenticationUrl(String)} or
	 *        {@link LoginMethod#getIdentificationUrl(String)}.
	 * @param onCancel
	 *        Withdraws the awaited confirmation and aborts the chain.
	 * @return Closes the prompt once the confirmation has arrived, see
	 *         {@link ReauthenticationPromptDialogControl#openDialog}.
	 */
	protected Runnable openWaitingPrompt(ReactContext context, DialogManager dialogManager, ResKey title,
			ResKey message, String buttonLabel, String reauthenticationUrl, Runnable onCancel) {
		Resources resources = Resources.getInstance();
		return ReauthenticationPromptDialogControl.openDialog(context, dialogManager,
			resources.getString(title), resources.getString(message), buttonLabel,
			reauthenticationUrl, onCancel);
	}

	/**
	 * Runs the given action in the window of the given context, from whatever thread is calling.
	 *
	 * @implNote The step that needs a browser, see
	 *           {@link ChainAwaitingIdentity#runInWindow(ReactContext, Runnable)}.
	 */
	protected void runInWindow(ReactContext context, Runnable action) {
		ChainAwaitingIdentity.runInWindow(context, action);
	}

	/**
	 * Whether the given password authenticates the given account against its device.
	 *
	 * <p>
	 * A device that refuses to look at the account at all counts as a rejection: every path but an
	 * accepted password ends in {@code false}.
	 * </p>
	 */
	private static boolean authenticates(AuthenticationDevice device, Person account, char[] password) {
		try {
			return device.authentify(LoginCredentials.fromUserAndPassword(account, password));
		} catch (LoginDeniedException ex) {
			return false;
		}
	}

	/**
	 * {@link Continuation} of the guarded chain that lets only the first of the dialog's outcomes
	 * through.
	 *
	 * <p>
	 * The factors of the dialog answer on different threads - a sign-in on the request returning
	 * from the identity provider, a password or an {@link IdentityFactor} in the window - so two of
	 * them may race. The chain is resumed or aborted once; a later outcome is dropped.
	 * </p>
	 */
	private static final class SettleOnce implements Continuation {

		private final Continuation _chain;

		private final AtomicBoolean _settled = new AtomicBoolean();

		SettleOnce(Continuation chain) {
			_chain = chain;
		}

		@Override
		public void resume(Object value) {
			if (_settled.compareAndSet(false, true)) {
				_chain.resume(value);
			}
		}

		@Override
		public void abort() {
			if (_settled.compareAndSet(false, true)) {
				_chain.abort();
			}
		}

		@Override
		public void proceed(Runnable part) {
			_chain.proceed(part);
		}

		@Override
		public void onAbort(Runnable compensation) {
			_chain.onAbort(compensation);
		}

		@Override
		public ButtonTone tone() {
			return _chain.tone();
		}
	}

	/**
	 * Opens the dialog asking for the identity.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
