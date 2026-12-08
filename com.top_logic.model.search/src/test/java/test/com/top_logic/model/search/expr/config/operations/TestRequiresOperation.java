/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Map.Entry;

import junit.framework.Test;

import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.GenericMethodWithSecurity;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.I18NConstants;
import com.top_logic.model.search.expr.config.operations.MethodBuilder;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.config.operations.TLScriptMethod;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.error.TopLogicException;

/**
 * Test for TL-Script functions requiring an operation on the security root.
 *
 * @see RequiresOperation
 * @see FunctionOperations
 * @see RequiresOperationFunctions
 * @see RequiresOperationClassFunctions
 * @see OperationCheckedMethod
 */
@SuppressWarnings("javadoc")
public class TestRequiresOperation extends AbstractSearchExpressionTest {

	/** Role granted {@link FunctionOperations#ADMINISTRATION} on the security root. */
	private static final String ADMINISTRATOR_ROLE = "TestTLScriptSecurity.FunctionAdministrator";

	/** Role granted {@link FunctionOperations#EXTERNAL_COMMUNICATION} on the security root. */
	private static final String COMMUNICATOR_ROLE = "TestTLScriptSecurity.FunctionCommunicator";

	private static final String ADMINISTRATION = RequiresOperationFunctions.PREFIX + "Administration";

	private static final String COMMUNICATION = RequiresOperationFunctions.PREFIX + "Communication";

	private static final String OPEN = RequiresOperationFunctions.PREFIX + "Open";

	private static final String CLASS_COMMUNICATION = RequiresOperationClassFunctions.PREFIX + "Echo";

	private static final String CLASS_ADMINISTRATION = RequiresOperationClassFunctions.PREFIX + "Override";

	private static final String CHECKED_COMMUNICATION = OperationCheckedMethod.NAME;

	/** A configuration variable defined in the test configuration <code>modelSearchConf.test.xml</code>. */
	private static final String DEFINED_VARIABLE =
		"TEST.COM.TOP_LOGIC.MODEL.SEARCH.EXPR.CONFIG.OPERATIONS.TESTCONFIGFUNCTIONS__PLAIN";

	/**
	 * Calls of functions of the application that require {@link FunctionOperations#ADMINISTRATION},
	 * by the name of the function.
	 */
	private static final Map<String, String> ADMINISTRATION_CALLS = administrationCalls();

	private static Map<String, String> administrationCalls() {
		Map<String, String> result = new LinkedHashMap<>();
		result.put("appConfig", "appConfig(config: '" + ApplicationPages.Config.class.getName() + "')");
		result.put("resolveAlias", "resolveAlias('NoAlias')");
		result.put("configVariable", "configVariable('" + DEFINED_VARIABLE + "')");
		result.put("changeLog", "changeLog(null, 1)");
		result.put("webResource", "webResource('/webResource/sample.svg')");
		return result;
	}

	private Person _user;

	private Person _administrator;

	private Person _communicator;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			_user = TestPerson.createPerson("operationUser");
			_administrator = TestPerson.createPerson("operationAdministrator");
			_communicator = TestPerson.createPerson("operationCommunicator");
			tx.commit();
		}
		// The roles of an account are computed for a committed account only.
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			BoundedRole.assignRole(securityRoot(), _administrator, BoundedRole.getRoleByName(ADMINISTRATOR_ROLE));
			BoundedRole.assignRole(securityRoot(), _communicator, BoundedRole.getRoleByName(COMMUNICATOR_ROLE));
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			BoundedRole.removeRoleForPerson(securityRoot(), _administrator,
				BoundedRole.getRoleByName(ADMINISTRATOR_ROLE));
			BoundedRole.removeRoleForPerson(securityRoot(), _communicator,
				BoundedRole.getRoleByName(COMMUNICATOR_ROLE));
			_user.tDelete();
			_administrator.tDelete();
			_communicator.tDelete();
			tx.commit();
		}
		_user = null;
		_administrator = null;
		_communicator = null;
		super.tearDown();
	}

	private static TLObject securityRoot() {
		return (TLObject) BoundHelper.getInstance().getDefaultObject();
	}

	@Override
	protected boolean checksSecurity() {
		return true;
	}

	public void testRefusedWithoutOperation() throws Exception {
		becomeUser(_user);
		assertRefused(ADMINISTRATION, FunctionOperations.ADMINISTRATION);
		assertRefused(COMMUNICATION, FunctionOperations.EXTERNAL_COMMUNICATION);
		assertRefused(CLASS_COMMUNICATION, FunctionOperations.EXTERNAL_COMMUNICATION);
		assertRefused(CLASS_ADMINISTRATION, FunctionOperations.ADMINISTRATION);
		assertRefused(CHECKED_COMMUNICATION, FunctionOperations.EXTERNAL_COMMUNICATION);
	}

	public void testRefusedInFunctionBody() throws Exception {
		becomeUser(_user);
		try {
			eval("x -> " + ADMINISTRATION + "($x)", "a");
			fail("The operation must be checked when the function is called.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_OPERATION_REQUIRED__FUNCTION_OPERATION, ex.getErrorKey().plain());
		}
	}

	public void testAllowedWithOperation() throws Exception {
		becomeUser(_administrator);
		assertEquals("a", eval(call(ADMINISTRATION)));
		assertEquals("a", eval(call(CLASS_ADMINISTRATION)));

		becomeUser(_communicator);
		assertEquals("a", eval(call(COMMUNICATION)));
		assertEquals("a", eval(call(CLASS_COMMUNICATION)));
		assertEquals("a", eval(call(CHECKED_COMMUNICATION)));
	}

	public void testOperationsAreIndependent() throws Exception {
		becomeUser(_administrator);
		assertRefused(COMMUNICATION, FunctionOperations.EXTERNAL_COMMUNICATION);
		assertRefused(CLASS_COMMUNICATION, FunctionOperations.EXTERNAL_COMMUNICATION);
		assertRefused(CHECKED_COMMUNICATION, FunctionOperations.EXTERNAL_COMMUNICATION);

		becomeUser(_communicator);
		assertRefused(ADMINISTRATION, FunctionOperations.ADMINISTRATION);
		assertRefused(CLASS_ADMINISTRATION, FunctionOperations.ADMINISTRATION);
	}

	public void testUnsecuredCallIsNotChecked() throws Exception {
		becomeUser(_user);
		assertEquals("a", evalUnsecured(call(ADMINISTRATION)));
		assertEquals("a", evalUnsecured(call(COMMUNICATION)));
		assertEquals("a", evalUnsecured(call(CLASS_COMMUNICATION)));
		assertEquals("a", evalUnsecured(call(CLASS_ADMINISTRATION)));
		assertEquals("a", evalUnsecured(call(CHECKED_COMMUNICATION)));
	}

	public void testAllowedForAdministrator() throws Exception {
		becomeUser(PersonManager.getManager().getRoot());
		assertEquals("a", eval(call(ADMINISTRATION)));
		assertEquals("a", eval(call(COMMUNICATION)));
		assertEquals("a", eval(call(CLASS_COMMUNICATION)));
		assertEquals("a", eval(call(CLASS_ADMINISTRATION)));
		assertEquals("a", eval(call(CHECKED_COMMUNICATION)));
	}

	public void testApplicationFunctionsRefusedWithoutOperation() throws Exception {
		becomeUser(_user);
		for (Entry<String, String> call : ADMINISTRATION_CALLS.entrySet()) {
			assertCallRefused(call.getKey(), call.getValue(), FunctionOperations.ADMINISTRATION);
		}

		becomeUser(_communicator);
		for (Entry<String, String> call : ADMINISTRATION_CALLS.entrySet()) {
			assertCallRefused(call.getKey(), call.getValue(), FunctionOperations.ADMINISTRATION);
		}
	}

	public void testApplicationFunctionsAllowedWithOperation() throws Exception {
		becomeUser(_administrator);
		for (String call : ADMINISTRATION_CALLS.values()) {
			// The change log delivers new transient objects with every evaluation.
			assertNotNull(call, execute(search(call)));
		}
	}

	public void testApplicationFunctionsUnsecuredNotChecked() throws Exception {
		becomeUser(_user);
		for (String call : ADMINISTRATION_CALLS.values()) {
			assertNotNull(call, evalUnsecured(call));
		}
	}

	public void testFunctionWithoutOperationIsOpen() throws Exception {
		becomeUser(_user);
		assertEquals("a", eval(call(OPEN)));
	}

	public void testNoCompileTimeEvaluation() throws Exception {
		TLScriptMethod call = build(ADMINISTRATION);
		assertFalse("A function requiring an operation must be checked when the script runs.",
			call.canEvaluateAtCompileTime(new Object[] { "a" }));
		assertFalse("A copy must keep the check.",
			((TLScriptMethod) call.copy(call.getArguments())).canEvaluateAtCompileTime(new Object[] { "a" }));
		assertTrue(build(OPEN).canEvaluateAtCompileTime(new Object[] { "a" }));
	}

	public void testUnknownOperationIsConfigurationError() throws Exception {
		TLScriptMethod.Builder.Config config = (TLScriptMethod.Builder.Config) TypedConfiguration
			.createConfigItemForImplementationClass(TLScriptMethod.Builder.class);
		config.setName("testUnknownOperation");
		config.setMethod(
			TLScriptMethod.Builder.signature(UnknownOperationFunctions.class.getMethod("echo", String.class)));

		BufferingProtocol log = new BufferingProtocol();
		TLScriptMethod.Builder builder;
		try {
			builder = new DefaultInstantiationContext(log).getInstance(config);
		} catch (RuntimeException ex) {
			assertMentionsUnknownOperation(String.valueOf(ex.getMessage()) + " " + ex.getCause());
			return;
		}
		assertTrue("A function requiring an unknown operation must not be built: " + builder, log.hasErrors());
		assertMentionsUnknownOperation(log.getError());
	}

	/**
	 * The registry of the functions lists every function requiring an operation, however the
	 * function is implemented.
	 */
	public void testRequiredOperationsEnumerated() {
		Map<String, BoundCommandGroup> operations = SearchBuilder.getInstance().getRequiredOperations();

		assertOperation(operations, FunctionOperations.ADMINISTRATION, ADMINISTRATION);
		assertOperation(operations, FunctionOperations.EXTERNAL_COMMUNICATION, COMMUNICATION);
		assertOperation(operations, FunctionOperations.EXTERNAL_COMMUNICATION, CLASS_COMMUNICATION);
		assertOperation(operations, FunctionOperations.ADMINISTRATION, CLASS_ADMINISTRATION);
		assertOperation(operations, FunctionOperations.EXTERNAL_COMMUNICATION, CHECKED_COMMUNICATION);
		for (String function : ADMINISTRATION_CALLS.keySet()) {
			assertOperation(operations, FunctionOperations.ADMINISTRATION, function);
		}
		assertFalse("A function without operation is not listed.", operations.containsKey(OPEN));
		assertFalse(operations.containsKey("toString"));
	}

	private static void assertOperation(Map<String, BoundCommandGroup> operations, String expected,
			String function) {
		BoundCommandGroup operation = operations.get(function);
		assertNotNull("Function '" + function + "' is not listed.", operation);
		assertEquals(function, expected, operation.getID());
	}

	/**
	 * The builder of a function reports the operation its expression checks.
	 */
	public void testBuilderDeclaresCheckedOperation() throws Exception {
		MethodBuilder<?> builder = SearchBuilder.getInstance().getBuilder(CHECKED_COMMUNICATION);
		assertEquals(FunctionOperations.EXTERNAL_COMMUNICATION, builder.getRequiredOperation());
		GenericMethodWithSecurity call = (GenericMethodWithSecurity) builder.build(null,
			new SearchExpression[] { SearchExpressionFactory.literal("a") });
		assertEquals(builder.getRequiredOperation(), call.getRequiredOperation());
		assertFalse("A function requiring an operation must be checked when the script runs.",
			call.canEvaluateAtCompileTime(new Object[] { "a" }));
	}

	/**
	 * A function whose expression class requires an unknown operation cannot be registered.
	 */
	public void testUnknownOperationOfExpressionIsConfigurationError() throws Exception {
		@SuppressWarnings("unchecked")
		MethodBuilder.Config<?> method = (MethodBuilder.Config<?>) TypedConfiguration
			.createConfigItemForImplementationClass(UnknownOperationMethod.Builder.class);
		method.setName("testUnknownOperationMethod");
		SearchBuilder.Config<?> config = TypedConfiguration.newConfigItem(SearchBuilder.Config.class);
		config.getMethods().add(method);

		BufferingProtocol log = new BufferingProtocol();
		try {
			new DefaultInstantiationContext(log).getInstance(config);
		} catch (RuntimeException ex) {
			assertMentionsUnknownOperation(String.valueOf(ex.getMessage()) + " " + ex.getCause());
			return;
		}
		assertTrue("A function requiring an unknown operation must not be registered.", log.hasErrors());
		assertMentionsUnknownOperation(log.getError());
	}

	public void testUnknownOperationInCheck() throws Exception {
		becomeUser(_user);
		try {
			FunctionOperations.check(true, "f", UnknownOperationFunctions.UNKNOWN_OPERATION);
			fail("An unknown operation must not pass the check.");
		} catch (IllegalArgumentException ex) {
			assertMentionsUnknownOperation(ex.getMessage());
		}
	}

	private static void assertMentionsUnknownOperation(String message) {
		assertTrue(message, message.contains(UnknownOperationFunctions.UNKNOWN_OPERATION));
	}

	private static TLScriptMethod build(String function) throws Exception {
		TLScriptMethod.Builder builder = (TLScriptMethod.Builder) SearchBuilder.getInstance().getBuilder(function);
		assertNotNull("Function '" + function + "' not registered.", builder);
		return builder.build(null, new SearchExpression[] { SearchExpressionFactory.literal("a") });
	}

	private static String call(String function) {
		return function + "('a')";
	}

	private void assertRefused(String function, String operation) throws Exception {
		assertCallRefused(function, call(function), operation);
	}

	private void assertCallRefused(String function, String call, String operation) throws Exception {
		try {
			eval(call);
			fail("A user without the operation '" + operation + "' must not call '" + function + "'.");
		} catch (TopLogicException ex) {
			ResKey expected = I18NConstants.ERROR_OPERATION_REQUIRED__FUNCTION_OPERATION.fill(function,
				ResKey.fallback(
					com.top_logic.tool.boundsec.simple.I18NConstants.COMMAND_GROUP_NAMES.key(operation),
					ResKey.text(operation)));
			assertEquals(expected, ex.getErrorKey());
		}
	}

	private Object evalUnsecured(String script) throws Exception {
		QueryExecutor executor = QueryExecutor.compile(kb(), model(), search(script));
		executor.disableSecurity();
		return executor.execute();
	}

	public static Test suite() {
		return suite(TestRequiresOperation.class,
			AccessManager.Module.INSTANCE,
			TLSecurityDeviceManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			BoundHelper.Module.INSTANCE,
			MimeTypesModule.Module.INSTANCE);
	}

}
