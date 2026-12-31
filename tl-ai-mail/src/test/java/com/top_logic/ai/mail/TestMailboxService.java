/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.icegreen.greenmail.util.GreenMail;

import junit.extensions.TestSetup;
import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.signin.PasswordSignIn;
import com.top_logic.service.signin.PersonalService;
import com.top_logic.service.signin.ServiceSignInService;
import com.top_logic.service.signin.SignIn;
import com.top_logic.service.signin.SignInAccount;
import com.top_logic.service.signin.SignInCheck;
import com.top_logic.service.signin.SignInCredentials;
import com.top_logic.service.signin.SignInMethod;
import com.top_logic.service.signin.SignInRequiredException;
import com.top_logic.service.signin.SignInTestSupport;
import com.top_logic.util.model.ModelService;

/**
 * Test of the sign-in at mail servers and of the connections of {@link MailboxService}.
 */
@SuppressWarnings("javadoc")
public class TestMailboxService extends BasicTestCase {

	private static final String ANNA = "anna@example.com";

	private static final String BOB = "bob@example.com";

	private static final String TEAM = "team@example.com";

	private static final String SECRET = "s3cr3t-password";

	private static final String FRESH = "fresh-token";

	private static final String EXPIRED = "expired-token";

	private GreenMail _server;

	private FakeMailServer _fake;

	private MailboxService _service;

	private Person _anna;

	private Person _bob;

	/** A sign-in on a page of the provider: its first token has expired, the second one is renewed. */
	public static final class RenewingSignIn extends SignIn<RenewingSignIn.Config> {

		public interface Config extends SignIn.Config<RenewingSignIn> {
			// No further options.
		}

		static final AtomicReference<String> RENEWED = new AtomicReference<>(FRESH);

		public RenewingSignIn(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public SignInMethod getMethod() {
			return SignInMethod.OAUTH;
		}

		@Override
		public SignInCredentials usable(Person person, PersonalService service, String account, String rejected) {
			String token = rejected == null ? EXPIRED : RENEWED.get();
			if (token.equals(rejected)) {
				throw new SignInRequiredException(service.name(), account, true);
			}
			return SignInCredentials.token(token);
		}
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_server = MailTestSupport.server();
		_server.setUser(ANNA, ANNA, SECRET);
		_server.setUser(BOB, BOB, "bob-" + SECRET);
		_fake = new FakeMailServer();
		_anna = TestPerson.createPerson("mail-anna");
		_bob = TestPerson.createPerson("mail-bob");
		RenewingSignIn.RENEWED.set(FRESH);
	}

	@Override
	protected void tearDown() throws Exception {
		if (_service != null) {
			_service.shutDown();
		}
		_server.stop();
		_fake.close();
		HistoryUtils.updateSessionRevision();
		TestPerson.deletePersonAndUser(_anna);
		TestPerson.deletePersonAndUser(_bob);
		super.tearDown();
	}

	private MailProvider start(String provider) throws Exception {
		_service = MailTestSupport.service(provider);
		_service.startUp();
		return _service.provider(MailTestSupport.PROVIDER);
	}

	private MailProvider startWithPassword() throws Exception {
		return start(MailTestSupport.provider(MailTestSupport.PROVIDER, _server));
	}

	private MailProvider startFake(Class<? extends SignIn<?>> signIn) throws Exception {
		return start(MailTestSupport.provider(MailTestSupport.PROVIDER, _fake.imapPort(), _fake.smtpPort(), signIn, ""));
	}

	private static SignInCheck signIn(Person person, SignInAccount account, String password) {
		return ServiceSignInService.getInstance().signInWithSecret(person, MailTestSupport.PROVIDER, account, password);
	}

	private static int count(MailProvider provider, Person person, String account) {
		return provider.use(person, account, connection -> connection
			.run(() -> connection.inFolder(MailboxConnection.INBOX, false, folder -> Integer.valueOf(folder.getMessageCount()))))
			.intValue();
	}

	private void deliverToAnna(String subject) throws Exception {
		MailTestSupport.deliver(_server, _server.getUserManager().getUser(ANNA), MailboxConnection.INBOX,
			"From: x@example.com\nSubject: " + subject + "\n\nText\n");
	}

	/** The mailbox opens after the sign-in, and a wrong password is stored nowhere. */
	public void testPassword() throws Exception {
		MailProvider provider = startWithPassword();
		CollectingLogListener log = new CollectingLogListener(Set.of(Level.values()), true);
		try {
			assertEquals(SignInCheck.REJECTED, signIn(_anna, SignInAccount.of(ANNA), "wrong-" + SECRET));
			assertFalse(ServiceSignInService.getInstance().isSignedIn(_anna, provider));

			assertEquals(SignInCheck.ACCEPTED, signIn(_anna, SignInAccount.of(ANNA), SECRET));
			deliverToAnna("Hello");
			assertEquals(1, count(provider, _anna, ANNA));
			assertEquals(List.of(ANNA), _service.mailboxes(_anna).stream().map(Mailbox::name).toList());
			assertEquals(List.of(), _service.mailboxes(_bob));
		} finally {
			log.deactivate();
		}
		SignInTestSupport.assertNoSecretLogged(log, SECRET);
	}

	/** Nobody else uses the sign-in of a person. */
	public void testNoSignInOfOthers() throws Exception {
		MailProvider provider = startWithPassword();
		signIn(_anna, SignInAccount.of(ANNA), SECRET);
		try {
			count(provider, _bob, ANNA);
			fail("Bob is not signed in.");
		} catch (SignInRequiredException ex) {
			assertEquals(ANNA, ex.getAccount());
		}
	}

	public void testUnreachableServer() throws Exception {
		MailProvider provider = startWithPassword();
		signIn(_anna, SignInAccount.of(ANNA), SECRET);
		_server.stop();
		assertEquals(SignInCheck.FAILED, signIn(_anna, SignInAccount.of(ANNA), SECRET));
		try {
			count(provider, _anna, ANNA);
			fail("There is no server.");
		} catch (MailFailure ex) {
			assertTrue(ServiceSignInService.getInstance().isSignedIn(_anna, provider));
		}
	}

	/** A connection the server closed is opened again. */
	public void testReconnect() throws Exception {
		MailProvider provider = startFake(RenewingSignIn.class);
		_fake._accepted.add(FakeMailServer.token(ANNA, FRESH));
		assertEquals(0, count(provider, _anna, ANNA));
		assertEquals(0, count(provider, _anna, ANNA));
		assertEquals("The connection stays open.", 2, _fake._signIns.size());

		_fake.dropConnections();
		assertEquals(0, count(provider, _anna, ANNA));
		assertEquals(4, _fake._signIns.size());
	}

	/** After a change of the servers, the credentials do not go to the other ones. */
	public void testChangedAddress() throws Exception {
		startWithPassword();
		signIn(_anna, SignInAccount.of(ANNA), SECRET);
		_service.shutDown();
		MailProvider moved = startFake(PasswordSignIn.class);
		try {
			count(moved, _anna, ANNA);
			fail("The credentials belong to another server.");
		} catch (SignInRequiredException ex) {
			assertFalse(ex.isRejected());
		}
		assertEquals(List.of(), _fake._signIns);
		_service.shutDown();

		assertEquals("With the former servers, the sign-in works again.", 0, count(startWithPassword(), _anna, ANNA));
	}

	/** A changed password asks for a new sign-in. */
	public void testChangedPassword() throws Exception {
		MailProvider provider = startWithPassword();
		signIn(_anna, SignInAccount.of(ANNA), SECRET);
		_server.getUserManager().getUser(ANNA).setPassword("changed");
		try {
			count(provider, _anna, ANNA);
			fail("The password is no longer valid.");
		} catch (SignInRequiredException ex) {
			assertTrue(ex.isRejected());
			assertFalse(SignInTestSupport.stackTrace(ex).contains(SECRET));
		}
	}

	/** Two persons at once, each in the own mailbox. */
	public void testTwoPersonsAtOnce() throws Exception {
		MailProvider provider = startWithPassword();
		signIn(_anna, SignInAccount.of(ANNA), SECRET);
		signIn(_bob, SignInAccount.of(BOB), "bob-" + SECRET);
		deliverToAnna("One");
		CountDownLatch both = new CountDownLatch(2);
		ExecutorService threads = Executors.newFixedThreadPool(2);
		try {
			Future<Integer> anna = threads.submit(() -> countTogether(provider, _anna, ANNA, both));
			Future<Integer> bob = threads.submit(() -> countTogether(provider, _bob, BOB, both));
			assertEquals(1, anna.get(20, TimeUnit.SECONDS).intValue());
			assertEquals(0, bob.get(20, TimeUnit.SECONDS).intValue());
		} finally {
			threads.shutdownNow();
		}
	}

	private static Integer countTogether(MailProvider provider, Person person, String account, CountDownLatch both) {
		return provider.use(person, account, connection -> connection
			.run(() -> connection.inFolder(MailboxConnection.INBOX, false, folder -> {
				both.countDown();
				try {
					assertTrue("The other person waits.", both.await(10, TimeUnit.SECONDS));
				} catch (InterruptedException ex) {
					throw new AssertionError(ex);
				}
				return Integer.valueOf(folder.getMessageCount());
			})));
	}

	/** The token of a sign-in with OAuth goes to both servers together with the address. */
	public void testToken() throws Exception {
		MailProvider provider = startFake(RenewingSignIn.class);
		_fake._accepted.add(FakeMailServer.token(ANNA, FRESH));
		assertEquals(SignInCheck.ACCEPTED, provider.check(_anna, ANNA, SignInCredentials.token(FRESH)));
		String expected = " XOAUTH2 " + FakeMailServer.token(ANNA, FRESH);
		assertEquals(List.of("imap" + expected, "smtp" + expected), _fake._signIns);

		assertEquals(SignInCheck.REJECTED, provider.check(_anna, ANNA, SignInCredentials.token(EXPIRED)));
	}

	/** An expired token is renewed, and the renewed one is used at once. */
	public void testExpiredToken() throws Exception {
		MailProvider provider = startFake(RenewingSignIn.class);
		_fake._accepted.add(FakeMailServer.token(ANNA, FRESH));
		CollectingLogListener log = new CollectingLogListener(Set.of(Level.values()), true);
		try {
			assertEquals(0, count(provider, _anna, ANNA));
		} finally {
			log.deactivate();
		}
		assertEquals(List.of("imap XOAUTH2 " + FakeMailServer.token(ANNA, EXPIRED),
			"imap XOAUTH2 " + FakeMailServer.token(ANNA, FRESH)), _fake._signIns);
		SignInTestSupport.assertNoSecretLogged(log, FRESH, EXPIRED);
	}

	/** The person signs in anew if the renewed token is refused as well. */
	public void testRefusedToken() throws Exception {
		MailProvider provider = startFake(RenewingSignIn.class);
		try {
			count(provider, _anna, ANNA);
			fail("No token is valid.");
		} catch (SignInRequiredException ex) {
			assertTrue(ex.isRejected());
		}
	}

	/** The mailbox of a team is opened with the token of the person and the address of the team. */
	public void testSharedMailboxWithToken() throws Exception {
		MailProvider provider = startFake(RenewingSignIn.class);
		_fake._accepted.add(FakeMailServer.token(TEAM, FRESH));
		assertEquals(0, count(provider, _anna, TEAM));
	}

	/** A password is sent in UTF-8. */
	public void testPasswordWithUmlauts() throws Exception {
		MailProvider provider = startFake(PasswordSignIn.class);
		String password = "pässwörd ";
		_fake._accepted.add(FakeMailServer.password(ANNA, ANNA, password));
		_fake._accepted.add(FakeMailServer.password("", ANNA, password));
		assertEquals(SignInCheck.ACCEPTED, signIn(_anna, SignInAccount.of(ANNA), password));
		assertEquals(0, count(provider, _anna, ANNA));
	}

	/** With a password, the person signs in with the own account and acts as the team. */
	public void testSharedMailboxWithPassword() throws Exception {
		MailProvider provider = startFake(PasswordSignIn.class);
		_fake._accepted.add(FakeMailServer.password(TEAM, ANNA, SECRET));
		_fake._accepted.add(FakeMailServer.password(ANNA, ANNA, SECRET));
		_fake._accepted.add(FakeMailServer.password("", ANNA, SECRET));
		assertEquals(SignInCheck.ACCEPTED, signIn(_anna, new SignInAccount(ANNA, TEAM), SECRET));
		assertEquals("imap PLAIN " + FakeMailServer.password(TEAM, ANNA, SECRET), _fake._signIns.get(0));
		assertTrue(_fake._signIns.get(1), _fake._signIns.get(1).startsWith("smtp PLAIN ")
			&& _fake._signIns.get(1).endsWith("\0" + ANNA + "\0" + SECRET) && !_fake._signIns.get(1).contains(TEAM));
		assertEquals(0, count(provider, _anna, TEAM));
	}

	/** The server decides who may use the mailbox of a team. */
	public void testRefusedSharedMailbox() throws Exception {
		startFake(PasswordSignIn.class);
		_fake._accepted.add(FakeMailServer.password(TEAM, ANNA, SECRET));
		_fake._hasInbox = false;
		assertEquals(SignInCheck.REJECTED, signIn(_anna, new SignInAccount(ANNA, TEAM), SECRET));
	}

	/** A server that cannot open the mailbox of a team must not open that of the person in its place. */
	public void testNoOtherSignInForASharedMailbox() throws Exception {
		startFake(PasswordSignIn.class);
		_fake._mechanisms = List.of("LOGIN");
		assertEquals(SignInCheck.FAILED, signIn(_anna, new SignInAccount(ANNA, TEAM), SECRET));
		assertEquals(List.of(), _fake._signIns);
	}

	/** A server that cannot check credentials now has not refused them. */
	public void testTemporaryFailure() throws Exception {
		MailProvider provider = startFake(PasswordSignIn.class);
		_fake._imapRefusal = "NO [UNAVAILABLE] Try later.";
		assertEquals(SignInCheck.FAILED, signIn(_anna, SignInAccount.of(ANNA), SECRET));

		_fake._accepted.add(FakeMailServer.password(ANNA, ANNA, SECRET));
		_fake._accepted.add(FakeMailServer.password("", ANNA, SECRET));
		_fake._smtpAnswer = "454 4.7.0 Temporary authentication failure";
		assertEquals(SignInCheck.FAILED, signIn(_anna, SignInAccount.of(ANNA), SECRET));
		assertFalse(ServiceSignInService.getInstance().isSignedIn(_anna, provider));
	}

	/** What a server repeats of the credentials reaches no log. */
	public void testAServerThatRepeatsTheCredentials() throws Exception {
		startFake(PasswordSignIn.class);
		_fake._imapRefusal = "BAD unknown password " + SECRET;
		CollectingLogListener log = new CollectingLogListener(Set.of(Level.values()), true);
		try {
			signIn(_anna, SignInAccount.of(ANNA), SECRET);
		} finally {
			log.deactivate();
		}
		SignInTestSupport.assertNoSecretLogged(log, SECRET, "s3cr3t");
	}

	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestMailboxService.class), ModelService.Module.INSTANCE,
			SecretStoreService.Module.INSTANCE, ServiceSignInService.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(new KeySetup(test));
	}

	/** Delivers the key of the sign-ins. */
	static final class KeySetup extends TestSetup {

		KeySetup(Test test) {
			super(test);
		}

		@Override
		protected void setUp() throws Exception {
			super.setUp();
			System.setProperty(SignInTestSupport.KEY_SECRET, SignInTestSupport.newKey());
		}

		@Override
		protected void tearDown() throws Exception {
			System.clearProperty(SignInTestSupport.KEY_SECRET);
			super.tearDown();
		}
	}

}
