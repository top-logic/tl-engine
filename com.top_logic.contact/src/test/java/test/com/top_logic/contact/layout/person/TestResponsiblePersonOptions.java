/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.contact.layout.person;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.SimpleEditContext;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.form.model.utility.ListOptionModel;
import com.top_logic.layout.form.model.utility.OptionModel;
import com.top_logic.model.TLStructuredTypePart;

/**
 * The options of the responsible person of an account
 * ({@code tl.accounts:Person#responsiblePerson}) leave out what its model check refuses.
 */
public class TestResponsiblePersonOptions extends BasicTestCase {

	private static Person anna;

	/** An agent account. */
	private static Person robot;

	/** Another agent account. */
	private static Person otherRobot;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			ThreadContext.withoutSecurityChecks(() -> {
				try (Transaction tx = kb().beginTransaction()) {
					anna = createAccount("responsible-anna");
					robot = createAccount("responsible-robot");
					otherRobot = createAccount("responsible-other-robot");
					robot.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
					otherRobot.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
					tx.commit();
				}
			});
		}
	}

	/**
	 * A person is offered. An agent account, which never signs in, the anonymous account and the
	 * edited account itself are not offered.
	 */
	public void testTheOptionsLeaveOutWhatTheCheckRefuses() {
		List<?> ofRobot = options(robot);
		assertTrue("A person is offered: " + ofRobot, ofRobot.contains(anna));
		assertFalse("Another agent account is offered: " + ofRobot, ofRobot.contains(otherRobot));
		assertFalse("The account itself is offered: " + ofRobot, ofRobot.contains(robot));
		// The person manager creates the anonymous account when it starts. Without it, the check
		// below passes for no reason.
		Person anonymous = PersonManager.getManager().getAnonymous();
		assertNotNull("No anonymous account.", anonymous);
		assertFalse("The anonymous account is offered: " + ofRobot, ofRobot.contains(anonymous));

		List<?> ofAnna = options(anna);
		assertFalse("The account itself is offered: " + ofAnna, ofAnna.contains(anna));
		assertFalse("An agent account is offered: " + ofAnna, ofAnna.contains(robot));
	}

	private static List<?> options(Person account) {
		TLStructuredTypePart part = account.tType().getPart(Person.RESPONSIBLE_PERSON_ATTR);
		return ThreadContext.inSystemContext(TestResponsiblePersonOptions.class, () -> {
			OptionModel<?> options = AttributeOperations.allOptions(SimpleEditContext.createContext(account, part));
			return ((ListOptionModel<?>) options).getBaseModel();
		});
	}

	private static Person createAccount(String name) {
		return Person.create(kb(), name, TLSecurityDeviceManager.getInstance().getDefaultAuthenticationDevice());
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The suite, on a knowledge base with the accounts of the application model.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(new TestSuite(TestResponsiblePersonOptions.class),
				TLSecurityDeviceManager.Module.INSTANCE, PersonManager.Module.INSTANCE));
	}
}
