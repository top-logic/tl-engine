/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.security.selfservice.invitation;

import junit.framework.TestCase;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.security.selfservice.invitation.script.I18NConstants;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.error.TopLogicException;

/**
 * Calls of the TL-Script functions of the self-service by accounts holding the roles of the test
 * configuration <code>tl-security-selfservice-core.test.config.xml</code>.
 */
final class SecuredCalls {

	/** Role granted to read the invitations and registrations. */
	static final String READER_ROLE = "test.selfservice.Reader";

	/** Role granted to read and to change the invitations and registrations. */
	static final String WRITER_ROLE = "test.selfservice.Writer";

	/** Role granted to read an account, assigned on the account. */
	static final String ACCOUNT_READER_ROLE = "test.selfservice.AccountReader";

	/** Role granted to delete an account, assigned on the account. */
	static final String ACCOUNT_DELETER_ROLE = "test.selfservice.AccountDeleter";

	private SecuredCalls() {
		// Utility class.
	}

	/**
	 * Gives the given account the given role on the security root, from which the invitations and
	 * registrations take their roles.
	 */
	static void assignRole(Person account, String role) {
		assignRole(securityRoot(), account, role);
	}

	/**
	 * Takes the given role on the security root from the given account.
	 */
	static void removeRole(Person account, String role) {
		try (Transaction tx =
			PersistencyLayer.getKnowledgeBase().beginTransaction(ResKey.text("Remove test role"))) {
			BoundedRole.removeRoleForPerson(securityRoot(), account, BoundedRole.getRoleByName(role));
			tx.commit();
		}
	}

	/**
	 * Gives the given account the given role on the given object.
	 */
	static void assignRole(TLObject context, Person account, String role) {
		try (Transaction tx =
			PersistencyLayer.getKnowledgeBase().beginTransaction(ResKey.text("Assign test role"))) {
			BoundedRole.assignRole(context, account, BoundedRole.getRoleByName(role));
			tx.commit();
		}
	}

	private static TLObject securityRoot() {
		return (TLObject) BoundHelper.getInstance().getDefaultObject();
	}

	/**
	 * Evaluates the given function with the given argument with the access rights of the current
	 * user.
	 */
	static Object call(String function, Object argument) {
		return compile(function).execute(argument);
	}

	/**
	 * Evaluates the given function with the given argument without access checks.
	 */
	static Object callUnsecured(String function, Object argument) {
		QueryExecutor executor = compile(function);
		executor.disableSecurity();
		return executor.execute(argument);
	}

	private static QueryExecutor compile(String function) {
		try {
			return QueryExecutor.compile(ExprFormat.INSTANCE.getValue("function", function));
		} catch (ConfigurationException ex) {
			throw new AssertionError(ex);
		}
	}

	/**
	 * Asserts that the current user is refused to call the function with the given name for the
	 * given object, since it may not change the object.
	 *
	 * @param functionName
	 *        The name of the function.
	 * @param object
	 *        The object passed as the single argument.
	 */
	static void assertChangeRightRequired(String functionName, TLObject object) {
		try {
			call("x -> " + functionName + "($x)", object);
			TestCase.fail("An account that may not change the object must not call '" + functionName + "'.");
		} catch (TopLogicException ex) {
			TestCase.assertEquals(
				I18NConstants.ERROR_CHANGE_RIGHT_REQUIRED__FUNCTION_OBJECT.fill(functionName, object),
				ex.getErrorKey());
		}
	}

}
