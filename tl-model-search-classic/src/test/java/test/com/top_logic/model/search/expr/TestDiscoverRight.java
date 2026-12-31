/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr;

import static com.top_logic.model.security.I18NConstants.ERROR_TARGET_NOT_DISCOVERABLE__OBJECT_ATTRIBUTE;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.func.IFunction1;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.meta.SimpleEditContext;
import com.top_logic.element.meta.form.AttributeFormContext;
import com.top_logic.element.meta.form.overlay.TLFormObject;
import com.top_logic.element.meta.kbbased.filtergen.AttributeValueLocator;
import com.top_logic.element.meta.kbbased.storage.DocumentStorage;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseUIException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.UpdateListener;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.Flavor;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.ResPrefix;
import com.top_logic.layout.ScriptFunction1;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.model.utility.ListOptionModel;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.form.model.utility.TreeOptionModel;
import com.top_logic.layout.tree.model.TLTreeModel;
import com.top_logic.model.TLAssociationEnd;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ui.TLLabel;
import com.top_logic.model.search.constraint.DeleteConstraintByExpression;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.form.WithExpression;
import com.top_logic.model.search.providers.AttributeValueLocatorByExpression;
import com.top_logic.model.search.providers.DynamicColumnProviderByExpression;
import com.top_logic.model.search.providers.IconProviderByExpression;
import com.top_logic.model.annotate.util.I18NConstants;
import com.top_logic.model.annotate.util.ToConstraintMessage;
import com.top_logic.model.search.providers.LabelByExpression;
import com.top_logic.model.search.providers.LabelProviderByExpression;
import com.top_logic.model.search.providers.OptionsByExpression;
import com.top_logic.model.search.providers.TitleByExpression;
import com.top_logic.model.search.providers.TooltipProviderByExpression;
import com.top_logic.model.search.providers.TreeOptionsByExpression;
import com.top_logic.model.search.script.WithScriptSecurity;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the {@link SimpleBoundCommandGroup#DISCOVER Discover} right (ticket #29782) in the security
 * core and in TL-Script, on the path structure {@code PathRoot -> PathA -> PathB -> PathC} of the
 * model {@code TestTLScriptSecurity}.
 *
 * <p>
 * Fixture: {@code root.as = [a1, a2]}, {@code a1.bs = [b1, b2]}, {@code b1.cs = [c1, c2]}. The
 * path user reads {@code c1} only and thereby holds the path role on {@code b1}, {@code a1} and
 * {@code root}.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestDiscoverRight extends AbstractSearchExpressionTest {

	private KnowledgeBase _kb;

	private final Map<ObjectKey, KnowledgeItem> _toDelete = new HashMap<>();

	private final UpdateListener _creationListener = new UpdateListener() {
		@Override
		public void notifyUpdate(KnowledgeBase sender, UpdateEvent event) {
			_toDelete.putAll(event.getCreatedObjects());
			_toDelete.keySet().removeAll(event.getDeletedObjectKeys());
		}
	};

	Person _pathUser;

	Person _stranger;

	TLObject _root, _a1, _a2, _b1, _b2, _c1, _c2;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_kb = PersistencyLayer.getKnowledgeBase();
		_kb.addUpdateListener(_creationListener);
		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			_pathUser = TestPerson.createPerson("discoverPathUser");
			_stranger = TestPerson.createPerson("discoverStranger");

			TLObject reader = newObject("Employee");
			reader.tUpdateByName("account", _pathUser);

			_c1 = node("PathC", "c1");
			_c1.tUpdateByName("readers", Collections.singletonList(reader));
			_c2 = node("PathC", "c2");
			_b1 = node("PathB", "b1");
			_b1.tUpdateByName("cs", Arrays.asList(_c1, _c2));
			_b2 = node("PathB", "b2");
			_a1 = node("PathA", "a1");
			_a1.tUpdateByName("bs", Arrays.asList(_b1, _b2));
			_a2 = node("PathA", "a2");
			_root = node("PathRoot", "root");
			_root.tUpdateByName("as", Arrays.asList(_a1, _a2));
			tx.commit();
		}
	}

	/**
	 * The tests check the access rights. A test starts without a user, since an administrator
	 * would bypass also the checks of the rights of another person given explicitly; it switches
	 * to the root user to read back what another user changed.
	 */
	@Override
	protected boolean checksSecurity() {
		return true;
	}

	@Override
	protected void tearDown() throws Exception {
		_kb.removeUpdateListener(_creationListener);
		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			// The singletons outlive the test, their values must not keep test objects.
			for (String name : Arrays.asList("HOME", "OFFICE")) {
				TLObject singleton = singleton(name);
				for (TLStructuredTypePart part : singleton.tType().getAllParts()) {
					if (!part.isDerived()) {
						singleton.tUpdate(part, TLModelUtil.getEmptyValue(part));
					}
				}
			}
			// A cascading delete may already have removed a tracked item (e.g. an association).
			for (KnowledgeItem item : _toDelete.values()) {
				if (item.isAlive()) {
					_kb.delete(item);
				}
			}
			tx.commit();
		}
		_toDelete.clear();
		_kb = null;
		super.tearDown();
	}

	TLObject newObject(String className) {
		TLClass type = (TLClass) TLModelUtil.findType("TestTLScriptSecurity:" + className);
		return DynamicModelService.getFactoryFor("TestTLScriptSecurity").createObject(type);
	}

	TLObject node(String className, String name) {
		TLObject result = newObject(className);
		result.tUpdateByName("name", name);
		return result;
	}

	static TLObject singleton(String name) {
		return ((TLClass) TLModelUtil.findType("TestTLScriptSecurity:PathHome")).getModule().getSingleton(name);
	}

	/**
	 * Lets the given person hold the role that the given reference of the given object delivers.
	 */
	void assign(TLObject object, String reference, Person person) throws Exception {
		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject employee = newObject("Employee");
			employee.tUpdateByName("account", person);
			object.tUpdateByName(reference, Collections.singletonList(employee));
			tx.commit();
		}
	}

	void setTitle(TLObject object, String title) throws Exception {
		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			object.tUpdateByName("title", title);
			tx.commit();
		}
	}

	/**
	 * R2 for a singleton with rights of its own: an attribute right on one of its attributes implies
	 * Discover on it.
	 */
	public void testAttributeRightImpliesDiscoverOnSingleton() throws Exception {
		TLObject office = singleton("OFFICE");
		assertFalse(rights().isDiscoverAllowed(_stranger, office));
		assign(office, "viewers", _stranger);
		assertTrue(rights().isReadAllowed(_stranger, office, part("PathOffice", "title")));
		assertFalse(rights().isReadAllowed(_stranger, office));
		assertTrue(rights().isDiscoverAllowed(_stranger, office));
	}

	/**
	 * R2 for a singleton with rights of its own: the right to create in one of its compositions
	 * implies Discover on it.
	 */
	public void testCreateImpliesDiscoverOnSingleton() throws Exception {
		TLObject office = singleton("OFFICE");
		assign(office, "writers", _stranger);
		assertFalse(rights().isReadAllowed(_stranger, office));
		assertTrue(rights().isDiscoverAllowed(_stranger, office));
	}

	public void testHasSingletonRights() {
		assertTrue(rights().hasSingletonRights((TLClass) TLModelUtil.findType("TestTLScriptSecurity:PathHome")));
		assertTrue(rights().hasSingletonRights((TLClass) TLModelUtil.findType("TestTLScriptSecurity:PathNode")));
		assertFalse(rights().hasSingletonRights((TLClass) TLModelUtil.findType("TestTLScriptSecurity:PathA")));
	}

	/**
	 * By its class rights, a home is readable whenever it is discoverable, but the rights of the
	 * singleton let a writer discover it without reading it. A filter compiled into the database
	 * query must therefore not deliver the singleton by the value of an attribute the user must not
	 * read.
	 */
	public void testCompiledFilterRespectsSingletonRights() throws Exception {
		TLObject home = singleton("HOME");
		setTitle(home, "home");
		assign(home, "editors", _stranger);
		assertTrue(rights().isDiscoverAllowed(_stranger, home));
		assertFalse(rights().isReadAllowed(_stranger, home, part("PathHome", "title")));
		becomeUser(_stranger);
		assertEquals(Collections.emptyList(), asList(eval(
			"all(`TestTLScriptSecurity:PathHome`).filter(h -> $h.get(`TestTLScriptSecurity:PathHome#title`) == \"home\")")));
	}

	static ModelAccessRights rights() {
		return ModelAccessRights.getInstance();
	}

	public void testDiscoverIsRegistered() {
		assertSame(SimpleBoundCommandGroup.DISCOVER, CommandGroupRegistry.resolve("Discover"));
		assertTrue(SimpleBoundCommandGroup.DISCOVER.isReadGroup());
	}

	public void testReadImpliesDiscover() {
		assertTrue(rights().isDiscoverAllowed(_pathUser, _c1));
		assertFalse(rights().isDiscoverAllowed(_pathUser, _c2));
	}

	public void testAttributeRightImpliesDiscover() {
		// The path role on b1, a1, root grants only attribute rights.
		assertTrue(rights().isDiscoverAllowed(_pathUser, _b1));
		assertTrue(rights().isDiscoverAllowed(_pathUser, _a1));
		assertTrue(rights().isDiscoverAllowed(_pathUser, _root));
		assertFalse(rights().isReadAllowed(_pathUser, _a1));
	}

	public void testSiblingsNotDiscoverable() {
		assertFalse(rights().isDiscoverAllowed(_pathUser, _a2));
		assertFalse(rights().isDiscoverAllowed(_pathUser, _b2));
		assertFalse(rights().isDiscoverAllowed(_stranger, _root));
	}

	public void testCreateImpliesDiscoverOnContainer() throws Exception {
		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject writer = newObject("Employee");
			writer.tUpdateByName("account", _stranger);
			_b2.tUpdateByName("writers", Collections.singletonList(writer));
			tx.commit();
		}
		assertTrue(rights().isDiscoverAllowed(_stranger, _b2));
		assertFalse(rights().isReadAllowed(_stranger, _b2));
	}

	public void testAdminDiscoversEverything() {
		becomeUser(PersonManager.getManager().getRoot());
		assertTrue(rights().isDiscoverAllowed(_a2));
	}

	public void testAttributeGrantWithoutClassRead() {
		// a1 is not readable as a whole, but its structure attribute is.
		assertFalse(rights().isReadAllowed(_pathUser, _a1));
		assertTrue(rights().isReadAllowed(_pathUser, _a1, part("PathA", "bs")));
		assertFalse(rights().isReadAllowed(_pathUser, _a1, part("PathNode", "name")));
	}

	public void testAttributeGrantOnlyForHolderOfRole() {
		assertFalse(rights().isReadAllowed(_pathUser, _a2, part("PathA", "bs")));
	}

	public void testNavigationDeliversOnlyDiscoverable() throws Exception {
		becomeUser(_pathUser);
		assertEquals(Arrays.asList(_a1), eval("r -> $r.get(`TestTLScriptSecurity:PathRoot#as`)", _root));
		assertEquals(Arrays.asList(_b1), eval("a -> $a.get(`TestTLScriptSecurity:PathA#bs`)", _a1));
		assertEquals(Arrays.asList(_c1), eval("b -> $b.get(`TestTLScriptSecurity:PathB#cs`)", _b1));
	}

	/**
	 * The composition descendants follow a composite reference only where the user may read it, as
	 * {@code get} does.
	 */
	public void testDescendantsFollowOnlyReadableCompositions() throws Exception {
		TLObject n1;
		TLObject n2;
		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			n1 = node("PathNote", "n1");
			_b1.tUpdateByName("notes", Collections.singletonList(n1));
			n2 = node("PathNote", "n2");
			_b2.tUpdateByName("notes", Collections.singletonList(n2));
			tx.commit();
		}
		String descendants = "b -> $b.objectDescendants()";

		becomeUser(_pathUser);
		// The path role on b1 reads its notes.
		assertEquals(Arrays.asList(n1), asList(eval(descendants, _b1)));
		// Without a role on b2, its notes are not readable.
		assertEquals(Collections.emptyList(), asList(eval(descendants, _b2)));

		becomeUser(_stranger);
		assertEquals(Collections.emptyList(), asList(eval(descendants, _b1)));

		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(Arrays.asList(n2), asList(eval(descendants, _b2)));
	}

	public void testLabelOfDiscoverableVisibleAttributeNot() throws Exception {
		becomeUser(_pathUser);
		assertEquals(Arrays.asList("a1"),
			eval("r -> $r.get(`TestTLScriptSecurity:PathRoot#as`).map(a -> toString($a))", _root));
		// A denied read throws the read-denied signal (it formerly delivered null).
		assertReadDenied(() -> eval("a -> $a.get(`TestTLScriptSecurity:PathNode#name`)", _a1));
	}

	public void testReferersFiltered() throws Exception {
		becomeUser(_pathUser);
		assertEquals(set(_b1), evalAsSet("c -> $c.referers(`TestTLScriptSecurity:PathB#cs`)", _c1));
	}

	public void testUncommittedObjectNotFiltered() throws Exception {
		becomeUser(_pathUser);
		Object result = execute(search("x -> new(`TestTLScriptSecurity:PathC`, transient: true)"), _root);
		assertNotNull(result);
	}

	public void testUnsecuredSeesEverything() throws Exception {
		becomeUser(_pathUser);
		QueryExecutor executor = QueryExecutor.compile(search("r -> $r.get(`TestTLScriptSecurity:PathRoot#as`)"));
		executor.disableSecurity();
		assertEquals(Arrays.asList(_a1, _a2), executor.execute(_root));
	}

	/**
	 * A discover-only object must not pass a filter on an attribute it must not read, whether the
	 * filter is compiled into the database query or interpreted.
	 */
	public void testCompiledFilterDoesNotLeakAttributeOfDiscoverOnlyObject() throws Exception {
		becomeUser(_pathUser);
		assertEquals(Collections.emptyList(), 
			asList(eval("all(`TestTLScriptSecurity:PathA`).filter(a -> $a.get(`TestTLScriptSecurity:PathNode#name`) == \"a1\")")));
	}

	/**
	 * {@code all()} delivers only the discoverable instances.
	 */
	public void testAllDeliversOnlyDiscoverable() throws Exception {
		becomeUser(_pathUser);
		assertEquals(set(_a1), evalAsSet("all(`TestTLScriptSecurity:PathA`)"));
		assertEquals(Double.valueOf(1), eval("all(`TestTLScriptSecurity:PathA`).size()"));
	}

	/**
	 * The dynamic form {@code all($t)} filters as well.
	 */
	public void testDynamicAll() throws Exception {
		becomeUser(_pathUser);
		assertEquals(set(_a1), evalAsSet("t -> all($t)", TLModelUtil.findType("TestTLScriptSecurity:PathA")));
	}

	/**
	 * A filter compiled into the database query (KBQuery) still delivers only discoverable objects.
	 */
	public void testCompiledFilterOnAll() throws Exception {
		becomeUser(_pathUser);
		assertEquals(set(_b1), evalAsSet("all(`TestTLScriptSecurity:PathB`).filter(b -> $b.get(`TestTLScriptSecurity:PathB#cs`).size() > 0)"));
	}

	/**
	 * A compiled filter that also matches undiscoverable objects does not deliver them.
	 */
	public void testCompiledFilterMatchingUndiscoverable() throws Exception {
		becomeUser(_pathUser);
		assertEquals(set(_b1), evalAsSet("all(`TestTLScriptSecurity:PathB`).filter(b -> $b.get(`TestTLScriptSecurity:PathB#cs`).size() >= 0)"));
	}

	/**
	 * Without security, all instances are delivered.
	 */
	public void testUnsecuredAllSeesEverything() throws Exception {
		becomeUser(_pathUser);
		QueryExecutor executor = QueryExecutor.compile(search("all(`TestTLScriptSecurity:PathA`)"));
		executor.disableSecurity();
		assertEquals(set(_a1, _a2), asSet(executor.execute()));
	}

	private static final String NAME_FILTER =
		"all(`TestTLScriptSecurity:PathA`).filter(a -> $a.get(`TestTLScriptSecurity:PathNode#name`) == \"a1\")";

	/**
	 * A filter on an attribute that discover-only objects must not read is compiled into the
	 * database query and evaluated on the database hits once more (ticket #30682). The variant without
	 * read checks leaves the filter to the database alone, for a user with the same rights on all hits.
	 */
	public void testFilterOnRestrictedAttributeCompiledToDatabase() throws Exception {
		assertTrue(hasDatabaseCondition(NAME_FILTER));
		KBQuery query = compiledQuery(NAME_FILTER);
		assertEquals("[]", filters(query.getUnrestricted()));

		// The rights differ from object to object.
		becomeUser(_pathUser);
		assertEquals(KBQuery.Execution.MEMORY, executionOf(NAME_FILTER));
	}

	/**
	 * Without security, the unrestricted variant is executed (ticket #30673).
	 */
	public void testUnsecuredExecutesVariant() throws Exception {
		QueryExecutor executor = QueryExecutor.compile(search(NAME_FILTER));
		executor.disableSecurity();

		becomeUser(_pathUser);
		assertEquals(set(_a1), asSet(executor.execute()));
	}

	/**
	 * A user executes the secured query, an administrator the unrestricted variant (ticket #30673).
	 */
	public void testAdminExecutesVariant() throws Exception {
		QueryExecutor executor = QueryExecutor.compile(search(NAME_FILTER));

		becomeUser(_pathUser);
		assertEquals("The user must not read the name of the discover-only object.", set(),
			asSet(executor.execute()));

		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(set(_a1), asSet(executor.execute()));
	}

	/**
	 * While the security checks are bypassed, the unrestricted variant is executed (ticket #30673).
	 */
	public void testBypassedSecurityExecutesVariant() throws Exception {
		QueryExecutor executor = QueryExecutor.compile(search(NAME_FILTER));

		becomeUser(_pathUser);
		assertEquals(set(_a1), asSet(ThreadContext.withoutSecurityChecks(() -> executor.execute())));
	}

	/**
	 * The compilable part of a filter is compiled into the database query of the unrestricted
	 * variant, the remaining part stays interpreted (ticket #30673).
	 */
	public void testFilterVariantPartiallyCompiled() throws Exception {
		QueryExecutor executor = QueryExecutor.compile(
			search("all(`TestTLScriptSecurity:PathA`).filter(a -> "
				+ "$a.get(`TestTLScriptSecurity:PathNode#name`) != \"a2\" "
				+ "and $a.get(`TestTLScriptSecurity:PathA#bs`).size() > 1)"));
		KBQuery query = query(executor);
		assertTrue("With read checks, the name comparison must stay interpreted: " + query,
			filters(query).contains("name"));
		String unrestricted = filters(query.getUnrestricted());
		assertTrue("Without read checks, the reference navigation must stay interpreted: " + query,
			unrestricted.contains("bs"));
		assertFalse("Without read checks, the name comparison must be compiled into the database query: " + query,
			unrestricted.contains("name"));

		executor.disableSecurity();
		becomeUser(_pathUser);
		assertEquals(set(_a1), asSet(executor.execute()));
	}

	/**
	 * The filters of a chain are applied in their order in both variants (ticket #30673).
	 */
	public void testFilterChainVariant() throws Exception {
		QueryExecutor executor = QueryExecutor.compile(
			search("all(`TestTLScriptSecurity:PathA`)"
				+ ".filter(a -> $a.get(`TestTLScriptSecurity:PathA#bs`).size() > 1)"
				+ ".filter(a -> $a.get(`TestTLScriptSecurity:PathNode#name`) != \"a2\")"));
		KBQuery query = query(executor);
		String secured = filters(query);
		assertTrue("Filters must keep their order: " + query, secured.indexOf("bs") < secured.indexOf("name"));
		String unrestricted = filters(query.getUnrestricted());
		assertTrue("Without read checks, the name comparison must be compiled into the database query: " + query,
			unrestricted.contains("bs") && !unrestricted.contains("name"));

		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(set(_a1), asSet(executor.execute()));
		becomeUser(_pathUser);
		assertEquals(set(_a1), asSet(ThreadContext.withoutSecurityChecks(() -> executor.execute())));
	}

	/**
	 * A filter on an outer variable is evaluated correctly for a user and an administrator.
	 */
	public void testFilterWithOuterVariable() throws Exception {
		QueryExecutor executor = QueryExecutor.compile(
			search("n -> all(`TestTLScriptSecurity:PathA`).filter(a -> $a.get(`TestTLScriptSecurity:PathNode#name`) == $n)"));

		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(set(_a2), asSet(executor.execute("a2")));
		becomeUser(_pathUser);
		assertEquals(set(), asSet(executor.execute("a1")));
	}

	/**
	 * A filter whose accesses are all compiled has a variant that does not evaluate it once more in
	 * memory.
	 */
	public void testVariantWithoutRecheck() throws Exception {
		String script =
			"all(`TestTLScriptSecurity:Project`).filter(p -> $p.get(`TestTLScriptSecurity:Project#budget`) > 150)";
		assertTrue(hasDatabaseCondition(script));
		KBQuery query = compiledQuery(script);
		assertEquals("[]", filters(query.getUnrestricted()));

		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(KBQuery.Execution.DATABASE, executionOf(script));
	}

	/**
	 * The {@link KBQuery} of the compiled filter script, also if a {@link Filter} evaluating the
	 * filter function once more surrounds it.
	 */
	private static KBQuery compiledQuery(String script) throws Exception {
		SearchExpression search = QueryExecutor.compile(search(script)).getSearch();
		if (search instanceof Filter filter) {
			search = filter.getBase();
		}
		assertTrue("Expected a database query: " + search, search instanceof KBQuery);
		return (KBQuery) search;
	}

	private static KBQuery query(QueryExecutor executor) {
		SearchExpression search = executor.getSearch();
		assertTrue("Expected a database query: " + search, search instanceof KBQuery);
		return (KBQuery) search;
	}

	private static String filters(KBQuery query) {
		return query.getFilters().toString();
	}

	/**
	 * R4: The inputs of a script are not filtered, the caller delivering them is the object source
	 * responsible for their discoverability. The result of the script is filtered nevertheless.
	 */
	public void testInputNotFiltered() throws Exception {
		becomeUser(_pathUser);
		assertEquals(Boolean.TRUE, eval("x -> $x != null", _a2));
		assertNull(eval("x -> $x", _a2));
	}

	/**
	 * R4: Objects nested in an input collection are not filtered either, only those in the result.
	 */
	public void testNestedInputNotFiltered() throws Exception {
		becomeUser(_pathUser);
		assertEquals(Double.valueOf(2), eval("x -> $x.size()", Arrays.asList(_a1, _a2)));
		assertEquals(Arrays.asList(_a1), eval("x -> $x", Arrays.asList(_a1, _a2)));
	}

	/**
	 * R4: An undiscoverable input does not make its attributes readable, the attribute access checks
	 * the read right.
	 */
	public void testAttributeOfUndiscoverableInputNotReadable() throws Exception {
		becomeUser(_pathUser);
		// A denied read throws the read-denied signal (it formerly delivered null).
		assertReadDenied(() -> eval("x -> $x.get(`TestTLScriptSecurity:PathNode#name`)", _a2));
	}

	/**
	 * A deleted object is not delivered as result, also to a user who could discover it before,
	 * while a live object with the same rights still is.
	 */
	public void testDeletedObjectNotDiscoverable() throws Exception {
		TLObject alive = createReadableC("alive");
		TLObject deleted = createDeletedC("deleted");
		becomeUser(_pathUser);
		assertSame(alive, eval("x -> $x", alive));
		assertNull(eval("x -> $x", deleted));
	}

	/**
	 * An attribute of a deleted object is not readable, also for a user who could read it before.
	 */
	public void testAttributeOfDeletedObjectNotReadable() throws Exception {
		TLObject alive = createReadableC("alive");
		TLObject deleted = createDeletedC("deleted");
		becomeUser(_pathUser);
		assertEquals("alive", eval(NAME_SCRIPT, alive));
		assertNull(eval(NAME_SCRIPT, deleted));
	}

	/**
	 * A deleted object is not accessible for an administrator either.
	 */
	public void testAdminDoesNotDiscoverDeletedObject() throws Exception {
		TLObject alive = createReadableC("alive");
		TLObject deleted = createDeletedC("deleted");
		becomeUser(PersonManager.getManager().getRoot());
		assertSame(alive, eval("x -> $x", alive));
		assertNull(eval("x -> $x", deleted));
	}

	/**
	 * The access checks of the service deny any operation on a deleted object, for every user.
	 */
	public void testServiceDeniesDeletedObject() throws Exception {
		TLObject alive = createReadableC("alive");
		TLObject deleted = createDeletedC("deleted");
		TLStructuredTypePart name = part("PathNode", "name");
		TLClass type = (TLClass) TLModelUtil.findType("TestTLScriptSecurity:PathC");
		assertTrue(rights().isReadAllowed(_pathUser, alive));
		assertTrue(rights().isReadAllowed(_pathUser, alive, name));
		for (Person person : Arrays.asList(_pathUser, PersonManager.getManager().getRoot())) {
			assertFalse(rights().isAllowed(person, deleted, SimpleBoundCommandGroup.READ));
			assertFalse(rights().isAllowed(person, deleted, name, SimpleBoundCommandGroup.READ));
			assertFalse(rights().isAllowedCreate(person, type, deleted));
		}
	}

	/**
	 * Creates a {@link #createReadableC(String) readable} object and deletes it in a committed
	 * transaction.
	 */
	TLObject createDeletedC(String name) throws Exception {
		TLObject c = createReadableC(name);
		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			c.tDelete();
			tx.commit();
		}
		assertFalse(c.tValid());
		return c;
	}

	/**
	 * R5: A new reference target must be discoverable.
	 */
	public void testSetToUndiscoverableTargetDenied() throws Exception {
		grantWrite(_pathUser, _b1);
		TLObject hidden = createHiddenC("hidden");
		becomeUser(_pathUser);
		assertPermissionDenied(
			() -> executeUnfiltered("b -> c -> $b.set(`TestTLScriptSecurity:PathB#cs`, list($c))", _b1, hidden));
	}

	/**
	 * Objects already contained in the stored value are not checked.
	 */
	public void testSetKeepingStoredHiddenTargetAllowed() throws Exception {
		grantWrite(_pathUser, _b1);
		becomeUser(_pathUser);
		executeUnfiltered("b -> c -> $b.set(`TestTLScriptSecurity:PathB#cs`, list($c))", _b1, _c2);
		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(Arrays.asList(_c2), _b1.tValueByName("cs"));
	}

	/**
	 * Setting an attribute that is only known when the script is evaluated checks the targets, too.
	 */
	public void testDynamicSetToUndiscoverableTargetDenied() throws Exception {
		grantWrite(_pathUser, _b1);
		TLObject hidden = createHiddenC("hidden");
		becomeUser(_pathUser);
		assertPermissionDenied(() -> executeUnfiltered(
			"b -> c -> attribute -> $b.set($attribute, list($c))", _b1, hidden, _b1.tType().getPart("cs")));
	}

	/**
	 * R5: Adding an undiscoverable target is denied.
	 */
	public void testAddUndiscoverableTargetDenied() throws Exception {
		grantWrite(_pathUser, _b2);
		becomeUser(_pathUser);
		assertPermissionDenied(
			() -> executeUnfiltered("b -> c -> $b.add(`TestTLScriptSecurity:PathB#cs`, $c)", _b2, _c2));
	}

	/**
	 * R10: set replaces the whole value, including elements the user cannot discover.
	 */
	public void testSetReplacesIncludingHidden() throws Exception {
		grantWrite(_pathUser, _b1);
		becomeUser(_pathUser);
		eval("b -> $b.set(`TestTLScriptSecurity:PathB#cs`, list())", _b1);
		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(Collections.emptyList(), _b1.tValueByName("cs"));
	}

	/**
	 * R10: add keeps the elements the user cannot discover.
	 */
	public void testAddKeepsHidden() throws Exception {
		grantWrite(_pathUser, _b1);
		TLObject c3 = createReadableC("c3");
		becomeUser(_pathUser);
		eval("b -> c -> $b.add(`TestTLScriptSecurity:PathB#cs`, $c)", _b1, c3);
		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(Arrays.asList(_c1, _c2, c3), _b1.tValueByName("cs"));
	}

	/**
	 * R10: The index of add refers to the list the user sees.
	 */
	public void testAddAtVisibleIndex() throws Exception {
		grantWrite(_pathUser, _b1);
		TLObject c3 = createReadableC("c3");
		TLObject c4 = createReadableC("c4");
		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			_b1.tUpdateByName("cs", Arrays.asList(_c2, _c1, c3));
			tx.commit();
		}
		becomeUser(_pathUser);
		// The user sees [c1, c3]; index 1 means "between c1 and c3" in the visible list.
		eval("b -> c -> $b.add(`TestTLScriptSecurity:PathB#cs`, 1, $c)", _b1, c4);
		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(Arrays.asList(_c2, _c1, c4, c3), _b1.tValueByName("cs"));
	}

	/**
	 * Index 0 of the visible list inserts before the first visible element.
	 */
	public void testAddAtVisibleIndexZero() throws Exception {
		grantWrite(_pathUser, _b1);
		TLObject c3 = createReadableC("c3");
		becomeUser(_pathUser);
		eval("b -> c -> $b.add(`TestTLScriptSecurity:PathB#cs`, 0, $c)", _b1, c3);
		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(Arrays.asList(c3, _c1, _c2), _b1.tValueByName("cs"));
	}

	/**
	 * The core filter drops undiscoverable objects and keeps discoverable objects and model
	 * elements, reporting what it dropped.
	 */
	public void testCoreFilterDropsUndiscoverable() {
		TLObject high = classifier("HIGH");
		List<TLObject> dropped = new ArrayList<>();
		Object filtered = DiscoverRight.filter(_pathUser, Arrays.asList(_a1, _a2, high, _c1, _c2), dropped::add);
		assertEquals(Arrays.asList(_a1, high, _c1), filtered);
		assertEquals(Arrays.asList(_a2, _c2), dropped);
	}

	/**
	 * A value without undiscoverable objects is returned as it is, also when it contains a model
	 * element.
	 */
	public void testCoreFilterKeepsDiscoverableValue() {
		List<TLObject> value = Arrays.asList(_a1, classifier("HIGH"));
		assertSame(value, DiscoverRight.filter(_pathUser, value, null));
		assertSame(_c1, DiscoverRight.filter(_pathUser, _c1, null));
		assertNull(DiscoverRight.filter(_pathUser, _c2, null));
	}

	/**
	 * The core check of new reference targets denies a target the user may not discover.
	 */
	public void testCoreCheckDeniesNewUndiscoverableTarget() throws Exception {
		TLObject hidden = createHiddenC("hidden");
		becomeUser(_pathUser);
		try {
			DiscoverRight.checkNewTargets(_b1, part("PathB", "cs"), Arrays.asList(_c1, hidden));
			fail("An undiscoverable new target must be denied.");
		} catch (TopLogicException ex) {
			assertEquals(ERROR_TARGET_NOT_DISCOVERABLE__OBJECT_ATTRIBUTE.getKey(), ex.getErrorKey().getKey());
		}
	}

	/**
	 * A target the reference already holds passes the check, also if the user may not discover it;
	 * a discoverable new target and a classifier pass as well.
	 */
	public void testCoreCheckAllowsStoredAndDiscoverableTargets() throws Exception {
		TLObject c3 = createReadableC("c3");
		becomeUser(_pathUser);
		assertFalse(rights().isDiscoverAllowed(_c2));
		DiscoverRight.checkNewTargets(_b1, part("PathB", "cs"), Arrays.asList(_c2, c3));
		DiscoverRight.checkNewTargets(_b1, part("PathB", "priority"), classifier("HIGH"));
	}

	/**
	 * A deleted new target is no question of the discover right (ticket #30480): the check lets it
	 * pass, also for a user who could discover it before and for an administrator, although the
	 * deleted object itself is discoverable for nobody.
	 */
	public void testCoreCheckIgnoresDeletedTarget() throws Exception {
		TLObject deleted = createDeletedC("deleted");
		for (Person person : Arrays.asList(_pathUser, PersonManager.getManager().getRoot())) {
			becomeUser(person);
			assertFalse(rights().isDiscoverAllowed(deleted));
			DiscoverRight.checkNewTargets(_b1, part("PathB", "cs"), Arrays.asList(_c1, deleted));
			DiscoverRight.checkNewTargets(_b1, part("PathB", "cs"), null, deleted);
		}
	}

	/**
	 * A model element is discoverable for every user, also for one holding no role at all (ticket
	 * #30016): a classifier, whose type is an enumeration and no class, and a type.
	 */
	public void testModelElementDiscoverable() {
		TLObject high = classifier("HIGH");
		assertTrue(rights().isDiscoverAllowed(_stranger, high));
		assertTrue(rights().isDiscoverAllowed(_stranger, TLModelUtil.findType("TestTLScriptSecurity:PathB")));
		assertTrue(rights().isDiscoverAllowed(_stranger, (TLObject) part("PathB", "priority")));
	}

	/**
	 * A model element is readable for every user, also for one holding no role at all and without
	 * any grant on <code>tl.model</code> (ticket #30275): a classifier, a type and an attribute.
	 */
	public void testModelElementReadable() {
		assertTrue(rights().isReadAllowed(_stranger, classifier("HIGH")));
		assertTrue(rights().isReadAllowed(_stranger, TLModelUtil.findType("TestTLScriptSecurity:PathB")));
		assertTrue(rights().isReadAllowed(_stranger, (TLObject) part("PathB", "priority")));
	}

	/**
	 * The attribute values of a model element are readable for every user, also for one holding no
	 * role at all and without any grant on <code>tl.model</code> (ticket #30437): a script reading
	 * the target type, the owner, whether an attribute is multiple or composite, or the
	 * generalizations of a type gets the actual values.
	 */
	public void testModelElementAttributesReadable() throws Exception {
		TLObject cs = (TLObject) part("PathB", "cs");
		TLStructuredTypePart typeAttr =
			(TLStructuredTypePart) TLModelUtil.resolveQualifiedName("tl.model:TLStructuredTypePart#type");
		assertTrue(rights().isReadAllowed(_stranger, cs, typeAttr));
		assertFalse(rights().isAllowed(_stranger, cs, typeAttr, SimpleBoundCommandGroup.WRITE));

		becomeUser(_stranger);
		assertEquals(TLModelUtil.findType("TestTLScriptSecurity:PathC"),
			eval("p -> $p.get(`tl.model:TLStructuredTypePart#type`)", cs));
		assertEquals(TLModelUtil.findType("TestTLScriptSecurity:PathC"),
			eval("`TestTLScriptSecurity:PathB#cs`.get(`tl.model:TLStructuredTypePart#type`)"));
		assertEquals(TLModelUtil.findType("TestTLScriptSecurity:PathB"),
			eval("p -> $p.get(`tl.model:TLStructuredTypePart#owner`)", cs));
		assertEquals(Boolean.TRUE, eval("p -> $p.get(`tl.model:TLStructuredTypePart#multiple`)", cs));
		assertEquals(Boolean.FALSE, eval("p -> $p.get(`tl.model:TLReference#composite`)", cs));
		assertEquals(Arrays.asList(TLModelUtil.findType("TestTLScriptSecurity:PathNode")),
			asList(eval("t -> $t.get(`tl.model:TLClass#generalizations`)",
				TLModelUtil.findType("TestTLScriptSecurity:PathB"))));
	}

	/**
	 * Modifying and deleting a model element stays protected (ticket #30275).
	 */
	public void testModelElementNotWritable() {
		TLObject high = classifier("HIGH");
		assertFalse(rights().isAllowed(_stranger, high, SimpleBoundCommandGroup.WRITE));
		assertFalse(rights().isAllowed(_stranger, high, SimpleBoundCommandGroup.DELETE));
		assertFalse(rights().isAllowed(_stranger, TLModelUtil.findType("TestTLScriptSecurity:PathB"),
			SimpleBoundCommandGroup.WRITE));
	}

	/**
	 * The value of an enumeration attribute of a readable object is delivered completely to a user
	 * holding no right on <code>tl.model</code> (ticket #30275): all classifiers of a multiple
	 * attribute, and the classifier of a single one, each of them readable for the user. A filter
	 * that drops every object its user may not read (as the read filter of the agent tools does)
	 * therefore keeps them.
	 */
	public void testEnumerationValueReadable() throws Exception {
		grantWrite(_pathUser, _b1);
		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			_b1.tUpdateByName("priority", classifier("HIGH"));
			_b1.tUpdateByName("tags", Arrays.asList(classifier("LOW"), classifier("HIGH")));
			tx.commit();
		}
		assertTrue(rights().isReadAllowed(_pathUser, _b1, part("PathB", "priority")));
		assertTrue(rights().isReadAllowed(_pathUser, _b1, part("PathB", "tags")));

		becomeUser(_pathUser);
		Object priority = eval("b -> $b.get(`TestTLScriptSecurity:PathB#priority`)", _b1);
		assertEquals(classifier("HIGH"), priority);
		assertTrue(rights().isReadAllowed(_pathUser, (TLObject) priority));

		List<?> tags = asList(eval("b -> $b.get(`TestTLScriptSecurity:PathB#tags`)", _b1));
		assertEquals(Arrays.asList(classifier("LOW"), classifier("HIGH")), tags);
		for (Object tag : tags) {
			assertTrue(rights().isReadAllowed(_pathUser, (TLObject) tag));
		}
	}

	/**
	 * R7: A user may set an enumeration attribute to a classifier (ticket #30016).
	 */
	public void testSetClassifier() throws Exception {
		grantWrite(_pathUser, _b1);
		becomeUser(_pathUser);
		eval("b -> $b.set(`TestTLScriptSecurity:PathB#priority`, `TestTLScriptSecurity:PathPriority#HIGH`)",
			_b1);
		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(classifier("HIGH"), _b1.tValueByName("priority"));
	}

	/**
	 * Setting an attribute that is only known when the script is evaluated accepts a classifier, too.
	 */
	public void testDynamicSetClassifier() throws Exception {
		grantWrite(_pathUser, _b1);
		becomeUser(_pathUser);
		eval("b -> attribute -> $b.set($attribute, `TestTLScriptSecurity:PathPriority#LOW`)", _b1,
			_b1.tType().getPart("priority"));
		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(classifier("LOW"), _b1.tValueByName("priority"));
	}

	/**
	 * R7: A user may add a classifier to a multiple enumeration attribute (ticket #30016).
	 */
	public void testAddClassifier() throws Exception {
		grantWrite(_pathUser, _b1);
		becomeUser(_pathUser);
		eval("b -> $b.add(`TestTLScriptSecurity:PathB#tags`, `TestTLScriptSecurity:PathPriority#LOW`)", _b1);
		eval("b -> $b.add(`TestTLScriptSecurity:PathB#tags`, 0, `TestTLScriptSecurity:PathPriority#HIGH`)", _b1);
		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(Arrays.asList(classifier("HIGH"), classifier("LOW")), _b1.tValueByName("tags"));
	}

	/**
	 * The security filter keeps model elements, since every user may discover them.
	 */
	public void testModelElementsNotFiltered() {
		List<?> modelElements =
			Arrays.asList(classifier("LOW"), TLModelUtil.findType("TestTLScriptSecurity:PathB"));
		assertEquals(modelElements, SearchExpression.filterSecurity(_stranger, modelElements));
	}

	static TLObject classifier(String name) {
		return TLModelUtil.resolveQualifiedName("TestTLScriptSecurity:PathPriority#" + name);
	}

	/**
	 * Evaluates the script with the inputs handed in unfiltered (the security of the script's own
	 * operations stays on), so that an undiscoverable object can reach a write operation.
	 */
	private Object executeUnfiltered(String script, Object... args) throws Exception {
		QueryExecutor executor = QueryExecutor.compile(kb(), model(), search(script));
		return executor.executeIntermediate(executor.context(), Args.some(args));
	}

	void grantWrite(Person person, TLObject b) throws Exception {
		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject writer = newObject("Employee");
			writer.tUpdateByName("account", person);
			b.tUpdateByName("editors", Collections.singletonList(writer));
			tx.commit();
		}
	}

	TLObject createHiddenC(String name) throws Exception {
		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject c = node("PathC", name);
			tx.commit();
			return c;
		}
	}

	TLObject createReadableC(String name) throws Exception {
		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject reader = newObject("Employee");
			reader.tUpdateByName("account", _pathUser);
			TLObject c = node("PathC", name);
			c.tUpdateByName("readers", Collections.singletonList(reader));
			tx.commit();
			return c;
		}
	}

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

	private static java.util.List<?> asList(Object value) {
		return new java.util.ArrayList<>((java.util.Collection<?>) value);
	}

	TLStructuredTypePart part(String className, String partName) {
		return ((TLClass) TLModelUtil.findType("TestTLScriptSecurity:" + className)).getPart(partName);
	}

	/**
	 * R12: A derived attribute is computed unsecured, its value does not depend on the reader: the
	 * object it is computed for is not withheld from its script, also for a reader that must not
	 * discover it.
	 */
	public void testDerivedAttributeOfUndiscoverableObject() throws Exception {
		becomeUser(_stranger);
		assertEquals("a2", _a2.tValueByName("computedName"));
		becomeUser(_pathUser);
		assertEquals("a2", _a2.tValueByName("computedName"));
	}

	/**
	 * R12: The objects in the value of a derived attribute are not filtered by its computation, but
	 * when a secured evaluation reads the value (R4).
	 */
	public void testDerivedReferenceUnfiltered() throws Exception {
		becomeUser(_pathUser);
		assertEquals(Arrays.asList(_b1, _b2), _a1.tValueByName("computedBs"));
	}

	private static final String NAME_SCRIPT ="x -> $x.get(`TestTLScriptSecurity:PathNode#name`)";

	public void testLabelScriptUnsecured() throws Exception {
		LabelProviderByExpression.Config<?> config =
			TypedConfiguration.newConfigItem(LabelProviderByExpression.Config.class);
		config.update(config.descriptor().getProperty("label"),
			parse("x -> $x.get(`TestTLScriptSecurity:PathNode#name`)"));
		LabelProviderByExpression<?> provider =
			new LabelProviderByExpression<>(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		becomeUser(_pathUser);
		assertEquals("a1", provider.getLabel(_a1));
	}

	/**
	 * R12: Only labels belong to Discover; a tooltip script is evaluated secured and does not
	 * disclose attributes of a discover-only object.
	 */
	public void testTooltipScriptSecured() throws Exception {
		TooltipProviderByExpression.Config<?> config =
			TypedConfiguration.newConfigItem(TooltipProviderByExpression.Config.class);
		config.update(config.descriptor().getProperty("tooltip"), parse(NAME_SCRIPT));
		TooltipProviderByExpression<?> provider =
			new TooltipProviderByExpression<>(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		becomeUser(_pathUser);
		// The denied read shows the placeholder (it formerly delivered no tooltip).
		assertEquals(TagUtil.encodeXML(MaskedValues.placeholder()), provider.getTooltip(_a1));
	}

	/**
	 * R12: In a {@link LabelByExpression}, the label script is evaluated unsecured, the tooltip
	 * script secured.
	 */
	public void testLabelByExpressionTooltipSecured() throws Exception {
		LabelByExpression.Config<?> config = TypedConfiguration.newConfigItem(LabelByExpression.Config.class);
		config.update(config.descriptor().getProperty("label"), parse(NAME_SCRIPT));
		config.update(config.descriptor().getProperty("tooltip"), parse(NAME_SCRIPT));
		LabelByExpression provider =
			new LabelByExpression(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		QueryExecutor tooltipExpr = (QueryExecutor) privateField(LabelByExpression.class, "_tooltipExpr", provider);
		becomeUser(_pathUser);
		assertEquals("a1", provider.getLabel(_a1));
		// A denied read throws the read-denied signal (it formerly delivered null).
		assertReadDenied(() -> tooltipExpr.execute(_a1));
	}

	/**
	 * R12: Like the label, an icon script is evaluated unsecured: a user holding only Discover on
	 * an object gets the same icon as a user who may read the attribute the icon is computed from.
	 */
	public void testIconScriptUnsecured() throws Exception {
		IconProviderByExpression.Config config =
			TypedConfiguration.newConfigItem(IconProviderByExpression.Config.class);
		config.update(config.descriptor().getProperty("icon"),
			parse("x -> if($x.get(`TestTLScriptSecurity:PathNode#name`) == 'a1', 'css:fas fa-check', 'css:fas fa-times')"));
		IconProviderByExpression provider =
			new IconProviderByExpression(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);

		becomeUser(PersonManager.getManager().getRoot());
		ThemeImage readerIcon = provider.getIcon(_a1, Flavor.DEFAULT);
		assertEquals(ThemeImage.cssIcon("fas fa-check"), readerIcon);

		becomeUser(_pathUser);
		// Precondition: the path user holds only Discover on a1.
		assertReadDenied(() -> eval(NAME_SCRIPT, _a1));
		assertEquals(readerIcon, provider.getIcon(_a1, Flavor.DEFAULT));
	}

	/**
	 * R12: A tooltip script reading the same attribute as the icon script of
	 * {@link #testIconScriptUnsecured()} stays secured and shows the placeholder to a user holding
	 * only Discover.
	 */
	public void testTooltipBesideIconScriptSecured() throws Exception {
		TooltipProviderByExpression.Config<?> config =
			TypedConfiguration.newConfigItem(TooltipProviderByExpression.Config.class);
		config.update(config.descriptor().getProperty("tooltip"), parse(NAME_SCRIPT));
		TooltipProviderByExpression<?> provider =
			new TooltipProviderByExpression<>(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);

		becomeUser(PersonManager.getManager().getRoot());
		assertEquals("a1", provider.getTooltip(_a1));

		becomeUser(_pathUser);
		assertEquals(TagUtil.encodeXML(MaskedValues.placeholder()), provider.getTooltip(_a1));
	}

	private static final String BS_SCRIPT = "x -> $x.get(`TestTLScriptSecurity:PathA#bs`)";

	/**
	 * Configuration with a function property implemented by a script.
	 */
	public interface WithFunction extends ConfigurationItem {
		/** Configuration name of {@link #getFunction()}. */
		String FUNCTION = "function";

		@Name(FUNCTION)
		ScriptFunction1<Object, Object> getFunction();
	}

	/**
	 * A label script configured directly at a property is evaluated without security, whatever its
	 * configuration says, like the label adapter: it reads the attribute of a discover-only object.
	 * A script function reading the same attribute is evaluated secured and is aborted.
	 */
	public void testDirectLabelScriptWithoutSecurity() throws Exception {
		LabelProvider secured = instance(read(TLLabel.class,
			"<config label-provider=\"" + TagUtil.encodeXMLAttribute(NAME_SCRIPT) + "\"/>").getLabelProvider());
		LabelProvider explicitlySecured = instance(read(TLLabel.class,
			"<config><label-provider " + WithScriptSecurity.WITHOUT_SECURITY + "=\"false\" get-label=\""
				+ TagUtil.encodeXMLAttribute(NAME_SCRIPT) + "\"/></config>").getLabelProvider());
		LabelProvider unsecured = instance(read(TLLabel.class,
			"<config><label-provider " + WithScriptSecurity.WITHOUT_SECURITY + "=\"true\" get-label=\""
				+ TagUtil.encodeXMLAttribute(NAME_SCRIPT) + "\"/></config>").getLabelProvider());

		LabelProviderByExpression.Config<?> config =
			TypedConfiguration.newConfigItem(LabelProviderByExpression.Config.class);
		config.update(config.descriptor().getProperty(LabelProviderByExpression.Config.LABEL), parse(NAME_SCRIPT));
		LabelProvider adapter = instance(config);

		IFunction1<Object, Object> function = read(WithFunction.class,
			"<config function=\"" + TagUtil.encodeXMLAttribute(NAME_SCRIPT) + "\"/>").getFunction().impl();

		becomeUser(_pathUser);
		assertEquals("a1", secured.getLabel(_a1));
		assertEquals("a1", explicitlySecured.getLabel(_a1));
		assertEquals("a1", unsecured.getLabel(_a1));
		assertEquals("a1", adapter.getLabel(_a1));
		assertReadDenied(() -> function.apply(_a1));
	}

	/**
	 * The result of a script configured directly at a property is filtered for the objects the
	 * current user may discover, unless its configuration switches the security off.
	 */
	public void testDirectScriptResultFilter() throws Exception {
		AttributeValueLocator secured = instance(read(DocumentStorage.TLFolderLocation.class,
			"<config><value>" + TagUtil.encodeXML(BS_SCRIPT) + "</value></config>").getValue());
		AttributeValueLocator unsecured = instance(read(DocumentStorage.TLFolderLocation.class,
			"<config><value " + WithScriptSecurity.WITHOUT_SECURITY + "=\"true\"><locate-attribute-value>"
				+ TagUtil.encodeXML(BS_SCRIPT) + "</locate-attribute-value></value></config>").getValue());

		AttributeValueLocatorByExpression.Config<?> config =
			TypedConfiguration.newConfigItem(AttributeValueLocatorByExpression.Config.class);
		config.update(config.descriptor().getProperty("expr"), parse(BS_SCRIPT));
		AttributeValueLocator adapter = instance(config);

		becomeUser(_pathUser);
		assertEquals(Arrays.asList(_b1), asList(secured.locateAttributeValue(_a1)));
		assertEquals(Arrays.asList(_b1, _b2), asList(unsecured.locateAttributeValue(_a1)));
		assertEquals(asList(adapter.locateAttributeValue(_a1)), asList(unsecured.locateAttributeValue(_a1)));
	}

	/**
	 * A script function is evaluated secured, unless its configuration switches the security off.
	 */
	public void testScriptFunctionWithoutSecurity() throws Exception {
		IFunction1<Object, Object> secured = read(WithFunction.class,
			"<config function=\"" + TagUtil.encodeXMLAttribute(BS_SCRIPT) + "\"/>").getFunction().impl();
		IFunction1<Object, Object> unsecured = read(WithFunction.class,
			"<config><function " + WithScriptSecurity.WITHOUT_SECURITY + "=\"true\" " + WithExpression.EXPRESSION
				+ "=\"" + TagUtil.encodeXMLAttribute(BS_SCRIPT) + "\"/></config>").getFunction().impl();

		becomeUser(_pathUser);
		assertEquals(Arrays.asList(_b1), asList(secured.apply(_a1)));
		assertEquals(Arrays.asList(_b1, _b2), asList(unsecured.apply(_a1)));
	}

	@SuppressWarnings("unchecked")
	private static <T extends ConfigurationItem> T read(Class<T> type, String xml) throws Exception {
		Map<String, ConfigurationDescriptor> descriptors =
			Collections.singletonMap("config", TypedConfiguration.getConfigurationDescriptor(type));
		Protocol log = new AssertProtocol();
		ConfigurationItem result = new ConfigurationReader(new DefaultInstantiationContext(log), descriptors)
			.setSource(CharacterContents.newContent(xml)).read();
		log.checkErrors();
		return (T) result;
	}

	@SuppressWarnings("unchecked")
	private static <T> T instance(PolymorphicConfiguration<?> config) {
		return (T) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/**
	 * R12: A title script is evaluated secured.
	 */
	public void testTitleScriptSecured() throws Exception {
		TitleByExpression.Config<?> config = TypedConfiguration.newConfigItem(TitleByExpression.Config.class);
		config.update(config.descriptor().getProperty("expr"), parse(NAME_SCRIPT));
		TitleByExpression<?> provider =
			new TitleByExpression<>(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		QueryExecutor titleExpr = (QueryExecutor) privateField(TitleByExpression.class, "_expr", provider);
		becomeUser(_pathUser);
		// A denied read throws the read-denied signal (it formerly delivered null).
		assertReadDenied(() -> titleExpr.execute(_a1));
	}

	/**
	 * R12: The header label of a column of a {@link DynamicColumnProviderByExpression} is computed
	 * unsecured; the columns and the cell values are computed secured.
	 */
	public void testDynamicColumnLabelUnsecured() throws Exception {
		DynamicColumnProviderByExpression provider = dynamicColumnProvider();
		QueryExecutor columns = (QueryExecutor) privateField(DynamicColumnProviderByExpression.class, "_columns", provider);
		QueryExecutor accessor =
			(QueryExecutor) privateField(DynamicColumnProviderByExpression.class, "_accessor", provider);
		java.lang.reflect.Method label =
			DynamicColumnProviderByExpression.class.getDeclaredMethod("label", Object.class, Object.class);
		label.setAccessible(true);

		becomeUser(_pathUser);
		assertEquals("The path user discovers a1 only.", Arrays.asList(_a1), asList(columns.execute(_root)));
		assertEquals("The label of a discover-only column object is filled.", "a1", label.invoke(provider, _a1, _root));
		// The cell value is read secured: the denied read throws the read-denied signal (it formerly
		// delivered null).
		assertReadDenied(() -> accessor.execute(_root, _a1, _root));

		becomeUser(_stranger);
		assertEquals("Without Discover, there is no column.", Arrays.asList(), asList(columns.execute(_root)));
	}

	private static DynamicColumnProviderByExpression dynamicColumnProvider() throws Exception {
		DynamicColumnProviderByExpression.Config<?> config =
			TypedConfiguration.newConfigItem(DynamicColumnProviderByExpression.Config.class);
		config.update(config.descriptor().getProperty(DynamicColumnProviderByExpression.Config.COLUMNS),
			parse("model -> all(`TestTLScriptSecurity:PathA`)"));
		config.update(config.descriptor().getProperty(DynamicColumnProviderByExpression.Config.COLUMN_LABEL),
			parse("column -> model -> $column.get(`TestTLScriptSecurity:PathNode#name`)"));
		config.update(config.descriptor().getProperty(DynamicColumnProviderByExpression.Config.COLUMN_TYPE),
			parse("`tl.core:String`"));
		config.update(config.descriptor().getProperty(DynamicColumnProviderByExpression.Config.ACCESSOR),
			parse("row -> column -> model -> $column.get(`TestTLScriptSecurity:PathNode#name`)"));
		// The table component is not resolved, the test does not adapt a table.
		return new DynamicColumnProviderByExpression(new DefaultInstantiationContext(TestDiscoverRight.class),
			config);
	}

	private static Object privateField(Class<?> type, String name, Object instance) throws Exception {
		java.lang.reflect.Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(instance);
	}

	/**
	 * R12: The veto message of a delete constraint is evaluated unsecured but names only objects
	 * the user may discover.
	 */
	public void testDeleteVetoMasksUndiscoverable() throws Exception {
		DeleteConstraintByExpression.Config<?> config =
			TypedConfiguration.newConfigItem(DeleteConstraintByExpression.Config.class);
		config.update(config.descriptor().getProperty("expr"),
			parse("r -> 'In use by {0}'@en.fill($r.get(`TestTLScriptSecurity:PathRoot#as`))"));
		DeleteConstraintByExpression<?> constraint =
			new DeleteConstraintByExpression<>(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		becomeUser(_pathUser);
		ResKey veto = constraint.getDeleteVeto(_root).get();
		assertEquals(Arrays.asList(_a1, I18NConstants.MASKED_OBJECT), asList(veto.arguments()[0]));
	}

	/**
	 * A deletion refused because other objects refer to the deleted one names the referring objects by
	 * their labels, not the links storing the references, and only those the user may discover.
	 */
	public void testReferredDeletionNamesDiscoverable() {
		inTransaction(() -> {
			_b1.tUpdateByName("keeps", Arrays.asList(_c1, _c2));
			_b2.tUpdateByName("keeps", Arrays.asList(_c1, _c2));
		});
		becomeUser(_pathUser);

		ResKey refusal = refusedDeletion(_c1);
		assertEquals(_c1, refusal.arguments()[0]);
		assertEquals(set(_b1, I18NConstants.MASKED_OBJECT), toSet(asList(refusal.arguments()[1])));
		String text = Resources.getInstance(Locale.ENGLISH).getString(refusal);
		assertTrue(text, text.startsWith("\"c1\" cannot be deleted"));
		assertTrue(text, text.contains("b1"));
		assertFalse(text, text.contains("b2"));
		assertFalse("No technical name: " + text, text.contains("TestTLScriptSecurity"));

		assertEquals("The deleted object is not named either.", I18NConstants.MASKED_OBJECT,
			refusedDeletion(_c2).arguments()[0]);
	}

	private void inTransaction(Runnable job) {
		try (Transaction tx = _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			job.run();
			tx.commit();
		}
	}

	private ResKey refusedDeletion(TLObject object) {
		try {
			inTransaction(object::tDelete);
		} catch (KnowledgeBaseUIException ex) {
			return ex.getErrorKey();
		}
		throw new AssertionError("The deletion of a referenced object must be refused.");
	}

	public void testConstraintMessageMasksUndiscoverable() {
		ResKey message = ResKey.forTest("test.masking.two").asResKey2().fill(_a2, _a1);
		becomeUser(_pathUser);
		ResKey masked = ToConstraintMessage.maskUndiscoverable(message);
		assertSame(I18NConstants.MASKED_OBJECT, masked.arguments()[0]);
		assertSame(_a1, masked.arguments()[1]);
		assertEquals(message.plain(), masked.plain());
	}

	public void testConstraintMessageMasksNested() {
		ResKey inner = ResKey.forTest("test.masking.inner").asResKey1().fill(_a2);
		ResKey message = ResKey.forTest("test.masking.outer").asResKey1().fill(inner);
		becomeUser(_pathUser);
		ResKey masked = ToConstraintMessage.maskUndiscoverable(message);
		ResKey maskedInner = (ResKey) masked.arguments()[0];
		assertSame(I18NConstants.MASKED_OBJECT, maskedInner.arguments()[0]);
	}

	public void testConstraintMessageUnchangedForDiscoverable() {
		ResKey message = ResKey.forTest("test.masking.one").asResKey1().fill(_a1);
		becomeUser(_pathUser);
		assertSame(message, ToConstraintMessage.maskUndiscoverable(message));
	}

	public void testConstraintMessageMasksCollectionElements() {
		ResKey message = ResKey.forTest("test.masking.list").asResKey1().fill(Arrays.asList(_a1, _a2));
		becomeUser(_pathUser);
		ResKey masked = ToConstraintMessage.maskUndiscoverable(message);
		assertEquals(Arrays.asList(_a1, I18NConstants.MASKED_OBJECT), masked.arguments()[0]);
	}

	public void testConstraintMessageMasksArrayElements() {
		ResKey message = ResKey.forTest("test.masking.array").asResKey1().fill((Object) new Object[] { _a2, _a1 });
		becomeUser(_pathUser);
		ResKey masked = ToConstraintMessage.maskUndiscoverable(message);
		assertTrue(Arrays.equals(new Object[] { I18NConstants.MASKED_OBJECT, _a1 }, (Object[]) masked.arguments()[0]));
	}

	/**
	 * Reading an attribute of an object being edited in a form is decided by the right on the edited
	 * object, while the value is the one of the form.
	 */
	public void testReadOfEditedObject() throws Exception {
		AttributeFormContext form = form();
		TLFormObject readable = form.editObject(_c1);
		TLFormObject denied = form.editObject(_a1);
		readable.tUpdateByName("name", "entered");
		denied.tUpdateByName("name", "entered");
		becomeUser(_pathUser);
		assertEquals("entered", eval(NAME_SCRIPT, readable));
		assertReadDenied(() -> eval(NAME_SCRIPT, denied));
		assertReadDenied(() -> eval(NAME_SCRIPT, _a1));
	}

	/**
	 * A script can ask for the right before it reads: the answer is the one for the edited object, as
	 * the read itself is decided.
	 */
	public void testRightsOfEditedObjectAsked() throws Exception {
		AttributeFormContext form = form();
		TLFormObject readable = form.editObject(_c1);
		TLFormObject denied = form.editObject(_a1);
		TLFormObject creation = creation();
		becomeUser(_pathUser);
		String guarded = "x -> $x.canReadAttribute(`TestTLScriptSecurity:PathNode#name`)"
			+ " ? $x.get(`TestTLScriptSecurity:PathNode#name`) : 'denied'";
		assertEquals("c1", eval(guarded, readable));
		assertEquals("denied", eval(guarded, denied));
		assertNull(eval(guarded, creation));
		for (String script : Arrays.asList("x -> $x.canRead()", "x -> $x.canExecute('Read')")) {
			assertEquals(script, Boolean.TRUE, eval(script, readable));
			assertEquals(script, Boolean.FALSE, eval(script, denied));
			assertEquals(script, Boolean.TRUE, eval(script, creation));
		}
	}

	/**
	 * The attributes of an object being created can be read.
	 */
	public void testReadOfObjectBeingCreated() throws Exception {
		TLFormObject creation = creation();
		creation.tUpdateByName("name", "entered");
		becomeUser(_stranger);
		assertEquals("entered", eval(NAME_SCRIPT, creation));
		assertNull(eval("x -> $x.container()", creation));
		assertEquals(set(), evalAsSet("x -> $x.referers(`TestTLScriptSecurity:PathRoot#as`)", creation));
	}

	public void testReferersOfEditedObject() throws Exception {
		AttributeFormContext form = form();
		TLFormObject readable = form.editObject(_c1);
		TLFormObject denied = form.editObject(_b1);
		becomeUser(_pathUser);
		assertEquals(set(_b1), evalAsSet("c -> $c.referers(`TestTLScriptSecurity:PathB#cs`)", readable));
		assertReadDenied(() -> eval("b -> $b.referers(`TestTLScriptSecurity:PathA#bs`)", denied));
	}

	public void testContainerOfEditedObject() throws Exception {
		AttributeFormContext form = form();
		TLFormObject readable = form.editObject(_c1);
		TLFormObject denied = form.editObject(_b1);
		becomeUser(_pathUser);
		assertNull(eval("c -> $c.container()", readable));
		assertReadDenied(() -> eval("b -> $b.container()", denied));
	}

	public void testAssociationNavigationFromEditedObject() throws Exception {
		TLFormObject denied = form().editObject(_b1);
		TLReference cs = (TLReference) part("PathB", "cs");
		TLReference bs = (TLReference) part("PathA", "bs");
		becomeUser(_pathUser);
		// The end at the node is the one of no reference: the right on the node decides.
		assertReadDenied(() -> eval(navigation(TLModelUtil.getOtherEnd(cs.getEnd()), cs.getEnd()), denied));
		// The end at the node is the one of the reference "bs".
		assertReadDenied(() -> eval(navigation(bs.getEnd(), TLModelUtil.getOtherEnd(bs.getEnd())), denied));
	}

	private static SearchExpression navigation(TLAssociationEnd source, TLAssociationEnd destination) {
		return SearchExpressionFactory.lambda("x",
			SearchExpressionFactory.associationNavigation(SearchExpressionFactory.var("x"), source, destination));
	}

	/**
	 * An object being edited in a form is as discoverable as the edited object, an object being
	 * created is discoverable.
	 */
	public void testDiscoverOfFormObject() {
		AttributeFormContext form = form();
		TLFormObject discoverable = form.editObject(_a1);
		TLFormObject undiscoverable = form.editObject(_a2);
		TLFormObject creation = creation();
		becomeUser(_pathUser);
		assertTrue(DiscoverRight.isDiscoverable(discoverable));
		assertFalse(DiscoverRight.isDiscoverable(undiscoverable));
		assertTrue(DiscoverRight.isMasked(undiscoverable));
		assertTrue(DiscoverRight.isDiscoverable(creation));
		assertEquals(Arrays.asList(discoverable, creation),
			DiscoverRight.filter(Arrays.asList(discoverable, undiscoverable, creation)));
		ResKey message = ResKey.forTest("test.masking.two").asResKey2().fill(undiscoverable, creation);
		ResKey masked = ToConstraintMessage.maskUndiscoverable(message);
		assertSame(I18NConstants.MASKED_OBJECT, masked.arguments()[0]);
		assertSame(creation, masked.arguments()[1]);
	}

	/**
	 * An option script reading a value of the edited object that the user must not read offers
	 * nothing instead of failing the form.
	 */
	public void testOptionsReadingDeniedValue() throws Exception {
		OptionsByExpression.Config<?> config = TypedConfiguration.newConfigItem(OptionsByExpression.Config.class);
		set(config, OptionsByExpression.Config.FUNCTION, "x -> [$x.get(`TestTLScriptSecurity:PathNode#name`)]");
		OptionsByExpression options =
			new OptionsByExpression(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);

		TreeOptionsByExpression.Config<?> treeConfig =
			TypedConfiguration.newConfigItem(TreeOptionsByExpression.Config.class);
		set(treeConfig, TreeOptionsByExpression.Config.ROOT_NODE, "x -> 'root'");
		set(treeConfig, TreeOptionsByExpression.Config.CHILDREN,
			"node -> x -> $node == 'root' ? [$x.get(`TestTLScriptSecurity:PathNode#name`)] : []");
		set(treeConfig, TreeOptionsByExpression.Config.PARENTS, "node -> x -> []");
		TreeOptionsByExpression treeOptions =
			new TreeOptionsByExpression(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, treeConfig);

		AttributeFormContext form = form();
		TLFormObject readable = form.editObject(_c1);
		TLFormObject denied = form.editObject(_a1);
		TLStructuredTypePart name = part("PathNode", "name");
		becomeUser(_pathUser);
		assertEquals(Arrays.asList("c1"), list(options, readable, name));
		assertEquals(Collections.emptyList(), list(options, denied, name));
		assertEquals(Arrays.asList("c1"), children(treeOptions, readable, name));
		assertEquals(Collections.emptyList(), children(treeOptions, denied, name));
	}

	private static void set(ConfigurationItem config, String property, String script) throws Exception {
		config.update(config.descriptor().getProperty(property), parse(script));
	}

	private static List<?> list(OptionsByExpression options, TLFormObject object, TLStructuredTypePart attribute) {
		return ((ListOptionModel<?>) options.generate(SimpleEditContext.createContext(object, attribute))).getBaseModel();
	}

	private static List<?> children(TreeOptionsByExpression options, TLFormObject object,
			TLStructuredTypePart attribute) {
		TLTreeModel<Object> tree = ((TreeOptionModel<Object>) options
			.generate(SimpleEditContext.createContext(object, attribute))).getBaseModel();
		return tree.getChildren(tree.getRoot()).stream().map(tree::getBusinessObject).toList();
	}

	private static AttributeFormContext form() {
		return new AttributeFormContext(ResPrefix.forTest("TestDiscoverRight"));
	}

	private static TLFormObject creation() {
		return form().createObject((TLClass) TLModelUtil.findType("TestTLScriptSecurity:PathA"), null);
	}

	public static Test suite() {
		return suite(TestDiscoverRight.class,
			AccessManager.Module.INSTANCE,
			TLSecurityDeviceManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE);
	}

}
