/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import static com.top_logic.service.signin.SignInTestSupport.KEY_SECRET;
import static com.top_logic.service.signin.SignInTestSupport.assertNoSecret;
import static com.top_logic.service.signin.SignInTestSupport.assertNoSecretLogged;
import static com.top_logic.service.signin.SignInTestSupport.newKey;
import static com.top_logic.service.signin.SignInTestSupport.stackTrace;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.connection.ConnectionFunctions;
import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.Continuation;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.DynamicVisibility;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.TLScriptMethod;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * The sign-in of a person at a service from the settings ("Connected applications"), for a service
 * with one sign-in per person and one with several accounts: what the dialog shows, signing in with
 * the {@link ServiceSignInWithCredentialsAction}, who may revoke a sign-in, and that no script stores
 * one.
 */
public class TestServiceSignInSettings extends BasicTestCase {

	/** A service with one sign-in per person. */
	private static final String TICKETS = "settings-tickets";

	/** A service with several accounts per person. */
	private static final String MAIL = "settings-mail";

	/** A service with a password and shared accounts. */
	private static final String MAILBOX = "settings-mailbox";

	private static final String TICKETS_LABEL = "Ticket system";

	private static final String MAIL_LABEL = "Mail provider";

	private static final String ACCOUNT = "anna@example.com";

	private static final String OTHER_ACCOUNT = "info@example.com";

	/** A password with white space at its ends, which belongs to it. */
	private static final String PASSWORD = " pass-" + UUID.randomUUID() + " ";

	private final List<Person> _persons = new ArrayList<>();

	private ServiceSignInService _signIns;

	private MemoryService _tickets;

	private MemoryService _mail;

	/** A service with several accounts per person, own and shared ones, and a password for each. */
	private MemoryService _mailbox;

	private Person _anna;

	private Person _bob;

	private String _token;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		System.setProperty(KEY_SECRET, newKey());
		_signIns = ServiceSignInService.getInstance();
		_token = "token-" + UUID.randomUUID();
		_tickets = new MemoryService(TICKETS, false, MemoryService.tokenSignIn(TICKETS_LABEL));
		_mail = new MemoryService(MAIL, true, MemoryService.tokenSignIn(MAIL_LABEL));
		_tickets._accepted.add(_token);
		_mail._accepted.add(_token);
		_mailbox = new MemoryService(MAILBOX, true, MemoryService.passwordSignIn("Mailbox"));
		_mailbox._sharedAccounts = true;
		_mailbox._accepted.add(PASSWORD);
		_signIns.register(_tickets);
		_signIns.register(_mail);
		_signIns.register(_mailbox);
		_anna = newPerson("anna");
		_bob = newPerson("bob");
	}

	@Override
	protected void tearDown() throws Exception {
		_signIns.unregister(_tickets);
		_signIns.unregister(_mail);
		_signIns.unregister(_mailbox);
		for (Person person : _persons) {
			if (person.tValid()) {
				TestPerson.deletePersonAndUser(person);
			}
		}
		System.clearProperty(KEY_SECRET);
		super.tearDown();
	}

	/**
	 * A service with one sign-in per person is offered until the person signed in there, one with
	 * several accounts always.
	 */
	public void testOfferedServices() {
		assertEquals(List.of(TICKETS, MAIL, MAILBOX), as(_anna, ServiceSignInFunctions::services));

		as(_anna, () -> signIn(entry(TICKETS, null, _token)));
		as(_anna, () -> signIn(entry(MAIL, ACCOUNT, _token)));

		assertEquals(List.of(MAIL, MAILBOX), as(_anna, ServiceSignInFunctions::services));
		assertTrue(_signIns.isSignedIn(_anna, _tickets));
		assertTrue(_signIns.isSignedIn(_anna, _mail));
		assertEquals("Bob is not signed in by the sign-in of Anna.", List.of(TICKETS, MAIL, MAILBOX),
			as(_bob, ServiceSignInFunctions::services));
		assertFalse(_signIns.isSignedIn(_bob, _mail));
	}

	/**
	 * A person signs in with two accounts at one service. Each is a connection of its own, named by
	 * service and account.
	 */
	public void testTwoAccountsAtOneService() {
		as(_anna, () -> signIn(entry(MAIL, " " + ACCOUNT + " ", _token)));
		as(_anna, () -> signIn(entry(MAIL, OTHER_ACCOUNT, _token)));

		assertEquals(List.of(ACCOUNT, OTHER_ACCOUNT), _mail._checked);
		assertEquals(2, _signIns.getSignIns(_anna, MAIL).size());
		ServiceSignIn signIn = _signIns.getSignIn(_anna, MAIL, ACCOUNT);
		String name = as(_anna, signIn::getConnectionName);
		assertTrue(name, name.contains(MAIL_LABEL));
		assertTrue(name, name.contains(ACCOUNT));
		assertEquals(SignInMethod.TOKEN.getConnectionKind(_mail.kind()), signIn.getConnectionKind());

		assertTrue(as(_anna, () -> ConnectionFunctions.revoke(signIn)));

		assertNull(_signIns.getSignIn(_anna, MAIL, ACCOUNT));
		assertNotNull("The other account stays.", _signIns.getSignIn(_anna, MAIL, OTHER_ACCOUNT));
		assertEquals("Signing in and revoking close what is open.", List.of(ACCOUNT, OTHER_ACCOUNT, ACCOUNT),
			_mail._disconnected);
	}

	/** Without an account, or with one that is too long, the service with several is not even asked. */
	public void testAccountIsChecked() {
		assertEquals(I18NConstants.ERROR_ACCOUNT_MISSING__SERVICE.fill(_mail.label()),
			signInFails(_anna, MAIL, " ", _token).getErrorKey());
		assertEquals(I18NConstants.ERROR_ACCOUNT_TOO_LONG__MAX.fill(ServiceSignIn.MAX_ACCOUNT_LENGTH),
			signInFails(_anna, MAIL, "a".repeat(ServiceSignIn.MAX_ACCOUNT_LENGTH + 1), _token).getErrorKey());
		assertEquals(List.of(), _mail._checked);
	}

	/**
	 * Until a service is chosen, the dialog shows only the choice. The account shows only for a
	 * service with several.
	 */
	public void testDialogShowsWhatTheChosenServiceNeeds() {
		TLObject nothing = entry(null, null, null);
		assertEquals(FormVisibility.HIDDEN, mode(nothing, ServiceSignInWithCredentialsAction.ACCOUNT_ATTR));
		assertEquals(FormVisibility.HIDDEN, mode(nothing, ServiceSignInWithCredentialsAction.TOKEN_ATTR));

		TLObject tickets = entry(TICKETS, null, null);
		assertEquals(FormVisibility.HIDDEN, mode(tickets, ServiceSignInWithCredentialsAction.ACCOUNT_ATTR));
		assertEquals(FormVisibility.MANDATORY, mode(tickets, ServiceSignInWithCredentialsAction.TOKEN_ATTR));

		TLObject mail = entry(MAIL, null, null);
		assertEquals(FormVisibility.MANDATORY, mode(mail, ServiceSignInWithCredentialsAction.ACCOUNT_ATTR));
		assertEquals(FormVisibility.MANDATORY, mode(mail, ServiceSignInWithCredentialsAction.TOKEN_ATTR));
		assertEquals(FormVisibility.HIDDEN, mode(mail, ServiceSignInWithCredentialsAction.PASSWORD_ATTR));
		assertEquals(FormVisibility.HIDDEN, mode(mail, ServiceSignInWithCredentialsAction.SHARED_ACCOUNT_ATTR));

		TLObject mailbox = entry(MAILBOX, null, null);
		assertEquals(FormVisibility.MANDATORY, mode(mailbox, ServiceSignInWithCredentialsAction.ACCOUNT_ATTR));
		assertEquals(FormVisibility.HIDDEN, mode(mailbox, ServiceSignInWithCredentialsAction.TOKEN_ATTR));
		assertEquals(FormVisibility.MANDATORY, mode(mailbox, ServiceSignInWithCredentialsAction.PASSWORD_ATTR));
		assertEquals(FormVisibility.DEFAULT, mode(mailbox, ServiceSignInWithCredentialsAction.SHARED_ACCOUNT_ATTR));
	}

	/**
	 * A person signs in with account and password. The password is stored as entered, for this
	 * account, and removed from the entry.
	 */
	public void testSignInWithPassword() {
		TLObject entry = passwordEntry(ACCOUNT, null, PASSWORD);
		as(_anna, () -> signIn(entry));

		assertNull(entry.tValueByName(ServiceSignInWithCredentialsAction.PASSWORD_ATTR));
		ServiceSignIn signIn = _signIns.getSignIn(_anna, MAILBOX, ACCOUNT);
		assertEquals(SignInMethod.PASSWORD, signIn.getMethod());
		assertEquals(SignInCredentials.password(ACCOUNT, PASSWORD),
			_signIns.requireCredentials(_anna, SignInTarget.of(_mailbox, ACCOUNT)));
	}

	/**
	 * A shared account is a sign-in of its own next to the one with the own account. The person signs
	 * in there with the own account.
	 */
	public void testSharedAccount() {
		as(_anna, () -> signIn(passwordEntry(ACCOUNT, " ", PASSWORD)));
		as(_anna, () -> signIn(passwordEntry(ACCOUNT, OTHER_ACCOUNT, PASSWORD)));

		assertEquals(List.of(ACCOUNT, OTHER_ACCOUNT), _mailbox._checked);
		assertEquals(List.of(ACCOUNT, ACCOUNT), _mailbox._users);
		assertEquals(2, _signIns.getSignIns(_anna, MAILBOX).size());
		assertEquals(ACCOUNT, _signIns.requireCredentials(_anna, SignInTarget.of(_mailbox, OTHER_ACCOUNT)).user());
	}

	/** A service without shared accounts is not asked for one. */
	public void testSharedAccountOnlyWhereTheServiceHasThem() {
		TLObject entry = entry(MAIL, ACCOUNT, _token);
		entry.tUpdateByName(ServiceSignInWithCredentialsAction.SHARED_ACCOUNT_ATTR, OTHER_ACCOUNT);

		assertEquals(I18NConstants.ERROR_NO_SHARED_ACCOUNT__SERVICE.fill(_mail.label()),
			refused(_anna, () -> signIn(entry)).getErrorKey());
		assertEquals(List.of(), _mail._checked);
	}

	/** A refused password is not stored, and neither the error nor the log holds it. */
	public void testRefusedPasswordIsNotStoredAndNotNamed() {
		String wrong = "pass-" + UUID.randomUUID();
		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		try {
			TLObject entry = passwordEntry(ACCOUNT, null, wrong);
			TopLogicException refused = refused(_anna, () -> signIn(entry));
			assertEquals(I18NConstants.ERROR_PASSWORD_REJECTED__SERVICE.fill(_mailbox.label()), refused.getErrorKey());
			assertNoSecret("error", stackTrace(refused), wrong);
			assertNull(entry.tValueByName(ServiceSignInWithCredentialsAction.PASSWORD_ATTR));
			as(_anna, () -> signIn(passwordEntry(ACCOUNT, null, PASSWORD)));
			assertNoSecret("credentials",
				_signIns.requireCredentials(_anna, SignInTarget.of(_mailbox, ACCOUNT)).toString(), PASSWORD, ACCOUNT);
		} finally {
			log.deactivate();
		}
		assertNoSecretLogged(log, wrong, PASSWORD);
	}

	/**
	 * In the dialog, a refusal shows at the field of the token, which is empty and takes the focus.
	 * The chain ends there, so the dialog stays open. Entering another token takes the error back.
	 */
	public void testRefusalShowsAtTheField() {
		TLObject entry = entry(TICKETS, null, "token-" + UUID.randomUUID());
		as(_anna, () -> {
			DefaultViewContext context =
				new DefaultViewContext(new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
			FormControl form = new FormControl(context, entry, "no model", NoTokenHandling.INSTANCE);
			context.setFormModel(form);
			AttributeFieldControl token = new AttributeFieldControl(context, form, form,
				ServiceSignInWithCredentialsAction.TOKEN_ATTR, null, false, null);
			token.createChromeControl();
			form.attach();
			assertTrue(form.enterEditMode());

			assertEquals("aborted", outcome(context, entry));

			assertEquals(I18NConstants.ERROR_TOKEN_REJECTED__SERVICE.fill(_tickets.label()), model(token).getError());
			assertNull(model(token).getValue());
			assertFalse(token.validate());

			((ReactFormFieldControl) token.getInnerControl()).executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
				Map.of(FieldValueArguments.VALUE, _token));
			assertNull(model(token).getError());
			form.executeStoreState();
			assertEquals("resumed", outcome(context, entry));
			return null;
		});
		assertTrue(_signIns.isSignedIn(_anna, _tickets));
	}

	private static FieldModel model(AttributeFieldControl field) {
		return ((ReactFormFieldControl) field.getInnerControl()).getFieldModel();
	}

	/** What the action does with the chain of the dialog. */
	private static String outcome(ViewContext context, TLObject entry) {
		List<String> result = new ArrayList<>();
		action().execute(context, entry, new Continuation() {
			@Override
			public void resume(Object value) {
				result.add("resumed");
			}

			@Override
			public void abort() {
				result.add("aborted");
			}

			@Override
			public void onAbort(Runnable compensation) {
				// Nothing to undo.
			}
		});
		assertEquals(1, result.size());
		return result.get(0);
	}

	/**
	 * A refused token and a service that gives no answer are errors that name the service. Nothing is
	 * stored, and neither the error nor the log holds the token.
	 */
	public void testRefusedTokenIsNotStoredAndNotNamed() {
		String wrong = "token-" + UUID.randomUUID();
		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		try {
			TopLogicException refused = signInFails(_anna, MAIL, ACCOUNT, wrong);
			assertEquals(I18NConstants.ERROR_TOKEN_REJECTED__SERVICE.fill(_mail.label()), refused.getErrorKey());
			assertNoSecret("error", stackTrace(refused), wrong);

			_mail._unavailable = true;
			TopLogicException unanswered = signInFails(_anna, MAIL, ACCOUNT, _token);
			assertEquals(I18NConstants.ERROR_TOKEN_NOT_CHECKED__SERVICE.fill(_mail.label()), unanswered.getErrorKey());
			assertNoSecret("error", stackTrace(unanswered), _token);
		} finally {
			log.deactivate();
		}
		assertNoSecretLogged(log, wrong, _token);
		assertEquals(List.of(), _signIns.getSignIns(_anna));
	}

	/**
	 * A sign-in counts no more once the administrator moved the service: the credentials never go to
	 * the other address, and the person is offered the service again.
	 */
	public void testChangedAddressNeedsANewSignIn() {
		as(_anna, () -> signIn(entry(TICKETS, null, _token)));

		_tickets.setAddress("https://other.example.com/");

		assertFalse(_signIns.isSignedIn(_anna, _tickets));
		assertTrue(as(_anna, ServiceSignInFunctions::services).contains(TICKETS));
		try {
			_signIns.requireCredentials(_anna, SignInTarget.of(_tickets, null));
			fail("Credentials for another address.");
		} catch (SignInRequiredException ex) {
			assertFalse("The service was not asked.", ex.isRejected());
			assertEquals(TICKETS, ex.getService());
			assertNoSecret("error", stackTrace(ex), _token);
		}
	}

	/** Nobody but the person and an administrator revokes a sign-in or finds it in a script. */
	public void testOtherPersonNeitherSeesNorRevokes() throws Exception {
		as(_anna, () -> signIn(entry(MAIL, ACCOUNT, _token)));
		ServiceSignIn signIn = _signIns.getSignIn(_anna, MAIL, ACCOUNT);
		String all = "all(`" + ServiceSignIn.MODULE + ":" + ServiceSignIn.SIGN_IN_TYPE + "`)"
			+ ".filter(s -> $s.get(`" + ServiceSignIn.MODULE + ":" + ServiceSignIn.SIGN_IN_TYPE + "#service`) == '"
			+ MAIL + "').size()";

		assertEquals(1, ((Number) evaluate(_anna, all)).intValue());
		assertEquals("Bob sees no sign-in of Anna.", 0, ((Number) evaluate(_bob, all)).intValue());
		refused(_bob, () -> ConnectionFunctions.revoke(signIn));
		assertNotNull(_signIns.getSignIn(_anna, MAIL, ACCOUNT));
	}

	/**
	 * No script run as the person stores a sign-in or returns credentials, also not the script of an
	 * agent that got hold of a token the service accepts: no function of the sign-ins does, whatever
	 * it is passed, and filling the model of the dialog stores nothing. The service is never asked.
	 */
	public void testNoScriptStoresASignInOrReturnsCredentials() throws Exception {
		as(_anna, () -> signIn(entry(MAIL, ACCOUNT, _token)));
		_mail._checked.clear();

		List<Method> functions = scriptFunctions();
		assertTrue("No script functions of the sign-ins found.", functions.size() > 0);
		for (Method function : functions) {
			for (Object[] arguments : arguments(function, MAIL, OTHER_ACCOUNT, _token)) {
				Object result = as(_anna, () -> invoke(function, arguments));
				assertNoSecret(function.getName(), String.valueOf(result), _token);
			}
		}

		String type = ServiceSignInWithCredentialsAction.ENTRY_TYPE;
		evaluate(_anna, "new(`" + type + "`, transient: true)..set(`" + type + "#service`, '" + MAIL + "')..set(`" + type
			+ "#account`, '" + OTHER_ACCOUNT + "')..set(`" + type + "#token`, '" + _token + "')");

		assertNull(_signIns.getSignIn(_anna, MAIL, OTHER_ACCOUNT));
		assertEquals("No script reached the service.", List.of(), _mail._checked);
	}

	/** The TL-Script functions of this package, found the way the script engine finds them. */
	private static List<Method> scriptFunctions() {
		List<Method> result = new ArrayList<>();
		for (Class<?> type : TypeIndex.getInstance().getSpecializations(TLScriptFunctions.class, true, false, true)) {
			if (!type.getPackageName().equals(ServiceSignInService.class.getPackageName())) {
				continue;
			}
			for (Method method : type.getDeclaredMethods()) {
				if (TLScriptMethod.Builder.isScriptFunction(method)) {
					result.add(method);
				}
			}
		}
		return result;
	}

	private static Object invoke(Method function, Object[] arguments) {
		try {
			return function.invoke(null, arguments);
		} catch (ReflectiveOperationException ex) {
			throw new AssertionError("Cannot call " + function + ".", ex);
		}
	}

	/** Every way to pass the given texts to the text parameters of the given function. */
	private static List<Object[]> arguments(Method function, String... texts) {
		List<Object[]> result = new ArrayList<>();
		result.add(new Object[function.getParameterCount()]);
		Class<?>[] types = function.getParameterTypes();
		for (int n = 0; n < types.length; n++) {
			if (types[n] != String.class) {
				continue;
			}
			List<Object[]> extended = new ArrayList<>();
			for (Object[] arguments : result) {
				for (String value : texts) {
					Object[] copy = arguments.clone();
					copy[n] = value;
					extended.add(copy);
				}
			}
			result = extended;
		}
		return result;
	}

	private static Object evaluate(Person person, String script) throws ConfigurationException {
		Expr expr = ExprFormat.INSTANCE.getValue("script", script);
		return as(person, () -> QueryExecutor.compile(expr).execute());
	}

	/** The model of the dialog "Sign in to service" as the person filled it. */
	private static TLObject entry(String service, String account, String token) {
		TLClass type = (TLClass) TLModelUtil.findType(ServiceSignInWithCredentialsAction.ENTRY_TYPE);
		TLObject entry = TransientObjectFactory.INSTANCE.createObject(type);
		entry.tUpdateByName(ServiceSignInWithCredentialsAction.SERVICE_ATTR, service);
		entry.tUpdateByName(ServiceSignInWithCredentialsAction.ACCOUNT_ATTR, account);
		entry.tUpdateByName(ServiceSignInWithCredentialsAction.TOKEN_ATTR, token);
		return entry;
	}

	private static TLObject passwordEntry(String account, String shared, String password) {
		TLObject entry = entry(MAILBOX, account, null);
		entry.tUpdateByName(ServiceSignInWithCredentialsAction.SHARED_ACCOUNT_ATTR, shared);
		entry.tUpdateByName(ServiceSignInWithCredentialsAction.PASSWORD_ATTR, password);
		return entry;
	}

	/** Signs in with what the given entry holds, the way "Sign in" of the dialog does. */
	private static Object signIn(TLObject entry) {
		return action().execute(null, entry);
	}

	private static ServiceSignInWithCredentialsAction action() {
		return new ServiceSignInWithCredentialsAction(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			TypedConfiguration.newConfigItem(ServiceSignInWithCredentialsAction.Config.class));
	}

	/** Signs in, which must be refused, and checks that the token is removed nevertheless. */
	private static TopLogicException signInFails(Person person, String service, String account, String token) {
		TLObject entry = entry(service, account, token);
		TopLogicException ex = refused(person, () -> signIn(entry));
		assertNull("The token is removed after a refusal.",
			entry.tValueByName(ServiceSignInWithCredentialsAction.TOKEN_ATTR));
		return ex;
	}

	/** Runs the given job as the given person, which must refuse it. */
	private static TopLogicException refused(Person person, ComputationEx2<?, RuntimeException, RuntimeException> job) {
		try {
			as(person, job);
		} catch (TopLogicException ex) {
			return ex;
		}
		fail("Not refused.");
		return null;
	}

	private static <T> T as(Person person, ComputationEx2<T, RuntimeException, RuntimeException> job) {
		return TLContextManager.inPersonContext(person, job);
	}

	/** How the dialog shows the given attribute of the given entry, which it edits. */
	private static FormVisibility mode(TLObject entry, String attribute) {
		return DynamicVisibility.mode(entry, entry.tType().getPart(attribute), true);
	}

	private Person newPerson(String name) {
		Person person = TestPerson.createPerson("service-sign-in-" + name + "-" + UUID.randomUUID());
		_persons.add(person);
		return person;
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		Test test = new TestSuite(TestServiceSignInSettings.class);
		test = ServiceTestSetup.createSetup(test, ModelService.Module.INSTANCE, ServiceSignInService.Module.INSTANCE,
			TypeIndex.Module.INSTANCE, FieldControlService.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
