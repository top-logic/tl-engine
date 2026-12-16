/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.login;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE;

import junit.framework.Test;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.base.accesscontrol.LoginFailure;
import com.top_logic.base.accesscontrol.VerificationResult;
import com.top_logic.base.accesscontrol.VerifiedIdentity;
import com.top_logic.base.security.device.interfaces.AuthenticationDevice;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.base.accesscontrol.LoginFailuresModule;
import com.top_logic.base.accesscontrol.loginmethod.LoginMethod;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.command.Continuation;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.ViewActionChain;
import com.top_logic.layout.view.element.PanelElement;
import com.top_logic.layout.view.login.ChainAwaitingIdentity;
import com.top_logic.layout.view.login.I18NConstants;
import com.top_logic.layout.view.login.IdentityFactor;
import com.top_logic.layout.view.login.PasswordPromptDialogControl.Choice;
import com.top_logic.layout.view.login.PasswordPromptDialogControl.Verifier;
import com.top_logic.layout.view.login.VerifyIdentityAction;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests {@link VerifyIdentityAction}, the guard that lets a command chain continue only after the
 * user has proven again that they are the account holder.
 *
 * <p>
 * What is exercised here is the guard's control over the chain: which way it asks, where it may not
 * ask it aborts, where it asks it waits, and the answer it gets decides whether the chain continues
 * or unwinds. The prompts themselves are replaced by a {@link Prompt} and a {@link WaitingPrompt}
 * standing in for the user, so that the dialogs' own behaviour - the wrong password drawn under the
 * emptied input, the sign-in window opening from the click - stays where only a browser can judge
 * it.
 * </p>
 */
public class TestVerifyIdentityAction extends BasicTestCase {

	/** What the action after the guard fails with. */
	private static final String FAILURE_MESSAGE = "The password of this account is kept elsewhere.";

	/** What an action after the guard saw, one entry per run. */
	private final List<Object> _downstream = new ArrayList<>();

	/** What the chain settled with, one entry per run. */
	private final List<Object> _completions = new ArrayList<>();

	/** What was shown to the user of the window the chain belongs to. */
	private final List<HTMLFragment> _shown = new ArrayList<>();

	@Override
	protected void tearDown() throws Exception {
		// Each test starts without the failures an earlier one has recorded.
		LoginFailuresModule.getInstance().notifyLoginSuccessed(Fixture.ATTEMPT_KEY);
		super.tearDown();
	}

	/**
	 * Tests that a context without a dialog manager - a chain running headless - aborts instead of
	 * letting an unasked guard pass.
	 */
	public void testHeadlessAborts() {
		Fixture guard = new Fixture(password -> true);

		run(guard, "in", headlessContext());

		assertTrue("Nothing downstream of an unasked guard runs.", _downstream.isEmpty());
		assertEquals("An aborted chain settles without a value.", Collections.singletonList(null), _completions);
		assertFalse("A guard that cannot ask does not open a prompt.", guard.asked());
	}

	/**
	 * Tests that an account whose password cannot be checked - here the account-less context of a
	 * test, as a session-less or anonymous request has - aborts the chain.
	 */
	public void testUnverifiableAccountAborts() {
		// The production verifier, over a context that has no session account.
		VerifyIdentityAction guard = newAction();

		run(guard, "in");

		assertTrue("Nothing downstream of a guard that cannot verify runs.", _downstream.isEmpty());
		assertEquals(Collections.singletonList(null), _completions);
	}

	/**
	 * Tests that the guard suspends the chain while the prompt is open, and that a password the
	 * verifier accepts continues it with the input unchanged.
	 */
	public void testAcceptedPasswordResumesChain() {
		Fixture guard = new Fixture(password -> "secret".equals(new String(password)));

		run(guard, "in");

		assertTrue("The chain waits for the answer.", _downstream.isEmpty());
		assertEquals(List.of(), _completions);

		assertTrue(guard.enter("secret"));

		assertEquals("The guard hands its input on unchanged.", List.of("in"), _downstream);
		assertEquals(List.of("in"), _completions);
	}

	/**
	 * Tests that a password the verifier rejects neither continues nor ends the chain: the user
	 * stays in the prompt and may try again.
	 */
	public void testRejectedPasswordHoldsChain() {
		Fixture guard = new Fixture(password -> "secret".equals(new String(password)));

		run(guard, "in");

		assertFalse("The verifier rejects the wrong password.", guard.enter("wrong"));

		assertTrue("A rejected password runs nothing downstream.", _downstream.isEmpty());
		assertEquals("A rejected password neither completes nor aborts the chain.", List.of(), _completions);

		assertTrue("The next attempt is accepted.", guard.enter("secret"));
		assertEquals(List.of("in"), _downstream);
	}

	/**
	 * Tests that a wrong password is counted for the account and says so under the input, and that
	 * the accepted password clears the count.
	 */
	public void testWrongPasswordRecordsFailure() {
		Fixture guard = new Fixture(password -> "secret".equals(new String(password)));

		run(guard, "in");

		assertFalse(guard.enter("wrong"));
		assertEquals("The user reads that the password was wrong.",
			I18NConstants.ERROR_WRONG_PASSWORD, guard.rejection());
		LoginFailure failure = LoginFailuresModule.getInstance().getFailureFor(Fixture.ATTEMPT_KEY);
		assertNotNull("The wrong password is counted for the account.", failure);
		assertEquals(1, failure.getFailureCnt());

		assertTrue(guard.enter("secret"));
		assertNull("The accepted password clears the count.",
			LoginFailuresModule.getInstance().getFailureFor(Fixture.ATTEMPT_KEY));
	}

	/**
	 * Tests that an account backing off after repeated wrong passwords is refused without asking
	 * its device, and that the user reads how long to wait instead of a wrong password.
	 */
	public void testBackingOffDoesNotAskDevice() {
		int[] asked = { 0 };
		Fixture guard = new Fixture(password -> {
			asked[0]++;
			return "secret".equals(new String(password));
		});

		run(guard, "in");

		// The attempts accepted without delay, each answered by the device.
		while (LoginFailuresModule.getInstance().getFailureFor(Fixture.ATTEMPT_KEY) == null
			|| LoginFailuresModule.getInstance().getFailureFor(Fixture.ATTEMPT_KEY).allowRetry()) {
			assertFalse(guard.enter("wrong"));
			assertEquals(I18NConstants.ERROR_WRONG_PASSWORD, guard.rejection());
			assertTrue("The account backs off after a few wrong passwords.", asked[0] < 10);
		}
		int askedBeforeBackOff = asked[0];

		assertFalse("Even the right password is refused while backing off.", guard.enter("secret"));
		assertEquals("The device is not asked while backing off.", askedBeforeBackOff, asked[0]);

		ResKey rejection = guard.rejection();
		assertEquals("The user reads that there were too many attempts.",
			com.top_logic.layout.component.configuration.I18NConstants.ERROR_TOO_MANY_LOGIN_ATTEMPS__TIMEOUT
				.getKey(),
			rejection.getKey());
		long seconds = ((Number) rejection.arguments()[0]).longValue();
		assertTrue("The message names the seconds to wait: " + seconds, seconds > 0);

		assertTrue("A refused password neither completes nor aborts the chain.", _completions.isEmpty());
		assertTrue(_downstream.isEmpty());
	}

	/**
	 * Tests that leaving the prompt without an accepted password aborts the chain.
	 */
	public void testCancelAborts() {
		Fixture guard = new Fixture(password -> true);

		run(guard, "in");
		guard.cancel();

		assertTrue("Nothing downstream of a cancelled guard runs.", _downstream.isEmpty());
		assertEquals(Collections.singletonList(null), _completions);
	}

	/**
	 * Tests that a session an identity provider can authenticate again is sent there: the guard
	 * announces the awaited confirmation, opens the waiting prompt on the URL that provider
	 * answered, and holds the chain until the confirmation arrives.
	 */
	public void testExternalConfirmationResumesChain() {
		Fixture guard = externalGuard();

		run(guard, "in");

		assertFalse("A session confirmed only elsewhere is not asked in a dialog of choices.", guard.asked());
		assertEquals("The provider is sent the token of the awaited confirmation.",
			"https://provider.example/auth?verification=" + Fixture.TOKEN, guard.waiting().url());
		assertTrue("The chain waits for the confirmation.", _downstream.isEmpty());
		assertEquals(List.of(), _completions);

		// What the authentication servlet does once the provider has confirmed the account.
		guard.confirm();

		assertTrue("The prompt closes itself once the confirmation has arrived.", guard.waiting().closed());
		assertEquals("The guard hands its input on unchanged.", List.of("in"), _downstream);
		assertEquals(List.of("in"), _completions);
		assertEquals("A confirmation that arrived withdraws nothing.", List.of(), guard.withdrawn());
	}

	/**
	 * Tests that a sign-in as another account closes the waiting prompt, shows why in the window
	 * the chain waits in, and aborts the chain.
	 */
	public void testExternalMismatchAbortsInWindow() throws IOException {
		Fixture guard = externalGuard();

		run(guard, "in", dialogContext(sink()));
		guard.answer(VerificationResult.mismatch());

		assertTrue("The prompt closes on any answer.", guard.waiting().closed());
		assertTrue("Nothing downstream of a refused confirmation runs.", _downstream.isEmpty());
		assertEquals(Collections.singletonList(null), _completions);
		assertEquals("The refusal is shown in the window the chain waits in.", 1, _shown.size());
		assertEquals(Resources.getInstance().getString(
			com.top_logic.base.accesscontrol.I18NConstants.ERROR_IDENTITY_MISMATCH), message(_shown.get(0)));
	}

	/**
	 * Tests that a confirmation answered after its expiry closes the waiting prompt, shows that it
	 * expired in the window the chain waits in, and aborts the chain.
	 */
	public void testExternalExpiryAbortsInWindow() throws IOException {
		Fixture guard = externalGuard();

		run(guard, "in", dialogContext(sink()));
		guard.expire();

		assertTrue("The prompt closes on an expiry.", guard.waiting().closed());
		assertTrue("Nothing downstream of an expired confirmation runs.", _downstream.isEmpty());
		assertEquals(Collections.singletonList(null), _completions);
		assertEquals("The expiry is shown in the window the chain waits in.", 1, _shown.size());
		assertEquals(Resources.getInstance().getString(
			com.top_logic.base.accesscontrol.I18NConstants.ERROR_IDENTITY_VERIFICATION_EXPIRED),
			message(_shown.get(0)));
	}

	/**
	 * Tests that leaving the waiting prompt aborts the chain and withdraws the confirmation the
	 * guard no longer waits for.
	 */
	public void testExternalCancelAborts() {
		Fixture guard = externalGuard();

		run(guard, "in");
		guard.waiting().cancel();

		assertEquals("The announcement is withdrawn.", List.of(Fixture.TOKEN), guard.withdrawn());
		assertTrue("Nothing downstream of a cancelled guard runs.", _downstream.isEmpty());
		assertEquals(Collections.singletonList(null), _completions);
	}

	/**
	 * Tests that a user-level failure of the resumed chain - a password the account's device refuses
	 * to change - is shown in the window the chain belongs to, and that the request bringing the
	 * confirmation is left with nothing to answer for.
	 */
	public void testFailingChainReportsUserError() throws IOException {
		Fixture guard = externalGuard();
		runFailing(guard, new TopLogicException(ResKey.text(FAILURE_MESSAGE)));

		// Returns normally: what the chain does with the confirmed identity is not the outcome of
		// the confirmation.
		guard.confirm();

		assertTrue("The prompt is closed before the chain is taken up again.", guard.waiting().closed());
		assertEquals("The failure is reported to the window the chain belongs to.", 1, _shown.size());
		assertEquals("The user reads what the chain refused.",
			FAILURE_MESSAGE, message(_shown.get(0)));
		assertEquals("A chain that failed settles with nothing.", List.of(), _completions);
	}

	/**
	 * Tests that a failure nobody expected is reported the same way, rather than escaping into the
	 * request that carried the confirmation.
	 */
	public void testFailingChainReportsUnexpectedError() throws IOException {
		Fixture guard = externalGuard();
		runFailing(guard, new IllegalStateException(FAILURE_MESSAGE));

		guard.confirm();

		assertEquals("The failure is reported to the window the chain belongs to.", 1, _shown.size());
		String message = message(_shown.get(0));
		assertTrue("An unexpected failure is reported as failed command: " + message,
			message.startsWith(Resources.getInstance().getString(com.top_logic.layout.react.I18NConstants.ERROR_COMMAND_FAILED)));
		assertTrue("The message of an unexpected failure is what the user is left with: " + message,
			message.contains(FAILURE_MESSAGE));
	}

	/**
	 * Tests that the refusal answered for a failed decision names all messages of the failure, when
	 * the window the chain waits in is gone and cannot show them.
	 */
	public void testFailedDecisionWithoutWindowNamesAllReasons() {
		TopLogicException failure = new TopLogicException(ResKey.text("The account cannot be connected."),
			new TopLogicException(ResKey.text("The identity belongs to another account.")));
		ChainAwaitingIdentity waiting = new ChainAwaitingIdentity(dialogContext(sink()), (expected, identity) -> {
			throw failure;
		}, "in", new UntouchedContinuation(),
			TestVerifyIdentityAction.class, action -> {
				// The window is gone.
			});

		VerificationResult result = waiting.handle(null, null);

		assertFalse(result.isDelivered());
		assertEquals("The account cannot be connected. The identity belongs to another account.",
			Resources.getInstance().getString(result.getMessage()));
		assertEquals("There is no window to show the refusal in.", List.of(), _shown);
	}

	/**
	 * Tests that a chain running through after the confirmation says nothing to the user.
	 */
	public void testSucceedingChainReportsNothing() {
		Fixture guard = externalGuard();

		run(guard, "in", dialogContext(sink()));
		guard.confirm();

		assertEquals("The guard hands its input on unchanged.", List.of("in"), _downstream);
		assertTrue("A chain that ran through reports nothing.", _shown.isEmpty());
	}

	/**
	 * Tests that a session no identity provider answers for is asked for its password, and that the
	 * announcement made while asking around is withdrawn again.
	 */
	public void testWithoutProviderAsksForPassword() {
		Fixture guard = new Fixture(password -> "secret".equals(new String(password)));
		guard.offer(new FakeLoginMethod("keycloak", null));

		run(guard, "in");

		assertNull("No provider answers, so no window is waited for.", guard.waitingOrNull());
		assertEquals("The announcement nobody answers is withdrawn.", List.of(Fixture.TOKEN), guard.withdrawn());
		assertTrue("The password is asked for.", guard.asked());

		assertTrue(guard.enter("secret"));
		assertEquals(List.of("in"), _downstream);
	}

	/**
	 * Tests that an account without a password is never asked for one: the dialog offers the
	 * factors the account has, and one of them confirms it.
	 */
	public void testAccountWithoutPasswordGetsNoPasswordInput() {
		Person account = TestPerson.createPerson("verifyIdentityNoPassword");
		try {
			assertFalse("Test requires an account without password.",
				account.getAuthenticationDevice().hasPasswordLogin(account));
			Fixture guard = Fixture.forAccount(account);
			FakeFactor factor = new FakeFactor(true);
			guard.offer(factor);

			run(guard, "in");

			assertTrue("The account is asked in a dialog.", guard.asked());
			assertFalse("An account without a password gets no password input.", guard.prompt().hasPasswordInput());
			assertEquals("The factor of the account is offered.", List.of("factor"), guard.prompt().labels());

			guard.prompt().choose(0);
			assertSame("The factor confirms the session's account.", account, factor.confirming());
			factor.confirmed();

			assertTrue("The dialog closes once the factor has confirmed.", guard.prompt().closed());
			assertEquals(List.of("in"), _downstream);
			assertEquals(List.of("in"), _completions);
		} finally {
			TestPerson.deletePersonAndUser(account);
		}
	}

	/**
	 * Tests that an account with a password stored by its device is asked for it besides its other
	 * factors, and that the password confirms it as before.
	 */
	public void testAccountWithPasswordConfirmsWithPassword() {
		Person account = TestPerson.createPerson("verifyIdentityWithPassword");
		try {
			AuthenticationDevice device = account.getAuthenticationDevice();
			try (Transaction tx = account.getKnowledgeBase().beginTransaction(NO_COMMIT_MESSAGE)) {
				device.setPassword(account, "Secret-1234".toCharArray());
				tx.commit();
			}
			Fixture guard = Fixture.forAccount(account);
			guard.offer(new FakeFactor(true));

			run(guard, "in");

			assertTrue("An account with a password gets a password input.", guard.prompt().hasPasswordInput());
			assertEquals("The other factors are offered besides.", List.of("factor"), guard.prompt().labels());

			assertFalse("A wrong password is rejected by the account's device.", guard.enter("wrong"));
			assertTrue(_completions.isEmpty());
			assertTrue("The password of the account confirms it.", guard.enter("Secret-1234"));
			assertEquals(List.of("in"), _downstream);
		} finally {
			TestPerson.deletePersonAndUser(account);
		}
	}

	/**
	 * Tests that a factor not offered to the account gets no button, and that a factor left without
	 * a confirmation leaves the user in the dialog.
	 */
	public void testFactorNotOfferedAndCancelled() {
		Fixture guard = new Fixture(password -> "secret".equals(new String(password)));
		FakeFactor offered = new FakeFactor(true);
		guard.offer(offered);
		guard.offer(new FakeFactor(false));

		run(guard, "in");

		assertEquals("Only the offered factor has a button.", List.of("factor"), guard.prompt().labels());
		guard.prompt().choose(0);
		offered.cancelled();

		assertFalse("A factor left without confirmation does not close the dialog.", guard.prompt().closed());
		assertTrue("The chain still waits.", _completions.isEmpty());

		assertTrue("The user chooses again.", guard.enter("secret"));
		assertEquals(List.of("in"), _downstream);
	}

	/**
	 * Tests that a login method that did not establish the session is offered when the account has
	 * an identity connected with it, through its identification URL, while one without a connected
	 * identity is not.
	 */
	public void testLinkedIdentityOffered() {
		Fixture guard = new Fixture(password -> "secret".equals(new String(password)));
		guard.offer(new FakeLoginMethod("keycloak", null));
		guard.offer(new FakeLoginMethod("linked", null).identifying("https://linked.example/identify?verification=", true));
		guard.offer(new FakeLoginMethod("unlinked", null).identifying("https://unlinked.example/identify?verification=", false));

		run(guard, "in");

		assertTrue("The password is asked for besides.", guard.prompt().hasPasswordInput());
		assertEquals("Only the method the account is linked at is offered.", List.of("linked"),
			guard.prompt().labels());
		assertEquals("The linked method is sent the token of the awaited confirmation.",
			"https://linked.example/identify?verification=" + Fixture.TOKEN, guard.prompt().url(0));

		guard.confirm();

		assertTrue("The dialog closes once the sign-in has confirmed.", guard.prompt().closed());
		assertEquals(List.of("in"), _downstream);
		assertEquals(List.of("in"), _completions);
	}

	/**
	 * Tests that a sign-in of another account than the session's is refused, and that a sign-in of
	 * the session's own account confirms it.
	 */
	public void testSignInOfOtherAccountRefused() throws IOException {
		Person account = TestPerson.createPerson("verifyIdentityOwner");
		Person other = TestPerson.createPerson("verifyIdentityOther");
		try {
			Fixture guard = Fixture.forAccount(account);
			guard.offer(new FakeLoginMethod("linked", null).identifying("https://linked.example/identify?verification=", true));
			guard.offer(new FakeFactor(true));

			run(guard, "in", dialogContext(sink()));
			guard.signIn(account, other);

			assertTrue("Nothing downstream of a sign-in as another account runs.", _downstream.isEmpty());
			assertEquals(Collections.singletonList(null), _completions);
			assertEquals("The refusal is shown in the window the chain waits in.", 1, _shown.size());
			assertEquals(Resources.getInstance().getString(
				com.top_logic.base.accesscontrol.I18NConstants.ERROR_IDENTITY_MISMATCH), message(_shown.get(0)));
		} finally {
			TestPerson.deletePersonAndUser(other);
			TestPerson.deletePersonAndUser(account);
		}
	}

	/**
	 * Tests that a sign-in of the session's own account offered besides other factors confirms it.
	 */
	public void testSignInOfOwnAccountConfirms() {
		Person account = TestPerson.createPerson("verifyIdentitySelf");
		try {
			Fixture guard = Fixture.forAccount(account);
			guard.offer(new FakeLoginMethod("linked", null).identifying("https://linked.example/identify?verification=", true));
			guard.offer(new FakeFactor(true));

			run(guard, "in");
			guard.signIn(account, account);

			assertTrue(guard.prompt().closed());
			assertEquals(List.of("in"), _downstream);
		} finally {
			TestPerson.deletePersonAndUser(account);
		}
	}

	/**
	 * Tests that an account without any factor - no password, no sign-in, no other factor - aborts
	 * the chain with the reason shown, without asking.
	 */
	public void testNoFactorAborts() throws IOException {
		Fixture guard = new Fixture(null);
		guard.offer(new FakeLoginMethod("keycloak", null));
		guard.offer(new FakeFactor(false));

		run(guard, "in", dialogContext(sink()));

		assertFalse("Nothing is asked.", guard.asked());
		assertNull(guard.waitingOrNull());
		assertTrue(_downstream.isEmpty());
		assertEquals(Collections.singletonList(null), _completions);
		assertEquals("The announcement nobody answers is withdrawn.", List.of(Fixture.TOKEN), guard.withdrawn());
		assertEquals(1, _shown.size());
		assertEquals(Resources.getInstance().getString(I18NConstants.ERROR_PASSWORD_NOT_VERIFIABLE),
			message(_shown.get(0)));
	}

	/**
	 * Tests that leaving the dialog withdraws the awaited sign-in and aborts the chain, and that a
	 * sign-in answered nevertheless does not continue it.
	 */
	public void testCancelWithdrawsSignIn() {
		Fixture guard = new Fixture(password -> true);
		guard.offer(new FakeLoginMethod("keycloak", "https://provider.example/auth?verification="));

		run(guard, "in");
		assertEquals("The sign-in is offered besides the password.", List.of("keycloak"), guard.prompt().labels());
		guard.cancel();

		assertEquals("The announcement is withdrawn.", List.of(Fixture.TOKEN), guard.withdrawn());
		assertEquals(Collections.singletonList(null), _completions);

		// A confirmation racing the cancel.
		guard.confirm();

		assertTrue("A late confirmation runs nothing downstream.", _downstream.isEmpty());
		assertEquals("The chain is settled once.", Collections.singletonList(null), _completions);
	}

	/**
	 * Tests that a confirmation by password withdraws the awaited sign-in, and that a sign-in
	 * answered nevertheless does not run the chain a second time.
	 */
	public void testPasswordWithdrawsSignIn() {
		Fixture guard = new Fixture(password -> "secret".equals(new String(password)));
		guard.offer(new FakeLoginMethod("keycloak", "https://provider.example/auth?verification="));

		run(guard, "in");
		assertTrue(guard.enter("secret"));

		assertEquals("The announcement is withdrawn.", List.of(Fixture.TOKEN), guard.withdrawn());
		guard.confirm();

		assertEquals("The chain runs once.", List.of("in"), _downstream);
		assertEquals(List.of("in"), _completions);
	}

	/**
	 * Tests that the guard's tag is what a command chain writes it as, and that the chain it is
	 * written into instantiates.
	 */
	public void testConfiguration() throws Exception {
		String view = """
				<view>
					<panel>
						<commands>
							<generic-command name="change">
								<%s/>
							</generic-command>
						</commands>
					</panel>
				</view>
				""".formatted(VerifyIdentityAction.Config.TAG_NAME);

		DefaultInstantiationContext context = new DefaultInstantiationContext(TestVerifyIdentityAction.class);
		Map<String, ConfigurationDescriptor> descriptors = Collections.singletonMap(
			"view", TypedConfiguration.getConfigurationDescriptor(ViewElement.Config.class));
		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		reader.setSource(CharacterContents.newContent(view, "test-verify-identity.view.xml"));
		ViewElement.Config config = (ViewElement.Config) reader.read();
		context.checkErrors();

		PanelElement.Config panel = (PanelElement.Config) config.getContent();
		GenericViewCommand.Config command = (GenericViewCommand.Config) panel.getCommands().get(0);
		assertTrue("The tag names the guard.", command.getActions().get(0) instanceof VerifyIdentityAction.Config);
		assertNull("Without a configured title the guard falls back to its own.",
			((VerifyIdentityAction.Config) command.getActions().get(0)).getTitle());

		assertTrue("The chain instantiates.", context.getInstance(command) instanceof GenericViewCommand);
		context.checkErrors();
	}

	private void run(ViewAction guard, Object input) {
		run(guard, input, dialogContext());
	}

	private void run(ViewAction guard, Object input, ReactContext context) {
		ViewActionChain.run(context, List.of(guard, (ctx, value) -> {
			_downstream.add(value);
			return value;
		}), args(input), _completions::add);
	}

	/**
	 * Runs a chain whose action after the guard throws the given failure, in a window that records
	 * what is shown in it.
	 */
	private void runFailing(ViewAction guard, RuntimeException failure) {
		ViewActionChain.run(dialogContext(sink()), List.of(guard, (ctx, value) -> {
			throw failure;
		}), args("in"), _completions::add);
	}

	/** A guard whose session an identity provider answers for. */
	private static Fixture externalGuard() {
		Fixture guard = new Fixture(null);
		guard.offer(new FakeLoginMethod("keycloak", "https://provider.example/auth?verification="));
		return guard;
	}

	/** A sink collecting what is shown in the window. */
	private ErrorSink sink() {
		return new ErrorSink() {
			@Override
			public void showError(HTMLFragment content) {
				_shown.add(content);
			}

			@Override
			public void showWarning(HTMLFragment content) {
				_shown.add(content);
			}

			@Override
			public void showInfo(HTMLFragment content) {
				_shown.add(content);
			}
		};
	}

	/** The text a message shown to the user reads, with the markup around it stripped. */
	private static String message(HTMLFragment shown) throws IOException {
		TagWriter out = new TagWriter();
		shown.write(new DummyDisplayContext(), out);
		return out.toString().replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").trim();
	}

	/**
	 * A context of a display that reaches no browser: without an update queue it has no
	 * {@link DialogManager}, which is what a chain running outside a session sees.
	 */
	private static ReactContext headlessContext() {
		return new DefaultViewContext(new DefaultReactContext("", "test", null, new ReactWindowRegistry("test")));
	}

	/**
	 * A context that can open a dialog, so that what stops the chain is the guard's own verdict and
	 * not the absence of a place to ask in.
	 */
	private static ViewContext dialogContext() {
		SSEUpdateQueue queue = new SSEUpdateQueue();
		queue.setDialogManager(new DialogManager() {
			@Override
			public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child,
					DialogResultHandler<Void> handler) {
				throw new UnsupportedOperationException("The prompt is answered through the fixture.");
			}

			@Override
			public void closeTopDialog(DialogResult<Void> result) {
				throw new UnsupportedOperationException("The prompt is answered through the fixture.");
			}

			@Override
			public void closeDialogsAbove(DialogHandle dialog) {
				throw new UnsupportedOperationException("The prompt is answered through the fixture.");
			}

			@Override
			public List<StateHandler> dirtyHandlers() {
				return List.of();
			}

			@Override
			public void closeAllDialogs(DialogResult<Void> result) {
				throw new UnsupportedOperationException("Nothing leaves the page in these tests.");
			}
		});
		return new DefaultViewContext(new DefaultReactContext("", "test", queue, new ReactWindowRegistry("test")));
	}

	/** The continuation of a chain that must neither continue nor end. */
	private static final class UntouchedContinuation implements Continuation {
		@Override
		public void resume(Object value) {
			fail("The chain does not continue.");
		}

		@Override
		public void abort() {
			fail("A chain whose window is gone is left alone.");
		}

		@Override
		public void onAbort(Runnable compensation) {
			fail("Nothing to compensate.");
		}
	}

	/** A context reporting what it shows to the given sink. */
	private static ReactContext dialogContext(ErrorSink sink) {
		return dialogContext().withErrorSink(sink);
	}

	/** The production action, with nothing replaced. */
	private static VerifyIdentityAction newAction() {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestVerifyIdentityAction.class);
		return new VerifyIdentityAction(context,
			TypedConfiguration.newConfigItem(VerifyIdentityAction.Config.class));
	}

	/**
	 * A {@link VerifyIdentityAction} answering for the session's surroundings - which login methods
	 * there are, what the session's account may be confirmed with - and with a {@link Prompt} and a
	 * {@link WaitingPrompt} in place of the dialogs, so that the test can answer as the user would.
	 */
	private static class Fixture extends VerifyIdentityAction {

		/** The token the fixture issues for the confirmation it is asked to await. */
		static final String TOKEN = "verification-token";

		/** The key the fixture counts the entered passwords under. */
		static final String ATTEMPT_KEY = "test-verify-identity@127.0.0.1";

		private final Predicate<char[]> _verifier;

		private final boolean _accountsPassword;

		private final Person _account;

		private final List<LoginMethod> _loginMethods = new ArrayList<>();

		private final List<IdentityFactor> _factors = new ArrayList<>();

		private final List<String> _withdrawn = new ArrayList<>();

		private ChainAwaitingIdentity _awaiting;

		private Prompt _prompt;

		private WaitingPrompt _waiting;

		/**
		 * A guard of a session without an account, whose password is checked by the given
		 * verifier.
		 *
		 * @param verifier
		 *        The password check; {@code null} for an account without a password.
		 */
		Fixture(Predicate<char[]> verifier) {
			this(verifier, false, null);
		}

		private Fixture(Predicate<char[]> verifier, boolean accountsPassword, Person account) {
			super(new DefaultInstantiationContext(TestVerifyIdentityAction.class),
				TypedConfiguration.newConfigItem(VerifyIdentityAction.Config.class));
			_verifier = verifier;
			_accountsPassword = accountsPassword;
			_account = account;
		}

		/**
		 * A guard of a session of the given account, whose password is checked by the account's
		 * own device.
		 */
		static Fixture forAccount(Person account) {
			return new Fixture(null, true, account);
		}

		/** Adds a login method the guard finds when it asks around. */
		void offer(LoginMethod method) {
			_loginMethods.add(method);
		}

		/** Adds a factor the guard finds configured. */
		void offer(IdentityFactor factor) {
			_factors.add(factor);
		}

		@Override
		protected Person sessionAccount() {
			return _account;
		}

		@Override
		protected List<? extends LoginMethod> loginMethods() {
			return _loginMethods;
		}

		@Override
		protected List<IdentityFactor> identityFactors(Person account) {
			List<IdentityFactor> result = new ArrayList<>();
			for (IdentityFactor factor : _factors) {
				if (factor.isOffered(account)) {
					result.add(factor);
				}
			}
			return result;
		}

		@Override
		protected String registerVerification(ChainAwaitingIdentity waiting) {
			_awaiting = waiting;
			return TOKEN;
		}

		@Override
		protected void cancelVerification(String token) {
			_withdrawn.add(token);
		}

		@Override
		protected Predicate<char[]> createPasswordCheck() {
			return _accountsPassword ? super.createPasswordCheck() : _verifier;
		}

		@Override
		protected String attemptKey() {
			return ATTEMPT_KEY;
		}

		@Override
		protected Runnable openPrompt(ReactContext context, DialogManager dialogManager, ResKey title,
				ResKey message, Verifier verifier, List<Choice> choices, Runnable onVerified, Runnable onCancel) {
			_prompt = new Prompt(verifier, choices, onVerified, onCancel);
			return _prompt::close;
		}

		@Override
		protected Runnable openWaitingPrompt(ReactContext context, DialogManager dialogManager, ResKey title,
				ResKey message, String buttonLabel, String reauthenticationUrl, Runnable onCancel) {
			_waiting = new WaitingPrompt(reauthenticationUrl, onCancel);
			return _waiting::close;
		}

		@Override
		protected void runInWindow(ReactContext context, Runnable action) {
			// The window this would be carried into is the one only a browser has.
			action.run();
		}

		/** Whether the guard got as far as opening the dialog of choices. */
		boolean asked() {
			return _prompt != null;
		}

		/** The dialog of choices. */
		Prompt prompt() {
			assertNotNull("The guard opened the dialog of choices.", _prompt);
			return _prompt;
		}

		/** Enters the given password, as the user confirming the prompt does. */
		boolean enter(String password) {
			return _prompt.enter(password);
		}

		/** What the prompt shows under the input after the last rejected password. */
		ResKey rejection() {
			return _prompt.rejection();
		}

		/** Leaves the prompt without an accepted password. */
		void cancel() {
			_prompt.leave();
		}

		/** The prompt waiting for the external confirmation. */
		WaitingPrompt waiting() {
			assertNotNull("The guard waits for an external confirmation.", _waiting);
			return _waiting;
		}

		/** The prompt waiting for the external confirmation, or {@code null} if there is none. */
		WaitingPrompt waitingOrNull() {
			return _waiting;
		}

		/** The tokens whose announcements the guard has withdrawn. */
		List<String> withdrawn() {
			return _withdrawn;
		}

		/**
		 * Reports the awaited confirmation, as the authentication servlet does once the identity
		 * provider has confirmed the expected account.
		 */
		void confirm() {
			answer(VerificationResult.verified(com.top_logic.base.accesscontrol.I18NConstants.IDENTITY_VERIFIED));
		}

		/**
		 * Hands the given account's sign-in to the awaited verification of the given session
		 * account, as the authentication servlet does once the identity provider has confirmed it.
		 */
		void signIn(Person expected, Person signedIn) {
			assertNotNull("The guard awaits a confirmation.", _awaiting);
			_awaiting.handle(expected, VerifiedIdentity.ofAccount(signedIn));
		}

		/**
		 * Reports the answer of the identity provider, as the authentication servlet does once the
		 * handler of the verification has decided on it.
		 */
		void answer(VerificationResult result) {
			assertNotNull("The guard awaits a confirmation.", _awaiting);
			_awaiting.answer(result);
		}

		/**
		 * Reports that the awaited confirmation has expired, as the registry does when the answer
		 * comes too late.
		 */
		void expire() {
			assertNotNull("The guard awaits a confirmation.", _awaiting);
			_awaiting.expired(null);
		}
	}

	/**
	 * Stands in for the dialog waiting for an external confirmation: it holds the URL the user is
	 * sent to and reports a cancel exactly as the dialog does, until the arriving confirmation
	 * closes it.
	 */
	private static class WaitingPrompt {

		private final String _url;

		private final Runnable _onCancel;

		private boolean _closed;

		WaitingPrompt(String url, Runnable onCancel) {
			_url = url;
			_onCancel = onCancel;
		}

		/** Where the user signs in again. */
		String url() {
			return _url;
		}

		/** Whether the prompt has been closed by an arriving confirmation. */
		boolean closed() {
			return _closed;
		}

		/** Closes the prompt, as the arriving confirmation does. */
		void close() {
			_closed = true;
		}

		/** Leaves the prompt before the confirmation has arrived. */
		void cancel() {
			if (_closed) {
				fail("A closed prompt reports no cancel.");
			}
			_onCancel.run();
		}
	}

	/**
	 * A login method answering a re-authentication URL of the test's choosing.
	 */
	private static class FakeLoginMethod implements LoginMethod {

		private final String _id;

		private final String _urlPrefix;

		private String _identificationPrefix;

		private boolean _linked;

		/**
		 * Creates a {@link FakeLoginMethod}.
		 *
		 * @param urlPrefix
		 *        What the token is appended to, or {@code null} for a method that cannot
		 *        authenticate the user of an established session again.
		 */
		FakeLoginMethod(String id, String urlPrefix) {
			_id = id;
			_urlPrefix = urlPrefix;
		}

		@Override
		public String getId() {
			return _id;
		}

		@Override
		public ResKey getLabel() {
			return ResKey.text(_id);
		}

		@Override
		public ThemeImage getIcon() {
			return null;
		}

		@Override
		public String getInitiationUrl(String returnToUrl, String windowName) {
			return "https://provider.example/login";
		}

		@Override
		public String getReauthenticationUrl(String token) {
			return _urlPrefix == null ? null : _urlPrefix + token;
		}

		/**
		 * Lets this method identify a user within a session.
		 *
		 * @param identificationPrefix
		 *        What the token is appended to for an identification.
		 * @param linked
		 *        Whether the session's account has an identity connected with this method.
		 */
		FakeLoginMethod identifying(String identificationPrefix, boolean linked) {
			_identificationPrefix = identificationPrefix;
			_linked = linked;
			return this;
		}

		@Override
		public boolean canIdentify() {
			return _identificationPrefix != null;
		}

		@Override
		public String getIdentificationUrl(String token) {
			return _identificationPrefix == null ? null : _identificationPrefix + token;
		}

		@Override
		public boolean isLinked(Person account) {
			return _linked;
		}
	}

	/**
	 * An {@link IdentityFactor} answered by the test: it records the account it is asked to
	 * confirm, and confirms or cancels when told to.
	 */
	private static class FakeFactor implements IdentityFactor {

		private final boolean _offered;

		private Person _confirming;

		private Runnable _onConfirmed;

		private Runnable _onCancel;

		FakeFactor(boolean offered) {
			_offered = offered;
		}

		@Override
		public ResKey getLabel() {
			return ResKey.text("factor");
		}

		@Override
		public ThemeImage getIcon() {
			return null;
		}

		@Override
		public boolean isOffered(Person account) {
			return _offered;
		}

		@Override
		public void confirm(ReactContext context, Person account, Runnable onConfirmed, Runnable onCancel) {
			_confirming = account;
			_onConfirmed = onConfirmed;
			_onCancel = onCancel;
		}

		/** The account the factor was asked to confirm. */
		Person confirming() {
			return _confirming;
		}

		/** Reports the confirmation, as the factor's own dialog does. */
		void confirmed() {
			_onConfirmed.run();
		}

		/** Reports that the factor's own dialog was left. */
		void cancelled() {
			_onCancel.run();
		}
	}

	/**
	 * Stands in for the dialog of choices: it applies the verifier to what is entered, keeps the
	 * reason of a rejection as the dialog shows it, reports only an accepted password, and reports
	 * no outcome once closed, exactly as the dialog does.
	 */
	private static class Prompt {

		private final Verifier _verifier;

		private final List<Choice> _choices;

		private final Runnable _onVerified;

		private final Runnable _onCancel;

		private ResKey _rejection;

		private boolean _closed;

		Prompt(Verifier verifier, List<Choice> choices, Runnable onVerified, Runnable onCancel) {
			_verifier = verifier;
			_choices = choices;
			_onVerified = onVerified;
			_onCancel = onCancel;
		}

		/** Whether the dialog has a password input. */
		boolean hasPasswordInput() {
			return _verifier != null;
		}

		/** The labels of the further choices, in the order shown. */
		List<String> labels() {
			List<String> result = new ArrayList<>();
			for (Choice choice : _choices) {
				result.add(choice.getLabel());
			}
			return result;
		}

		/** The page the choice with the given index opens. */
		String url(int index) {
			return _choices.get(index).getUrl();
		}

		/** Clicks the button of the choice with the given index. */
		void choose(int index) {
			assertFalse(_closed);
			_choices.get(index).getAction().run();
		}

		boolean enter(String password) {
			assertTrue("The dialog has a password input.", hasPasswordInput());
			assertFalse(_closed);
			_rejection = _verifier.verify(password.toCharArray());
			if (_rejection != null) {
				return false;
			}
			_closed = true;
			_onVerified.run();
			return true;
		}

		/** The reason of the last rejection, or {@code null} if the last password was accepted. */
		ResKey rejection() {
			return _rejection;
		}

		/** Whether the dialog has been closed. */
		boolean closed() {
			return _closed;
		}

		/** Closes the dialog as answered by a choice. */
		void close() {
			_closed = true;
		}

		/** Leaves the dialog without an answer. */
		void leave() {
			if (_closed) {
				fail("A closed dialog reports no cancel.");
			}
			_closed = true;
			_onCancel.run();
		}
	}

	/**
	 * Test suite requiring the {@link TypeIndex} module, the resources the reported messages are
	 * resolved from, the {@link LoginFailuresModule} counting the entered passwords, and the
	 * accounts whose factors are offered.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(TestVerifyIdentityAction.class, TypeIndex.Module.INSTANCE,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
				LoginFailuresModule.Module.INSTANCE));
	}

	/** The given value as the single argument of a chain. */
	private static ActionArguments args(Object value) {
		return ActionArguments.of("input", value);
	}
}
