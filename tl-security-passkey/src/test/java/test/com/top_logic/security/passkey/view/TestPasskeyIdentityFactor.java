/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.security.passkey.view;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.security.passkey.PasskeyTestHost;
import test.com.top_logic.security.passkey.SoftwareAuthenticator;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.control.webauthn.ReactWebAuthnControl;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.login.IdentityFactor;
import com.top_logic.layout.view.login.IdentityFactorsConfig;
import com.top_logic.security.passkey.PasskeyService;
import com.top_logic.security.passkey.PasskeyUsage;
import com.top_logic.security.passkey.PendingRegistration;
import com.top_logic.security.passkey.view.PasskeyAuthentication;
import com.top_logic.security.passkey.view.PasskeyIdentityFactor;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * Tests {@link PasskeyIdentityFactor}, the passkey as a way to confirm the identity of the user of a
 * session.
 *
 * <p>
 * The dialog of the factor is replaced by a {@link Dialogs dialog manager} that keeps the dialog
 * open until the test closes it, and the ceremony is answered by a {@link SoftwareAuthenticator},
 * so that what is checked is the outcome reported to the caller.
 * </p>
 */
public class TestPasskeyIdentityFactor extends BasicTestCase {

	private static final String LABEL = "Test device";

	private final List<Person> _accounts = new ArrayList<>();

	private final List<Object> _outcomes = new ArrayList<>();

	private Dialogs _dialogs;

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		PasskeyTestHost.useDefault();
		_dialogs = new Dialogs();
		SSEUpdateQueue queue = new SSEUpdateQueue();
		queue.setDialogManager(_dialogs);
		_context = new DefaultReactContext("", "test", queue, new ReactWindowRegistry("test"));
	}

	@Override
	protected void tearDown() throws Exception {
		for (Person account : _accounts) {
			if (account.isAlive()) {
				TestPerson.deletePersonAndUser(account);
			}
		}
		_accounts.clear();
		_outcomes.clear();
		PasskeyTestHost.useDefault();
		super.tearDown();
	}

	/** The module registers the factor in the configured factors of the identity confirmation. */
	public void testRegistered() {
		assertTrue("The passkey is a configured factor.",
			IdentityFactorsConfig.configured().stream().anyMatch(PasskeyIdentityFactor.class::isInstance));
	}

	/**
	 * The factor is offered to an account with a passkey, under both usages, and neither to an
	 * account without one nor while passkeys are not set up.
	 */
	public void testOffered() throws Exception {
		Fixture factor = factor();
		Person account = account("factorOffered");

		assertFalse("An account without a passkey cannot confirm with one.", factor.isOffered(account));

		registered(account);
		assertTrue("An account with a passkey confirms with it.", factor.isOffered(account));

		PasskeyTestHost.use(PasskeyUsage.SECOND_FACTOR);
		assertTrue("Passkeys as second factor confirm the identity as well.", factor.isOffered(account));

		PasskeyTestHost.use("");
		assertFalse("Without passkeys set up, no passkey is offered.", factor.isOffered(account));
	}

	/**
	 * The ceremony of the dialog refuses a passkey of another account, leaving the dialog open, and
	 * a passkey of the account itself confirms it and closes the dialog.
	 */
	public void testOtherAccountRefused() throws Exception {
		Fixture factor = factor();
		Person account = account("factorOwner");
		Person other = account("factorOther");
		SoftwareAuthenticator own = registered(account);
		SoftwareAuthenticator foreign = registered(other);

		factor.confirm(_context, account, () -> _outcomes.add("confirmed"), () -> _outcomes.add("cancelled"));

		assertNotNull("The dialog is open.", _dialogs._handler);
		assertTrue("The ceremony starts as soon as the dialog is shown.", factor._autoStart);
		factor._ceremony.onCredential(_context, foreign.get(factor._control.getOptions()));
		assertEquals("A passkey of another account confirms nothing.", List.of(), _outcomes);
		assertEquals("The refusal is reported.",
			List.of(text(com.top_logic.security.passkey.I18NConstants.ERROR_OTHER_ACCOUNT__ACCOUNT.fill(account.getName()))),
			texts(factor._reports));
		assertFalse("The dialog stays open for another attempt.", _dialogs._closed);

		factor._ceremony.onCredential(_context, own.get(factor._control.getOptions()));
		assertEquals(List.of("confirmed"), _outcomes);
		assertTrue("The confirmation closes the dialog.", _dialogs._closed);
	}

	/**
	 * Leaving the dialog reports a cancel once, and a passkey answered afterwards confirms
	 * nothing.
	 */
	public void testCancelThenLateConfirmation() throws Exception {
		Fixture factor = factor();
		Person account = account("factorCancel");
		SoftwareAuthenticator own = registered(account);

		factor.confirm(_context, account, () -> _outcomes.add("confirmed"), () -> _outcomes.add("cancelled"));
		String options = factor._control.getOptions();
		_dialogs.leave();

		assertEquals(List.of("cancelled"), _outcomes);

		factor._ceremony.onCredential(_context, own.get(options));
		assertEquals("A passkey answered after the dialog was left confirms nothing.", List.of("cancelled"),
			_outcomes);
	}

	/** A context without a dialog cannot confirm: the confirmation is cancelled. */
	public void testHeadlessCancels() throws Exception {
		Fixture factor = factor();
		Person account = account("factorHeadless");
		ReactContext headless = new DefaultReactContext("", "test", null, new ReactWindowRegistry("test"));

		factor.confirm(headless, account, () -> _outcomes.add("confirmed"), () -> _outcomes.add("cancelled"));

		assertEquals(List.of("cancelled"), _outcomes);
	}

	/**
	 * A {@link PasskeyIdentityFactor} giving the test access to the ceremony of its dialog and to
	 * the control running it.
	 */
	public static class Fixture extends PasskeyIdentityFactor {

		PasskeyAuthentication _ceremony;

		ReactWebAuthnControl _control;

		boolean _autoStart;

		final List<ResKey> _reports = new ArrayList<>();

		/**
		 * Creates a {@link Fixture} from configuration.
		 */
		public Fixture(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		protected PasskeyAuthentication createCeremony(BiConsumer<ReactContext, Person> onConfirmed) {
			_ceremony = new RecordingCeremony(onConfirmed, this);
			return _ceremony;
		}
	}

	/**
	 * The identity confirmation of a {@link Fixture}, recording its control.
	 */
	private static class RecordingCeremony extends PasskeyAuthentication {

		private final Fixture _fixture;

		RecordingCeremony(BiConsumer<ReactContext, Person> onConfirmed, Fixture fixture) {
			super(onConfirmed, true);
			_fixture = fixture;
		}

		@Override
		public ReactWebAuthnControl createControl(ReactContext context, String label, boolean autoStart) {
			_fixture._control = super.createControl(context, label, autoStart);
			_fixture._autoStart = autoStart;
			return _fixture._control;
		}

		@Override
		protected void report(ReactContext context, ResKey message) {
			_fixture._reports.add(message);
		}
	}

	/**
	 * Stands in for the dialog manager of the window: it keeps the one dialog opened, closes it
	 * through its handle, and lets the test leave it.
	 */
	private static class Dialogs implements DialogManager {

		DialogResultHandler<Void> _handler;

		boolean _closed;

		@Override
		public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child,
				DialogResultHandler<Void> handler, Runnable dismiss) {
			_handler = handler;
			return new DialogHandle() {
				@Override
				public void close(DialogResult<Void> result) {
					closeWith(result);
				}

				@Override
				public void setClosable(boolean closable) {
					// Always closable.
				}

				@Override
				public boolean isClosable() {
					return true;
				}
			};
		}

		@Override
		public void closeTopDialog(DialogResult<Void> result) {
			closeWith(result);
		}

		@Override
		public void closeDialogsAbove(DialogHandle dialog) {
			// One dialog only.
		}

		@Override
		public List<StateHandler> dirtyHandlers() {
			return List.of();
		}

		@Override
		public void closeAllDialogs(DialogResult<Void> result) {
			throw new UnsupportedOperationException("Nothing leaves the page in these tests.");
		}

		/** Leaves the dialog, as Escape or the cancel button do. */
		void leave() {
			closeWith(DialogResult.cancelled());
		}

		private void closeWith(DialogResult<Void> result) {
			if (_closed) {
				return;
			}
			_closed = true;
			_handler.onResult(result);
		}
	}

	private Fixture factor() {
		PasskeyIdentityFactor.Config<?> config =
			TypedConfiguration.newConfigItem(PasskeyIdentityFactor.Config.class);
		config.setName("passkey");
		config.update(config.descriptor().getProperty(IdentityFactor.Config.LABEL), ResKey.text("Use passkey"));
		config.update(config.descriptor().getProperty(PasskeyIdentityFactor.Config.IMPLEMENTATION_CLASS_NAME), Fixture.class);
		return (Fixture) new DefaultInstantiationContext(TestPasskeyIdentityFactor.class).getInstance(config);
	}

	private SoftwareAuthenticator registered(Person account) throws Exception {
		SoftwareAuthenticator authenticator = new SoftwareAuthenticator(PasskeyTestHost.ORIGIN, 0);
		PasskeyService service = PasskeyService.getInstance();
		PendingRegistration registration = service.startRegistration(account);
		service.finishRegistration(registration, authenticator.create(registration.toOptionsJson()), LABEL);
		return authenticator;
	}

	private Person account(String name) {
		Person account = TestPerson.createPerson(name);
		_accounts.add(account);
		return account;
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	private static List<String> texts(List<ResKey> keys) {
		return keys.stream().map(TestPasskeyIdentityFactor::text).toList();
	}

	/**
	 * The suite, with a knowledge base holding the passkey model.
	 */
	public static Test suite() {
		PasskeyTestHost.init();
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestPasskeyIdentityFactor.class),
				ModelService.Module.INSTANCE,
				PersonManager.Module.INSTANCE,
				PasskeyService.Module.INSTANCE));
	}

}
