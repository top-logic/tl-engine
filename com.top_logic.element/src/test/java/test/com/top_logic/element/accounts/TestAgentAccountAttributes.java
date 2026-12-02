/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.accounts;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.form.AttributeFormContext;
import com.top_logic.element.meta.form.overlay.TLFormObject;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.I18NConstants;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ResPrefix;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DynamicVisibility;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;

/**
 * Test of the mark {@link Person#isAgentAccount()} and the responsible person of an account: only
 * an administrator writes them, an agent account is no administrator, only an agent account has a
 * responsible person, the responsible person is no agent account, and a form shows the field of the
 * responsible person where the account can have one.
 */
public class TestAgentAccountAttributes extends BasicTestCase {

	private static final String FIRST_NAME_ATTR = "firstName";

	private Person _member;

	private Person _administrator;

	private Person _agent;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_member = TestPerson.createPerson("agentAttributesMember");
		_administrator = TestPerson.createPerson("agentAttributesAdmin");
		_agent = TestPerson.createPerson("agentAttributesAgent");
		try (Transaction tx = kb().beginTransaction()) {
			_administrator.setAdmin(true);
			_agent.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		ThreadContext.inSystemContext(TestAgentAccountAttributes.class, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				for (Person account : new Person[] { _member, _administrator, _agent }) {
					if (account.tValid()) {
						account.tDelete();
					}
				}
				tx.commit();
			}
		});
		super.tearDown();
	}

	/**
	 * The model rights let nobody but an administrator write the mark and the responsible person,
	 * also not where the person may fill in the other attributes of an account.
	 */
	public void testOnlyAnAdministratorWritesTheMarkAndTheResponsiblePerson() {
		ThreadContext.withSecurityChecks(true, () -> {
			ModelAccessRights rights = ModelAccessRights.getInstance();
			TLStructuredTypePart mark = part(Person.AGENT_ACCOUNT_ATTR);
			TLStructuredTypePart responsible = part(Person.RESPONSIBLE_PERSON_ATTR);

			assertTrue("Without a grant of its own, the attribute follows the account.",
				rights.isAllowedInitial(_member, _member, part(FIRST_NAME_ATTR), SimpleBoundCommandGroup.WRITE));
			assertFalse(rights.isAllowedInitial(_member, _member, mark, SimpleBoundCommandGroup.WRITE));
			assertFalse(rights.isAllowedInitial(_member, _member, responsible, SimpleBoundCommandGroup.WRITE));
			assertFalse(rights.isAllowed(_member, _agent, mark, SimpleBoundCommandGroup.WRITE));
			assertFalse(rights.isAllowed(_member, _agent, responsible, SimpleBoundCommandGroup.WRITE));

			assertTrue(rights.isAllowed(_administrator, _agent, mark, SimpleBoundCommandGroup.WRITE));
			assertTrue(rights.isAllowed(_administrator, _agent, responsible, SimpleBoundCommandGroup.WRITE));
		});
	}

	/** An agent account cannot be an administrator, in whichever order the two are set. */
	public void testAnAgentAccountIsNoAdministrator() {
		assertRefused(I18NConstants.ERROR_AGENT_ACCOUNT_IS_ADMINISTRATOR, () -> _agent.setAdmin(true));
		assertRefused(I18NConstants.ERROR_AGENT_ACCOUNT_IS_ADMINISTRATOR,
			() -> _administrator.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true));
		assertRefused(I18NConstants.ERROR_AGENT_ACCOUNT_IS_ADMINISTRATOR, () -> {
			_member.setAdmin(true);
			_member.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
		});
		assertFalse(_agent.isAdmin());
		assertFalse(_administrator.isAgentAccount());
	}

	/** The responsible person of an account is a person, never an agent account. */
	public void testTheResponsiblePersonIsNoAgentAccount() {
		Person other = TestPerson.createPerson("agentAttributesOtherAgent");
		try {
			try (Transaction tx = kb().beginTransaction()) {
				other.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
				tx.commit();
			}
			assertRefused(I18NConstants.ERROR_RESPONSIBLE_PERSON_IS_AGENT_ACCOUNT__ACCOUNT.fill(other.getName()),
				() -> _agent.tUpdate(part(Person.RESPONSIBLE_PERSON_ATTR), other));

			try (Transaction tx = kb().beginTransaction()) {
				_agent.tUpdate(part(Person.RESPONSIBLE_PERSON_ATTR), _member);
				tx.commit();
			}
			assertSame(_member, _agent.tValue(part(Person.RESPONSIBLE_PERSON_ATTR)));
		} finally {
			TestPerson.deletePersonAndUser(other);
		}
	}

	/**
	 * An account that is the responsible person of another account cannot become an agent account,
	 * and no account is its own responsible person.
	 */
	public void testAResponsiblePersonIsNoAgentAccountLater() {
		try (Transaction tx = kb().beginTransaction()) {
			_agent.tUpdate(part(Person.RESPONSIBLE_PERSON_ATTR), _member);
			tx.commit();
		}
		assertRefused(I18NConstants.ERROR_AGENT_ACCOUNT_IS_RESPONSIBLE_PERSON__ACCOUNT.fill(_agent.getName()),
			() -> _member.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true));
		assertFalse(_member.isAgentAccount());

		assertRefused(I18NConstants.ERROR_RESPONSIBLE_PERSON_IS_ACCOUNT_ITSELF,
			() -> _member.tUpdate(part(Person.RESPONSIBLE_PERSON_ATTR), _member));
	}

	/**
	 * Only an agent account has a responsible person: the responsible person reads the chats of the
	 * account, and the chats of a person are no business of another person.
	 */
	public void testOnlyAnAgentAccountHasAResponsiblePerson() {
		assertRefused(I18NConstants.ERROR_RESPONSIBLE_PERSON_OF_NO_AGENT_ACCOUNT,
			() -> _member.tUpdate(part(Person.RESPONSIBLE_PERSON_ATTR), _administrator));
		assertNull(_member.tValue(part(Person.RESPONSIBLE_PERSON_ATTR)));
	}

	/**
	 * The mark of an agent account that has a responsible person is not cleared: the responsible
	 * person would keep reading the chats of an account that is no agent account any more. Removed
	 * together with the responsible person, the mark is cleared.
	 */
	public void testTheMarkStaysWhileTheAccountHasAResponsiblePerson() {
		try (Transaction tx = kb().beginTransaction()) {
			_agent.tUpdate(part(Person.RESPONSIBLE_PERSON_ATTR), _member);
			tx.commit();
		}
		assertRefused(I18NConstants.ERROR_AGENT_ACCOUNT_HAS_RESPONSIBLE_PERSON,
			() -> _agent.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, false));
		assertTrue(_agent.isAgentAccount());
		assertSame(_member, _agent.tValue(part(Person.RESPONSIBLE_PERSON_ATTR)));

		try (Transaction tx = kb().beginTransaction()) {
			_agent.tUpdate(part(Person.RESPONSIBLE_PERSON_ATTR), null);
			_agent.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, false);
			tx.commit();
		}
		assertFalse(_agent.isAgentAccount());
	}

	/**
	 * The field of the responsible person shows on an agent account and is hidden on another
	 * account, so that a form does not offer a value that the model check refuses. Only an
	 * administrator changes it.
	 */
	public void testTheResponsiblePersonShowsOnAnAgentAccount() {
		TLContextManager.inPersonContext(_administrator, () -> {
			assertEquals(FormVisibility.HIDDEN, responsibleMode(_member, false));
			assertEquals(FormVisibility.HIDDEN, responsibleMode(_member, true));
			assertEquals(FormVisibility.DEFAULT, responsibleMode(_agent, false));
			assertEquals(FormVisibility.EDITABLE, responsibleMode(_agent, true));
		});
		TLContextManager.inPersonContext(_member, () -> {
			assertEquals(FormVisibility.DEFAULT, responsibleMode(_agent, false));
			assertEquals(FormVisibility.DISABLED, responsibleMode(_agent, true));
		});
	}

	/**
	 * In a form, the field follows the values of the edit: it shows when the mark is set, and it
	 * stays while the account has a responsible person, so that an administrator who removes the
	 * mark sees the value that he must remove with it.
	 */
	public void testTheResponsiblePersonFollowsTheEdit() {
		try (Transaction tx = kb().beginTransaction()) {
			_agent.tUpdate(part(Person.RESPONSIBLE_PERSON_ATTR), _member);
			tx.commit();
		}
		TLContextManager.inPersonContext(_administrator, () -> {
			AttributeFormContext form = new AttributeFormContext(ResPrefix.forTest("TestAgentAccountAttributes"));

			TLFormObject member = form.editObject(_member);
			assertEquals(FormVisibility.HIDDEN, responsibleMode(member, true));
			member.tUpdate(part(Person.AGENT_ACCOUNT_ATTR), Boolean.TRUE);
			assertEquals(FormVisibility.EDITABLE, responsibleMode(member, true));

			TLFormObject agent = form.editObject(_agent);
			agent.tUpdate(part(Person.AGENT_ACCOUNT_ATTR), Boolean.FALSE);
			assertEquals(FormVisibility.EDITABLE, responsibleMode(agent, true));
			agent.tUpdate(part(Person.RESPONSIBLE_PERSON_ATTR), null);
			assertEquals(FormVisibility.HIDDEN, responsibleMode(agent, true));
		});
	}

	private static FormVisibility responsibleMode(TLObject account, boolean editMode) {
		return DynamicVisibility.mode(account, part(Person.RESPONSIBLE_PERSON_ATTR), editMode);
	}

	/**
	 * Asserts that the change made by the given job is refused at commit with the given reason, in
	 * the chain of the exception or in the arguments of a message there.
	 */
	private static void assertRefused(ResKey reason, Runnable change) {
		try (Transaction tx = kb().beginTransaction()) {
			change.run();
			tx.commit();
		} catch (RuntimeException ex) {
			for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
				if (cause instanceof I18NFailure failure && mentions(failure.getErrorKey(), reason)) {
					return;
				}
			}
			throw new AssertionError("Refused for another reason than " + reason + ".", ex);
		}
		fail("The commit must be refused: " + reason);
	}

	private static boolean mentions(ResKey key, ResKey reason) {
		if (key == null) {
			return false;
		}
		if (key.equals(reason)) {
			return true;
		}
		for (Object argument : key.arguments()) {
			if (argument instanceof ResKey nested && mentions(nested, reason)) {
				return true;
			}
		}
		return false;
	}

	private static TLStructuredTypePart part(String name) {
		TLStructuredTypePart result = ((TLClass) Person.getPersonType()).getPart(name);
		assertNotNull("No attribute '" + name + "' of accounts.", result);
		return result;
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		Test suite = ServiceTestSetup.createSetup(new TestSuite(TestAgentAccountAttributes.class),
			TLSecurityDeviceManager.Module.INSTANCE, PersonManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE, AccessManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE);
		return ElementWebTestSetup.createElementWebTestSetup(suite);
	}

}
