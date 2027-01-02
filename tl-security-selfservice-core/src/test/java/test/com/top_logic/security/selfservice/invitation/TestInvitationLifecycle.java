/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.security.selfservice.invitation;

import static com.top_logic.element.model.storage.ComputedAttributeChecks.*;

import java.util.ArrayList;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.base.accesscontrol.LoginCredentials;
import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.base.security.password.PasswordValidator.ValidationResult;
import com.top_logic.basic.AliasManager;
import com.top_logic.basic.InteractionContext;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.copy.CopyOperation;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.MfaRequirement;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.security.selfservice.I18NConstants;
import com.top_logic.security.selfservice.invitation.InvitationLink;
import com.top_logic.security.selfservice.invitation.InvitationModule;
import com.top_logic.security.selfservice.invitation.script.InvitationFunctions;
import com.top_logic.security.selfservice.model.Invitation;
import com.top_logic.security.selfservice.model.InvitationState;
import com.top_logic.security.selfservice.model.TlSecuritySelfserviceFactory;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test of the {@link Invitation} lifecycle through the operations of the {@link InvitationModule}.
 */
public class TestInvitationLifecycle extends BasicTestCase {

	private static final String PASSWORD = "Secret-Passw0rd";

	/** The variable defining the public address of the application, {@link AliasManager#HOST}. */
	private static final String HOST_VARIABLE = "tl_host";

	/** Script answering the account that has taken the address it is called with. */
	private static final String EXISTING_ACCOUNT = "email -> " + InvitationFunctions.EXISTING_ACCOUNT + "($email)";

	private final List<Invitation> _invitations = new ArrayList<>();

	private final List<Person> _accounts = new ArrayList<>();

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = kb().beginTransaction(ResKey.text("Delete test invitations"))) {
			for (Invitation invitation : _invitations) {
				if (invitation.tValid()) {
					Person account = invitation.getAccount();
					invitation.tDelete();
					if (account != null && account.tValid()) {
						TestPerson.deletePersonAndUser(account);
					}
				}
			}
			for (Person account : _accounts) {
				if (account.tValid()) {
					TestPerson.deletePersonAndUser(account);
				}
			}
			tx.commit();
		}
		_invitations.clear();
		_accounts.clear();
		super.tearDown();
	}

	/** A created invitation is open and expires after the configured validity. */
	public void testCreate() {
		long before = System.currentTimeMillis();
		Invitation invitation = invite("created@example.com");
		long after = System.currentTimeMillis();

		assertEquals(InvitationState.OPEN_CLASSIFIER, invitation.getState().getName());
		assertTrue(InvitationModule.isOpen(invitation));
		assertNotNull(invitation.getCreatedAt());
		assertComputed(invitation.calculateCreatedAt(), invitation, Invitation.CREATED_AT_ATTR);
		assertComputed(invitation.calculateCreatedBy(), invitation, Invitation.CREATED_BY_ATTR);
		assertEquals(2, checkEmptyForOtherImplementation("tl.security.selfservice"));
		assertNull(invitation.getAccepted());
		assertNull(invitation.getAccount());
		assertEquals(MfaRequirement.OPTIONAL, invitation.getMfaRequirement());

		long validity = module().getConfig().getInvitationValidity();
		long expires = invitation.getExpires().getTime();
		assertTrue(expires >= before + validity);
		assertTrue(expires <= after + validity);
	}

	/**
	 * A draft of an invitation has no expiry date; storing it sets the expiry date from the moment
	 * of storing, while the token of the draft is kept.
	 */
	public void testExpiryCountsFromStoringDraft() throws InterruptedException {
		TLClass type = TlSecuritySelfserviceFactory.getInvitationType();
		TLObject draft = TransientObjectFactory.INSTANCE.createObject(type);
		assertNull(draft.tValueByName(Invitation.EXPIRES_ATTR));
		Object token = draft.tValueByName(Invitation.ID_ATTR);
		assertNotNull(token);

		draft.tUpdateByName(Invitation.EMAIL_ATTR, "draft@example.com");
		Thread.sleep(10);
		long beforeStore = System.currentTimeMillis();

		Invitation stored;
		try (Transaction tx = kb().beginTransaction(ResKey.text("Store invitation draft"))) {
			CopyOperation operation = CopyOperation.initial();
			operation.setTransient(Boolean.FALSE);
			operation.skipTransactionDefaults(true);
			stored = (Invitation) operation.copyReference(draft);
			operation.finish();
			tx.commit();
		}
		_invitations.add(stored);
		long afterStore = System.currentTimeMillis();

		long validity = module().getConfig().getInvitationValidity();
		long expires = stored.getExpires().getTime();
		assertTrue(expires >= beforeStore + validity);
		assertTrue(expires <= afterStore + validity);
		assertEquals(token, stored.getId());
		assertTrue(InvitationModule.isOpen(stored));
	}

	/** The token of an invitation encodes 32 random bytes. */
	public void testTokenHas32Bytes() {
		Invitation invitation = invite("token@example.com");

		byte[] token = HexFormat.of().parseHex(invitation.getId().replace("-", ""));
		assertEquals(32, token.length);
	}

	/** An expired invitation cannot be accepted, and no account is created. */
	public void testAcceptExpiredRefused() {
		String email = "expired@example.com";
		Invitation invitation = invite(email);
		expire(invitation);
		assertTrue(InvitationModule.isExpired(invitation));

		assertRefused(I18NConstants.ERROR_INVITATION_EXPIRED,
			() -> module().acceptInvitation(invitation, "Doe", "Jane", PASSWORD.toCharArray()));
		assertRefused(I18NConstants.ERROR_INVITATION_EXPIRED, () -> module().findOpenInvitation(invitation.getId()));

		assertNull(Person.byName(kb(), email));
		assertNull(invitation.getAccepted());
		assertNull(invitation.getAccount());
	}

	/**
	 * Accepting an open invitation creates the account on the configured device and records the
	 * acceptance.
	 */
	public void testAccept() {
		String email = "accepted@example.com";
		Invitation invitation = invite(email);

		Invitation found = module().findOpenInvitation(invitation.getId());
		assertSame(invitation, found);

		Person account = module().acceptInvitation(found, "Doe", "Jane", PASSWORD.toCharArray());

		assertSame(account, Person.byName(kb(), email));
		assertEquals(module().getConfig().getAuthenticationDevice(), account.getAuthenticationDeviceID());
		assertEquals(MfaRequirement.OPTIONAL, account.getMFARequirement());
		assertEquals("Doe", account.getUser().getName());
		assertEquals("Jane", account.getUser().getFirstName());
		assertEquals(email, account.getUser().getEMail());
		assertTrue(account.getAuthenticationDevice()
			.authentify(LoginCredentials.fromUserAndPassword(account, PASSWORD.toCharArray())));

		assertNotNull(invitation.getAccepted());
		assertSame(account, invitation.getAccount());
		assertTrue(InvitationModule.isAccepted(invitation));
		assertSame(invitation, module().findInvitation(invitation.getId()));
	}

	/** An accepted invitation cannot be accepted again, nor be renewed or sent. */
	public void testAcceptTwiceRefused() {
		Invitation invitation = invite("twice@example.com");
		module().acceptInvitation(invitation, "Doe", null, PASSWORD.toCharArray());

		assertRefused(I18NConstants.ERROR_INVITATION_ACCEPTED,
			() -> module().acceptInvitation(invitation, "Other", null, PASSWORD.toCharArray()));
		assertRefused(I18NConstants.ERROR_INVITATION_ACCEPTED, () -> module().findOpenInvitation(invitation.getId()));
		assertRefused(I18NConstants.ERROR_INVITATION_ACCEPTED, () -> module().renewInvitation(invitation));
		assertRefused(I18NConstants.ERROR_INVITATION_ACCEPTED, () -> module().sendInvitation(invitation));
		assertRefused(I18NConstants.ERROR_INVITATION_ACCEPTED, () -> module().resendInvitation(invitation));
	}

	/**
	 * Deleting the account of an accepted invitation deletes the invitation with it; the address
	 * can be invited again afterwards.
	 */
	public void testDeleteAccountDeletesAcceptedInvitation() {
		String email = "deleted.account@example.com";
		Invitation invitation = invite(email);
		Person account = module().acceptInvitation(invitation, "Doe", "Jane", PASSWORD.toCharArray());

		deleteAccount(account);

		assertFalse(account.tValid());
		assertFalse(invitation.tValid());
		assertNull(InvitationModule.existingAccount(email));

		Invitation again = invite(email);
		assertTrue(InvitationModule.isOpen(again));
	}

	/** Deleting another account leaves open and accepted invitations untouched. */
	public void testDeleteOtherAccountKeepsInvitations() {
		Invitation open = invite("still.open@example.com");
		Invitation accepted = invite("still.accepted@example.com");
		Person account = module().acceptInvitation(accepted, "Doe", null, PASSWORD.toCharArray());
		Person other = accountWithEMail("otherAccount", "other.account@example.com");

		deleteAccount(other);

		assertFalse(other.tValid());
		assertTrue(open.tValid());
		assertTrue(InvitationModule.isOpen(open));
		assertTrue(accepted.tValid());
		assertTrue(InvitationModule.isAccepted(accepted));
		assertSame(account, accepted.getAccount());
	}

	/** A password violating the rules of the device creates no account. */
	public void testAcceptWithWeakPasswordRefused() {
		String email = "weak@example.com";
		Invitation invitation = invite(email);

		assertRefused(ValidationResult.TO_SHORT.messageKey(),
			() -> module().acceptInvitation(invitation, "Doe", null, "abc".toCharArray()));
		assertRefused(I18NConstants.ERROR_PASSWORD_EMPTY,
			() -> module().acceptInvitation(invitation, "Doe", null, new char[0]));

		assertNull(Person.byName(kb(), email));
		assertTrue(InvitationModule.isOpen(invitation));
	}

	/** Renewing an expired invitation gives it a new token and a new validity. */
	public void testRenew() {
		Invitation invitation = invite("renew@example.com");
		String oldToken = invitation.getId();
		expire(invitation);
		Date oldExpires = invitation.getExpires();

		module().renewInvitation(invitation);

		assertFalse(oldToken.equals(invitation.getId()));
		assertTrue(invitation.getExpires().after(oldExpires));
		assertTrue(invitation.getExpires().after(new Date()));
		assertTrue(InvitationModule.isOpen(invitation));
		assertNull(module().findInvitation(oldToken));
		assertSame(invitation, module().findOpenInvitation(invitation.getId()));
	}

	/** Sending an open invitation again keeps its token and expiry date. */
	public void testResendOpen() throws Exception {
		Invitation invitation = invite("resend-open@example.com");
		String token = invitation.getId();
		Date expires = invitation.getExpires();

		withPublicAddress("https://app.example.com/", () -> module().resendInvitation(invitation));

		assertEquals(token, invitation.getId());
		assertEquals(expires, invitation.getExpires());
		assertTrue(InvitationModule.isOpen(invitation));
	}

	/** Sending an expired invitation again renews it first. */
	public void testResendExpired() throws Exception {
		Invitation invitation = invite("resend-expired@example.com");
		String oldToken = invitation.getId();
		expire(invitation);

		withPublicAddress("https://app.example.com/", () -> module().resendInvitation(invitation));

		assertFalse(oldToken.equals(invitation.getId()));
		assertTrue(invitation.getExpires().after(new Date()));
		assertTrue(InvitationModule.isOpen(invitation));
	}

	/** A token without invitation is reported as unknown. */
	public void testUnknownToken() {
		assertNull(module().findInvitation("unknown"));
		assertRefused(I18NConstants.ERROR_UNKNOWN_INVITATION, () -> module().findOpenInvitation("unknown"));
	}

	/**
	 * Only open invitations count for the check that an address is invited only once, which is
	 * checked when the invitation is stored.
	 */
	public void testUniqueOnlyAmongOpenInvitations() {
		String email = "unique@example.com";
		Invitation first = invite(email);
		assertRefused(com.top_logic.util.model.I18NConstants.CONSTRAINTS_VIOLATED, () -> invite(email));

		expire(first);
		Invitation second = invite(email);
		assertTrue(InvitationModule.isOpen(second));

		try (Transaction tx = kb().beginTransaction(ResKey.text("Mark invitation accepted"))) {
			second.setAccepted(new Date());
			tx.commit();
		}
		assertTrue(InvitationModule.isAccepted(second));
		Invitation third = invite(email);
		assertTrue(InvitationModule.isOpen(third));
	}

	/**
	 * The address of an account is refused when the invitation is stored, also if the account has
	 * another name and carries the address as e-mail address in another spelling.
	 */
	public void testInviteTakenAddressRefused() {
		Person account = accountWithEMail("invJdoe", " Inv.John.Doe@Example.com ");
		assertSame(account, InvitationModule.existingAccount("inv.john.doe@example.com"));

		assertRefused(com.top_logic.util.model.I18NConstants.CONSTRAINTS_VIOLATED,
			() -> invite("inv.john.doe@example.com"));

		Person byName = accountWithEMail("inv.by.name@example.com", null);
		assertSame(byName, InvitationModule.existingAccount("INV.By.Name@example.com"));
		assertRefused(com.top_logic.util.model.I18NConstants.CONSTRAINTS_VIOLATED,
			() -> invite("INV.By.Name@example.com"));

		assertNull(InvitationModule.existingAccount("inv.free@example.com"));
		Invitation free = invite("inv.free@example.com");
		assertTrue(InvitationModule.isOpen(free));
	}

	/**
	 * The TL-Script function answering the account of an address answers only an account the current
	 * user may see in a script evaluated with the access rights of the current user, and every
	 * account in a script evaluated without access checks.
	 */
	public void testExistingAccountFunctionFiltersUndiscoverable() throws Exception {
		String email = "inv.hidden@example.com";
		Person account = accountWithEMail("invHidden", email);
		Person caller = accountWithEMail("invCaller", null);

		TLContextManager.inPersonContext(caller, () -> {
			assertNull(SecuredCalls.call(EXISTING_ACCOUNT, email));
			assertSame(account, SecuredCalls.callUnsecured(EXISTING_ACCOUNT, email));
			assertNull(SecuredCalls.callUnsecured(EXISTING_ACCOUNT, "inv.unused@example.com"));
		});

		SecuredCalls.assignRole(account, caller, SecuredCalls.ACCOUNT_READER_ROLE);
		TLContextManager.inPersonContext(caller, () -> {
			assertSame(account, SecuredCalls.call(EXISTING_ACCOUNT, email));
			assertSame(account, SecuredCalls.callUnsecured(EXISTING_ACCOUNT, email));
		});
	}

	/**
	 * The constraint of the address of an invitation refuses a taken address also for an inviting
	 * user who may not see the account that has taken it.
	 */
	public void testInviteAddressOfUnseenAccountRefused() throws Exception {
		String email = "inv.unseen@example.com";
		accountWithEMail("invUnseen", email);
		Person inviter = accountWithEMail("invInviter", null);

		TLContextManager.inPersonContext(inviter, () -> {
			assertNull(SecuredCalls.call(EXISTING_ACCOUNT, email));
			assertRefused(com.top_logic.util.model.I18NConstants.CONSTRAINTS_VIOLATED, () -> invite(email));
		});
	}

	/**
	 * An account getting the address of an open invitation as e-mail address after the invitation
	 * was created, e.g. by a directory synchronization, prevents accepting the invitation, which
	 * changes nothing.
	 */
	public void testAcceptTakenAddressRefused() {
		String email = "late.sync@example.com";
		Invitation invitation = invite(email);
		Person account = accountWithEMail("lateSync", "Late.Sync@example.com");

		assertRefused(I18NConstants.ERROR_ACCOUNT_EXISTS__EMAIL.fill(email),
			() -> module().acceptInvitation(invitation, "Doe", "Jane", PASSWORD.toCharArray()));

		assertNull(Person.byName(kb(), email));
		assertEquals(List.of(account), Person.allByEMail(email));
		assertTrue(InvitationModule.isOpen(invitation));
		assertNull(invitation.getAccepted());
		assertNull(invitation.getAccount());
	}

	/** An invalid address is refused when the invitation is stored. */
	public void testInvalidAddressRefused() {
		assertRefused(com.top_logic.util.model.I18NConstants.CONSTRAINTS_VIOLATED, () -> invite("no address"));
		assertNotNull(InvitationModule.emailRefusal("no address"));
		assertNull(InvitationModule.emailRefusal("valid.address@example.com"));
	}

	/**
	 * The link of an invitation leads to the configured page with the token and the language of
	 * the invitation as parameters.
	 */
	public void testLink() {
		Invitation invitation = invite("link@example.com");

		for (Locale language : List.of(Locale.GERMAN, Locale.ENGLISH)) {
			setLanguage(invitation, language);
			assertLink("?", invitation, language.getLanguage(), link().path(invitation));
		}
	}

	/** The link of an invitation without language names the default language of the application. */
	public void testLinkWithoutLanguage() {
		Invitation invitation = invite("link-default@example.com");
		setLanguage(invitation, null);

		assertLink("?", invitation, ResourcesModule.getInstance().getDefaultLocale().toLanguageTag(),
			link().path(invitation));
	}

	/** The link names a language with a country by its language tag. */
	public void testLinkWithCountry() {
		Invitation invitation = invite("link-country@example.com");
		setLanguage(invitation, Locale.US);

		assertLink("?", invitation, "en-US", link().path(invitation));
	}

	/** The parameters of the link are added to those of the configured page. */
	public void testLinkOfPageWithQuery() {
		Invitation invitation = invite("link-query@example.com");
		setLanguage(invitation, Locale.GERMAN);

		InvitationLink.Config<?> config = TypedConfiguration.newConfigItem(InvitationLink.Config.class);
		config.update(config.descriptor().getProperty(InvitationLink.Config.PAGE), "/my/page?layout=invitation");
		InvitationLink<?> link = new InvitationLink<>(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);

		String path = link.path(invitation);
		assertTrue(path, path.startsWith("/my/page?layout=invitation&"));
		assertLink("&", invitation, "de", path);
	}

	private static void assertLink(String separator, Invitation invitation, String language, String path) {
		assertTrue(path, path.endsWith(separator + InvitationLink.INVITATION_PARAMETER + "=" + invitation.getId()
			+ "&" + ContentHandlersRegistry.LANG_PARAMETER + "=" + language));
	}

	private static void setLanguage(Invitation invitation, Locale language) {
		try (Transaction tx = kb().beginTransaction(ResKey.text("Set language"))) {
			invitation.setLanguage(language);
			tx.commit();
		}
	}

	/** The link starts with the configured public address of the application. */
	public void testLinkWithPublicAddress() throws Exception {
		Invitation invitation = invite("public@example.com");

		withPublicAddress("https://app.example.com/", () -> {
			String url = module().invitationLink(invitation);
			String contextPath = StringServices.nonNull(AliasManager.getInstance().getAlias(AliasManager.APP_CONTEXT));
			assertEquals("https://app.example.com" + contextPath + link().path(invitation), url);
		});
	}

	/** Without public address and without a current request, no link can be built. */
	public void testLinkWithoutPublicAddressAndRequest() throws Exception {
		Invitation invitation = invite("nohost@example.com");

		withPublicAddress("", () -> {
			InteractionContext interaction = ThreadContextManager.getInteraction();
			assertTrue("Test runs within a request.", interaction == null || interaction.asRequest() == null);
			assertRefused(I18NConstants.ERROR_NO_PUBLIC_ADDRESS, () -> module().invitationLink(invitation));
		});
	}

	/**
	 * Runs the given check with the given public address of the application
	 * ({@link AliasManager#HOST}, from the variable {@link #HOST_VARIABLE}).
	 */
	static void withPublicAddress(String host, Runnable check) throws Exception {
		String before = System.getProperty(HOST_VARIABLE);
		System.setProperty(HOST_VARIABLE, host);
		try {
			AliasManager.getInstance().reload();
			check.run();
		} finally {
			if (before == null) {
				System.clearProperty(HOST_VARIABLE);
			} else {
				System.setProperty(HOST_VARIABLE, before);
			}
			AliasManager.getInstance().reload();
		}
	}

	private InvitationLink<?> link() {
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance(module().getConfig().getInvitationLink());
	}

	private Invitation invite(String email) {
		Invitation invitation = module().createInvitation(email, MfaRequirement.OPTIONAL);
		_invitations.add(invitation);
		return invitation;
	}

	/**
	 * Creates an account with the given name and e-mail address, deleted after the test.
	 *
	 * @param eMail
	 *        The e-mail address, <code>null</code> for none.
	 */
	private Person accountWithEMail(String name, String eMail) {
		Person account = TestPerson.createPerson(name);
		_accounts.add(account);
		if (eMail != null) {
			try (Transaction tx = kb().beginTransaction(ResKey.text("Set e-mail address"))) {
				account.getUser().setEMail(eMail);
				tx.commit();
			}
		}
		return account;
	}

	private static void deleteAccount(Person account) {
		try (Transaction tx = kb().beginTransaction(ResKey.text("Delete account"))) {
			account.tDelete();
			tx.commit();
		}
	}

	private void expire(Invitation invitation) {
		try (Transaction tx = kb().beginTransaction(ResKey.text("Expire invitation"))) {
			invitation.setExpires(new Date(System.currentTimeMillis() - 1000));
			tx.commit();
		}
	}

	private static void assertRefused(ResKey expected, Runnable action) {
		try {
			action.run();
			fail("Expected failure: " + expected);
		} catch (TopLogicException ex) {
			assertEquals(expected.plain().getKey(), ex.getErrorKey().plain().getKey());
		}
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static InvitationModule module() {
		return InvitationModule.getInstance();
	}

	/**
	 * The suite, with a knowledge base holding the self-service model.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestInvitationLifecycle.class),
				ModelService.Module.INSTANCE,
				PersonManager.Module.INSTANCE,
				TLSecurityDeviceManager.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				InitialRolesManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				BoundHelper.Module.INSTANCE,
				InvitationModule.Module.INSTANCE));
	}

}
