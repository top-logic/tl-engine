/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.security;

import static com.top_logic.model.search.expr.KBQuery.Execution.DATABASE;
import static com.top_logic.model.search.expr.KBQuery.Execution.MEMORY;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;

import junit.framework.Test;

import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.element.boundsec.manager.StorageAccessManager;
import com.top_logic.knowledge.security.SecurityStorage;
import test.com.top_logic.basic.ReflectionUtils;
import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.Branch;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.UpdateListener;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.security.AccessScope;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.security.ReferenceContext;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;

/**
 * Test of the rights that are known for all objects of a type
 * ({@link ModelAccessRights#getAccessScope(Person, TLClass, BoundCommandGroup, ReferenceContext)}), and
 * of the queries that use them to run in the database alone ({@link KBQuery#getExecution(EvalContext)}).
 *
 * <p>
 * The type <code>Item</code> of the module <code>TestAccessScope</code> has one specialization for each
 * way in which a user can get a right on an object, see <code>TestAccessScope-test.config.xml</code>.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestAccessScope extends AbstractSearchExpressionTest {

	private static final String MODULE = "TestAccessScope";

	private static final String STAFF_GROUP = "accessScopeStaff";

	private static final String LATER_GROUP = "accessScopeLater";

	private static final List<BoundCommandGroup> OPERATIONS = List.of(SimpleBoundCommandGroup.DISCOVER,
		SimpleBoundCommandGroup.READ, SimpleBoundCommandGroup.WRITE, SimpleBoundCommandGroup.DELETE);

	private static final String ALL = "all(`TestAccessScope:%s`)";

	private final Map<ObjectKey, KnowledgeItem> _toDelete = new HashMap<>();

	private final UpdateListener _creationListener = new UpdateListener() {
		@Override
		public void notifyUpdate(KnowledgeBase sender, UpdateEvent event) {
			_toDelete.putAll(event.getCreatedObjects());
			_toDelete.keySet().removeAll(event.getDeletedObjectKeys());
		}
	};

	private Person _root;

	/** Member of the group {@link #STAFF_GROUP}. */
	private Person _staff;

	/** Holds the role <code>RootReader</code> on the singleton <code>ROOT</code>. */
	private Person _rootReader;

	/** Holds the role <code>Reader</code> on {@link #_area1}, and on one object of each type. */
	private Person _areaReader;

	/** The owner of {@link #_area1} and of some items. */
	private Person _owner;

	private Person _nobody;

	private Person _restricted;

	private TLObject _area1;

	private TLObject _area2;

	private TLObject _rootObject;

	private Group _group;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		kb().addUpdateListener(_creationListener);
		// A started application has built the security storage.
		assertTrue(AccessManager.getInstance().reload());
		_root = PersonManager.getManager().getRoot();
		_rootObject = module().getSingleton("ROOT");
		try (Transaction tx = begin()) {
			_staff = TestPerson.createPerson("accessScopeStaffUser");
			_rootReader = TestPerson.createPerson("accessScopeRootReader");
			_areaReader = TestPerson.createPerson("accessScopeAreaReader");
			_owner = TestPerson.createPerson("accessScopeOwner");
			_nobody = TestPerson.createPerson("accessScopeNobody");
			_restricted = TestPerson.createPerson("accessScopeRestricted");
			_restricted.setRestrictedUser(Boolean.TRUE);
			tx.commit();
		}
		try (Transaction tx = begin()) {
			_group = Group.createGroup(STAFF_GROUP);
			_group.addMember(_staff);
			_group.addMember(_restricted);

			_area1 = create("Area", "area1", null, _owner);
			_area1.tUpdateByName("amount", Integer.valueOf(7));
			_area2 = create("Area", "area2", null, null);
			BoundedRole.assignRole(_rootObject, _rootReader, role("RootReader"));
			BoundedRole.assignRole(_area1, _areaReader, role("Reader"));

			for (TLClass type : itemTypes()) {
				if (type.getName().equals("Area")) {
					continue;
				}
				TLObject a = create(type.getName(), "a", _area1, _owner);
				TLObject b = create(type.getName(), "b", _area2, _nobody);
				TLObject c = create(type.getName(), "c", null, null);
				TLObject d = create(type.getName(), "d", _area1, null);
				a.tUpdateByName("amount", Integer.valueOf(1));
				b.tUpdateByName("amount", Integer.valueOf(2));
				d.tUpdateByName("amount", Integer.valueOf(4));
				a.tUpdateByName("flag", Boolean.TRUE);
				a.tUpdateByName("hiddenArea", _area1);
				b.tUpdateByName("partner", a);
				c.tUpdateByName("partner", _area1);
				BoundedRole.assignRole(b, _areaReader, role("Reader"));
			}
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		kb().removeUpdateListener(_creationListener);
		try (Transaction tx = begin()) {
			KBUtils.deleteAllKI(_toDelete.values().iterator());
			tx.commit();
		}
		super.tearDown();
	}

	@Override
	protected boolean checksSecurity() {
		return true;
	}

	public void testAdministrator() {
		assertScopes(_root, AccessScope.ALL, itemTypes());
	}

	public void testNoUser() {
		assertScopes(null, AccessScope.NONE, itemTypes());
	}

	/** A restricted user reads like any other user, but modifies nothing. */
	public void testRestrictedUser() {
		assertScope(AccessScope.ALL, _restricted, "GroupItem");
		assertEquals(AccessScope.NONE, rights().getAccessScope(_restricted, type("OpenItem"),
			SimpleBoundCommandGroup.WRITE, ReferenceContext.NONE));
	}

	public void testBypass() throws Throwable {
		ThreadContext.inSystemContext(TestAccessScope.class, () -> {
			assertScope(AccessScope.ALL, null, "PlainItem");
			return null;
		});
	}

	public void testWithoutSecurity() {
		assertScope(AccessScope.ALL, _nobody, "OpenItem");
	}

	public void testNoGrant() {
		assertScope(AccessScope.NONE, _staff, "PlainItem");
		assertScope(AccessScope.NONE, _areaReader, "PlainItem");
	}

	public void testGroup() {
		assertScope(AccessScope.ALL, _staff, "GroupItem");
		assertScope(AccessScope.NONE, _nobody, "GroupItem");
	}

	/** A specialization is answered with its own rights, not with those of the queried type. */
	public void testSpecialization() {
		assertScope(AccessScope.NONE, _staff, "RevokedItem");
		assertScope(AccessScope.NONE, _staff, "AssignedItem");
		assertScope(AccessScope.DIFFERS, _areaReader, "AssignedItem");
	}

	/** The role assigned to single objects is not known in advance. */
	public void testAssignedRole() {
		assertScope(AccessScope.DIFFERS, _areaReader, "Area");
	}

	/** A group that is created, renamed, and left after the rules were loaded. */
	public void testGroupChanges() {
		assertScope(AccessScope.NONE, _nobody, "MissingGroupItem");
		Group group = inTransaction(() -> {
			Group result = Group.createGroup(LATER_GROUP);
			result.addMember(_nobody);
			return result;
		});
		assertScope(AccessScope.ALL, _nobody, "MissingGroupItem");
		inTransaction(() -> {
			group.removeMember(_nobody);
			return null;
		});
		assertNotAll(_nobody, "MissingGroupItem");
		inTransaction(() -> {
			group.addMember(_nobody);
			group.setName("accessScopeOther");
			return null;
		});
		assertNotAll(_nobody, "MissingGroupItem");
		inTransaction(() -> {
			group.setName(LATER_GROUP);
			return null;
		});
		assertScope(AccessScope.ALL, _nobody, "MissingGroupItem");
		inTransaction(() -> {
			group.tDelete();
			return null;
		});
		assertNotAll(_nobody, "MissingGroupItem");
	}

	public void testSingletonInheritance() {
		assertScope(AccessScope.ALL, _rootReader, "SingletonItem");
		assertScope(AccessScope.NONE, _nobody, "SingletonItem");
		inTransaction(() -> {
			BoundedRole.removeRoleForPerson(_rootObject, _rootReader, role("RootReader"));
			return null;
		});
		assertNotAll(_rootReader, "SingletonItem");
	}

	/** The rule requires a type at the end of its path that the singleton does not have. */
	public void testSourceType() {
		assertNotAll(_rootReader, "SourceTypeItem");
	}

	public void testSingletonRoleParent() {
		assertScope(AccessScope.ALL, _rootReader, "RoleParentItem");
		assertNotAll(_staff, "RoleParentItem");
	}

	/** The implementation class computes other role parents than the configured ones. */
	public void testOwnRoleParents() {
		assertTrue(anyInstance("ClassItem") instanceof OwnRoleParents);
		assertScope(AccessScope.DIFFERS, _rootReader, "ClassItem");
	}

	/** Anchored rules grant nothing on a current object. */
	public void testAnchored() {
		assertNotAll(_staff, "AnchoredItem");
		assertNotAll(_rootReader, "AnchoredParentItem");
	}

	/** A singleton with rights or operations of its own differs from the other objects of its type. */
	public void testSingletonSettings() {
		assertScope(AccessScope.DIFFERS, _staff, "SingleItem");
		assertScope(AccessScope.DIFFERS, _nobody, "SingleItem");
		assertScope(AccessScope.DIFFERS, _staff, "SingleOperationItem");
	}

	/** A rule for a singleton says nothing about the other objects of its type. */
	public void testSingletonRule() {
		assertScope(AccessScope.DIFFERS, _staff, "SingletonRuleItem");
	}

	public void testReferenceContext() {
		ReferenceContext area1 = context("area", _area1);
		ReferenceContext area2 = context("area", _area2);
		for (String type : List.of("AreaRoleItem", "AreaRoleParentItem", "AreaParentItem", "AreaAndGroupItem")) {
			assertScope(AccessScope.DIFFERS, _areaReader, type);
			assertScope(AccessScope.ALL, _areaReader, type, area1);
			assertNotAll(_areaReader, type, area2);
			assertNotAll(_nobody, type, area1);
		}
		assertScope(AccessScope.NONE, _areaReader, "AreaParentItem", area2);
		assertScope(AccessScope.NONE, _areaReader, "AreaAndGroupItem", area2);

		assertScope(AccessScope.DIFFERS, _owner, "OwnerItem");
		assertScope(AccessScope.ALL, _owner, "OwnerItem", context("owner", _owner));
		assertNotAll(_owner, "OwnerItem", context("owner", _nobody));

		// The area is known, but neither its owner nor the result of the script.
		assertScope(AccessScope.DIFFERS, _owner, "LongPathItem", area1);
		assertScope(AccessScope.DIFFERS, _areaReader, "ScriptParentItem", area1);

		assertScope(AccessScope.DIFFERS, _areaReader, "LongRolePathItem", area1);
		assertScope(AccessScope.DIFFERS, _areaReader, "InverseItem", area1);

		// An access parent only decides the operations it is restricted to.
		assertScope(AccessScope.NONE, _areaReader, "WriteParentItem", area1);
		assertScope(AccessScope.ALL, _areaReader, "AnyParentItem", area1);
		assertScope(AccessScope.NONE, _areaReader, "AnyParentItem", area2);
		assertNotAll(_areaReader, "AnyParentItem", context("partner", _area1));

		// Another reference to the same object.
		assertScope(AccessScope.DIFFERS, _areaReader, "AreaRoleItem", context("partner", _area1));
	}

	/** Only a committed current object at the end of a single-valued reference is a known target. */
	public void testReferenceContextRejectsTarget() {
		TLReference area = (TLReference) type("AreaParentItem").getPart("area");
		try (Transaction tx = begin()) {
			TLObject created = create("Area", "new", null, null);
			assertNull(ReferenceContext.NONE.with(area, created).getTarget(type("AreaParentItem"), area));
			tx.rollback();
		}
		TLObject historic = WrapperHistoryUtils.getWrapper(HistoryUtils.getLastRevision(), _area1);
		assertNull(ReferenceContext.NONE.with(area, historic).getTarget(type("AreaParentItem"), area));
		assertSame(_area1, context("area", _area1).getTarget(type("AreaParentItem"), area));

		// The target of a historic reference is a version.
		TLReference version = (TLReference) type("AreaParentItem").getPart("version");
		assertNull(ReferenceContext.NONE.with(version, _area1).getTarget(type("AreaParentItem"), version));
	}

	public void testAttributes() {
		assertScope(AccessScope.ALL, _staff, "GroupItem", "name");
		assertScope(AccessScope.NONE, _staff, "GroupItem", "secret");
		assertNotAll(_staff, "GroupItem", "hidden");
		assertScope(AccessScope.ALL, _nobody, "OpenItem", "secret");
		assertScope(AccessScope.NONE, null, "GroupItem", "name");
		assertScope(AccessScope.ALL, _root, "GroupItem", "secret");

		assertEquals(AccessScope.ALL, rights().getAccessScope(_areaReader, type("AreaRoleParentItem"),
			part("AreaRoleParentItem", "hidden"), SimpleBoundCommandGroup.READ, context("area", _area1)));
		assertEquals(AccessScope.ALL, rights().getAccessScope(_areaReader, type("AreaParentItem"),
			part("AreaParentItem", "hidden"), SimpleBoundCommandGroup.READ, context("area", _area1)));
		crossCheck();
	}

	public void testDiscoverAttributes() {
		assertEquals(AccessScope.ALL, rights().getAccessScope(_staff, type("DiscoverItem"),
			SimpleBoundCommandGroup.DISCOVER, ReferenceContext.NONE));
		assertEquals(AccessScope.NONE, rights().getAccessScope(_staff, type("DiscoverItem"),
			SimpleBoundCommandGroup.READ, ReferenceContext.NONE));
		assertScope(AccessScope.ALL, _staff, "DiscoverItem", "name");
		assertScope(AccessScope.NONE, _staff, "DiscoverItem", "amount");
	}

	/** An abstract type has no objects of its own. */
	public void testAbstractType() {
		assertEquals(AccessScope.DIFFERS, rights().getAccessScope(_root, type("Item"),
			SimpleBoundCommandGroup.READ, ReferenceContext.NONE));
	}

	/**
	 * While the security storage may not hold the entries of the loaded rules, the rules do not decide:
	 * the roles on a single object are read from the storage.
	 */
	public void testStorageNotUpToDate() throws Exception {
		StorageAccessManager manager = (StorageAccessManager) AccessManager.getInstance();
		SecurityStorage storage = manager.getSecurityStorage();

		assertNotAllWhile(storage, "rebuildFlag", Boolean.TRUE);
		assertNotAllWhile(storage, "rebuildFlag", null);
		assertNotAllWhile(storage, "autoUpdate", Boolean.FALSE);
		assertNotAllWhile(manager, "dirty", Boolean.TRUE);

		setStorageDirty(storage, true);
		try {
			assertNotAll(_staff, "GroupItem", ReferenceContext.NONE);
		} finally {
			setStorageDirty(storage, false);
		}
		assertScope(AccessScope.ALL, _staff, "GroupItem");

		// Another cluster node has updated the storage for other rules.
		String generation = changeStoredGeneration("4711");
		try {
			assertNotAll(_staff, "GroupItem", ReferenceContext.NONE);
		} finally {
			changeStoredGeneration(generation);
		}
		assertScope(AccessScope.ALL, _staff, "GroupItem");
	}

	private void assertNotAllWhile(Object holder, String field, Object value) {
		Object before = ReflectionUtils.setValue(holder, field, value);
		try {
			assertNotAll(_staff, "GroupItem", ReferenceContext.NONE);
			assertNotAll(_areaReader, "AreaRoleItem", context("area", _area1));
		} finally {
			ReflectionUtils.setValue(holder, field, before);
		}
		assertScope(AccessScope.ALL, _staff, "GroupItem");
	}

	private static void setStorageDirty(SecurityStorage storage, boolean dirty) {
		ReflectionUtils.executeMethod(storage, "setDirty", new Class<?>[] { boolean.class },
			new Object[] { Boolean.valueOf(dirty) });
	}

	private static String changeStoredGeneration(String value) throws SQLException {
		String property = "roleRules.generation";
		ConnectionPool pool = ConnectionPoolRegistry.getDefaultConnectionPool();
		PooledConnection connection = pool.borrowWriteConnection();
		try {
			String before = DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY, property);
			DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, property, value);
			connection.commit();
			return before;
		} finally {
			pool.releaseWriteConnection(connection);
		}
	}

	/** Everybody reads most of the elements of the model, but does not modify them. */
	public void testModelElements() {
		int all = 0;
		for (TLClass type : TLModelUtil.findModule("tl.model").getClasses()) {
			if (type.isAbstract()) {
				continue;
			}
			AccessScope scope = rights().getAccessScope(_nobody, type, SimpleBoundCommandGroup.READ,
				ReferenceContext.NONE);
			if (scope == AccessScope.ALL) {
				all++;
			}
			for (TLObject element : instances(type)) {
				if (scope != AccessScope.DIFFERS) {
					assertEquals(type + ": " + element, scope == AccessScope.ALL,
						rights().isAllowed(_nobody, element, SimpleBoundCommandGroup.READ));
				}
			}
			assertNotSame(type.toString(), AccessScope.ALL, rights().getAccessScope(_nobody, type,
				SimpleBoundCommandGroup.WRITE, ReferenceContext.NONE));
		}
		assertTrue("No type with known implementation class.", all > 0);
	}

	/** A user reads the author of the own revisions only. */
	public void testRevisionAuthor() {
		TLClass revision = (TLClass) TLModelUtil.findType("tl.core:Revision");
		TLStructuredTypePart author = revision.getPart("author");
		assertEquals(AccessScope.DIFFERS, rights().getAccessScope(_staff, revision, author,
			SimpleBoundCommandGroup.READ, ReferenceContext.NONE));
	}

	/** An answer {@link AccessScope#ALL} or {@link AccessScope#NONE} is that for each single object. */
	public void testCrossCheck() {
		int decided = crossCheck();
		assertTrue("Only " + decided + " decisions.", decided > 1000);
	}

	/** Compares all answers of the analysis with the decision at each object. */
	private int crossCheck() {
		Map<String, ReferenceContext> contexts = new LinkedHashMap<>();
		contexts.put("", ReferenceContext.NONE);
		contexts.put("area=area1", context("area", _area1));
		contexts.put("area=area2", context("area", _area2));
		contexts.put("owner=owner", context("owner", _owner));
		contexts.put("partner=area1", context("partner", _area1));
		Map<String, Predicate<TLObject>> filters = new HashMap<>();
		filters.put("", x -> true);
		filters.put("area=area1", x -> x.tValueByName("area") == _area1);
		filters.put("area=area2", x -> x.tValueByName("area") == _area2);
		filters.put("owner=owner", x -> x.tValueByName("owner") == _owner);
		filters.put("partner=area1", x -> x.tValueByName("partner") == _area1);

		int decided = 0;
		List<Person> users = new ArrayList<>(
			List.of(_root, _staff, _rootReader, _areaReader, _owner, _nobody, _restricted));
		users.add(null);
		for (Person user : users) {
			becomeUser(user);
			for (TLClass type : itemTypes()) {
				List<TLObject> all = instances(type);
				for (Entry<String, ReferenceContext> context : contexts.entrySet()) {
					List<TLObject> objects = all.stream().filter(filters.get(context.getKey())).toList();
					for (BoundCommandGroup operation : OPERATIONS) {
						decided += check(user, type, context,
							rights().getAccessScope(user, type, operation, context.getValue()), objects,
							operation.getID(), x -> rights().isAllowed(user, x, operation));
						for (TLStructuredTypePart part : type.getAllParts()) {
							decided += check(user, type, context,
								rights().getAccessScope(user, type, part, operation, context.getValue()), objects,
								operation.getID() + "#" + part.getName(),
								x -> rights().isAllowed(user, x, part, operation));
						}
					}
				}
			}
		}
		becomeUser(null);
		return decided;
	}

	private static int check(Person user, TLClass type, Entry<String, ReferenceContext> context, AccessScope scope,
			List<TLObject> objects, String operation, Predicate<TLObject> decision) {
		if (scope == AccessScope.DIFFERS) {
			return 0;
		}
		for (TLObject object : objects) {
			assertEquals((user == null ? "anonymous" : user.getName()) + " " + operation + " on "
				+ object.tValueByName("name") + " of " + type + " with " + context.getKey(),
				scope == AccessScope.ALL, decision.test(object));
		}
		return objects.size();
	}

	public void testQueryAllVisible() throws Exception {
		assertExecution(DATABASE, 4, _staff, ALL.formatted("GroupItem"));
		assertExecution(KBQuery.Execution.NONE, 0, _nobody, ALL.formatted("GroupItem"));
		assertExecution(KBQuery.Execution.NONE, 0, _staff, ALL.formatted("RevokedItem"));
		assertExecution(DATABASE, 4, _nobody, ALL.formatted("OpenItem"));
		assertExecution(MEMORY, 2, _areaReader, ALL.formatted("AreaParentItem"));
	}

	public void testQueryPrimitiveFilter() throws Exception {
		assertExecution(DATABASE, 2, _staff, filter("GroupItem", "$x.get(#amount) >= 2"));
		assertExecution(DATABASE, 1, _staff, filter("GroupItem", "$x.get(#amount) == 2"));
		assertExecution(DATABASE, 1, _staff, filter("GroupItem", "$x.get(#amount) == null"));
		assertExecution(DATABASE, 1, _staff,
			filter("GroupItem", "$x.get(#amount) >= 2") + ".filter(y -> $y.get(`TestAccessScope:Item#amount`) < 4)");
		assertExecution(DATABASE, 3, _staff,
			filter("GroupItem", "$x.get(#flag) or !($x.get(#amount) == 2) or $x.get(#amount) == null"));
	}

	/** The comparison of values in the database is that of a script. */
	public void testQueryValueComparison() throws Exception {
		inTransaction(() -> {
			create("GroupItem", "", null, null);
			create("GroupItem", null, null, null);
			create("GroupItem", "A", null, null);
			create("GroupItem", "a ", null, null);
			return null;
		});
		// The collation of the column ignores the case.
		assertExecution(MEMORY, 1, _staff, filter("GroupItem", "$x.get(#name) == 'a'"));
		assertResult(6, _staff, filter("GroupItem", "$x.get(#name) != ''"));
		assertResult(1, _staff, filter("GroupItem", "$x.get(#amount) == 2.0"));
		assertResult(0, _staff, filter("GroupItem", "$x.get(#amount) == 1.5"));
		assertResult(2, _staff, filter("GroupItem", "$x.get(#amount) > 1.5"));
		assertResult(1, _staff, filter("GroupItem", "$x.get(#amount) < 1.5"));
		assertResult(2, _staff, "n -> " + filter("GroupItem", "$x.get(#amount) > $n"), Double.valueOf(1.5));
		assertResult(0, _staff, "n -> " + filter("GroupItem", "$x.get(#amount) == $n"), Double.valueOf(1.5));
		assertResult(1, _staff, "n -> " + filter("GroupItem", "$x.get(#amount) == $n"), Double.valueOf(2));
		assertResult(1, _staff, "n -> " + filter("GroupItem", "$x.get(#amount) == $n"), Long.valueOf(2));
		assertResult(0, _staff, filter("GroupItem", "$x.get(#name) == 2"));
	}

	private void assertResult(int size, Person user, String script, Object... args) throws Exception {
		becomeUser(user);
		assertEquals(script, size, evalAsSet(script, args).size());
	}

	/** An unset boolean is <code>false</code> for a script, but <code>NULL</code> in the database. */
	public void testQueryBooleanFilter() throws Exception {
		assertExecution(DATABASE, 1, _staff, filter("GroupItem", "$x.get(#flag)"));
		assertExecution(DATABASE, 3, _staff, filter("GroupItem", "!($x.get(#flag))"));
		assertExecution(MEMORY, 0, _staff, filter("GroupItem", "$x.get(#flag) == null"));
	}

	/** A filter reading what the user may not read drops the hit. */
	public void testQueryUnreadableAttribute() throws Exception {
		assertExecution(MEMORY, 0, _staff, filter("GroupItem", "$x.get(#secret) == null"));
		assertExecution(MEMORY, 0, _staff, filter("GroupItem", "$x.get(#hidden) == null"));
		assertExecution(MEMORY, 0, _staff, filter("DiscoverItem", "$x.get(#amount) == null"));
		assertExecution(DATABASE, 1, _staff, filter("DiscoverItem", "$x.get(#flag)"));
		assertExecution(MEMORY, 12, _root, filter("GroupItem", "$x.get(#secret) == null"));
		assertExecution(DATABASE, 3, _root, filter("GroupItem", "$x.get(#flag)"));
	}

	/** Part of the filter must be evaluated in memory. */
	public void testQueryInterpretedFilter() throws Exception {
		assertExecution(MEMORY, 1, _staff, filter("GroupItem", "$x.get(#name).toUpperCase() == 'A'"));
		assertExecution(MEMORY, 1, _staff,
			filter("GroupItem", "$x.get(#amount) >= 1 and $x.get(#name).toUpperCase() == 'A'"));
	}

	/**
	 * A reference to an object the user cannot discover has no value for a script. Compared with an
	 * object the user can discover, this makes no difference.
	 */
	public void testQueryReferenceFilter() throws Exception {
		String byArea = "a -> " + filter("OpenItem", "$x.get(#area) == $a");
		assertExecution(MEMORY, 0, _nobody, byArea, _area1);
		assertExecution(DATABASE, 2, _areaReader, byArea, _area1);
		assertExecution(MEMORY, 0, _areaReader, byArea, _area2);
		assertExecution(DATABASE, 2, _root, byArea, _area1);

		String notArea = "a -> " + filter("OpenItem", "!($x.get(#area) == $a)");
		assertExecution(DATABASE, 2, _areaReader, notArea, _area1);
		assertExecution(MEMORY, 4, _areaReader, notArea, _area2);

		// The reference itself is not readable.
		String byHiddenArea = "a -> " + filter("OpenItem", "$x.get(#hiddenArea) == $a");
		assertExecution(DATABASE, 1, _areaReader, byHiddenArea, _area1);
		byHiddenArea = "a -> " + filter("AreaParentItem", "$x.get(#area) == $a and $x.get(#hiddenArea) == $a");
		assertExecution(MEMORY, 0, _areaReader, byHiddenArea, _area1);
		assertExecution(DATABASE, 1, _root, byHiddenArea, _area1);

		// Whether a reference is empty depends on the rights on all of its targets.
		assertExecution(MEMORY, 4, _nobody, filter("OpenItem", "$x.get(#area) == null"));
		assertExecution(MEMORY, 2, _areaReader, filter("OpenItem", "$x.get(#area) == null"));
		assertExecution(DATABASE, 1, _root, filter("OpenItem", "$x.get(#area) == null"));
		assertExecution(MEMORY, 4, _nobody, byArea, (Object) null);
	}

	/** The attributes of the target of a reference. */
	public void testQueryNavigation() throws Exception {
		String areaName = filter("OpenItem", "$x.get(#area).get(#amount) == 7");
		assertExecution(MEMORY, 0, _nobody, areaName);
		assertExecution(MEMORY, 2, _areaReader, areaName);
		assertExecution(DATABASE, 2, _root, areaName);

		// All targets become visible.
		inTransaction(() -> {
			BoundedRole.assignRole(_area2, _areaReader, role("Reader"));
			return null;
		});
		assertExecution(MEMORY, 2, _areaReader, areaName);
	}

	/** The filter leads all hits to the same object, which decides. */
	public void testQueryContext() throws Exception {
		for (String type : List.of("AreaParentItem", "AreaRoleItem", "AreaRoleParentItem", "AreaAndGroupItem")) {
			String byArea = "a -> " + filter(type, "$x.get(#area) == $a");
			assertExecution(DATABASE, 2, _areaReader, byArea, _area1);
			assertExecution(DATABASE, 1, _areaReader,
				"a -> " + filter(type, "$x.get(#amount) >= 2 and $a == $x.get(#area)"), _area1);
			assertExecution(DATABASE, 1, _areaReader,
				byArea + ".filter(y -> $y.get(`TestAccessScope:Item#amount`) == 1)", _area1);
			// No condition all hits must fulfill.
			assertExecution(MEMORY, 2, _areaReader,
				"a -> " + filter(type, "$x.get(#area) == $a or $x.get(#amount) == null"), _area1);
			// Only the object in the other area with a directly assigned role may be visible.
			int others = (int) instances(type(type)).stream()
				.filter(x -> x.tValueByName("area") != _area1)
				.filter(x -> rights().isAllowed(_areaReader, x, SimpleBoundCommandGroup.READ))
				.count();
			assertExecution(MEMORY, others, _areaReader, "a -> " + filter(type, "!($x.get(#area) == $a)"), _area1);
		}
		assertExecution(KBQuery.Execution.NONE, 0, _areaReader,
			"a -> " + filter("AreaParentItem", "$x.get(#area) == $a"), _area2);
	}

	/** Types without visible objects are not queried, the others decide about the execution. */
	public void testQueryMixedTypes() throws Exception {
		// RevokedItem and AssignedItem are specializations nobody of the staff can see.
		KBQuery query = query(ALL.formatted("GroupItem"));
		assertEquals(3, query.getInstances().types().size());
		assertExecution(DATABASE, 4, _staff, ALL.formatted("GroupItem"));
		assertExecution(DATABASE, 2, _staff, filter("GroupItem", "$x.get(#amount) >= 2"));
		// The user has a directly assigned role on one object of each type.
		assertExecution(MEMORY, 3, _areaReader, ALL.formatted("GroupItem"));
	}

	/** The rights are defined for committed data only. */
	public void testQueryUncommittedChanges() throws Exception {
		try (Transaction tx = begin()) {
			create("GroupItem", "new", null, null);
			// Objects of the running transaction are no hits.
			assertExecution(MEMORY, 4, _staff, ALL.formatted("GroupItem"));
			tx.rollback();
		}
		assertExecution(DATABASE, 4, _staff, ALL.formatted("GroupItem"));
	}

	/** An object without storage and the {@link KnowledgeItem} of an object cannot be compared. */
	public void testQueryKnowledgeItem() throws Exception {
		String byArea = "a -> " + filter("OpenItem", "$x.get(#area) == $a");
		becomeUser(_nobody);
		assertNotSame(DATABASE, executionOf(byArea, _area1.tHandle()));
		becomeUser(_areaReader);
		assertEquals(MEMORY, executionOf(byArea, _area1.tHandle()));
		assertEquals(Collections.emptySet(), evalAsSet(byArea, _area1.tHandle()));
	}

	/** The access rights are defined for the data of the trunk. */
	public void testQueryBranch() throws Exception {
		Branch branch = HistoryUtils.createBranch(HistoryUtils.getTrunk(), HistoryUtils.getLastRevision(), null);
		becomeUser(_staff);
		String all = ALL.formatted("GroupItem");
		assertEquals(DATABASE, executionOf(all));
		Branch before = HistoryUtils.setContextBranch(branch);
		try {
			assertEquals(MEMORY, executionOf(all));
		} finally {
			HistoryUtils.setContextBranch(before);
		}
	}

	/** The change of a role is effective in the next execution. */
	public void testQueryAfterRoleChange() throws Exception {
		SearchExpression search = search(ALL.formatted("GroupItem"));
		QueryExecutor executor = QueryExecutor.compile(kb(), model(), search);
		becomeUser(_staff);
		assertEquals(4, ((Collection<?>) executor.execute()).size());
		inTransaction(() -> {
			_group.removeMember(_staff);
			return null;
		});
		assertEquals(0, ((Collection<?>) executor.execute()).size());
		inTransaction(() -> {
			_group.addMember(_staff);
			return null;
		});
		assertEquals(4, ((Collection<?>) executor.execute()).size());
	}

	/**
	 * Asserts that the query runs as expected and delivers the same list as the evaluation in memory,
	 * for this and all other users.
	 */
	private void assertExecution(KBQuery.Execution expected, int size, Person user, String script, Object... args)
			throws Exception {
		for (Person other : List.of(_root, _staff, _rootReader, _areaReader, _owner, _nobody, _restricted)) {
			becomeUser(other);
			evalAsSet(script, args);
		}
		becomeUser(user);
		Set<?> result = evalAsSet(script, args);
		assertEquals(script, size, result.size());
		assertEquals(script, expected, executionOf(script, args));

		// The query itself delivers no object that only the filter of the final result removes.
		Object hits = QueryExecutor.compile(kb(), model(), search(script)).executeIntermediate(args);
		assertEquals(script, result, asSet(hits));
	}

	private static KBQuery query(String script) throws Exception {
		return (KBQuery) QueryExecutor.compileExpr(kb(), model(), search(script));
	}

	/** A script filtering a type, where <code>#name</code> is an attribute of <code>Item</code>. */
	private static String filter(String type, String condition) {
		return ALL.formatted(type) + ".filter(x -> "
			+ condition.replaceAll("#(\\w+)", "`TestAccessScope:Item#$1`") + ")";
	}

	private void assertScopes(Person user, AccessScope expected, Collection<TLClass> types) {
		for (TLClass type : types) {
			if (type.getName().equals("OpenItem")) {
				continue;
			}
			assertScope(expected, user, type.getName());
		}
	}

	private void assertScope(AccessScope expected, Person user, String type) {
		assertScope(expected, user, type, ReferenceContext.NONE);
	}

	private void assertScope(AccessScope expected, Person user, String type, ReferenceContext context) {
		assertEquals(type, expected,
			rights().getAccessScope(user, type(type), SimpleBoundCommandGroup.READ, context));
		if (context == ReferenceContext.NONE && expected != AccessScope.DIFFERS) {
			for (TLObject object : instances(type(type))) {
				assertEquals(type, expected == AccessScope.ALL,
					rights().isAllowed(user, object, SimpleBoundCommandGroup.READ));
			}
		}
	}

	private void assertScope(AccessScope expected, Person user, String type, String part) {
		assertEquals(type + "#" + part, expected, rights().getAccessScope(user, type(type), part(type, part),
			SimpleBoundCommandGroup.READ, ReferenceContext.NONE));
	}

	private void assertNotAll(Person user, String type) {
		assertNotAll(user, type, ReferenceContext.NONE);
		for (TLObject object : instances(type(type))) {
			assertFalse(type, rights().isAllowed(user, object, SimpleBoundCommandGroup.READ));
		}
	}

	private void assertNotAll(Person user, String type, ReferenceContext context) {
		assertNotSame(type, AccessScope.ALL,
			rights().getAccessScope(user, type(type), SimpleBoundCommandGroup.READ, context));
	}

	private void assertNotAll(Person user, String type, String part) {
		assertNotSame(type + "#" + part, AccessScope.ALL, rights().getAccessScope(user, type(type),
			part(type, part), SimpleBoundCommandGroup.READ, ReferenceContext.NONE));
	}

	private static ModelAccessRights rights() {
		return ModelAccessRights.getInstance();
	}

	private static ReferenceContext context(String reference, TLObject target) {
		return ReferenceContext.NONE.with((TLReference) part("Item", reference), target);
	}

	private static List<TLClass> itemTypes() {
		return AttributeOperations.typesByTableName(type("Item")).values().stream()
			.flatMap(Collection::stream).toList();
	}

	private static List<TLObject> instances(TLClass type) {
		return new ArrayList<>(MetaElementUtil.getAllDirectInstancesOf(type, TLObject.class));
	}

	private static TLModule module() {
		return TLModelUtil.findModule(MODULE);
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(MODULE + ":" + name);
	}

	private static TLStructuredTypePart part(String type, String name) {
		return type(type).getPart(name);
	}

	private static BoundedRole role(String name) {
		return BoundedRole.getRoleByName(MODULE + "." + name);
	}

	private static TLObject create(String type, String name, TLObject area, Person owner) {
		TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(type));
		result.tUpdateByName("name", name);
		result.tUpdateByName("area", area);
		result.tUpdateByName("owner", owner);
		return result;
	}

	private TLObject anyInstance(String type) {
		return instances(type(type)).get(0);
	}

	private static Transaction begin() {
		return kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);
	}

	private static <T> T inTransaction(Supplier<T> job) {
		try (Transaction tx = begin()) {
			T result = job.get();
			tx.commit();
			return result;
		}
	}

	public static Test suite() {
		return suite(TestAccessScope.class,
			AccessManager.Module.INSTANCE,
			TLSecurityDeviceManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE);
	}

}
