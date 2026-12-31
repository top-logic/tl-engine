/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr;

import static com.top_logic.model.search.expr.query.QueryExecutor.*;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;

import junit.framework.Test;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.instance.importer.XMLInstanceImporter;
import com.top_logic.model.instance.importer.schema.ObjectsConf;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.interpreter.ConstantFolding;
import com.top_logic.model.search.expr.parser.ParseException;
import com.top_logic.model.search.expr.parser.SearchExpressionParser;
import com.top_logic.model.search.expr.parser.SearchExpressionParserConstants;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.expr.visit.Copy;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Utilities for tests operating on {@link SearchExpression}.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public abstract class AbstractSearchExpressionTest extends BasicTestCase {

	/**
	 * The objects {@link #newObject(String, String)} created; the ones a test kept alive are deleted
	 * afterwards, so that no test sharing the knowledge base sees them.
	 */
	private final List<TLObject> _created = new ArrayList<>();

	@Override
	protected void tearDown() throws Exception {
		for (TLObject object : _created) {
			if (object.tValid()) {
				delete(object);
			}
		}
		_created.clear();
		super.tearDown();
	}

	/**
	 * Creates and commits an object of the given type with the given value of its
	 * <code>name</code> attribute.
	 *
	 * <p>
	 * The object is deleted after the test unless the test deleted it itself.
	 * </p>
	 */
	protected TLObject newObject(String typeName, String name) {
		TLClass type = (TLClass) TLModelUtil.findType(model(), typeName);
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = DynamicModelService.getFactoryFor(type.getModule().getName()).createObject(type);
			result.tUpdateByName("name", name);
			tx.commit();
			_created.add(result);
			return result;
		}
	}

	/**
	 * Whether the test body runs with security checks.
	 *
	 * <p>
	 * A test runs in a system context, in which every access is allowed. A test that asserts
	 * denials or filtered results overrides this method to return <code>true</code>: its body then
	 * runs in a {@link TLContextManager#inPersonContext(Person, ComputationEx2) person context} of
	 * the {@link #initialUser()}, and {@link #becomeUser(Person)} switches the user whose rights are
	 * checked. The fixture created in {@link #setUp()} is not affected.
	 * </p>
	 */
	protected boolean checksSecurity() {
		return false;
	}

	/**
	 * The user whose access rights are checked at the start of a test that
	 * {@link #checksSecurity() checks the security}.
	 *
	 * @return The initial user, or <code>null</code> for a test body that starts without a person.
	 */
	protected Person initialUser() {
		return null;
	}

	@Override
	protected void runTest() throws Throwable {
		if (checksSecurity()) {
			TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(initialUser(), () -> {
				super.runTest();
				return null;
			});
		} else {
			super.runTest();
		}
	}

	/**
	 * Switches the person whose access rights are checked for the rest of the test body.
	 *
	 * <p>
	 * Only allowed in a test that {@link #checksSecurity() checks the security}.
	 * </p>
	 */
	protected static void becomeUser(Person person) {
		assertFalse("A user switch has no effect on the access checks: the test does not check security.",
			ThreadContext.isSecurityBypassed());
		TLContextManager.getSubSession().setPerson(person);
	}

	/**
	 * Deletes the given object in a transaction of its own.
	 */
	protected static void delete(TLObject object) {
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			object.tDelete();
			tx.commit();
		}
	}

	/**
	 * Whether the table of the given object keeps its history.
	 *
	 * <p>
	 * In a knowledge base with versioning disabled, no historic version of an object exists: a
	 * test about historic objects has nothing to test there.
	 * </p>
	 */
	protected static boolean hasHistory(TLObject object) {
		return ((MOClass) object.tTable()).isVersioned();
	}

	protected Object eval(String script, Object... args) throws ParseException {
		SearchExpression expr = search(script);
		return eval(expr, args);
	}

	/**
	 * Evaluates the given expression interpreted and compiled and checks that both evaluations
	 * yield the same result, including the order of the elements of a list.
	 *
	 * @return The result of the compiled evaluation.
	 *
	 * @see #evalAsSet(SearchExpression, Object...)
	 * @see #executeInterpreted(SearchExpression, Object...)
	 * @see #execute(SearchExpression, Object...)
	 */
	protected Object eval(SearchExpression expr, Object... args) {
		Object resultInterpreted = executeInterpreted(expr, args);
		Object resultCompiled = execute(expr, args);
		assertEquals("Compiled evaluation differs from interpreted evaluation.", resultInterpreted,
			resultCompiled);
		return resultCompiled;
	}

	/**
	 * Evaluates the given script interpreted and compiled and checks that both evaluations yield the
	 * same set of elements.
	 *
	 * <p>
	 * For a script whose result is a set, e.g. the instances of a type delivered by
	 * <code>all(...)</code> and filtered, the order of the elements is not defined: the interpreted
	 * and the compiled evaluation read them with different database queries, and a database
	 * delivers rows without <code>ORDER BY</code> in an arbitrary order. For a script with an
	 * ordered result, use {@link #eval(String, Object...)}, which also compares the order.
	 * </p>
	 *
	 * @return The result of the compiled evaluation as {@link Set}.
	 */
	protected Set<?> evalAsSet(String script, Object... args) throws ParseException {
		return evalAsSet(search(script), args);
	}

	/**
	 * Like {@link #evalAsSet(String, Object...)} for an already built expression.
	 */
	protected Set<?> evalAsSet(SearchExpression expr, Object... args) {
		Set<?> resultInterpreted = asSet(executeInterpreted(expr, args));
		Set<?> resultCompiled = asSet(execute(expr, args));
		assertEquals("Compiled evaluation differs from interpreted evaluation.", resultInterpreted,
			resultCompiled);
		return resultCompiled;
	}

	/**
	 * Evaluates the given script like {@link #eval(String, Object...)} and fails if an error was
	 * logged during the evaluation.
	 *
	 * <p>
	 * Some contract violations of a TL-Script function do not change its result but are only
	 * logged, e.g. a number returned as {@link Long} instead of {@link Double} (see
	 * {@link SearchExpression#internalCheckValue(Object)}).
	 * </p>
	 */
	protected Object evalWithoutErrors(String script, Object... args) throws ParseException {
		AssertNoErrorLogListener log = new AssertNoErrorLogListener(false);
		try {
			Object result = eval(script, args);
			log.assertNoErrorLogged("Evaluating '" + script + "' logged an error.");
			return result;
		} finally {
			log.deactivate();
		}
	}

	protected static SearchExpression search(String expr) throws ParseException {
		return build(parse(expr));
	}

	protected static SearchExpression build(Expr search) {
		return SearchBuilder.toSearchExpression(model(), search);
	}

	protected static Expr parse(String expr) throws ParseException {
		SearchExpressionParser parser = new SearchExpressionParser(new StringReader(expr));
		Expr result = parser.expr();
		assertFullyRead(expr, parser);
		return result;
	}

	protected static SearchExpression textWithEmbeddedExpressions(String expr) throws ParseException {
		return build(parseTextWithEmbeddedExpressions(expr));
	}

	protected static Expr parseTextWithEmbeddedExpressions(String expr) throws ParseException {
		SearchExpressionParser parser = new SearchExpressionParser(new StringReader(expr));
		parser.token_source.SwitchTo(SearchExpressionParserConstants.TEXT);
		Expr result = parser.textWithEmbeddedExpressions();
		assertFullyRead(expr, parser);
		return result;
	}

	private static void assertFullyRead(String expr, SearchExpressionParser parser) {
		assertEquals("Content after the end of: " + expr, SearchExpressionParserConstants.EOF,
			parser.getNextToken().kind);
	}

	/**
	 * Like {@link #execute(SearchExpression, Object...)} with the result converted to a
	 * {@link Set}.
	 */
	protected static Object executeAsSet(SearchExpression search, Object... args) {
		return asSet(execute(search, args));
	}

	/**
	 * Executes the given expression compiled, the way an application executes a script: optimized
	 * and with filters translated into database queries where possible.
	 *
	 * @see #executeInterpreted(SearchExpression, Object...)
	 */
	protected static Object execute(SearchExpression search, Object... args) {
		return execute(null, null, search, args);
	}

	/**
	 * Like {@link #execute(SearchExpression, Object...)} with the given display context and
	 * output.
	 */
	protected static Object execute(DisplayContext displayContext, TagWriter out, SearchExpression search, Object... args) {
		QueryExecutor executor = compile(kb(), model(), search);
		return execute(displayContext, out, executor, args);
	}

	/**
	 * Like {@link #executeInterpreted(SearchExpression, Object...)} with the result converted to a
	 * {@link Set}.
	 */
	protected static Object executeInterpretedAsSet(SearchExpression search, Object... args) {
		return asSet(executeInterpreted(search, args));
	}

	/**
	 * Executes the given expression purely interpreted: without optimization and without
	 * translating filters into database queries.
	 *
	 * <p>
	 * The expression is evaluated on a copy, since the compilation in
	 * {@link #execute(SearchExpression, Object...)} transforms the given expression in place.
	 * </p>
	 *
	 * @see #execute(SearchExpression, Object...)
	 */
	protected static Object executeInterpreted(SearchExpression search, Object... args) {
		QueryExecutor executor = interpret(kb(), model(), Copy.copy(search));
		return execute(null, null, executor, args);
	}


	/**
	 * Whether the given secured filter script compiles to a database query with a condition of its
	 * own.
	 *
	 * <p>
	 * The condition is either part of the {@link KBQuery#getQuery() query} (the table query of
	 * {@link com.top_logic.model.search.expr.compile.transform.CreateTableAccess} is a filter on
	 * the table, an injected condition filters this filter once more) or one of its
	 * {@link KBQuery#getDynamicFilters() dynamic filters}.
	 * </p>
	 *
	 * <p>
	 * A secured filter with a database condition must evaluate its whole function on the database
	 * hits once more, since the database does not check read rights. The check fails, if the
	 * condition is not followed by such a filter in memory: either a {@link Filter} around the
	 * {@link KBQuery} or one of the {@link KBQuery#getFilters() filters} of the {@link KBQuery}.
	 * </p>
	 */
	protected static boolean hasDatabaseCondition(String script) throws ParseException {
		return hasDatabaseCondition(compileExpr(kb(), model(), search(script)), script);
	}

	/**
	 * Whether the given compiled form of the given script filters with a condition in the database.
	 *
	 * @see #hasDatabaseCondition(String)
	 */
	protected static boolean hasDatabaseCondition(SearchExpression compiled, String script) throws ParseException {
		KBQuery query;
		SearchExpression recheck;
		if (compiled instanceof Filter filter && filter.getBase() instanceof KBQuery base) {
			query = base;
			recheck = filter.getFunction();
		} else if (compiled instanceof KBQuery kbQuery) {
			query = kbQuery;
			List<SearchExpression> filters = kbQuery.getFilters();
			recheck = filters.isEmpty() ? null : filters.get(filters.size() - 1);
		} else {
			return false;
		}
		boolean condition = !query.getDynamicFilters().isEmpty()
			|| (query.getQuery() instanceof com.top_logic.knowledge.search.Filter dbFilter
				&& dbFilter.getSource() instanceof com.top_logic.knowledge.search.Filter);
		if (condition) {
			assertNotNull("A database condition of a secured filter requires a re-check in memory: " + compiled,
				recheck);
			assertEquals("The re-check in memory must evaluate the whole filter function: " + compiled,
				filterFunction(script), recheck.toString());
		}
		return condition;
	}

	/**
	 * How the compiled form of the given script, a filtered <code>all(...)</code>, is executed for the
	 * current user.
	 *
	 * @param args
	 *        The arguments of the script, if it is a function delivering the query.
	 */
	protected static KBQuery.Execution executionOf(String script, Object... args) throws ParseException {
		EvalContext context = new EvalContext(kb(), model(), null, null);
		SearchExpression expr = QueryExecutor.compileExpr(kb(), model(), search(script));
		for (Object arg : args) {
			Lambda function = (Lambda) expr;
			context.defineVar(function.getKey(), arg);
			expr = function.getBody();
		}
		if (expr instanceof Filter) {
			// Nothing of the filter is evaluated by the database.
			return KBQuery.Execution.MEMORY;
		}
		return ((KBQuery) expr).getExecution(context);
	}

	/**
	 * The function of the outermost filter of the given script, in the form the compiler produces
	 * (resolved and with folded constants, but not compiled into a database query).
	 */
	private static String filterFunction(String script) throws ParseException {
		SearchExpression resolved = ConstantFolding.transform(resolve(model(), search(script)));
		return ((Filter) resolved).getFunction().toString();
	}

	protected static Object execute(DisplayContext displayContext, TagWriter out, QueryExecutor executor, Object... args) {
		return executor.executeWith(displayContext, out, Args.some(args));
	}

	/**
	 * Asserts that the given computation throws the {@link ReadDenied} signal, because it reads a
	 * value the current user must not read.
	 */
	protected static void assertReadDenied(Callable<?> computation) {
		try {
			Object result = computation.call();
			fail("A denied read must throw the read-denied signal, got: " + result);
		} catch (ReadDenied ex) {
			assertSame(ReadDenied.INSTANCE, ex);
		} catch (Exception ex) {
			throw new AssertionError("Expected the read-denied signal, got: " + ex, ex);
		}
	}

	protected static Set<?> asSet(Object result) {
		return toSet((Iterable<?>) result);
	}

	protected static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	protected XMLInstanceImporter scenario(String name) throws ConfigurationException {
		XMLInstanceImporter importer;
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			ObjectsConf config = XMLInstanceImporter.loadConfig(resource(name));
			importer = new XMLInstanceImporter(model(), ModelService.getInstance().getFactory());
			importer.setLog(new AssertProtocol().asI18NLog(ResourcesModule.getInstance().getLogBundle()));
			importer.importInstances(config);

			tx.commit();
		}
		return importer;
	}

	protected ClassRelativeBinaryContent resource(String name) {
		return new ClassRelativeBinaryContent(getClass(), name);
	}

	protected static TLModel model() {
		return ModelService.getApplicationModel();
	}

	protected static Test suite(Class<? extends Test> test, BasicRuntimeModule<?>... additionalModules) {
		BasicRuntimeModule<?>[] modules = getModules(additionalModules);
		/* SearchExpression may be converted to contain KBQuery. These queries may depend on the
		 * concrete database. */
		return KBSetup.getKBTest(test, ServiceTestSetup.createStarterFactoryForModules(modules));
	}

	/**
	 * The service modules a test of a {@link SearchExpression} needs, followed by the given ones not
	 * yet among them.
	 */
	protected static BasicRuntimeModule<?>[] getModules(BasicRuntimeModule<?>... additionalModules) {
		LinkedHashSet<BasicRuntimeModule<?>> modules = new LinkedHashSet<>();

		modules.add(SearchBuilder.Module.INSTANCE);
		modules.add(ModelService.Module.INSTANCE);
		modules.add(LabelProviderService.Module.INSTANCE);
		// Provides the root user, e.g. as the initialUser() of a test that checks security.
		modules.add(PersonManager.Module.INSTANCE);

		modules.addAll(Arrays.asList(additionalModules));

		return modules.toArray(new BasicRuntimeModule<?>[modules.size()]);
	}

}
