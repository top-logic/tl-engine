/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.contact.layout.person;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.security.device.interfaces.AuthenticationDevice;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DynamicVisibility;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.util.TLContextManager;

/**
 * The field of the responsible person of an account ({@code tl.accounts:Person#responsiblePerson})
 * shows only on an agent account, so that a form never offers a value that its model check refuses.
 */
public class TestResponsiblePersonVisibility extends BasicTestCase {

	private static Person anna;

	/** An agent account. */
	private static Person robot;

	private Person _previous;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			ThreadContext.withoutSecurityChecks(() -> {
				try (Transaction tx = kb().beginTransaction()) {
					anna = Person.create(kb(), "visibility-anna", device());
					robot = Person.create(kb(), "visibility-robot", device());
					robot.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
					tx.commit();
				}
			});
		}
		_previous = TLContextManager.getSubSession().getPerson();
	}

	@Override
	protected void tearDown() throws Exception {
		TLContextManager.getSubSession().setPerson(_previous);
		super.tearDown();
	}

	/**
	 * On an account that is no agent account, the field is hidden, in view and in edit mode. On an
	 * agent account it shows, and an administrator edits it.
	 */
	public void testTheFieldShowsOnAnAgentAccountOnly() {
		actAs(PersonManager.getManager().getRoot());

		assertEquals(FormVisibility.HIDDEN, mode(anna, false));
		assertEquals(FormVisibility.HIDDEN, mode(anna, true));
		assertEquals(FormVisibility.DEFAULT, mode(robot, false));
		assertEquals(FormVisibility.DEFAULT, mode(robot, true));
	}

	/** On an agent account, a person who is no administrator sees the field but cannot change it. */
	public void testOnlyAnAdministratorChangesTheField() {
		actAs(anna);

		assertEquals(FormVisibility.DEFAULT, mode(robot, false));
		assertEquals(FormVisibility.DISABLED, mode(robot, true));
	}

	private static FormVisibility mode(Person account, boolean editMode) {
		TLStructuredTypePart part = account.tType().getPart(Person.RESPONSIBLE_PERSON_ATTR);
		return DynamicVisibility.mode(account, part, editMode);
	}

	private static void actAs(Person person) {
		TLContextManager.getSubSession().setPerson(person);
	}

	private static AuthenticationDevice device() {
		return TLSecurityDeviceManager.getInstance().getDefaultAuthenticationDevice();
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The suite, on a knowledge base with the accounts of the application model.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(new TestSuite(TestResponsiblePersonVisibility.class),
				TLSecurityDeviceManager.Module.INSTANCE, PersonManager.Module.INSTANCE));
	}
}
