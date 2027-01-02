/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.top_logic.element.model.copy.I18NConstants.ERROR_CREATE_PERMISSION_DENIED__TYPE;
import static com.top_logic.element.model.copy.I18NConstants.ERROR_PERSIST_PERMISSION_DENIED__TYPE;

import junit.framework.Test;

import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.CurrencySystem;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.config.script.ScriptIntermediateResult;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.UpdateListener;
import com.top_logic.knowledge.wrap.currency.Currency;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.interpreter.UpdateSecurity;
import com.top_logic.model.search.expr.parser.ParseException;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.BoundRole;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.error.ErrorReporting;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests for the security of TL-Script evaluation.
 *
 * <p>
 * The model {@code TestTLScriptSecurity} defines two attribute-driven roles on {@code Project},
 * both resolved by a role rule that navigates to {@code Employee#account} (a
 * {@code tl.accounts:Person}):
 * </p>
 * <ul>
 * <li>{@code ProjectResponsible} (via {@code Project#responsible}) grants read, write and delete.</li>
 * <li>{@code ProjectReader} (via {@code Project#members}) grants read only.</li>
 * </ul>
 * <p>
 * {@code Employee} has no grant and is therefore not readable for non-administrative users
 * (deny-by-default). {@code UnsecuredData} has no grant either, but is declared without security, so
 * its objects &ndash; and those of its specialization {@code UnsecuredDataSub} &ndash; are
 * accessible for everybody.
 * </p>
 *
 * <p>
 * The configuration is stacked: {@code TestTLScriptSecurity-test.config.xml} plays the role of the
 * framework layer, {@code TestTLScriptSecurity-overlay.config.xml} the role of an application that
 * appends its own rules. The application layer adds the roles {@code ProjectAuditor} and
 * {@code ProjectViewer} with their own read grants, restricts the {@code Project} specialization
 * {@code SpecialProject} through revocations, and drops the read denial of
 * {@code Project#secret}. Both layers assign their roles through role rules navigating to a
 * {@code tl.accounts:Person}.
 * </p>
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@SuppressWarnings("javadoc")
public class TestTLScriptSecurity extends AbstractSearchExpressionTest {

	/**
	 * Filter selecting all projects whose responsible employee earns more than 1000.
	 *
	 * <p>
	 * The access to the salary happens on the <em>navigated</em> employee, which the restricted
	 * user must not read.
	 * </p>
	 */
	private static final String PROJECTS_WITH_WELL_PAID_RESPONSIBLE =
		"all(`TestTLScriptSecurity:Project`)"
			+ ".filter(p -> $p.get(`TestTLScriptSecurity:Project#responsible`)"
			+ ".get(`TestTLScriptSecurity:Employee#salary`) > 1000)";

	private static final String ALL_EMPLOYEES = "all(`TestTLScriptSecurity:Employee`)";

	/** Table of the links between two currencies, a table without implementation class. */
	private static final String EXCHANGE_LINK = "hasExchange";

	/** Mandatory attribute of an {@link #EXCHANGE_LINK}. */
	private static final String EXCHANGE_RATE = "exchangeRate";

	/** Mandatory attribute of an {@link #EXCHANGE_LINK}. */
	private static final String EXCHANGE_DATE = "date";

	/** Name of the test model module all test types belong to. */
	private static final String MODULE = "TestTLScriptSecurity";

	/** Name of the type the framework configuration layer declares its rules for. */
	private static final String PROJECT = "Project";

	/** Name of the {@link #PROJECT} specialization the application layer restricts. */
	private static final String SPECIAL_PROJECT = "SpecialProject";

	/** Name of the attribute both layers declare access rules for. */
	private static final String SECRET = "secret";

	/** Role of the framework layer granting read, write and delete on a project. */
	private static final String ROLE_RESPONSIBLE = MODULE + ".ProjectResponsible";

	/** Role of the framework layer granting read on a project. */
	private static final String ROLE_READER = MODULE + ".ProjectReader";

	/** Role of the application layer, granted read on a project and its specializations. */
	private static final String ROLE_AUDITOR = MODULE + ".ProjectAuditor";

	/** Role of the application layer, granted read on the exact type {@link #PROJECT} only. */
	private static final String ROLE_VIEWER = MODULE + ".ProjectViewer";

	/** Navigates to the responsible employee of the given project. */
	private static final String RESPONSIBLE_OF = "p -> $p.get(`TestTLScriptSecurity:Project#responsible`)";

	/** Reads the salary of the responsible employee of the given project. */
	private static final String SALARY_OF_RESPONSIBLE =
		RESPONSIBLE_OF + ".get(`TestTLScriptSecurity:Employee#salary`)";

	private KnowledgeBase _kb;

	private final Map<ObjectKey, KnowledgeItem> _toDelete = new HashMap<>();

	private final UpdateListener _creationListener = new UpdateListener() {
		@Override
		public void notifyUpdate(KnowledgeBase sender, UpdateEvent event) {
			_toDelete.putAll(event.getCreatedObjects());
			_toDelete.keySet().removeAll(event.getDeletedObjectKeys());
		}
	};

	private Person _root;

	/**
	 * Non-administrative write actor: the account of the responsible employees, so it holds
	 * {@code ProjectResponsible} (read + write + delete) on both projects, but may not read
	 * employees.
	 */
	private Person _user;

	/**
	 * Non-administrative read-only user: the account of a member of {@code p1}, so it holds
	 * {@code ProjectReader} (read only) on {@code p1}.
	 */
	private Person _reader;

	/** Non-administrative user that holds no role on any project. */
	private Person _other;

	private TLObject _e1;

	private TLObject _e2;

	private TLObject _m1;

	/**
	 * Non-administrative user holding {@code ProjectResponsible} through the role rule of the
	 * application layer, on both {@link #_p1} and {@link #_sp1}.
	 */
	private Person _specResponsible;

	/** Non-administrative user holding {@code ProjectAuditor} on {@link #_p1} and {@link #_sp1}. */
	private Person _auditor;

	/** Non-administrative user holding {@code ProjectViewer} on {@link #_p1} and {@link #_sp1}. */
	private Person _viewer;

	private TLObject _p1;

	private TLObject _p2;

	/** A {@code SpecialProject}, the specialization of {@code Project} the application layer restricts. */
	private TLObject _sp1;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_kb = PersistencyLayer.getKnowledgeBase();
		_kb.addUpdateListener(_creationListener);

		_root = PersonManager.getManager().getRoot();

		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			_user = TestPerson.createPerson("tlScriptSecUser");
			_reader = TestPerson.createPerson("tlScriptSecReader");
			_other = TestPerson.createPerson("tlScriptSecOther");
			_specResponsible = TestPerson.createPerson("tlScriptSecSpecResp");
			_auditor = TestPerson.createPerson("tlScriptSecAuditor");
			_viewer = TestPerson.createPerson("tlScriptSecViewer");

			// Employee#name is derived from the account's name (see the model), so it is not set here.
			// _e1/_e2 are the responsible employees; their account _user therefore holds
			// ProjectResponsible (read + write + delete) on p1/p2.
			_e1 = newObject("Employee");
			_e1.tUpdateByName("salary", Integer.valueOf(2000));
			_e1.tUpdateByName("account", _user);

			_e2 = newObject("Employee");
			_e2.tUpdateByName("salary", Integer.valueOf(500));
			_e2.tUpdateByName("account", _user);

			// _m1 is a member of p1; its account _reader therefore holds ProjectReader (read only) on
			// p1.
			_m1 = newObject("Employee");
			_m1.tUpdateByName("salary", Integer.valueOf(300));
			_m1.tUpdateByName("account", _reader);

			_p1 = newObject("Project");
			_p1.tUpdateByName("name", "p1");
			_p1.tUpdateByName("budget", Integer.valueOf(100));
			_p1.tUpdateByName("responsible", _e1);
			_p1.tUpdateByName("members", Collections.singletonList(_m1));
			// The account references feed the role rules of the application layer.
			_p1.tUpdateByName("responsibleAccount", _specResponsible);
			_p1.tUpdateByName("auditorAccount", _auditor);
			_p1.tUpdateByName("viewerAccount", _viewer);

			_p2 = newObject("Project");
			_p2.tUpdateByName("name", "p2");
			_p2.tUpdateByName("budget", Integer.valueOf(200));
			_p2.tUpdateByName("responsible", _e2);
			_p2.tUpdateByName("members", Collections.emptyList());

			// The role rules of the framework layer are not inherited, so the responsible employee
			// and the members of a special project convey no role; its roles come from the account
			// references of the application layer alone. _reader holds ProjectReader here, but the
			// application layer revokes the read right of that role on SpecialProject.
			_sp1 = newObject(SPECIAL_PROJECT);
			_sp1.tUpdateByName("name", "sp1");
			_sp1.tUpdateByName("budget", Integer.valueOf(100));
			_sp1.tUpdateByName("responsible", _e2);
			_sp1.tUpdateByName("members", Collections.emptyList());
			_sp1.tUpdateByName("responsibleAccount", _specResponsible);
			_sp1.tUpdateByName("readerAccount", _reader);
			_sp1.tUpdateByName("auditorAccount", _auditor);
			_sp1.tUpdateByName("viewerAccount", _viewer);

			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		_kb.removeUpdateListener(_creationListener);
		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			KBUtils.deleteAllKI(_toDelete.values().iterator());
			tx.commit();
		}
		_toDelete.clear();
		_kb = null;
		super.tearDown();
	}

	@Override
	protected boolean checksSecurity() {
		return true;
	}

	private TLObject newObject(String className) {
		TLClass type = (TLClass) TLModelUtil.findType("TestTLScriptSecurity:" + className);
		return DynamicModelService.getFactoryFor("TestTLScriptSecurity").createObject(type);
	}

	private Transaction beginTx() {
		return _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);
	}

	/**
	 * The committed result evaluated for the restricted user must not reveal projects through an
	 * attribute of an employee that the user is not allowed to read.
	 *
	 * <p>
	 * The interpreted and the compiled evaluation (asserted to be equal by {@link #eval}) must both
	 * exclude {@code p1}: the user must not discover the navigated employee, so the navigation yields
	 * {@code null}, the salary is never read and the comparison fails.
	 * </p>
	 */
	public void testNavigationLeakFixedForRestrictedUser() throws Exception {
		becomeUser(_user);
		assertEquals(set(), evalAsSet(PROJECTS_WITH_WELL_PAID_RESPONSIBLE));
	}

	/**
	 * An administrator may read everything, so the same query returns {@code p1}.
	 */
	public void testNavigationVisibleForAdmin() throws Exception {
		becomeUser(_root);
		assertEquals(set(_p1), evalAsSet(PROJECTS_WITH_WELL_PAID_RESPONSIBLE));
	}

	/**
	 * Employees are not readable for a non-administrative user (deny-by-default), so the result
	 * filter of the {@link QueryExecutor} removes them.
	 */
	public void testEmployeesNotReadable() throws Exception {
		QueryExecutor query = QueryExecutor.compile(kb(), model(), search(ALL_EMPLOYEES));

		becomeUser(_root);
		assertEquals(set(_e1, _e2, _m1), asSet(query.execute()));

		becomeUser(_user);
		assertEquals(set(), asSet(query.execute()));
	}

	/**
	 * A user holding the responsible role (derived from the {@code responsible} reference through a
	 * role rule) may read the granted {@code Project} type. {@code _user} is the responsible of both
	 * projects, so both are visible.
	 */
	public void testProjectReadableForResponsible() throws Exception {
		QueryExecutor query = QueryExecutor.compile(kb(), model(), search("all(`TestTLScriptSecurity:Project`)"));

		becomeUser(_user);
		assertEquals(set(_p1, _p2), asSet(query.execute()));
	}

	/**
	 * Within a system context, the security check is bypassed even for a restricted current user.
	 */
	public void testSystemContextBypass() throws Exception {
		becomeUser(_user);
		// Sanity: restricted in person context.
		assertEquals(set(), evalAsSet(PROJECTS_WITH_WELL_PAID_RESPONSIBLE));

		ThreadContext.<Void, ParseException, RuntimeException> inSystemContext(TestTLScriptSecurity.class, () -> {
			assertTrue(ThreadContext.isSecurityBypassed());
			assertEquals(set(_p1), evalAsSet(PROJECTS_WITH_WELL_PAID_RESPONSIBLE));
			return null;
		});

		// The checks apply again after the system context.
		assertEquals(set(), evalAsSet(PROJECTS_WITH_WELL_PAID_RESPONSIBLE));
	}

	/**
	 * Disabling the security of a {@link QueryExecutor} lifts the read restriction.
	 */
	public void testDisableSecurity() throws Exception {
		becomeUser(_user);

		QueryExecutor secured =
			QueryExecutor.compile(kb(), model(), search(PROJECTS_WITH_WELL_PAID_RESPONSIBLE));
		assertEquals(set(), asSet(secured.execute()));

		QueryExecutor unsecured =
			QueryExecutor.compile(kb(), model(), search(PROJECTS_WITH_WELL_PAID_RESPONSIBLE));
		unsecured.disableSecurity();
		assertEquals(set(_p1), asSet(unsecured.execute()));
	}

	/**
	 * The result of an execution is secured by the {@link QueryExecutor}, even if the script
	 * delivers an object it did not filter itself.
	 *
	 * <p>
	 * The navigation is switched to unsecured evaluation with
	 * {@link UpdateSecurity#disableSecurity(SearchExpression)} on the script, so it delivers
	 * the employee unfiltered (an unsecured sub-expression does not depend on which secured sources
	 * filter, now or later), while the {@link QueryExecutor} still secures the result.
	 * </p>
	 */
	public void testResultSecuredByExecutor() throws Exception {
		SearchExpression script = UpdateSecurity.disableSecurity(search(RESPONSIBLE_OF));
		QueryExecutor responsible = QueryExecutor.compile(kb(), model(), script);

		becomeUser(_root);
		assertEquals(_e1, responsible.execute(_p1));

		becomeUser(_user);
		assertEquals("The script itself delivers the employee.", _e1, responsible.executeIntermediate(_p1));
		assertNull("The user must not discover the delivered employee, the executor removes it.",
			responsible.execute(_p1));
	}

	/**
	 * Functions computing a step of a technical processing, see {@link ScriptIntermediateResult}.
	 */
	public interface Steps {

		/** A step whose result the caller processes further. */
		@ScriptIntermediateResult
		Object step(Object input);

		/** A value handed to the user. */
		Object result(Object input);

	}

	/**
	 * A function a script returns.
	 */
	public interface Step {

		/** Computes a value from the given input. */
		Object apply(Object input);

	}

	/**
	 * Functions producing {@link Step}s.
	 */
	public interface StepFactory {

		/** A function computing a step whose result the caller processes further. */
		@ScriptIntermediateResult
		Step step(Object context);

		/** A function computing a value handed to the user. */
		Step result(Object context);

	}

	/**
	 * Configuration with function properties.
	 */
	public interface StepsConfig extends ConfigurationItem {

		/** Configuration name of {@link #getSteps()}. */
		String STEPS = "steps";

		/** Configuration name of {@link #getFactory()}. */
		String FACTORY = "factory";

		/** The configured {@link Steps}. */
		@Name(STEPS)
		PolymorphicConfiguration<? extends Steps> getSteps();

		/** The configured {@link StepFactory}. */
		@Name(FACTORY)
		PolymorphicConfiguration<? extends StepFactory> getFactory();

	}

	/**
	 * The result of a script implementing a method annotated {@link ScriptIntermediateResult} is
	 * not filtered for the objects the user may discover, the result of every other script is.
	 */
	public void testIntermediateResultOfFunctionNotFiltered() throws Exception {
		Steps steps = TypedConfigUtil.createInstance(
			steps("<steps><steps step='e -> $e' result='e -> $e'/></steps>").getSteps());

		becomeUser(_root);
		assertEquals(_e1, steps.step(_e1));
		assertEquals(_e1, steps.result(_e1));

		becomeUser(_user);
		assertEquals("An intermediate result keeps the object the caller computes with.", _e1, steps.step(_e1));
		assertNull("The user must not discover the employee, the result is filtered.", steps.result(_e1));
	}

	/**
	 * The access checks within a script computing an intermediate result stay active: an attribute
	 * the user must not read stays inaccessible. Only a script evaluated without access checks
	 * reads it.
	 */
	public void testIntermediateResultOfFunctionChecked() throws Exception {
		String salary = "e -> $e.get(`TestTLScriptSecurity:Employee#salary`)";
		Steps steps = TypedConfigUtil.createInstance(
			steps("<steps><steps step='" + salary + "' result='" + salary + "'/></steps>").getSteps());
		Steps unchecked = TypedConfigUtil.createInstance(
			steps("<steps><steps without-security='true' step='" + salary + "' result='" + salary + "'/></steps>")
				.getSteps());

		becomeUser(_root);
		assertEquals(2000, ((Number) steps.step(_e1)).intValue());

		becomeUser(_user);
		// The read access is denied in a script computing an intermediate result.
		assertReadDenied(() -> steps.step(_e1));
		assertReadDenied(() -> steps.result(_e1));
		assertEquals("Without access checks, nothing is checked.", 2000, ((Number) unchecked.step(_e1)).intValue());
		assertEquals(2000, ((Number) unchecked.result(_e1)).intValue());
	}

	/**
	 * A function returned by a script computing an intermediate result delivers an intermediate
	 * result, too.
	 */
	public void testIntermediateResultOfReturnedFunction() throws Exception {
		StepFactory factory = TypedConfigUtil.createInstance(steps(
			"<steps><factory step='context -> e -> $e' result='context -> e -> $e'/></steps>").getFactory());
		String salary = "context -> e -> $e.get(`TestTLScriptSecurity:Employee#salary`)";
		StepFactory reading = TypedConfigUtil.createInstance(steps(
			"<steps><factory step='" + salary + "' result='" + salary + "'/></steps>").getFactory());

		becomeUser(_user);
		assertEquals(_e1, factory.step(null).apply(_e1));
		assertNull(factory.result(null).apply(_e1));
		// The access checks within the returned function stay active.
		assertReadDenied(() -> reading.step(null).apply(_e1));
	}

	private static StepsConfig steps(String xml) throws ConfigurationException {
		return (StepsConfig) TypedConfiguration.parse("steps", StepsConfig.class, CharacterContents.newContent(xml));
	}

	/**
	 * A comparison on a reference of the query root is not compiled into the database query: the
	 * interpreted navigation delivers only discoverable targets (R4 of the Discover specification),
	 * so a comparison of the stored reference would disagree.
	 *
	 * <p>
	 * The {@code eval} helper asserts that the interpreted and the compiled evaluation agree.
	 * </p>
	 */
	public void testRootReferenceComparisonNotCompiled() throws Exception {
		// Precondition: no Project is discoverable without being readable, so only the reference
		// exclusion decides whether the access is compiled.
		for (TLClass type : TLModelUtil.getConcreteReflexiveTransitiveSpecializations(projectType())) {
			assertTrue(ModelAccessRights.getInstance().getAllowedRoles(type, SimpleBoundCommandGroup.READ)
				.containsAll(ModelAccessRights.getInstance().getAllowedRoles(type, SimpleBoundCommandGroup.DISCOVER)));
		}

		becomeUser(_user);
		// _user reads p1 and p2 but cannot discover their responsible employees, which are therefore
		// null.
		assertEquals(set(_p1, _p2), evalAsSet(
			"all(`TestTLScriptSecurity:Project`).filter(p -> $p.get(`TestTLScriptSecurity:Project#responsible`) == null)"));
	}

	/**
	 * A function whose result depends on the rights of the user is not replaced by its result when the
	 * script is compiled: the user compiling a script is in general another one than the user executing
	 * it.
	 */
	public void testFilterOfConstantDependsOnExecutingUser() throws Exception {
		Revision revision = HistoryUtils.getLastRevision();

		assertComputedForExecutingUser("obj -> filterSecurity($obj) != null", _p1);
		if (kb().getHistoryManager().hasHistory()) {
			// Without history, no object exists in a revision, whoever asks for it.
			assertComputedForExecutingUser("obj -> rev -> inRevision($obj, $rev) != null", _p1, revision);
		}
		assertComputedForExecutingUser("obj -> inCurrent($obj) != null", _p1);
	}

	/**
	 * A value read from the session or the personal settings contains only objects the user may see
	 * when it is read, whoever stored it.
	 */
	public void testStoredValueIsFiltered() throws Exception {
		SearchExpression store = search("v -> storeInSession($v, 'TestTLScriptSecurity-value')");
		SearchExpression load = search("loadFromSession('TestTLScriptSecurity-value')");

		becomeUser(_root);
		execute(store, List.of(_p1, "text"));
		assertEquals(List.of(_p1, "text"), execute(load));

		becomeUser(_other);
		assertEquals(List.of("text"), execute(load));
		assertEquals(List.of(_p1, "text"), executeUnsecured(load));
		assertEquals("The previous value.", List.of("text"), execute(store, _p1));
		assertNull(execute(load));

		becomeUser(_root);
		assertEquals("Reading the value does not change it.", _p1, execute(load));
		execute(store, new Object[] { null });
	}

	/**
	 * A user who loses the right on an object no longer gets it from the personal settings.
	 */
	public void testPersistentValueIsFiltered() throws Exception {
		SearchExpression store = search("v -> storeInSession($v, 'TestTLScriptSecurity-value', true)");
		SearchExpression load = search("loadFromSession('TestTLScriptSecurity-value', true)");

		becomeUser(_user);
		execute(store, _p1);
		assertEquals(_p1, execute(load));

		try (Transaction tx = beginTx()) {
			_p1.tUpdateByName("responsible", null);
			tx.commit();
		}
		assertNull(execute(load));
		assertEquals(_p1, executeUnsecured(load));
		execute(store, new Object[] { null });
	}

	/**
	 * Compiles the script for constant arguments as each of two users, and executes it as both of them.
	 */
	private void assertComputedForExecutingUser(String script, Object... constants) throws Exception {
		for (Person compiling : List.of(_root, _other)) {
			SearchExpression call = search(script);
			for (Object constant : constants) {
				call = SearchExpressionFactory.call(call, SearchExpressionFactory.literal(constant));
			}
			becomeUser(compiling);
			QueryExecutor executor = QueryExecutor.compile(kb(), model(), call);

			becomeUser(_root);
			assertEquals(Boolean.TRUE, executor.execute());
			becomeUser(_other);
			assertEquals("Compiled as " + compiling.getName(), Boolean.FALSE, executor.execute());
		}
	}

	/**
	 * Disabling the security switches off the result filter as well.
	 */
	public void testDisableSecurityKeepsForbiddenResults() throws Exception {
		becomeUser(_user);

		QueryExecutor secured = QueryExecutor.compile(kb(), model(), search(ALL_EMPLOYEES));
		assertEquals(set(), asSet(secured.execute()));

		QueryExecutor unsecured = QueryExecutor.compile(kb(), model(), search(ALL_EMPLOYEES));
		unsecured.disableSecurity();
		assertEquals(set(_e1, _e2, _m1), asSet(unsecured.execute()));
	}

	/**
	 * The result filter keeps model elements: they are meta-data a computation works with, not
	 * business objects.
	 *
	 * <p>
	 * No rights are configured for the meta-model, so a non-administrative user holds no role on a
	 * {@code TLClass}. Nevertheless every user may read a model element, and a script delivering a
	 * type (or the type of an object) returns it, otherwise the computation would silently lose its
	 * meta-data.
	 * </p>
	 */
	public void testModelElementsNotFiltered() throws Exception {
		becomeUser(_other);
		assertTrue("Every user may read a model element without a right on the meta-model.",
			ModelAccessRights.getInstance().isReadAllowed(_other, (TLObject) projectType()));

		assertEquals(projectType(), execute(search("`TestTLScriptSecurity:Project`")));
		assertEquals(part("Project", "budget"), execute(search("`TestTLScriptSecurity:Project#budget`")));

		becomeUser(_user);
		assertEquals(projectType(), execute(search("p -> $p.type()"), _p1));
	}

	private TLClass projectType() {
		return type(PROJECT);
	}

	/**
	 * A nested execution (a script called from within an ongoing evaluation) delivers its result
	 * unfiltered, since it is an intermediate result of the calling script.
	 *
	 * <p>
	 * The security of the executed expression itself is unaffected, therefore the salary of the
	 * navigated employee stays inaccessible even in a nested execution.
	 * </p>
	 */
	public void testNestedResultNotFiltered() throws Exception {
		becomeUser(_user);

		// Since the reference navigation itself only delivers discoverable objects (R4 of the Discover
		// specification), the responsible employee is no longer delivered by the navigation. An
		// object handed in directly demonstrates that a nested result is not filtered.
		QueryExecutor responsible = QueryExecutor.compile(kb(), model(), search(RESPONSIBLE_OF));
		assertNull("The reference navigation filters undiscoverable objects (R4 of the Discover specification).",
			responsible.executeIntermediate(_p1));

		QueryExecutor identity = QueryExecutor.compile(kb(), model(), search("e -> $e"));
		assertEquals("A nested result must keep the objects the calling script computes with.",
			_e1, identity.executeIntermediate(_e1));

		// The input of an intermediate execution is not filtered, so the attribute check itself is
		// exercised here.
		QueryExecutor salary =
			QueryExecutor.compile(kb(), model(), search("e -> $e.get(`TestTLScriptSecurity:Employee#salary`)"));
		// The attribute of an unreadable object stays inaccessible in a nested execution: the read
		// throws the read-denied signal (it formerly delivered null).
		assertReadDenied(() -> salary.executeIntermediate(_e1));
	}

	/**
	 * Demonstrates that a filter on {@code Project#budget} is pushed into the database query.
	 *
	 * <p>
	 * {@code budget} is a real database column of the (root) project, so the whole filter compiles to
	 * a {@link com.top_logic.model.search.expr.KBQuery} and is evaluated in SQL rather than in memory.
	 * To observe the compiled path while debugging, set a breakpoint in
	 * {@link com.top_logic.model.search.expr.compile.eval.CompiledExpression#processAccess} or in
	 * {@code CompiledAttributeAccess}: the budget access produces a {@code CompiledAttributeAccess},
	 * not an {@code InterpretedExpression}.
	 * </p>
	 */
	public void testBudgetFilterCompiledToSql() throws Exception {
		becomeUser(_root);
		// budget: p1 = 100, p2 = 200; the SQL condition budget > 150 selects p2.
		assertEquals(set(_p2), evalAsSet(
			"all(`TestTLScriptSecurity:Project`).filter(p -> $p.get(`TestTLScriptSecurity:Project#budget`) > 150)"));
	}

	/**
	 * Demonstrates a mixed query where part of the filter runs in SQL and part in memory.
	 *
	 * <p>
	 * The {@code budget} condition (a root column) compiles to SQL, while the navigated
	 * {@code responsible.salary} access falls back to interpreted evaluation (it would otherwise
	 * bypass the read check of the navigated employee). The {@code and} therefore combines a compiled
	 * SQL prefilter with an in-memory condition; a breakpoint in {@code CombinedAndValue} shows the
	 * SQL part being applied first.
	 * </p>
	 */
	public void testMixedBudgetAndSalaryFilter() throws Exception {
		String mixed = "all(`TestTLScriptSecurity:Project`).filter(p -> "
			+ "$p.get(`TestTLScriptSecurity:Project#budget`) > 50 "
			+ "and $p.get(`TestTLScriptSecurity:Project#responsible`)"
			+ ".get(`TestTLScriptSecurity:Employee#salary`) > 1000)";

		// Administrator: budget > 50 matches p1 and p2 (SQL), salary > 1000 keeps only p1 (interpreted).
		becomeUser(_root);
		assertEquals(set(_p1), evalAsSet(mixed));

		// Restricted user: the SQL budget prefilter still runs, but the user must not discover the
		// navigated employee, so the navigation yields null, the salary comparison fails and no
		// project remains.
		becomeUser(_user);
		assertEquals(set(), evalAsSet(mixed));
	}

	/**
	 * Reading an attribute the user must not read throws the {@link ReadDenied} signal instead of
	 * delivering the empty value.
	 */
	public void testDeniedReadThrows() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		try {
			execute(search("p -> $p.get(`TestTLScriptSecurity:Project#confidential`)"), _p1);
			fail("Reading a denied attribute must throw.");
		} catch (ReadDenied ex) {
			assertSame(ReadDenied.INSTANCE, ex);
		}
	}

	/**
	 * A filter whose function reads a denied attribute drops the element, even if the function
	 * would be <code>true</code> for the empty value.
	 */
	public void testFilterOnDeniedIsNullDropsObject() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		// Was {p1, p2} with "empty when denied".
		assertEquals(set(), evalAsSet(
			"all(`TestTLScriptSecurity:Project`).filter(p -> $p.get(`TestTLScriptSecurity:Project#confidential`) == null)"));
	}

	/**
	 * A negation of a comparison with a denied attribute does not reveal the element.
	 */
	public void testFilterOnDeniedNegationDropsObject() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		assertEquals(set(), evalAsSet(
			"all(`TestTLScriptSecurity:Project`).filter(p -> !($p.get(`TestTLScriptSecurity:Project#confidential`) == \"s1\"))"));
	}

	/**
	 * An <code>or</code> evaluates left to right: a readable part that already decides the result
	 * keeps the element, a denied read before it drops the element.
	 */
	public void testOrShortCircuitKeepsReadablePart() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		assertEquals(set(_p2), evalAsSet("all(`TestTLScriptSecurity:Project`).filter(p -> "
			+ "$p.get(`TestTLScriptSecurity:Project#budget`) > 150 or $p.get(`TestTLScriptSecurity:Project#confidential`) == \"x\")"));
		assertEquals(set(), evalAsSet("all(`TestTLScriptSecurity:Project`).filter(p -> "
			+ "$p.get(`TestTLScriptSecurity:Project#confidential`) == \"x\" or $p.get(`TestTLScriptSecurity:Project#budget`) > 150)"));
	}

	/**
	 * A bypassing super-user reads the attribute that is denied for every role.
	 */
	public void testSuperUserReadsConfidential() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_root);
		assertEquals(set(_p1), evalAsSet(
			"all(`TestTLScriptSecurity:Project`).filter(p -> $p.get(`TestTLScriptSecurity:Project#confidential`) == \"s1\")"));
	}

	/**
	 * Function on a project that reads the denied {@code Project#confidential} only for
	 * {@code p1}, and the readable name for every other project.
	 */
	private static final String CONFIDENTIAL_OF_P1 =
		"p -> if($p.get(`TestTLScriptSecurity:Project#name`) == 'p1', "
			+ "$p.get(`TestTLScriptSecurity:Project#confidential`), $p.get(`TestTLScriptSecurity:Project#name`))";

	/**
	 * <code>map</code> drops an element whose function reads a denied value, and keeps the others.
	 */
	public void testMapDropsDeniedElement() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		assertEquals(list(), eval(
			"all(`TestTLScriptSecurity:Project`).map(p -> $p.get(`TestTLScriptSecurity:Project#confidential`))"));
		assertEquals(list("p2"), eval("all(`TestTLScriptSecurity:Project`).map(" + CONFIDENTIAL_OF_P1 + ")"));
	}

	/**
	 * <code>foreach</code> is meant for side effects and must not silently skip an element: a denied
	 * read propagates.
	 */
	public void testForeachPropagates() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		SearchExpression foreach = search(
			"all(`TestTLScriptSecurity:Project`).foreach(p -> $p.get(`TestTLScriptSecurity:Project#confidential`))");
		assertReadDenied(() -> execute(foreach));
	}

	/**
	 * An attribute access on a collection (implicit flat-map) drops the elements whose attribute is
	 * denied.
	 */
	public void testImplicitFlatMapAccessDropsDenied() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		assertEquals(list(), eval(
			"all(`TestTLScriptSecurity:Project`).get(`TestTLScriptSecurity:Project#confidential`)"));
		assertEquals(list(), eval("l -> $l.get(`TestTLScriptSecurity:Project#confidential`)", list(_p1, _p2)));
		assertEquals(set("p1", "p2"),
			asSet(eval("l -> $l.get(`TestTLScriptSecurity:Project#name`)", list(_p1, _p2))));
	}

	/**
	 * <code>flatMap</code>, <code>groupBy</code> and <code>indexBy</code> drop an element whose
	 * function reads a denied value, and keep the others.
	 */
	public void testFlatMapGroupByIndexByDropDenied() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		assertEquals(list(), eval("all(`TestTLScriptSecurity:Project`).flatMap(p -> "
			+ "list($p.get(`TestTLScriptSecurity:Project#confidential`)))"));
		assertEquals(Collections.emptyMap(), eval("all(`TestTLScriptSecurity:Project`).groupBy(p -> "
			+ "$p.get(`TestTLScriptSecurity:Project#confidential`))"));
		assertEquals(Collections.emptyMap(), eval("all(`TestTLScriptSecurity:Project`).indexBy(p -> "
			+ "$p.get(`TestTLScriptSecurity:Project#confidential`))"));

		assertEquals(list("p2"),
			eval("all(`TestTLScriptSecurity:Project`).flatMap(p -> list((" + CONFIDENTIAL_OF_P1 + ")($p)))"));
		assertEquals(Map.of("p2", list(_p2)),
			eval("all(`TestTLScriptSecurity:Project`).groupBy(" + CONFIDENTIAL_OF_P1 + ")"));
		assertEquals(Map.of("p2", _p2),
			eval("all(`TestTLScriptSecurity:Project`).indexBy(" + CONFIDENTIAL_OF_P1 + ")"));
	}

	/**
	 * A function value reading a denied value is treated like a function written in place.
	 */
	public void testFunctionValueOnDenied() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		assertEquals(list("p2"),
			eval("{f = " + CONFIDENTIAL_OF_P1 + "; all(`TestTLScriptSecurity:Project`).map($f)}"));
		assertEquals(set(_p2), evalAsSet("{f = p -> (" + CONFIDENTIAL_OF_P1
			+ ")($p) != 'x'; all(`TestTLScriptSecurity:Project`).filter($f)}"));

		SearchExpression foreach =
			search("{f = " + CONFIDENTIAL_OF_P1 + "; all(`TestTLScriptSecurity:Project`).foreach($f)}");
		assertReadDenied(() -> execute(foreach));
	}

	/**
	 * A filter of a database query, whose function is a value, has the same result as with the
	 * function written in place, also between filters compiled into a query with a variant without
	 * read checks.
	 */
	public void testFilterFunctionValueOnQuery() throws Exception {
		setConfidential(_p1, "s1");

		String withoutConfidential = "p -> " + CONFIDENTIAL + " == null";
		String withoutResponsible = "p -> " + RESPONSIBLE + " == null";
		String cheap = ".filter(p -> " + RESPONSIBLE + " != null and " + BUDGET + " < 150)";
		String expensive = ".filter(p -> " + RESPONSIBLE + " == null and " + BUDGET + " > 150)";

		becomeUser(_user);
		assertFilterFunctionValue(set(), "", withoutConfidential, "");
		assertFilterFunctionValue(set(_p1, _p2), "", withoutResponsible, "");
		assertFilterFunctionValue(set(_p2), "", withoutResponsible, expensive);
		assertFilterFunctionValue(set(_p2), expensive, withoutResponsible, "");
		assertFilterFunctionValue(set(_p2), expensive, withoutResponsible, expensive);

		becomeUser(_root);
		assertFilterFunctionValue(set(_p2, _sp1), "", withoutConfidential, "");
		assertFilterFunctionValue(set(), "", withoutResponsible, "");
		assertFilterFunctionValue(set(_sp1), "", withoutConfidential, cheap);
		assertFilterFunctionValue(set(_sp1), cheap, withoutConfidential, "");
		assertFilterFunctionValue(set(_sp1), cheap, withoutConfidential, cheap);
	}

	private void assertFilterFunctionValue(Set<?> expected, String before, String function, String after)
			throws ParseException {
		String all = "all(`TestTLScriptSecurity:Project`)" + before;
		assertEquals(expected, evalAsSet(all + ".filter(" + function + ")" + after));
		assertEquals(expected, evalAsSet("{f = " + function + "; " + all + ".filter($f)" + after + "}"));
		assertEquals(expected, evalAsSet("n -> " + all + ".filter({ y = $n; " + function + " })" + after, "n"));
	}

	/**
	 * An undefined sort key makes the whole sort undefined instead of silently losing elements.
	 */
	public void testSortPropagates() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		SearchExpression sort = search("all(`TestTLScriptSecurity:Project`).sort(comparator(p -> "
			+ "$p.get(`TestTLScriptSecurity:Project#confidential`)))");
		assertReadDenied(() -> execute(sort));
	}

	/**
	 * <code>try()</code> catches the read-denied signal and passes its message key to the catch
	 * function.
	 */
	public void testTryCatchesDenied() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		assertEquals("x", execute(
			search("p -> try($p.get(`TestTLScriptSecurity:Project#confidential`), msg -> 'x')"), _p1));
		assertEquals(com.top_logic.model.search.expr.I18NConstants.ERROR_READ_DENIED, execute(
			search("p -> try($p.get(`TestTLScriptSecurity:Project#confidential`), msg -> $msg)"), _p1));
	}

	/**
	 * A part of an HTML template that reads a denied value shows the placeholder, the rest of the
	 * template (including literal text and tags after the denied part) is rendered.
	 */
	public void testHtmlPartShowsPlaceholder() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		String masked = MaskedValues.placeholder();
		assertEquals("<span>p1 (" + masked + ")</span> more <b>" + masked + "</b> end",
			render("p -> {{{<span>{$p.get(`TestTLScriptSecurity:Project#name`)} "
				+ "({$p.get(`TestTLScriptSecurity:Project#confidential`)})</span> more "
				+ "<b>{$p.get(`TestTLScriptSecurity:Project#confidential`)}</b> end}}}", _p1));
	}

	/**
	 * A denied read in an attribute value of an HTML template writes the placeholder into that
	 * attribute value; the rest of the template is rendered.
	 */
	public void testHtmlAttributeShowsPlaceholder() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		String masked = MaskedValues.placeholder();
		assertEquals("<span title=\"" + masked + "\">p1</span> end",
			render("p -> {{{<span title=\"{$p.get(`TestTLScriptSecurity:Project#confidential`)}\">"
				+ "{$p.get(`TestTLScriptSecurity:Project#name`)}</span> end}}}", _p1));
		assertEquals("<span title=\"a " + masked + " b\">p1</span>",
			render("p -> {{{<span title=\"a {$p.get(`TestTLScriptSecurity:Project#confidential`)} b\">"
				+ "{$p.get(`TestTLScriptSecurity:Project#name`)}</span>}}}", _p1));
	}

	/**
	 * A CSS class computed from a denied read is left out like a missing value, since a class
	 * cannot show the placeholder.
	 */
	public void testHtmlCssClassOmitsDenied() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		String withoutValue = render("p -> {{{<span class=\"a {null}\">"
			+ "{$p.get(`TestTLScriptSecurity:Project#name`)}</span>}}}", _p1);
		assertFalse(withoutValue, withoutValue.contains(MaskedValues.placeholder()));
		assertEquals(withoutValue,
			render("p -> {{{<span class=\"a {$p.get(`TestTLScriptSecurity:Project#confidential`)}\">"
				+ "{$p.get(`TestTLScriptSecurity:Project#name`)}</span>}}}", _p1));
	}

	/**
	 * A function implementation with a catch-all handler around its own work does not swallow the
	 * signal raised while evaluating its arguments.
	 */
	public void testCatchAllInFunctionDoesNotSwallow() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		assertEquals(set(), evalAsSet("all(`TestTLScriptSecurity:Project`).filter(p -> "
			+ "objectResolve($p.get(`TestTLScriptSecurity:Project#confidential`), `TestTLScriptSecurity:Project`) == null)"));
	}

	/**
	 * <code>container()</code> on an object the user must not read throws the read-denied signal,
	 * which a filter turns into dropping the element.
	 */
	public void testContainerOfUnreadableThrows() throws Exception {
		becomeUser(_user);
		QueryExecutor container = QueryExecutor.compile(kb(), model(), search("e -> $e.container()"));
		assertReadDenied(() -> container.executeIntermediate(_e1));

		QueryExecutor filter = QueryExecutor.compile(kb(), model(),
			search("l -> $l.filter(e -> $e.container() == null)"));
		assertEquals(list(), filter.executeIntermediate(list(_e1)));
	}

	private String render(String script, Object... args) throws ParseException {
		TagWriter out = new TagWriter();
		execute(DummyDisplayContext.newInstance(), out, search(script), args);
		return out.toString();
	}

	/** Filter function reading the denied {@code Project#confidential}. */
	private static final String CONFIDENTIAL = "$p.get(`TestTLScriptSecurity:Project#confidential`)";

	/** Filter function reading the readable {@code Project#budget}. */
	private static final String BUDGET = "$p.get(`TestTLScriptSecurity:Project#budget`)";

	/** Filter function navigating to the salary of the responsible employee. */
	private static final String RESPONSIBLE_SALARY =
		"$p.get(`TestTLScriptSecurity:Project#responsible`).get(`TestTLScriptSecurity:Employee#salary`)";

	/** Filter function reading the reference {@code Project#responsible}. */
	private static final String RESPONSIBLE = "$p.get(`TestTLScriptSecurity:Project#responsible`)";

	private static String filterProjects(String condition) {
		return "all(`TestTLScriptSecurity:Project`).filter(p -> " + condition + ")";
	}

	/**
	 * A filter on a value attribute the user must not read is compiled into the database query,
	 * and the whole filter function is evaluated on the database hits once more, so that the denied
	 * read drops the object.
	 */
	public void testDeniedRootAttributeCompiledWithRecheck() throws Exception {
		String script = filterProjects(CONFIDENTIAL + " == null");
		assertTrue(hasDatabaseCondition(script));

		setConfidential(_p1, "s1");
		becomeUser(_user);
		assertEquals(set(), evalAsSet(script));
		becomeUser(_root);
		assertEquals(set(_p2, _sp1), evalAsSet(script));
	}

	/**
	 * An attribute access on a navigated object is not compiled into the database query, because
	 * the navigation over the reference stays interpreted.
	 *
	 * <p>
	 * The interpreted navigation delivers only discoverable targets. For a target that the user must
	 * not discover, it delivers <code>null</code> without a denied read, so the database (which
	 * sees the stored target) and the interpreter would disagree on {@code == null} or a negation:
	 * the database would not deliver objects the interpreter keeps.
	 * </p>
	 */
	public void testNavigatedValueAccessStaysInterpreted() throws Exception {
		assertFalse(hasDatabaseCondition(PROJECTS_WITH_WELL_PAID_RESPONSIBLE));
		assertFalse(hasDatabaseCondition(filterProjects(RESPONSIBLE_SALARY + " == null")));

		becomeUser(_user);
		assertEquals(set(), evalAsSet(PROJECTS_WITH_WELL_PAID_RESPONSIBLE));
		// The user may not discover the responsible employees, the navigation yields null.
		assertEquals(set(_p1, _p2), evalAsSet(filterProjects(RESPONSIBLE_SALARY + " == null")));
		becomeUser(_root);
		assertEquals(set(_p1), evalAsSet(PROJECTS_WITH_WELL_PAID_RESPONSIBLE));
	}

	/**
	 * A comparison on a reference is not compiled into the database query, since the interpreted
	 * access hides targets the user must not discover.
	 */
	public void testReferenceAccessStaysInterpreted() throws Exception {
		assertFalse(hasDatabaseCondition(filterProjects(RESPONSIBLE + " == null")));
	}

	/**
	 * A filter combining a reference comparison (which stays interpreted) with a compiled value
	 * access gets a variant without read checks; the variant with read checks evaluates the whole
	 * filter function on the database hits once more.
	 *
	 * <p>
	 * An administrator executes the variant without read checks, the restricted user the variant
	 * with read checks; each sees a non-empty result in one of the two scripts, so that a database
	 * condition delivering too few objects would be noticed in both variants.
	 * </p>
	 */
	public void testVariantWithCompiledValueAccessRechecks() throws Exception {
		setConfidential(_p1, "s1");

		String withResponsible = filterProjects(RESPONSIBLE + " != null and " + CONFIDENTIAL + " == null");
		assertTrue(hasDatabaseCondition(withResponsible));
		becomeUser(_user);
		// The user must not discover the responsible employees (null), the comparison is false.
		assertEquals(set(), evalAsSet(withResponsible));
		becomeUser(_root);
		assertEquals(set(_p2, _sp1), evalAsSet(withResponsible));

		String withoutResponsible = filterProjects(RESPONSIBLE + " == null and " + BUDGET + " > 150");
		assertTrue(hasDatabaseCondition(withoutResponsible));
		becomeUser(_user);
		assertEquals(set(_p2), evalAsSet(withoutResponsible));
		becomeUser(_root);
		assertEquals(set(), evalAsSet(withoutResponsible));

		becomeUser(_user);
		// The denied read in the variant with read checks drops the object.
		assertEquals(set(), evalAsSet(
			filterProjects(RESPONSIBLE + " == null and " + CONFIDENTIAL + " == null")));
	}

	/**
	 * For a set of secured filters, the compiled and the purely interpreted evaluation deliver the
	 * same result for users with different rights.
	 */
	public void testCompiledEqualsInterpreted() throws Exception {
		setConfidential(_p1, "s1");
		setConfidential(_sp1, "s2");
		List<String> scripts = List.of(
			filterProjects(CONFIDENTIAL + " == null"),
			filterProjects(CONFIDENTIAL + " != null"),
			filterProjects(CONFIDENTIAL + " == 's1'"),
			filterProjects("!(" + CONFIDENTIAL + " == 's1')"),
			filterProjects(BUDGET + " > 150 or " + CONFIDENTIAL + " == 'x'"),
			filterProjects(CONFIDENTIAL + " == 'x' or " + BUDGET + " > 150"),
			filterProjects(BUDGET + " > 150 and " + CONFIDENTIAL + " == null"),
			filterProjects(CONFIDENTIAL + " == null and " + BUDGET + " > 150"),
			filterProjects(BUDGET + " < 150 or !(" + CONFIDENTIAL + " == null)"),
			filterProjects("(" + BUDGET + " > 500 and " + CONFIDENTIAL + " == 'x') or " + BUDGET + " > 50"),
			filterProjects(BUDGET + " > 50 or (" + BUDGET + " > 500 and " + CONFIDENTIAL + " == 'x')"),
			filterProjects("(" + BUDGET + " < 150 and " + CONFIDENTIAL + ".stringStartsWith('s')) or " + BUDGET + " > 150"),
			filterProjects(BUDGET + " > 50 and ((" + BUDGET + " < 150 and " + CONFIDENTIAL
				+ ".stringStartsWith('s')) or " + BUDGET + " > 150)"),
			filterProjects(RESPONSIBLE_SALARY + " > 1000"),
			filterProjects(RESPONSIBLE_SALARY + " == null"),
			filterProjects("!(" + RESPONSIBLE_SALARY + " > 1000)"),
			filterProjects(RESPONSIBLE + " == null and " + CONFIDENTIAL + " == null"),
			filterProjects(RESPONSIBLE + " == null or " + CONFIDENTIAL + " == 's1'"),
			filterProjects(BUDGET + " > 50") + ".filter(p -> " + CONFIDENTIAL + " == null)",
			filterProjects(CONFIDENTIAL + " == null") + ".filter(p -> " + BUDGET + " > 150)");
		for (Person person : List.of(_user, _reader, _other, _specResponsible, _root)) {
			becomeUser(person);
			for (String script : scripts) {
				try {
					evalAsSet(script);
				} catch (AssertionError ex) {
					throw new AssertionError("User " + person.getName() + ": " + ex.getMessage(), ex);
				}
			}
		}
	}

	/**
	 * A query is only evaluated by the database alone, if the user has the same rights on all hits; the
	 * result is that of the evaluation in memory for each user.
	 */
	public void testExecutionByRights() throws Exception {
		try (Transaction tx = beginTx()) {
			newObject("UnsecuredData").tUpdateByName("data", "x");
			newObject("UnsecuredDataSub").tUpdateByName("data", "x");
			newObject("UnsecuredData").tUpdateByName("data", "y");
			tx.commit();
		}
		String expensive = filterProjects(BUDGET + " > 150");
		String confidential = filterProjects(CONFIDENTIAL + " == null");
		String unsecured =
			"all(`TestTLScriptSecurity:UnsecuredData`).filter(x -> $x.get(`TestTLScriptSecurity:UnsecuredData#data`) == 'x')";

		for (Person person : List.of(_user, _reader, _other, _specResponsible, _auditor, _viewer)) {
			// Whoever may create an employee discovers the employees. The responsible has this role on
			// projects only, which is not known without looking at the employees.
			boolean responsible = person == _user || person == _specResponsible;
			assertExecution(responsible ? KBQuery.Execution.MEMORY : KBQuery.Execution.NONE, 0, person,
				ALL_EMPLOYEES);
			assertExecution(KBQuery.Execution.DATABASE, 3, person, "all(`TestTLScriptSecurity:UnsecuredData`)");
			assertExecution(KBQuery.Execution.DATABASE, 2, person, unsecured);
		}

		// The roles on a project depend on its attributes.
		assertExecution(KBQuery.Execution.MEMORY, 1, _user, expensive);
		assertExecution(KBQuery.Execution.MEMORY, 0, _user, confidential);
		assertExecution(KBQuery.Execution.MEMORY, 0, _reader, expensive);

		assertExecution(KBQuery.Execution.DATABASE, 1, _root, expensive);
		assertExecution(KBQuery.Execution.DATABASE, 3, _root, confidential);
		assertExecution(KBQuery.Execution.DATABASE, 3, _root, ALL_EMPLOYEES);
	}

	private void assertExecution(KBQuery.Execution expected, int size, Person person, String script)
			throws Exception {
		becomeUser(person);
		String message = person.getName() + ": " + script;
		assertEquals(message, size, evalAsSet(script).size());
		assertEquals(message, expected, executionOf(script));
	}

	/**
	 * The optimization of a secured script keeps the short-circuit evaluation of <code>and</code>
	 * and <code>or</code>: in {@code (b and c) or a} with {@code b == false}, the denied {@code c}
	 * is never read, and {@code a == true} decides.
	 *
	 * <p>
	 * Distributing the <code>or</code> over the <code>and</code> ({@code (b or a) and (c or a)})
	 * would read the denied {@code c} and drop the element.
	 * </p>
	 */
	public void testOrOfAndKeepsShortCircuit() throws Exception {
		setConfidential(_p1, "s1");
		becomeUser(_user);
		String condition = "(" + BUDGET + " > 500 and " + CONFIDENTIAL + " == 'x') or " + BUDGET + " > 50";

		assertEquals(Boolean.TRUE, executeInterpreted(search("p -> " + condition), _p1));
		assertEquals(Boolean.TRUE, execute(search("p -> " + condition), _p1));

		assertEquals(set(_p1, _p2), evalAsSet(filterProjects(condition)));
		assertEquals(set(_p1, _p2), evalAsSet(filterProjects(condition)));
	}

	/**
	 * A secured filter {@code (b and r) or a} with a part {@code r} that cannot be compiled gets the
	 * database condition {@code b or a}, while the original filter function is evaluated on the
	 * database hits.
	 *
	 * <p>
	 * For {@code b == false} and {@code a == true}, the original never reads the denied value in
	 * {@code r}, so that the object stays in the result.
	 * </p>
	 */
	public void testOrOfAndWithInterpretedPartGetsDatabaseCondition() throws Exception {
		setConfidential(_p1, "s1");
		String condition =
			"(" + BUDGET + " > 500 and " + CONFIDENTIAL + ".stringStartsWith('s')) or " + BUDGET + " > 150";
		String script = filterProjects(condition);
		assertTrue(hasDatabaseCondition(script));

		becomeUser(_user);
		assertEquals(set(_p2), evalAsSet(script));

		String readsDenied =
			filterProjects("(" + BUDGET + " < 150 and " + CONFIDENTIAL + ".stringStartsWith('s')) or " + BUDGET + " > 150");
		assertTrue(hasDatabaseCondition(readsDenied));
		// p1 (budget 100) reads the denied value and is dropped; p2 (budget 200) does not read it and
		// is kept by the right side.
		assertEquals(set(_p2), evalAsSet(readsDenied));

		becomeUser(_root);
		assertEquals(set(_p2), evalAsSet(script));
		assertEquals(set(_p1, _p2), evalAsSet(readsDenied));
	}

	/**
	 * A filter function {@code (b and r) or a} using a variable of the enclosing script gets a
	 * database condition comparing with the value of the variable.
	 */
	public void testOrOfAndWithOuterVariable() throws Exception {
		setConfidential(_p1, "s1");
		String script = "limit -> " + filterProjects(
			"(" + BUDGET + " < $limit and " + CONFIDENTIAL + ".stringStartsWith('s')) or " + BUDGET + " > $limit");
		SearchExpression compiled = QueryExecutor.compileExpr(kb(), model(), search(script));
		SearchExpression query = ((Lambda) compiled).body();
		while (query instanceof Filter filter) {
			query = filter.base();
		}
		// The database condition depends on the variable and is built at evaluation time.
		assertFalse("No database condition: " + compiled, ((KBQuery) query).dynamicFilters().isEmpty());

		becomeUser(_user);
		assertEquals(set(_p2), asSet(executeInterpreted(search(script), 150)));
		assertEquals(set(_p2), asSet(execute(search(script), 150)));

		becomeUser(_root);
		assertEquals(set(_p1, _p2), asSet(executeInterpreted(search(script), 150)));
		assertEquals(set(_p1, _p2), asSet(execute(search(script), 150)));
	}

	/**
	 * Switching off the security of one {@link QueryExecutor} does not change another one executing
	 * the same expression.
	 */
	public void testDisableSecurityKeepsOtherExecutor() throws Exception {
		SearchExpression script = QueryExecutor.resolve(search(RESPONSIBLE_OF));
		becomeUser(_user);

		QueryExecutor compiled = QueryExecutor.compile(kb(), model(), script);
		QueryExecutor interpreted = QueryExecutor.interpret(kb(), model(), script);
		for (QueryExecutor secured : List.of(compiled, interpreted)) {
			QueryExecutor unsecured = QueryExecutor.executor(kb(), model(), secured.getSearch());
			unsecured.disableSecurity();
			assertEquals(_e1, unsecured.execute(_p1));
			assertNull(secured.executeIntermediate(_p1));
			assertNull(QueryExecutor.executor(kb(), model(), secured.getSearch()).executeIntermediate(_p1));
		}
	}

	/**
	 * A part of a filter that the database cannot evaluate has the same meaning for a user with
	 * administrative rights, who executes the unrestricted variant of the query.
	 */
	public void testIntersectionInPartOfFilter() throws Exception {
		String script = filterProjects(BUDGET + " > 50 and list(" + BUDGET
			+ ", 1).intersection(list(" + BUDGET + ", 2)).size() == 1");

		becomeUser(_root);
		Set<?> expected = asSet(executeInterpreted(search(script)));
		assertTrue(expected.containsAll(set(_p1, _p2)));
		assertEquals(expected, asSet(execute(search(script))));
	}

	/**
	 * In a filter of an unsecured script, {@code (b and r) or a} also gets the database condition
	 * {@code b or a}, and the original filter function is evaluated on the database hits.
	 */
	public void testOrOfAndUnsecuredGetsDatabaseCondition() throws Exception {
		setConfidential(_p1, "s1");
		String script = filterProjects(
			"(" + BUDGET + " > 50 and " + CONFIDENTIAL + ".stringStartsWith('s')) or " + BUDGET + " > 150");

		SearchExpression interpreted = UpdateSecurity.disableSecurity(QueryExecutor.resolve(search(script)));
		SearchExpression compiled = QueryExecutor.compileExpr(kb(), model(), interpreted);
		assertTrue(hasDatabaseCondition(compiled, script));

		becomeUser(_user);
		assertEquals(set(_p1, _p2), asSet(executeUnsecured(interpreted)));
		assertEquals(set(_p1, _p2), asSet(executeUnsecured(compiled)));
	}

	private static Object executeUnsecured(SearchExpression expr) {
		QueryExecutor executor = QueryExecutor.executor(kb(), model(), expr);
		executor.disableSecurity();
		return executor.execute();
	}

	/**
	 * Sets {@code Project#confidential} of the given project in a committed transaction of its own.
	 */
	private void setConfidential(TLObject project, String value) {
		try (Transaction tx = beginTx()) {
			project.tUpdateByName("confidential", value);
			tx.commit();
		}
	}

	private static final String UPDATE_BUDGET = "p -> $p.set(`TestTLScriptSecurity:Project#budget`, 999)";

	private static final String ADD_MEMBER = "p -> e -> $p.add(`TestTLScriptSecurity:Project#members`, $e)";

	private static final String REMOVE_MEMBER = "p -> e -> $p.remove(`TestTLScriptSecurity:Project#members`, $e)";

	private static final String DELETE = "p -> $p.delete()";

	/**
	 * {@code set(...)} (Update) succeeds for the responsible's account (ProjectResponsible grants
	 * write, see the test configuration).
	 */
	public void testUpdateAllowedForResponsible() throws Exception {
		becomeUser(_user);
		try (Transaction tx = beginTx()) {
			execute(search(UPDATE_BUDGET), _p1);
			tx.commit();
		}
		assertEquals(999, ((Number) _p1.tValueByName("budget")).intValue());
	}

	/**
	 * An operation that reads a denied value after it has already written is aborted by the
	 * {@link ReadDenied} signal; rolling back the transaction discards the writes done so far.
	 * The central error handling reports the signal as user error "no read permission", not as
	 * internal error.
	 */
	public void testOperationRollsBackOnDenied() throws Exception {
		setConfidential(_p1, "s1");
		setConfidential(_p2, "s2");
		becomeUser(_user);
		SearchExpression operation = search("all(`TestTLScriptSecurity:Project`).foreach(p -> {"
			+ "$p.set(`TestTLScriptSecurity:Project#budget`, 1); "
			+ "$p.get(`TestTLScriptSecurity:Project#confidential`);})");
		try (Transaction tx = beginTx()) {
			assertReadDenied(() -> execute(operation));
			// The project iterated first was written before the denied read aborted the operation.
			assertTrue(((Number) _p1.tValueByName("budget")).intValue() == 1
				|| ((Number) _p2.tValueByName("budget")).intValue() == 1);
			tx.rollback();
		}
		assertEquals(100, ((Number) _p1.tValueByName("budget")).intValue());
		assertEquals(200, ((Number) _p2.tValueByName("budget")).intValue());

		assertFalse(ErrorReporting.isInternalError(ReadDenied.INSTANCE));
		I18NRuntimeException reported = ErrorReporting.toReportable(ReadDenied.INSTANCE);
		assertFalse(ErrorReporting.isInternalError(reported));
		assertEquals(com.top_logic.model.search.expr.I18NConstants.ERROR_READ_DENIED, reported.getErrorKey());
	}

	/**
	 * {@code set(...)} (Update) is denied for a user without any role on the object (WRITE check).
	 */
	public void testUpdateDeniedForNonReader() {
		becomeUser(_other);
		assertPermissionDenied(() -> {
			try (Transaction tx = beginTx()) {
				execute(search(UPDATE_BUDGET), _p1);
				tx.commit();
			}
		});
	}

	/**
	 * Combined allowed-then-denied update in a single method: the reader first performs and commits
	 * an allowed write to the project, and afterwards a write by an unrelated, roleless user must
	 * still be denied.
	 *
	 * <p>
	 * This is a regression test for a {@code PersonRoleCache} staleness bug: the per-interaction role
	 * computation cache in {@code StorageAccessManager} was reused after the current person was
	 * switched (via {@link #becomeUser(Person)}), so it reported the previous user's roles for the new
	 * user, wrongly allowing the second write. The cache is now rebuilt when the current person
	 * changes (see {@code StorageAccessManager.getRoleComputation}).
	 * </p>
	 */
	public void testUpdatePermission() throws Exception {
		// The responsible's account may update the project (ProjectResponsible grants write).
		becomeUser(_user);
		try (Transaction tx = beginTx()) {
			execute(search(UPDATE_BUDGET), _p1);
			tx.commit();
		}
		assertEquals(999, ((Number) _p1.tValueByName("budget")).intValue());

		// The unrelated, roleless user must still be denied to write after the reader's commit.
		becomeUser(_other);
		assertPermissionDenied(() -> {
			try (Transaction tx = beginTx()) {
				execute(search(UPDATE_BUDGET), _p1);
				tx.commit();
			}
		});
	}

	/**
	 * {@code remove(...)} succeeds for the responsible's account (ProjectResponsible grants write),
	 * {@code add(...)} succeeds as long as the added employee is discoverable for the actor.
	 * Editing {@code members} cannot revoke the actor's own grant, which comes from
	 * {@code responsible}.
	 *
	 * <p>
	 * The responsible does not discover employees, therefore the new member is added by an
	 * administrator first. Adding that employee as the responsible is denied (R5 of the Discover
	 * specification: a new reference target must be discoverable).
	 * </p>
	 */
	public void testAddRemoveAllowedForResponsible() throws Exception {
		becomeUser(_user);
		assertPermissionDenied(() -> {
			try (Transaction tx = beginTx()) {
				execute(search(ADD_MEMBER), _p1, _e1);
				tx.commit();
			}
		});

		becomeUser(_root);
		try (Transaction tx = beginTx()) {
			execute(search(ADD_MEMBER), _p1, _e1);
			tx.commit();
		}
		assertTrue(members(_p1).contains(_e1));

		becomeUser(_user);
		try (Transaction tx = beginTx()) {
			execute(search(REMOVE_MEMBER), _p1, _e1);
			tx.commit();
		}
		assertFalse(members(_p1).contains(_e1));
	}

	/**
	 * {@code add(...)} is denied for a user without any role on the object (WRITE check).
	 */
	public void testAddDeniedForNonReader() {
		becomeUser(_other);
		assertPermissionDenied(() -> {
			try (Transaction tx = beginTx()) {
				execute(search(ADD_MEMBER), _p1, _e1);
				tx.commit();
			}
		});
	}

	/**
	 * {@code delete()} (DeleteObject) succeeds for the responsible's account (ProjectResponsible
	 * grants delete, see the test configuration).
	 */
	public void testDeleteAllowedForResponsible() throws Exception {
		becomeUser(_user);
		try (Transaction tx = beginTx()) {
			execute(search(DELETE), _p2);
			tx.commit();
		}
		assertFalse(_p2.tValid());
	}

	/**
	 * {@code delete()} (DeleteObject) is denied for a user without any role on the object (DELETE
	 * check).
	 */
	public void testDeleteDeniedForNonReader() {
		becomeUser(_other);
		assertPermissionDenied(() -> {
			try (Transaction tx = beginTx()) {
				execute(search(DELETE), _p1);
				tx.commit();
			}
		});
		assertTrue("Denied deletion must not remove the object.", _p1.tValid());
	}

	/**
	 * A member's account holds {@code ProjectReader}, which grants read only: it may read the project
	 * it is a member of, but writing and deleting it is denied.
	 */
	public void testReadOnlyMemberCannotWrite() throws Exception {
		QueryExecutor allProjects =
			QueryExecutor.compile(kb(), model(), search("all(`TestTLScriptSecurity:Project`)"));

		becomeUser(_reader);
		// _reader is a member of p1 only, so it may read p1 but not p2.
		assertEquals(set(_p1), asSet(allProjects.execute()));

		// ProjectReader has no write grant: updating the project is denied.
		assertPermissionDenied(() -> {
			try (Transaction tx = beginTx()) {
				execute(search(UPDATE_BUDGET), _p1);
				tx.commit();
			}
		});

		// ProjectReader has no delete grant: deleting the project is denied.
		assertPermissionDenied(() -> {
			try (Transaction tx = beginTx()) {
				execute(search(DELETE), _p1);
				tx.commit();
			}
		});
		assertTrue("Denied deletion must not remove the object.", _p1.tValid());
	}

	/**
	 * {@code referers(...)} respects the read access to the base object: if the object is not
	 * readable, looking up its referrers is a denied read and throws {@link ReadDenied}.
	 */
	public void testReferersRespectsReadAccess() throws Exception {
		// e1 is the responsible of p1.
		String referers = "e -> $e.referers(`TestTLScriptSecurity:Project#responsible`)";

		// The user cannot read the employee, so its referrers are not disclosed: the lookup is a denied
		// read and throws the read-denied signal (it formerly delivered the empty set).
		becomeUser(_user);
		assertReadDenied(() -> execute(search(referers), _e1));

		// An administrator sees the referrers.
		becomeUser(_root);
		assertEquals(set(_p1), asSet(execute(search(referers), _e1)));
	}

	/**
	 * Object creation ({@code new(...)}) is denied for a user without a CREATE role on the (global)
	 * security root &ndash; create condition 1 with the security root as context, because a top-level
	 * {@code new(...)} has no composition parent.
	 */
	public void testCreateObjectDeniedForRoleless() {
		becomeUser(_other);
		assertPermissionDenied(() -> {
			try (Transaction tx = beginTx()) {
				execute(search("new(`TestTLScriptSecurity:Employee`)"));
				tx.rollback();
			}
		});
	}

	/**
	 * An administrator bypasses the create check and may create instances.
	 */
	public void testCreateObjectAllowedForAdmin() throws Exception {
		becomeUser(_root);
		try (Transaction tx = beginTx()) {
			Object created = execute(search("new(`TestTLScriptSecurity:Employee`)"));
			assertTrue(created instanceof TLObject);
			assertEquals("Employee", ((TLObject) created).tType().getName());
			tx.rollback();
		}
	}

	/**
	 * {@code copy()} is a shortcut for {@code new(type)..set(attr, $orig.get(attr))..}. On the write
	 * side, allocating a copy requires the CREATE permission on the copied type (mirroring
	 * {@code new(type)}): an administrator may copy, a user without the CREATE right on the top-level
	 * type may not.
	 */
	public void testCopyRequiresCreatePermission() throws Exception {
		// Admin bypasses the create check -> faithful copy.
		becomeUser(_root);
		try (Transaction tx = beginTx()) {
			TLObject adminCopy = (TLObject) execute(search("p -> $p.copy()"), _p1);
			assertEquals(100, ((Number) adminCopy.tValueByName("budget")).intValue());
			tx.rollback();
		}

		// A user without the CREATE right on the (top-level) Project type may not copy it, mirroring
		// new(Project): allocating the copy is denied (create condition 1 against the security root).
		becomeUser(_other);
		assertDenied(ERROR_CREATE_PERMISSION_DENIED__TYPE, () -> {
			try (Transaction tx = beginTx()) {
				execute(search("p -> $p.copy()"), _p1);
				tx.rollback();
			}
		});
	}

	/**
	 * Persisting a transient object with {@code copy(transient: false)} creates the object: it
	 * requires the CREATE permission on the type and is refused with the create message, not the
	 * copy message.
	 */
	public void testPersistTransientRequiresCreatePermission() throws Exception {
		String script = "new(`TestTLScriptSecurity:Project`, transient: true).copy(transient: false)";

		// Admin bypasses the create check -> the transient object is persisted.
		becomeUser(_root);
		try (Transaction tx = beginTx()) {
			TLObject persisted = (TLObject) execute(search(script));
			assertFalse(persisted.tTransient());
			assertEquals("Project", persisted.tType().getName());
			tx.rollback();
		}

		// A user without the CREATE right on the (top-level) Project type may not persist it.
		becomeUser(_other);
		assertDenied(ERROR_PERSIST_PERMISSION_DENIED__TYPE, () -> {
			try (Transaction tx = beginTx()) {
				execute(search(script));
				tx.rollback();
			}
		});
	}

	/**
	 * {@code canRead(...)} reports the read access without failing or filtering: the responsible's
	 * account may read both projects.
	 */
	public void testCanReadForResponsible() throws Exception {
		becomeUser(_user);
		assertTrue((Boolean) execute(search("p -> canRead($p)"), _p1));
		assertTrue((Boolean) execute(search("p -> canRead($p)"), _p2));
	}

	/**
	 * {@code canRead(...)} for a member (ProjectReader on its project only): {@code p1} readable,
	 * {@code p2} not.
	 */
	public void testCanReadForMember() throws Exception {
		becomeUser(_reader);
		assertTrue((Boolean) execute(search("p -> canRead($p)"), _p1));
		assertFalse((Boolean) execute(search("p -> canRead($p)"), _p2));
	}

	/**
	 * {@code canRead(...)} is {@code false} for a roleless user (deny-by-default), instead of
	 * throwing.
	 */
	public void testCanReadDeniedForRoleless() throws Exception {
		becomeUser(_other);
		assertFalse((Boolean) execute(search("p -> canRead($p)"), _p1));
	}

	/**
	 * {@code canWrite(...)} distinguishes the responsible (write granted) from a read-only member.
	 */
	public void testCanWrite() throws Exception {
		becomeUser(_user);
		assertTrue((Boolean) execute(search("p -> canWrite($p)"), _p1));

		becomeUser(_reader);
		assertFalse((Boolean) execute(search("p -> canWrite($p)"), _p1));
	}

	/**
	 * {@code canDelete(...)} distinguishes the responsible (delete granted) from a read-only member.
	 */
	public void testCanDelete() throws Exception {
		becomeUser(_user);
		assertTrue((Boolean) execute(search("p -> canDelete($p)"), _p1));

		becomeUser(_reader);
		assertFalse((Boolean) execute(search("p -> canDelete($p)"), _p1));
	}

	/**
	 * {@code canWriteAttribute(...)} lets a script check write access to an attribute up-front, so it
	 * can branch instead of running into the {@code set(...)} permission exception.
	 */
	public void testCanWriteAttribute() throws Exception {
		String script = "p -> canWriteAttribute($p, `TestTLScriptSecurity:Project#budget`)";

		becomeUser(_user);
		assertTrue((Boolean) execute(search(script), _p1));

		becomeUser(_reader);
		assertFalse((Boolean) execute(search(script), _p1));
	}

	/**
	 * {@code canReadAttribute(...)} follows the type-level read access: the member may read
	 * attributes of {@code p1} (its project) but not of {@code p2}.
	 */
	public void testCanReadAttribute() throws Exception {
		String script = "p -> canReadAttribute($p, `TestTLScriptSecurity:Project#name`)";

		becomeUser(_reader);
		assertTrue((Boolean) execute(search(script), _p1));
		assertFalse((Boolean) execute(search(script), _p2));
	}

	/**
	 * {@code canCreate(...)} checks the write access to the composition context (adding to
	 * {@code members}): allowed for the responsible, denied for the read-only member.
	 */
	public void testCanCreate() throws Exception {
		String script = "p -> canCreate($p, `TestTLScriptSecurity:Project#members`)";

		becomeUser(_user);
		assertTrue((Boolean) execute(search(script), _p1));

		becomeUser(_reader);
		assertFalse((Boolean) execute(search(script), _p1));
	}

	/**
	 * {@code canCreate(...)} with an explicit type checks the create right on that specialization of
	 * the reference's target type: the responsible may create an {@code Employee} in {@code members},
	 * but not an {@code ExternalEmployee}, whose create right is revoked.
	 */
	public void testCanCreateSpecialization() throws Exception {
		String employee = "p -> canCreate($p, `TestTLScriptSecurity:Project#members`, `TestTLScriptSecurity:Employee`)";
		String external =
			"p -> canCreate($p, `TestTLScriptSecurity:Project#members`, `TestTLScriptSecurity:ExternalEmployee`)";

		becomeUser(_user);
		assertTrue((Boolean) execute(search(employee), _p1));
		assertFalse((Boolean) execute(search(external), _p1));

		ModelAccessRights accessRights = ModelAccessRights.getInstance();
		TLStructuredTypePart members = part(PROJECT, "members");
		TLClass externalType = (TLClass) TLModelUtil.findType("TestTLScriptSecurity:ExternalEmployee");
		assertTrue(accessRights.isAllowedCreate(_user, _p1, members));
		assertFalse(accessRights.isAllowedCreate(_user, _p1, members, externalType));
	}

	/**
	 * {@code canCreate(...)} with a type that is not compatible with the reference's target type
	 * fails with a {@link TopLogicException}.
	 */
	public void testCanCreateIncompatibleType() throws Exception {
		String script = "p -> canCreate($p, `TestTLScriptSecurity:Project#members`, `TestTLScriptSecurity:Project`)";

		becomeUser(_user);
		try {
			execute(search(script), _p1);
			fail("Incompatible type must be rejected.");
		} catch (TopLogicException ex) {
			// Expected.
		}
	}

	/**
	 * {@code canExecute(...)} checks an operation referenced by its command group id (here the
	 * built-in {@code Delete}): allowed for the responsible, denied for the read-only member.
	 */
	public void testCanExecute() throws Exception {
		String script = "p -> canExecute($p, \"" + SimpleBoundCommandGroup.DELETE_NAME + "\")";

		becomeUser(_user);
		assertTrue((Boolean) execute(search(script), _p1));

		becomeUser(_reader);
		assertFalse((Boolean) execute(search(script), _p1));
	}

	/**
	 * {@code canExecute(...)} with an unknown operation name fails with a {@link TopLogicException}.
	 */
	public void testCanExecuteUnknownOperation() {
		becomeUser(_user);
		try {
			execute(search("p -> canExecute($p, \"NoSuchOperation\")"), _p1);
			fail("Expected a failure for an unknown operation.");
		} catch (Throwable ex) {
			if (!hasCause(ex, TopLogicException.class)) {
				throw new AssertionError("Expected a TopLogicException for an unknown operation, but got: " + ex, ex);
			}
		}
	}

	/**
	 * The functions declare named parameters (via their {@code ArgumentDescriptor}), so they can be
	 * called with named arguments.
	 */
	public void testNamedArguments() throws Exception {
		becomeUser(_user);
		assertTrue((Boolean) execute(search("p -> canRead(object: $p)"), _p1));
		assertTrue((Boolean) execute(
			search("p -> canWriteAttribute(object: $p, attribute: `TestTLScriptSecurity:Project#budget`)"), _p1));
		assertTrue((Boolean) execute(
			search("p -> canExecute(object: $p, operation: \"" + SimpleBoundCommandGroup.DELETE_NAME + "\")"), _p1));

		becomeUser(_reader);
		assertFalse((Boolean) execute(
			search("p -> canWriteAttribute(object: $p, attribute: `TestTLScriptSecurity:Project#budget`)"), _p1));
	}

	/**
	 * Instance-level checks are skipped for not-yet-committed objects (their roles are only computed
	 * at commit), while committed objects are checked normally.
	 */
	public void testUncommittedObjectExemptFromInstanceChecks() {
		becomeUser(_other);
		ModelAccessRights accessRights = ModelAccessRights.getInstance();

		// A committed object is checked: the roleless user may neither write nor delete it.
		assertFalse(accessRights.isAllowed(_other, _p1, SimpleBoundCommandGroup.WRITE));
		assertFalse(accessRights.isAllowed(_other, _p1, SimpleBoundCommandGroup.DELETE));

		try (Transaction tx = beginTx()) {
			// A freshly created, not-yet-committed object is exempt (no computed roles yet).
			TLObject fresh = newObject("Project");
			assertTrue(accessRights.isAllowed(_other, fresh, SimpleBoundCommandGroup.WRITE));
			assertTrue(accessRights.isAllowed(_other, fresh, SimpleBoundCommandGroup.DELETE));
			assertTrue(accessRights.isReadAllowed(_other, fresh));
			tx.rollback();
		}
	}

	/**
	 * A computed attribute has definer's-rights semantics: its computation does not apply the
	 * current user's security, but reading the computed attribute itself is still gated by its own
	 * read grant.
	 *
	 * <p>
	 * {@code Project#runningCosts} collects the responsible and all members into a set and sums
	 * their salaries. Employees are not readable for non-administrative users, yet the responsible
	 * (who may read the project) still obtains the total through the derived attribute &ndash; the
	 * computation ignores the user's inability to read {@code Employee}. For a user who may not read
	 * the project at all, the read of the derived attribute is denied at the type level and throws
	 * {@link ReadDenied}.
	 * </p>
	 */
	public void testDerivedAttributeUsesDefinerRights() throws Exception {
		String script = "p -> $p.get(`TestTLScriptSecurity:Project#runningCosts`)";

		// responsible e1 (2000) + member m1 (300) = 2300, although the user must not read Employee.
		becomeUser(_user);
		assertEquals(2300, ((Number) execute(search(script), _p1)).intValue());

		becomeUser(_other);
		// A denied read throws the read-denied signal (it formerly delivered null).
		assertReadDenied(() -> execute(search(script), _p1));
	}

	/**
	 * A transient object is never persisted and is exempt from instance-level checks, exactly like a
	 * not-yet-committed persistent object: a roleless user may set/read/delete its attributes.
	 */
	public void testTransientObjectExemptFromInstanceChecks() throws Exception {
		becomeUser(_other);
		ModelAccessRights accessRights = ModelAccessRights.getInstance();
		TLClass projectType = (TLClass) TLModelUtil.findType("TestTLScriptSecurity:Project");
		com.top_logic.model.TLStructuredTypePart budget = projectType.getPart("budget");
		TLObject transientProject =
			com.top_logic.model.impl.TransientObjectFactory.INSTANCE.createObject(projectType, null);

		assertTrue(accessRights.isAllowed(_other, transientProject, budget, SimpleBoundCommandGroup.WRITE));
		assertTrue(accessRights.isAllowed(_other, transientProject, SimpleBoundCommandGroup.DELETE));
		assertTrue(accessRights.isReadAllowed(_other, transientProject, budget));
	}

	/**
	 * An attribute-level grant that is present but lists no roles denies the operation for every
	 * role, overriding the (passed) class-level grant. Only a bypassing super-user is unaffected.
	 *
	 * <p>
	 * {@code Project#secret} has an empty {@code Write} grant (see the test config). The responsible
	 * ({@code _user}) holds the class-level read and write rights on {@code Project}, yet may not
	 * write {@code secret}. Attributes without such a deny ({@code budget}, {@code name}) stay
	 * governed by the class level.
	 * </p>
	 */
	public void testAttributeDeniedForAllRoles() throws Exception {
		ModelAccessRights accessRights = ModelAccessRights.getInstance();
		TLStructuredTypePart secret = part(PROJECT, SECRET);
		TLStructuredTypePart budget = part(PROJECT, "budget");
		TLStructuredTypePart name = part(PROJECT, "name");

		becomeUser(_user);
		// Denied for the responsible, although the class grants write.
		assertFalse("An empty grant denies the operation for every role.",
			accessRights.isAllowed(_user, _p1, secret, SimpleBoundCommandGroup.WRITE));
		// Attributes without a deny stay governed by the class level (responsible: read + write).
		assertTrue("An attribute without a grant follows the class decision.",
			accessRights.isAllowed(_user, _p1, budget, SimpleBoundCommandGroup.WRITE));
		assertTrue("An attribute without a grant follows the class decision.",
			accessRights.isReadAllowed(_user, _p1, name));

		// A bypassing super-user (system context) is unaffected by the attribute deny.
		ThreadContext.inSystemContext(TestTLScriptSecurity.class, () -> {
			assertTrue(ThreadContext.isSecurityBypassed());
			assertTrue("A system context bypasses the attribute deny.",
				accessRights.isAllowed(null, _p1, secret, SimpleBoundCommandGroup.WRITE));
		});

		// A bypassing super-user is unaffected by the attribute deny.
		becomeUser(_root);
		assertTrue("A super-user bypasses the attribute deny.",
			accessRights.isAllowed(_root, _p1, secret, SimpleBoundCommandGroup.WRITE));
	}

	/**
	 * The application configuration layer appends a read grant for {@link #ROLE_AUDITOR} to the
	 * rules the framework layer declares for {@code Project}, so a user holding that role may read
	 * a project although the framework layer does not know the role at all.
	 */
	public void testAddedRoleMayRead() throws Exception {
		assertTrue("The role added by the application layer must be allowed to read a project.",
			allowedRoleNames(PROJECT, SimpleBoundCommandGroup.READ).contains(ROLE_AUDITOR));

		becomeUser(_auditor);
		assertTrue("The auditor holds the added role on the project and must therefore read it.",
			ModelAccessRights.getInstance().isReadAllowed(_auditor, _p1));
	}

	/**
	 * The scenario of the ticket: adding a role in the application configuration layer must not
	 * drop the roles the framework layer granted. All roles of both layers keep the read right on
	 * {@code Project}, and both users of the framework layer still read their project.
	 */
	public void testAddedRoleKeepsFrameworkRoles() throws Exception {
		assertEquals("The application layer must add to the read roles of the framework layer, not replace them.",
			set(ROLE_RESPONSIBLE, ROLE_READER, ROLE_AUDITOR, ROLE_VIEWER),
			allowedRoleNames(PROJECT, SimpleBoundCommandGroup.READ));

		ModelAccessRights accessRights = ModelAccessRights.getInstance();

		becomeUser(_user);
		assertTrue("The responsible of the framework layer must still read the project.",
			accessRights.isReadAllowed(_user, _p1));

		becomeUser(_reader);
		assertTrue("The reader of the framework layer must still read the project.",
			accessRights.isReadAllowed(_reader, _p1));
	}

	/**
	 * The application layer grants the added role the read operation only, so it obtains neither
	 * the write nor the delete right the framework layer reserves for {@link #ROLE_RESPONSIBLE}.
	 */
	public void testAddedRoleHasNoWrite() throws Exception {
		assertEquals("The write right must stay with the role of the framework layer.",
			set(ROLE_RESPONSIBLE), allowedRoleNames(PROJECT, SimpleBoundCommandGroup.WRITE));
		assertEquals("The delete right must stay with the role of the framework layer.",
			set(ROLE_RESPONSIBLE), allowedRoleNames(PROJECT, SimpleBoundCommandGroup.DELETE));

		ModelAccessRights accessRights = ModelAccessRights.getInstance();

		becomeUser(_auditor);
		assertFalse("The auditor must not write the project it may read.",
			accessRights.isAllowed(_auditor, _p1, SimpleBoundCommandGroup.WRITE));
		assertFalse("The auditor must not delete the project it may read.",
			accessRights.isAllowed(_auditor, _p1, SimpleBoundCommandGroup.DELETE));
	}

	/**
	 * A revocation naming a single role removes exactly that role: {@code SpecialProject} receives
	 * the read right of both framework roles from its generalization {@code Project}, and the
	 * application layer revokes it for {@link #ROLE_READER} alone. The reader therefore reads a
	 * project but not a special project, while the responsible reads both.
	 */
	public void testRevokeOfOneOfTwoRoles() throws Exception {
		assertEquals("Exactly the revoked role must be missing on the specialization.",
			set(ROLE_RESPONSIBLE, ROLE_AUDITOR), allowedRoleNames(SPECIAL_PROJECT, SimpleBoundCommandGroup.READ));
		assertTrue("A revocation on the specialization must not affect the general type.",
			allowedRoleNames(PROJECT, SimpleBoundCommandGroup.READ).contains(ROLE_READER));

		ModelAccessRights accessRights = ModelAccessRights.getInstance();

		becomeUser(_reader);
		assertTrue("Test premise: the reader holds its role on the special project, too.",
			heldRoleNames(_reader, _sp1).contains(ROLE_READER));
		assertTrue("The reader holds its role on the project and may read it.",
			accessRights.isReadAllowed(_reader, _p1));
		assertFalse("The reader holds its role on the special project, but the read right was revoked.",
			accessRights.isReadAllowed(_reader, _sp1));

		becomeUser(_specResponsible);
		assertTrue("The responsible keeps the read right on the special project.",
			accessRights.isReadAllowed(_specResponsible, _sp1));
	}

	/**
	 * A revocation without roles drops the whole operation entry of an attribute: the framework
	 * layer denies reading and writing {@code Project#secret} for every role, the application layer
	 * revokes the read entry. Reading the attribute is then decided by the class alone, while
	 * writing stays denied for everybody.
	 */
	public void testRevokeWithoutRolesOnAttribute() throws Exception {
		ModelAccessRights accessRights = ModelAccessRights.getInstance();
		TLStructuredTypePart secret = part(PROJECT, SECRET);

		becomeUser(_user);
		assertTrue("Without an attribute entry, the class decision applies: the responsible may read.",
			accessRights.isReadAllowed(_user, _p1, secret));
		assertFalse("The write entry of the framework layer is untouched and denies for every role.",
			accessRights.isAllowed(_user, _p1, secret, SimpleBoundCommandGroup.WRITE));

		becomeUser(_reader);
		assertTrue("The reader may read the project and therefore its attribute.",
			accessRights.isReadAllowed(_reader, _p1, secret));

		becomeUser(_other);
		assertFalse("A user without a role on the project may not read the attribute either.",
			accessRights.isReadAllowed(_other, _p1, secret));
	}

	/**
	 * A grant following a revocation allows the operation again: the application layer revokes the
	 * delete right of {@link #ROLE_RESPONSIBLE} on {@code SpecialProject} and grants it again later
	 * in the same rule sequence, so the responsible may still delete a special project.
	 */
	public void testGrantAfterRevoke() throws Exception {
		assertEquals("The grant following the revocation must restore the role.",
			set(ROLE_RESPONSIBLE), allowedRoleNames(SPECIAL_PROJECT, SimpleBoundCommandGroup.DELETE));

		becomeUser(_specResponsible);
		assertTrue("A delete right revoked and granted again must be effective.",
			ModelAccessRights.getInstance().isAllowed(_specResponsible, _sp1, SimpleBoundCommandGroup.DELETE));
	}

	/**
	 * A revocation that no grant follows takes the operation away: the application layer revokes the
	 * write right of {@link #ROLE_RESPONSIBLE} on {@code SpecialProject} only, so the responsible
	 * writes a project but not a special project.
	 */
	public void testRevokeWithoutLaterGrant() throws Exception {
		assertEquals("No role may write a special project.",
			set(), allowedRoleNames(SPECIAL_PROJECT, SimpleBoundCommandGroup.WRITE));
		assertEquals("The general type keeps its write role.",
			set(ROLE_RESPONSIBLE), allowedRoleNames(PROJECT, SimpleBoundCommandGroup.WRITE));

		ModelAccessRights accessRights = ModelAccessRights.getInstance();

		becomeUser(_specResponsible);
		assertTrue("Test premise: the responsible holds its role on the special project, too.",
			heldRoleNames(_specResponsible, _sp1).contains(ROLE_RESPONSIBLE));
		assertTrue("The responsible may write a project.",
			accessRights.isAllowed(_specResponsible, _p1, SimpleBoundCommandGroup.WRITE));
		assertFalse("The responsible must not write a special project.",
			accessRights.isAllowed(_specResponsible, _sp1, SimpleBoundCommandGroup.WRITE));
	}

	/**
	 * The inherit flag of a rule decides whether it reaches a specialization: the read grant of the
	 * application layer for {@link #ROLE_AUDITOR} is inherited and therefore holds for
	 * {@code SpecialProject}, while the read grant for {@link #ROLE_VIEWER} is not inherited and
	 * applies to {@code Project} alone. Both users hold their role on both objects, so only the
	 * flag makes the difference.
	 */
	public void testInheritedAndNonInheritedGrant() throws Exception {
		Set<String> specialReadRoles = allowedRoleNames(SPECIAL_PROJECT, SimpleBoundCommandGroup.READ);
		assertTrue("An inherited grant must reach the specialization.",
			specialReadRoles.contains(ROLE_AUDITOR));
		assertFalse("A grant that is not inherited must not reach the specialization.",
			specialReadRoles.contains(ROLE_VIEWER));

		ModelAccessRights accessRights = ModelAccessRights.getInstance();

		becomeUser(_auditor);
		assertTrue("The auditor may read a project.", accessRights.isReadAllowed(_auditor, _p1));
		assertTrue("The inherited grant lets the auditor read a special project, too.",
			accessRights.isReadAllowed(_auditor, _sp1));

		becomeUser(_viewer);
		assertTrue("Test premise: the viewer holds its role on the special project, too.",
			heldRoleNames(_viewer, _sp1).contains(ROLE_VIEWER));
		assertTrue("The viewer may read a project.", accessRights.isReadAllowed(_viewer, _p1));
		assertFalse("The grant of the viewer must not reach the specialization.",
			accessRights.isReadAllowed(_viewer, _sp1));
	}

	/**
	 * The names of the roles the {@link SecurityConfigurationService} allows to perform the given
	 * operation on the given type of the test model.
	 */
	private Set<String> allowedRoleNames(String typeName, BoundCommandGroup operation) {
		Set<String> result = new HashSet<>();
		for (BoundedRole role : ModelAccessRights.getInstance().getAllowedRoles(type(typeName), operation)) {
			result.add(role.getName());
		}
		return result;
	}

	private TLClass type(String typeName) {
		return (TLClass) TLModelUtil.findType(MODULE + ":" + typeName);
	}

	/**
	 * The names of the roles the given person holds on the given object, as computed by the role
	 * rules.
	 */
	private Set<String> heldRoleNames(Person person, TLObject object) {
		Set<String> result = new HashSet<>();
		for (BoundRole role : AccessManager.getInstance().getRoles(person, (BoundObject) object)) {
			result.add(role.getName());
		}
		return result;
	}

	/**
	 * An object of a type without security is accessible for everybody, including its attribute
	 * values and the creation of such an object.
	 *
	 * <p>
	 * {@code UnsecuredData} is declared without security and has no grant at all (see the test
	 * config). Therefore a user without any role may read, write and delete the object as well as
	 * {@code UnsecuredData#data}, and may create objects of that type. The same user has no access
	 * to an access controlled type without a matching grant.
	 * </p>
	 */
	public void testTypeWithoutSecurityAccessibleForEverybody() throws Exception {
		ModelAccessRights accessRights = ModelAccessRights.getInstance();
		TLClass unsecuredType = (TLClass) TLModelUtil.findType("TestTLScriptSecurity:UnsecuredData");
		TLStructuredTypePart data = part("UnsecuredData", "data");
		TLStructuredTypePart budget = part("Project", "budget");

		TLObject unsecured;
		try (Transaction tx = beginTx()) {
			unsecured = newObject("UnsecuredData");
			unsecured.tUpdateByName("data", "some unsecured value");
			tx.commit();
		}

		assertTrue(accessRights.isWithoutSecurity(unsecuredType));

		becomeUser(_other);
		// The attribute values.
		assertTrue(accessRights.isReadAllowed(_other, unsecured, data));
		assertTrue(accessRights.isAllowed(_other, unsecured, data, SimpleBoundCommandGroup.WRITE));
		// The object itself.
		assertTrue(accessRights.isReadAllowed(_other, unsecured));
		assertTrue(accessRights.isAllowed(_other, unsecured, SimpleBoundCommandGroup.WRITE));
		assertTrue(accessRights.isAllowed(_other, unsecured, SimpleBoundCommandGroup.DELETE));
		// The creation of such an object. Note: The cast selects the type-based overload, since a
		// TLClass is a TLObject, too.
		assertTrue(accessRights.isAllowedCreate(_other, unsecuredType, (TLObject) null));
		// The type is reported as accessible, although no rights are configured for it.
		assertTrue(accessRights.getAccessibleTypes(_other, SimpleBoundCommandGroup.READ)
			.contains(unsecuredType));

		// An access controlled type without a matching grant stays inaccessible.
		assertFalse(accessRights.isReadAllowed(_other, _p1, budget));
		assertFalse(accessRights.isAllowed(_other, _p1, SimpleBoundCommandGroup.WRITE));
	}

	/**
	 * A specialization of a type without security is without security, too.
	 *
	 * <p>
	 * {@code UnsecuredDataSub} specializes {@code UnsecuredData}, which is declared without
	 * security, and has no own configuration entry (see the test config), yet its objects are
	 * accessible for a user without any role.
	 * </p>
	 */
	public void testSpecializationOfTypeWithoutSecurityIsWithoutSecurity() throws Exception {
		ModelAccessRights accessRights = ModelAccessRights.getInstance();
		TLStructuredTypePart data = part("UnsecuredData", "data");

		TLObject sub;
		try (Transaction tx = beginTx()) {
			sub = newObject("UnsecuredDataSub");
			tx.commit();
		}

		assertTrue(accessRights
			.isWithoutSecurity((TLClass) TLModelUtil.findType("TestTLScriptSecurity:UnsecuredDataSub")));

		becomeUser(_other);
		assertTrue(accessRights.isReadAllowed(_other, sub, data));
		assertTrue(accessRights.isAllowed(_other, sub, data, SimpleBoundCommandGroup.WRITE));
		assertTrue(accessRights.isAllowed(_other, sub, SimpleBoundCommandGroup.DELETE));
	}

	/**
	 * A currency is a persistent object like any other: without a role granted on its type, a
	 * non-administrative user may neither read, nor write, nor delete it.
	 */
	public void testCurrencyDeniedWithoutRole() throws Exception {
		Currency currency;
		try (Transaction tx = beginTx()) {
			currency = Currency.createCurrency("TSA", 1);
			tx.commit();
		}

		becomeUser(_other);
		assertFalse((Boolean) execute(search("c -> canRead($c)"), currency));
		assertFalse((Boolean) execute(search("c -> canWrite($c)"), currency));
		assertFalse((Boolean) execute(search("c -> canDelete($c)"), currency));
	}

	/**
	 * A role held on the security root reaches a currency through the role parent rule of
	 * {@code tl.units}; the grant of the role decides which operations it allows.
	 */
	public void testCurrencyReadableThroughRoleOnSecurityRoot() throws Exception {
		BoundObject securityRoot = BoundHelper.getInstance().getDefaultObject();
		BoundedRole unitReader = BoundedRole.getRoleByName(MODULE + ".UnitReader");
		try (Transaction tx = beginTx()) {
			BoundedRole.assignRole((TLObject) securityRoot, _other, unitReader);
			tx.commit();
		}
		try {
			Currency currency;
			try (Transaction tx = beginTx()) {
				currency = Currency.createCurrency("TSB", 1);
				tx.commit();
			}

			becomeUser(_other);
			assertTrue((Boolean) execute(search("c -> canRead($c)"), currency));
			assertFalse((Boolean) execute(search("c -> canWrite($c)"), currency));
			assertFalse((Boolean) execute(search("c -> canDelete($c)"), currency));

			becomeUser(_reader);
			assertFalse((Boolean) execute(search("c -> canRead($c)"), currency));
		} finally {
			try (Transaction tx = beginTx()) {
				BoundedRole.removeRoleForPerson((TLObject) securityRoot, _other, unitReader);
				tx.commit();
			}
		}
	}

	/**
	 * A revision cannot hold roles, but it is commit metadata without security: a user without any
	 * role reads it and its attributes.
	 */
	public void testRevisionReadableWithoutRole() throws Exception {
		becomeUser(_user);
		Revision revision = (Revision) execute(search("p -> $p.createRevision()"), _p1);
		assertNotNull(revision);
		assertFalse(revision instanceof BoundObject);

		becomeUser(_other);
		assertTrue((Boolean) execute(search("r -> canRead($r)"), revision));
		assertNotNull(execute(search("r -> $r.get(`tl.core:Revision#date`)"), revision));
	}

	/**
	 * The author of a revision is readable only for an administrator and for the author itself,
	 * whereas the other attributes of a revision stay readable for everybody.
	 */
	public void testRevisionAuthorOnlyForAdminAndAuthor() throws Exception {
		becomeUser(_user);
		Revision revision;
		try (Transaction tx = beginTx()) {
			_p1.tUpdateByName("budget", Integer.valueOf(101));
			tx.commit();
			revision = tx.getCommitRevision();
		}
		assertEquals(_user, revision.resolveAuthor());

		ModelAccessRights accessRights = ModelAccessRights.getInstance();
		TLStructuredTypePart author = revision.tType().getPart(Revision.AUTHOR_ATTR);
		TLStructuredTypePart date = revision.tType().getPart(Revision.DATE_ATTR);
		assertTrue(accessRights.isReadAllowed(_user, revision, author));
		assertTrue(accessRights.isReadAllowed(_root, revision, author));
		assertFalse(accessRights.isReadAllowed(_other, revision, author));
		assertTrue(accessRights.isReadAllowed(_other, revision, date));

		becomeUser(_other);
		// A denied read throws the read-denied signal (it formerly delivered null).
		assertReadDenied(() -> execute(search("r -> $r.get(`tl.core:Revision#author`)"), revision));
		assertNotNull(execute(search("r -> $r.get(`tl.core:Revision#date`)"), revision));

		becomeUser(_root);
		assertEquals(_user, execute(search("r -> $r.get(`tl.core:Revision#author`)"), revision));
	}

	/**
	 * A persistent object that cannot hold roles (a knowledge item standing for itself) grants no
	 * role: it is refused for a non-administrative user, on the object and on its attributes, but
	 * stays accessible for a person bypassing the security.
	 */
	public void testPersistentObjectWithoutRolesRefused() throws Exception {
		KnowledgeItem link;
		try (Transaction tx = beginTx()) {
			Currency source = Currency.createCurrency("TSC", 1);
			Currency target = Currency.createCurrency("TSD", 2);
			link = _kb.createAssociation(source.tHandle(), target.tHandle(), EXCHANGE_LINK);
			link.setAttributeValue(EXCHANGE_RATE, Double.valueOf(2));
			link.setAttributeValue(EXCHANGE_DATE, new java.util.Date());
			tx.commit();
		}
		TLObject object = link.getWrapper();
		assertSame(link, object);
		assertFalse(object instanceof BoundObject);

		ModelAccessRights accessRights = ModelAccessRights.getInstance();
		TLStructuredTypePart data = part("UnsecuredData", "data");

		becomeUser(_other);
		assertFalse(accessRights.isAllowed(_other, object, SimpleBoundCommandGroup.READ));
		assertFalse(accessRights.isAllowed(_other, object, SimpleBoundCommandGroup.WRITE));
		assertFalse(accessRights.isAllowed(_other, object, SimpleBoundCommandGroup.DELETE));
		assertFalse(accessRights.isAllowed(_other, object, data, SimpleBoundCommandGroup.READ));

		becomeUser(_root);
		assertTrue(accessRights.isAllowed(_root, object, SimpleBoundCommandGroup.READ));
		assertTrue(accessRights.isAllowed(_root, object, SimpleBoundCommandGroup.DELETE));
	}

	private TLStructuredTypePart part(String className, String partName) {
		return type(className).getPart(partName);
	}

	@SuppressWarnings("unchecked")
	private Collection<? extends TLObject> members(TLObject project) {
		return (Collection<? extends TLObject>) project.tValueByName("members");
	}

	/**
	 * Asserts that the given action fails with a permission-denial {@link TopLogicException} (which
	 * the executor wraps in a {@link RuntimeException}).
	 */
	private void assertPermissionDenied(ThrowingAction action) {
		try {
			action.run();
		} catch (Throwable ex) {
			if (hasCause(ex, TopLogicException.class)) {
				return;
			}
			throw new AssertionError("Expected a permission-denial TopLogicException, but got: " + ex, ex);
		}
		fail("Expected a permission denial, but the operation succeeded.");
	}

	/**
	 * Asserts that the given action fails with a {@link TopLogicException} reporting the given
	 * message.
	 */
	private void assertDenied(ResKey1 expectedMessage, ThrowingAction action) {
		try {
			action.run();
		} catch (Throwable ex) {
			for (Throwable current = ex; current != null; current = current.getCause()) {
				if (current instanceof TopLogicException) {
					assertEquals(expectedMessage.getKey(), ((TopLogicException) current).getErrorKey().getKey());
					return;
				}
			}
			throw new AssertionError("Expected a permission-denial TopLogicException, but got: " + ex, ex);
		}
		fail("Expected a permission denial, but the operation succeeded.");
	}

	private static boolean hasCause(Throwable ex, Class<? extends Throwable> type) {
		for (Throwable current = ex; current != null; current = current.getCause()) {
			if (type.isInstance(current)) {
				return true;
			}
		}
		return false;
	}

	@FunctionalInterface
	private interface ThrowingAction {
		void run() throws Exception;
	}

	public static Test suite() {
		return suite(TestTLScriptSecurity.class,
			AccessManager.Module.INSTANCE,
			TLSecurityDeviceManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			CurrencySystem.Module.INSTANCE);
	}

}
