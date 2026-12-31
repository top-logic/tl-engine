/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;
import test.com.top_logic.model.search.expr.trace.OtherValueMethod;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.configured.ConfiguredTLScriptFunctions;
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
import com.top_logic.util.Resources;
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

	/** Role granted {@link #TEST_OPERATION} on the security root. */
	private static final String OPERATOR_ROLE = "TestTLScriptSecurity.FunctionOperator";

	/**
	 * Operation of the security root that no other operation implies; the test configuration
	 * assigns it to {@link #REASSIGNED}, {@link #RESTRICTED} and {@link #CHECKED_REASSIGNED}.
	 */
	private static final String TEST_OPERATION = "TestFunctionOperation";

	/**
	 * Operation of the security root implied by {@link FunctionOperations#ADMINISTRATION}; the test
	 * configuration assigns it to {@link #REASSIGNED_IMPLIED}.
	 */
	private static final String IMPLIED_OPERATION = "TestImpliedFunctionOperation";

	/** Declares {@link FunctionOperations#ADMINISTRATION}, assigned {@link #TEST_OPERATION}. */
	private static final String REASSIGNED = RequiresOperationFunctions.PREFIX + "Reassigned";

	/** Declares {@link FunctionOperations#ADMINISTRATION}, assigned {@link #IMPLIED_OPERATION}. */
	private static final String REASSIGNED_IMPLIED = RequiresOperationFunctions.PREFIX + "ReassignedImplied";

	/** Declares no operation, assigned {@link #TEST_OPERATION}. */
	private static final String RESTRICTED = RequiresOperationFunctions.PREFIX + "Restricted";

	/**
	 * Declares {@link FunctionOperations#EXTERNAL_COMMUNICATION} at its expression class, assigned
	 * {@link #TEST_OPERATION}.
	 */
	private static final String CHECKED_REASSIGNED = OperationCheckedMethod.REASSIGNED_NAME;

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

	private Person _operator;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			_user = TestPerson.createPerson("operationUser");
			_administrator = TestPerson.createPerson("operationAdministrator");
			_communicator = TestPerson.createPerson("operationCommunicator");
			_operator = TestPerson.createPerson("operationOperator");
			tx.commit();
		}
		// The roles of an account are computed for a committed account only.
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			BoundedRole.assignRole(securityRoot(), _administrator, BoundedRole.getRoleByName(ADMINISTRATOR_ROLE));
			BoundedRole.assignRole(securityRoot(), _communicator, BoundedRole.getRoleByName(COMMUNICATOR_ROLE));
			BoundedRole.assignRole(securityRoot(), _operator, BoundedRole.getRoleByName(OPERATOR_ROLE));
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
			BoundedRole.removeRoleForPerson(securityRoot(), _operator, BoundedRole.getRoleByName(OPERATOR_ROLE));
			_user.tDelete();
			_administrator.tDelete();
			_communicator.tDelete();
			_operator.tDelete();
			tx.commit();
		}
		_user = null;
		_administrator = null;
		_communicator = null;
		_operator = null;
		LateMethodResolver.INSTANCE.setAvailable(false);
		LateMethodResolver.INSTANCE.setDefiningService(null);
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
	/**
	 * The documentation of a function names the operation the function requires: the declared one,
	 * or the one the configuration assigns to the function.
	 */
	public void testDocumentationNamesRequiredOperation() {
		assertDocumentedOperation(ADMINISTRATION, FunctionOperations.ADMINISTRATION);
		assertDocumentedOperation(CLASS_COMMUNICATION, FunctionOperations.EXTERNAL_COMMUNICATION);
		assertDocumentedOperation(CHECKED_COMMUNICATION, FunctionOperations.EXTERNAL_COMMUNICATION);
		assertDocumentedOperation(REASSIGNED, TEST_OPERATION);

		String open = documentation(OPEN);
		assertFalse(open, open.contains(requirement(FunctionOperations.ADMINISTRATION)));
		assertFalse(open, open.contains(requirement(FunctionOperations.EXTERNAL_COMMUNICATION)));
	}

	private static void assertDocumentedOperation(String function, String operation) {
		String documentation = documentation(function);
		assertTrue(function + ": " + documentation, documentation.contains(requirement(operation)));
	}

	private static String documentation(String function) {
		return SearchBuilder.getInstance().getDocumentation(DummyDisplayContext.newInstance(), function).orElse("");
	}

	/**
	 * The sentence naming the given operation in the documentation of a function, as it is written
	 * to HTML.
	 */
	private static String requirement(String operation) {
		Resources resources = DummyDisplayContext.newInstance().getResources();
		String label = resources.getString(
			com.top_logic.tool.boundsec.simple.I18NConstants.COMMAND_GROUP_NAMES.key(operation));
		return TagUtil.encodeXML(resources.getString(
			com.top_logic.model.search.expr.config.I18NConstants.REQUIRES_OPERATION__OPERATION.fill(label)));
	}

	public void testBuilderDeclaresCheckedOperation() throws Exception {
		MethodBuilder<?> builder = SearchBuilder.getInstance().getBuilder(CHECKED_COMMUNICATION);
		assertEquals(FunctionOperations.EXTERNAL_COMMUNICATION, builder.getDeclaredOperation());
		GenericMethodWithSecurity call = (GenericMethodWithSecurity) builder.build(null,
			new SearchExpression[] { SearchExpressionFactory.literal("a") });
		assertEquals(builder.getDeclaredOperation(), call.getDeclaredOperation());
		assertEquals(builder.getDeclaredOperation(), call.getRequiredOperation());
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

	/**
	 * A function assigned an operation of its own is refused for a holder of the operation it
	 * declares, if that operation does not imply the assigned one.
	 */
	public void testReassignedRefusedWithDeclaredOperation() throws Exception {
		becomeUser(_administrator);
		assertRefused(REASSIGNED, TEST_OPERATION);
		assertRefused(RESTRICTED, TEST_OPERATION);

		becomeUser(_communicator);
		assertRefused(CHECKED_REASSIGNED, TEST_OPERATION);

		becomeUser(_user);
		assertRefused(REASSIGNED, TEST_OPERATION);
		assertRefused(REASSIGNED_IMPLIED, IMPLIED_OPERATION);
		assertRefused(RESTRICTED, TEST_OPERATION);
		assertRefused(CHECKED_REASSIGNED, TEST_OPERATION);
	}

	public void testReassignedAllowedWithAssignedOperation() throws Exception {
		becomeUser(_operator);
		assertEquals("a", eval(call(REASSIGNED)));
		assertEquals("a", eval(call(RESTRICTED)));
		assertEquals("a", eval(call(CHECKED_REASSIGNED)));

		// The assigned operation opens nothing but the functions it is assigned to.
		assertRefused(ADMINISTRATION, FunctionOperations.ADMINISTRATION);
		assertRefused(REASSIGNED_IMPLIED, IMPLIED_OPERATION);
		assertRefused(CHECKED_COMMUNICATION, FunctionOperations.EXTERNAL_COMMUNICATION);
	}

	/**
	 * A holder of the declared operation keeps the function, if the assigned operation is declared
	 * to be implied by the declared one.
	 */
	public void testReassignedImpliedAllowedWithDeclaredOperation() throws Exception {
		becomeUser(_administrator);
		assertEquals("a", eval(call(REASSIGNED_IMPLIED)));
	}

	public void testReassignedUnsecuredCallIsNotChecked() throws Exception {
		becomeUser(_user);
		assertEquals("a", evalUnsecured(call(REASSIGNED)));
		assertEquals("a", evalUnsecured(call(REASSIGNED_IMPLIED)));
		assertEquals("a", evalUnsecured(call(RESTRICTED)));
		assertEquals("a", evalUnsecured(call(CHECKED_REASSIGNED)));
	}

	public void testReassignedAllowedForAdministrator() throws Exception {
		becomeUser(PersonManager.getManager().getRoot());
		assertEquals("a", eval(call(REASSIGNED)));
		assertEquals("a", eval(call(REASSIGNED_IMPLIED)));
		assertEquals("a", eval(call(RESTRICTED)));
		assertEquals("a", eval(call(CHECKED_REASSIGNED)));
	}

	/**
	 * The registry of the functions lists a function with the operation assigned to it.
	 */
	public void testAssignedOperationsEnumerated() {
		SearchBuilder<?> functions = SearchBuilder.getInstance();
		Map<String, BoundCommandGroup> operations = functions.getRequiredOperations();

		assertOperation(operations, TEST_OPERATION, REASSIGNED);
		assertOperation(operations, IMPLIED_OPERATION, REASSIGNED_IMPLIED);
		assertOperation(operations, TEST_OPERATION, RESTRICTED);
		assertOperation(operations, TEST_OPERATION, CHECKED_REASSIGNED);
		assertOperation(operations, FunctionOperations.EXTERNAL_COMMUNICATION, CHECKED_COMMUNICATION);

		assertEquals(TEST_OPERATION, functions.getRequiredOperation(REASSIGNED));
		assertEquals(FunctionOperations.ADMINISTRATION, functions.getBuilder(REASSIGNED).getDeclaredOperation());
		assertNull(functions.getBuilder(RESTRICTED).getDeclaredOperation());
		assertNull(functions.getRequiredOperation(OPEN));
		assertNull(functions.getRequiredOperation("noSuchFunction"));
	}

	/**
	 * A function that is assigned an operation depends on the current user like one declaring it.
	 */
	public void testAssignedOperationPreventsCompileTimeEvaluation() throws Exception {
		TLScriptMethod call = build(RESTRICTED);
		assertEquals(TEST_OPERATION, call.getRequiredOperation());
		assertNull(call.getDeclaredOperation());
		assertFalse(call.canEvaluateAtCompileTime(new Object[] { "a" }));
		assertFalse(((TLScriptMethod) call.copy(call.getArguments())).canEvaluateAtCompileTime(new Object[] { "a" }));
	}

	public void testAssignmentToUnknownFunctionIsConfigurationError() {
		String errors = assignmentErrors("testNoSuchFunction", TEST_OPERATION);
		assertNotNull("An operation must not be assigned to a function that does not exist.", errors);
		assertTrue(errors, errors.contains("testNoSuchFunction"));
	}

	public void testAssignmentOfUnknownOperationIsConfigurationError() {
		String errors = assignmentErrors(ADMINISTRATION, UnknownOperationFunctions.UNKNOWN_OPERATION);
		assertNotNull("An unknown operation must not be assigned.", errors);
		assertMentionsUnknownOperation(errors);
	}

	public void testAssignmentOfNoOperationIsConfigurationError() {
		String errors = assignmentErrors(ADMINISTRATION, "");
		assertNotNull("The requirement of a function must not be removed.", errors);
		assertTrue(errors, errors.contains(ADMINISTRATION));
	}

	/**
	 * A function that builds an expression without a check of the access rights of the current user cannot
	 * require an operation.
	 */
	public void testAssignmentToUncheckedFunctionIsConfigurationError() {
		String errors = assignmentErrors("isEqual", TEST_OPERATION);
		assertNotNull("A function without access check must not be assigned an operation.", errors);
		assertTrue(errors, errors.contains("isEqual"));
	}

	/**
	 * Two names of one implementation that is not identified by its name cannot require different
	 * operations: a transformed call may be rebuilt under the other name.
	 */
	public void testAssignmentToOneOfSeveralNamesIsConfigurationError() throws Exception {
		String first = "testShared1";
		SearchBuilder.Config<?> config = configWithAssignment(first, TEST_OPERATION);
		for (String name : List.of(first, "testShared2")) {
			OtherValueMethod.Builder.Config<?> method = (OtherValueMethod.Builder.Config<?>) TypedConfiguration
				.createConfigItemForImplementationClass(OtherValueMethod.Builder.class);
			method.setName(name);
			config.getMethods().add(method);
		}
		String errors = assignmentErrors(config);
		assertNotNull("Functions sharing their implementation must not require different operations.", errors);
		assertTrue(errors, errors.contains("share their implementation"));
	}

	public void testValidAssignmentIsAccepted() {
		assertNull(assignmentErrors(ADMINISTRATION, TEST_OPERATION));
		assertNull(assignmentErrors(OPEN, TEST_OPERATION));
	}

	/**
	 * An operation assigned to a function of a resolver that defines its functions later is checked
	 * when that resolver has defined them.
	 */
	public void testAssignmentToLateFunction() throws Exception {
		SearchBuilder.Config<?> config = configWithAssignment(LateMethodResolver.FUNCTION, TEST_OPERATION);
		config.getMethodResolvers().add(TypedConfiguration.createConfigItemForImplementationClass(
			LateMethodResolver.class));

		BufferingProtocol log = new BufferingProtocol();
		SearchBuilder<?> functions = new DefaultInstantiationContext(log).getInstance(config);
		assertFalse(String.valueOf(log.getErrors()), log.hasErrors());
		assertNull(functions.getRequiredOperation(LateMethodResolver.FUNCTION));

		LateMethodResolver.INSTANCE.setAvailable(true);
		functions.checkRequiredOperations();
		assertEquals(TEST_OPERATION, functions.getRequiredOperation(LateMethodResolver.FUNCTION));
		assertOperation(functions.getRequiredOperations(), TEST_OPERATION, LateMethodResolver.FUNCTION);
	}

	/**
	 * An operation assigned to a function that no resolver defines is reported when the last
	 * resolver has defined its functions.
	 */
	public void testAssignmentToUnknownLateFunction() throws Exception {
		SearchBuilder.Config<?> config = configWithAssignment("testNoSuchLateFunction", TEST_OPERATION);
		config.getMethodResolvers().add(TypedConfiguration.createConfigItemForImplementationClass(
			LateMethodResolver.class));

		BufferingProtocol log = new BufferingProtocol();
		SearchBuilder<?> functions = new DefaultInstantiationContext(log).getInstance(config);
		assertFalse(String.valueOf(log.getErrors()), log.hasErrors());

		LateMethodResolver.INSTANCE.setAvailable(true);
		try {
			functions.checkRequiredOperations();
			fail("An operation must not be assigned to a function that does not exist.");
		} catch (ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("testNoSuchLateFunction"));
		}
	}

	/**
	 * An operation assigned to a function that could only be defined by a resolver whose service
	 * the application does not start is reported when the functions are registered.
	 */
	public void testAssignmentWithResolverThatNeverStarts() throws Exception {
		LateMethodResolver.INSTANCE.setDefiningService(LateMethodResolver.NeverStarted.INSTANCE);

		ModuleUtil moduleUtil = ModuleUtil.INSTANCE;
		Set<BasicRuntimeModule<?>> formerServices = moduleUtil.getApplicationServices();
		moduleUtil.setApplicationServices(new ArrayList<>(moduleUtil.getActiveModules()));
		try {
			assertNeverDefined("testNoSuchLateFunction");
			// The function of the resolver itself is never defined, too.
			assertNeverDefined(LateMethodResolver.FUNCTION);
		} finally {
			moduleUtil.setApplicationServices(formerServices);
		}
	}

	private static void assertNeverDefined(String function) throws Exception {
		SearchBuilder.Config<?> config = configWithAssignment(function, TEST_OPERATION);
		config.getMethodResolvers().add(TypedConfiguration.createConfigItemForImplementationClass(
			LateMethodResolver.class));

		BufferingProtocol log = new BufferingProtocol();
		String errors;
		try {
			new DefaultInstantiationContext(log).getInstance(config);
			errors = String.valueOf(log.getErrors());
		} catch (RuntimeException ex) {
			errors = String.valueOf(ex.getMessage()) + " " + ex.getCause() + " " + log.getErrors();
		}
		assertTrue("An operation must not be assigned to a function that is never defined: " + function,
			log.hasErrors());
		assertTrue(errors, errors.contains(function));
	}

	/**
	 * The configuration of the running functions with an additional assignment.
	 */
	private static SearchBuilder.Config<?> configWithAssignment(String function, String operation) {
		SearchBuilder.Config<?> config = TypedConfiguration.copy(SearchBuilder.getInstance().getConfig());
		SearchBuilder.RequiredOperation assignment =
			TypedConfiguration.newConfigItem(SearchBuilder.RequiredOperation.class);
		assignment.setName(function);
		assignment.setOperation(operation);
		config.getRequiredOperations().add(assignment);
		return config;
	}

	/**
	 * The errors of registering the functions with the given additional assignment, or
	 * <code>null</code>, if there is none.
	 */
	private static String assignmentErrors(String function, String operation) {
		return assignmentErrors(configWithAssignment(function, operation));
	}

	/**
	 * The errors of registering the functions with the given configuration, or <code>null</code>, if there
	 * is none.
	 */
	private static String assignmentErrors(SearchBuilder.Config<?> config) {
		BufferingProtocol log = new BufferingProtocol();
		try {
			new DefaultInstantiationContext(log).getInstance(config);
		} catch (RuntimeException ex) {
			return String.valueOf(ex.getMessage()) + " " + ex.getCause() + " " + log.getErrors();
		}
		return log.hasErrors() ? String.valueOf(log.getErrors()) : null;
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
		return (TLScriptMethod) builder.build(null, new SearchExpression[] { SearchExpressionFactory.literal("a") });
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
			MimeTypesModule.Module.INSTANCE,
			// Every resolver of the functions must have defined its functions for an assignment
			// to an unknown function to be reported.
			ConfiguredTLScriptFunctions.Module.INSTANCE);
	}

}
