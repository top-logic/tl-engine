/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.mail.script;

import java.io.StringReader;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.parser.SearchExpressionParser;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test for the operation {@link FunctionOperations#EXTERNAL_COMMUNICATION} {@link SendMail}
 * requires in a script evaluated with the access rights of the current user.
 *
 * <p>
 * The test sends no mail: the call names a receiver that is no address. A call passing the check of
 * the operation therefore fails with the error for the address, before a mail is created.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestSendMailOperation extends BasicTestCase {

	/**
	 * Role of the test configuration granted {@link FunctionOperations#EXTERNAL_COMMUNICATION} on the
	 * security root.
	 */
	private static final String COMMUNICATOR_ROLE = "TestSendMailOperation.Communicator";

	/**
	 * Call with a receiver that is no address.
	 */
	private static final String SEND_MAIL = "sendMail(subject: 'Hello', to: 'no address <', body: 'Text')";

	private Person _user;

	private Person _communicator;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_user = TestPerson.createPerson("sendMailOperationUser");
		_communicator = TestPerson.createPerson("sendMailOperationCommunicator");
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
		super.tearDown();
	}

	public void testRefusedWithoutOperation() throws Exception {
		assertFailsWith(
			com.top_logic.model.search.expr.config.operations.I18NConstants.ERROR_OPERATION_REQUIRED__FUNCTION_OPERATION,
			_user, true);
	}

	public void testAllowedWithOperation() throws Exception {
		assertFailsWith(I18NConstants.ERROR_INVALID_ADDRESS__VAL_MSG, _communicator, true);
	}

	public void testAllowedForAdministrator() throws Exception {
		assertFailsWith(I18NConstants.ERROR_INVALID_ADDRESS__VAL_MSG, PersonManager.getManager().getRoot(), true);
	}

	public void testUnsecuredCallIsNotChecked() throws Exception {
		assertFailsWith(I18NConstants.ERROR_INVALID_ADDRESS__VAL_MSG, _user, false);
	}

	/**
	 * Calls {@link #SEND_MAIL} with the access rights of the given person and expects the given
	 * error.
	 *
	 * @param usesSecurity
	 *        Whether the calling script is evaluated with security checks.
	 */
	private void assertFailsWith(Object expected, Person person, boolean usesSecurity) throws Exception {
		TLModel model = ModelService.getApplicationModel();
		SearchExpression call =
			SearchBuilder.toSearchExpression(model, new SearchExpressionParser(new StringReader(SEND_MAIL)).expr());
		QueryExecutor executor = QueryExecutor.compile(kb(), model, call);
		if (!usesSecurity) {
			executor.disableSecurity();
		}
		try {
			TLContextManager.<Object, RuntimeException, RuntimeException> inPersonContext(person,
				() -> executor.execute());
			fail("The call names no valid receiver and must fail.");
		} catch (TopLogicException ex) {
			assertEquals(expected, ex.getErrorKey().plain());
		}
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static TLObject securityRoot() {
		return (TLObject) BoundHelper.getInstance().getDefaultObject();
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(TestSendMailOperation.class,
			ServiceTestSetup.createStarterFactoryForModules(
				SearchBuilder.Module.INSTANCE,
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
