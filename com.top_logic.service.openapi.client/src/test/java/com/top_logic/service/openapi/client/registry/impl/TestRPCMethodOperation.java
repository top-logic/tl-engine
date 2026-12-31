/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.registry.impl;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.service.openapi.client.registry.conf.MethodDefinition;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test for the operation {@link FunctionOperations#EXTERNAL_COMMUNICATION} a {@link RPCMethod}
 * requires in a script evaluated with the access rights of the current user.
 */
@SuppressWarnings("javadoc")
public class TestRPCMethodOperation extends BasicTestCase {

	/**
	 * Role of the test configuration granted {@link FunctionOperations#EXTERNAL_COMMUNICATION} on the
	 * security root.
	 */
	private static final String COMMUNICATOR_ROLE = "TestRPCMethodOperation.Communicator";

	private static final String FUNCTION = "testCall";

	private static final String RESULT = "called";

	/**
	 * {@link CallHandler} counting its calls instead of calling another system.
	 */
	private static final class CountingHandler implements CallHandler {

		int _calls;

		@Override
		public Object execute(Object[] arguments) {
			_calls++;
			return RESULT;
		}

		@Override
		public void init() {
			// Nothing to initialize.
		}
	}

	private CountingHandler _handler;

	private Person _user;

	private Person _communicator;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_handler = new CountingHandler();
		_user = TestPerson.createPerson("rpcOperationUser");
		_communicator = TestPerson.createPerson("rpcOperationCommunicator");
		// The roles of an account are computed for a committed account only.
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			BoundedRole.assignRole(securityRoot(), _communicator, BoundedRole.getRoleByName(COMMUNICATOR_ROLE));
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			BoundedRole.removeRoleForPerson(securityRoot(), _communicator,
				BoundedRole.getRoleByName(COMMUNICATOR_ROLE));
			_user.tDelete();
			_communicator.tDelete();
			tx.commit();
		}
		_user = null;
		_communicator = null;
		_handler = null;
		super.tearDown();
	}

	public void testRefusedWithoutOperation() {
		try {
			call(_user, true);
			fail("A user without the operation '" + FunctionOperations.EXTERNAL_COMMUNICATION
				+ "' must not call another system.");
		} catch (TopLogicException ex) {
			assertEquals(
				com.top_logic.model.search.expr.config.operations.I18NConstants.ERROR_OPERATION_REQUIRED__FUNCTION_OPERATION,
				ex.getErrorKey().plain());
		}
		assertEquals("The call must be refused before it is made.", 0, _handler._calls);
	}

	public void testAllowedWithOperation() {
		assertEquals(RESULT, call(_communicator, true));
		assertEquals(1, _handler._calls);
	}

	public void testAllowedForAdministrator() {
		assertEquals(RESULT, call(PersonManager.getManager().getRoot(), true));
		assertEquals(1, _handler._calls);
	}

	public void testUnsecuredCallIsNotChecked() {
		assertEquals(RESULT, call(_user, false));
		assertEquals(1, _handler._calls);
	}

	/**
	 * Calls the function with the access rights of the given person.
	 *
	 * @param usesSecurity
	 *        Whether the calling script is evaluated with security checks.
	 */
	private Object call(Person person, boolean usesSecurity) {
		MethodDefinition definition = TypedConfiguration.newConfigItem(MethodDefinition.class);
		definition.update(definition.descriptor().getProperty(MethodDefinition.NAME_ATTRIBUTE), FUNCTION);
		FunctionCall call =
			new FunctionCall(new RPCMethod(definition, _handler), new SearchExpression[0], usesSecurity);
		QueryExecutor executor = QueryExecutor.executor(kb(), ModelService.getApplicationModel(), call);
		return TLContextManager.<Object, RuntimeException, RuntimeException> inPersonContext(person,
			() -> executor.execute());
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static TLObject securityRoot() {
		return (TLObject) BoundHelper.getInstance().getDefaultObject();
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(TestRPCMethodOperation.class,
			ServiceTestSetup.createStarterFactoryForModules(
				ModelService.Module.INSTANCE,
				PersonManager.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				TLSecurityDeviceManager.Module.INSTANCE,
				InitialRolesManager.Module.INSTANCE,
				CommandGroupRegistry.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				BoundHelper.Module.INSTANCE));
	}

}
