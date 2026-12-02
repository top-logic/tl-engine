/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.security;

import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Test for access checks in a transaction with uncommitted changes deciding in the committed state.
 * <p>
 * The test uses types of the element test application. A {@code Covered} object grants read to
 * its owner. A {@code Linked} object has the {@code Covered} object it references as access
 * parent; a {@code ChildOfCovered} object has the {@code Covered} object holding it as role
 * parent. Moving such an object to another {@code Covered} object in a transaction changes the
 * decision only when the transaction commits, for {@link ModelAccessRights} as well as for a role
 * check of the {@link AccessManager}.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestAccessDecisionInTransaction extends BasicTestCase {

	private static final String MODULE = "TestSecurityCoverage";

	private static final String COVERED = MODULE + ":Covered";

	private static final String LINKED = MODULE + ":Linked";

	private static final String CHILD_OF_COVERED = MODULE + ":ChildOfCovered";

	private static final String ROLE_READER = MODULE + ".Reader";

	private static final String OWNER = "owner";

	private static final String TARGET = "target";

	private static final String CHILDREN = "children";

	private Person _person;

	private TLObject _owned;

	private TLObject _foreign;

	private TLObject _linked;

	private TLObject _child;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		inTransaction(() -> {
			_person = Person.create(kb(), "accessDecisionInTransaction",
				TLSecurityDeviceManager.getInstance().getAuthenticationDevice("dbSecurity"));
			_owned = create(COVERED);
			_owned.tUpdateByName(OWNER, _person);
			_foreign = create(COVERED);
			_linked = create(LINKED);
			_linked.tUpdateByName(TARGET, _foreign);
			_child = create(CHILD_OF_COVERED);
			_foreign.tUpdateByName(CHILDREN, List.of(_child));
		});
	}

	@Override
	protected void tearDown() throws Exception {
		inTransaction(() -> {
			_linked.tDelete();
			_owned.tDelete();
			_foreign.tDelete();
			_person.getRepresentativeGroup().tDelete();
			_person.tDelete();
		});
		_linked = null;
		_child = null;
		_owned = null;
		_foreign = null;
		_person = null;

		super.tearDown();
	}

	/**
	 * Runs the test body with checked security.
	 *
	 * <p>
	 * The fixture is created in {@link #setUp()} in the system context of the test. The body
	 * decides access for an explicitly given person, which is only checked outside a system
	 * context.
	 * </p>
	 */
	@Override
	protected void runTest() throws Throwable {
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(null, () -> {
			assertNotNull("Decisions are kept per interaction.", ThreadContextManager.getInteraction());
			super.runTest();
			return null;
		});
	}

	public void testFixture() {
		assertTrue(readAllowed(_owned));
		assertFalse(readAllowed(_foreign));
		assertFalse(readAllowed(_linked));
		assertFalse(readAllowed(_child));
	}

	public void testNewAccessParentCountsAfterCommit() {
		assertFalse(readAllowed(_linked));

		try (Transaction tx = begin()) {
			_linked.tUpdateByName(TARGET, _owned);
			assertFalse("An access parent set in the running transaction does not count before the commit.",
				readAllowed(_linked));
			tx.commit();
		}
		assertTrue("A committed access parent counts.", readAllowed(_linked));
	}

	public void testRemovedAccessParentCountsUntilCommit() {
		inTransaction(() -> _linked.tUpdateByName(TARGET, _owned));
		assertTrue(readAllowed(_linked));

		try (Transaction tx = begin()) {
			_linked.tUpdateByName(TARGET, _foreign);
			assertTrue("An access parent removed in the running transaction counts until the commit.",
				readAllowed(_linked));
			tx.commit();
		}
		assertFalse("A removed access parent does not count after the commit.", readAllowed(_linked));
	}

	public void testNewRoleParentCountsAfterCommit() {
		assertFalse(readAllowed(_child));

		try (Transaction tx = begin()) {
			_foreign.tUpdateByName(CHILDREN, List.of());
			_owned.tUpdateByName(CHILDREN, List.of(_child));
			assertFalse("A role parent set in the running transaction does not count before the commit.",
				readAllowed(_child));
			tx.commit();
		}
		assertTrue("A committed role parent counts.", readAllowed(_child));
	}

	public void testRoleCheckSeesCommittedRoleParent() {
		assertFalse(hasReaderRole(_child));

		try (Transaction tx = begin()) {
			_foreign.tUpdateByName(CHILDREN, List.of());
			_owned.tUpdateByName(CHILDREN, List.of(_child));
			assertFalse("A role check does not navigate a role parent set in the running transaction.",
				hasReaderRole(_child));
			tx.commit();
		}
		assertTrue("A role check navigates a committed role parent.", hasReaderRole(_child));
	}

	public void testRolledBackChangeNeverCounts() {
		try (Transaction tx = begin()) {
			_linked.tUpdateByName(TARGET, _owned);
			assertFalse(readAllowed(_linked));
			// Not committed: closing the transaction rolls it back.
		}
		assertFalse(readAllowed(_linked));
	}

	public void testObjectDeletedInTransactionIsDenied() {
		try (Transaction tx = begin()) {
			_owned.tDelete();
			assertFalse("An object deleted in the running transaction is accessible for nobody.",
				readAllowed(_owned));
			// Not committed: closing the transaction rolls it back.
		}
		assertTrue(readAllowed(_owned));
	}

	private boolean readAllowed(TLObject object) {
		return ModelAccessRights.getInstance().isAllowed(_person, object, SimpleBoundCommandGroup.READ);
	}

	private boolean hasReaderRole(TLObject object) {
		return AccessManager.getInstance().hasRole(_person, (BoundObject) object,
			Set.of(BoundedRole.getRoleByName(ROLE_READER)));
	}

	private static TLObject create(String qualifiedTypeName) {
		return ModelService.getInstance().getFactory().createObject((TLClass) TLModelUtil.findType(qualifiedTypeName));
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static Transaction begin() {
		return kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);
	}

	private static void inTransaction(Runnable modification) {
		ThreadContext.withoutSecurityChecks(() -> {
			try (Transaction tx = begin()) {
				modification.run();
				tx.commit();
			}
		});
	}

	/** Return the suite of tests to perform. */
	public static Test suite() {
		Test suite = ServiceTestSetup.createSetup(new TestSuite(TestAccessDecisionInTransaction.class),
			TLSecurityDeviceManager.Module.INSTANCE, PersonManager.Module.INSTANCE);
		return ElementWebTestSetup.createElementWebTestSetup(suite);
	}

}
