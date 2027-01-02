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
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.Assume;

import junit.framework.Test;

import test.com.top_logic.knowledge.KBSetup;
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
import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.EvalCancelScope;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.sql.LoggingDataSourceProxy;
import com.top_logic.basic.sql.LoggingDataSourceProxy.AggregatingAnalyzer;
import com.top_logic.basic.sql.LoggingDataSourceProxy.Statistics;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.Branch;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.UpdateListener;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.search.expr.Access;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.Sort;
import com.top_logic.model.search.expr.interpreter.UpdateSecurity;
import com.top_logic.model.search.expr.parser.ParseException;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.providers.AttributeByExpression;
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

	private static final String ITEM_TABLE = "TL_SCOPE_ITEM ";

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

	/** The roles inherited from a singleton follow it to another object. */
	public void testSingletonReplaced() {
		TLObject otherRoot = inTransaction(() -> {
			TLObject result = create("Root", "otherRoot", null, null);
			BoundedRole.assignRole(result, _nobody, role("RootReader"));
			return result;
		});
		assertScope(AccessScope.ALL, _rootReader, "SingletonItem");
		assertScope(AccessScope.NONE, _nobody, "SingletonItem");

		replaceRoot(otherRoot);
		try {
			assertSingletonReader(_nobody, _rootReader);
		} finally {
			replaceRoot(_rootObject);
		}
		assertSingletonReader(_rootReader, _nobody);

		// Without the singleton, nobody inherits a role from it.
		replaceRoot(null);
		try {
			assertNotAllowed(_rootReader, "SingletonItem");
			assertNotAllowed(_nobody, "SingletonItem");
		} finally {
			replaceRoot(_rootObject);
		}
		assertSingletonReader(_rootReader, _nobody);
	}

	private void assertSingletonReader(Person reader, Person other) {
		assertScope(AccessScope.ALL, reader, "SingletonItem");
		assertNotAllowed(other, "SingletonItem");
	}

	private void assertNotAllowed(Person user, String type) {
		assertNotAll(user, type);
		for (TLObject item : instances(type(type))) {
			assertFalse(rights().isAllowed(user, item, SimpleBoundCommandGroup.READ));
		}
	}

	private void replaceRoot(TLObject newRoot) {
		// The assignment of the singleton is not deleted after the test.
		kb().removeUpdateListener(_creationListener);
		try {
			inTransaction(
				() -> newRoot == null ? module().removeSingleton("ROOT") : module().addSingleton("ROOT", newRoot));
		} finally {
			kb().addUpdateListener(_creationListener);
		}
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
			assertExecution(MEMORY, 4, _staff, ALL.formatted("GroupItem"));
		} finally {
			changeStoredGeneration(generation);
		}
		assertScope(AccessScope.ALL, _staff, "GroupItem");
		assertExecution(DATABASE, 4, _staff, ALL.formatted("GroupItem"));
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
		// The collation of the column ignores the case, and the database distinguishes the empty text from
		// null.
		assertExecution(DATABASE, 7, _staff, filter("GroupItem", "$x.get(#name) != 'a'"));
		assertExecution(DATABASE, 2, _staff, filter("GroupItem", "$x.get(#name) == null"));
		assertExecution(DATABASE, 2, _staff, filter("GroupItem", "$x.get(#name) == ''"));
		assertExecution(DATABASE, 6, _staff, filter("GroupItem", "$x.get(#name) != null"));
		assertExecution(DATABASE, 6, _staff, filter("GroupItem", "$x.get(#name) != ''"));
		assertExecution(DATABASE, 0, _staff, filter("GroupItem", "$x.get(#name) == ' '"));
		assertExecution(DATABASE, 1, _staff, filter("GroupItem", "$x.get(#name) == 'a '"));
		String tooLong = "'" + "a".repeat(200) + "'";
		assertExecution(DATABASE, 0, _staff, filter("GroupItem", "$x.get(#name) == " + tooLong));
		assertExecution(DATABASE, 8, _staff, filter("GroupItem", "$x.get(#name) != " + tooLong));
		String byName = "n -> " + filter("GroupItem", "$x.get(#name) == $n");
		assertExecution(DATABASE, 1, _staff, byName, "a");
		assertExecution(DATABASE, 1, _staff, byName, "A");
		assertExecution(DATABASE, 2, _staff, byName, "");
		assertExecution(DATABASE, 2, _staff, byName, (Object) null);
		assertExecution(MEMORY, 1, _staff, byName, List.of("a"));
		assertExecution(MEMORY, 1, _staff, byName, List.of());
		String byOtherName = "n -> " + filter("GroupItem", "$x.get(#name) != $n");
		assertExecution(DATABASE, 7, _staff, byOtherName, "a");
		assertExecution(DATABASE, 6, _staff, byOtherName, "");
		// Only the evaluation in memory checks the rights, but the database selects the hits.
		assertExecution(MEMORY, 8, _staff,
			filter("GroupItem", "$x.get(#name) != 'b' or $x.get(#name).toUpperCase() == 'B'"));
		assertExecution(DATABASE, 1, _staff, filter("GroupItem", "$x.get(#name) == 'a'"));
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
	/** Two texts of the same object, compared by the database. */
	public void testQueryTextAttributes() throws Exception {
		inTransaction(() -> {
			createTexts("a", "a");
			createTexts("a", "A");
			createTexts("a", "a ");
			createTexts("", null);
			createTexts(null, "");
			createTexts("a", null);
			createTexts(null, "a");
			createTexts("\u00e4\u20ac", "\u00e4\u20ac");
			return null;
		});
		// The other four objects have a name only.
		assertExecution(DATABASE, 4, _staff, filter("GroupItem", "$x.get(#name) == $x.get(#code)"));
		assertExecution(DATABASE, 8, _staff, filter("GroupItem", "$x.get(#name) != $x.get(#code)"));
		// Columns with different character sets.
		assertExecution(DATABASE, 4, _staff, filter("GroupItem", "$x.get(#name) == $x.get(#binaryCode)"));
		assertExecution(DATABASE, 8, _staff, filter("GroupItem", "$x.get(#name) != $x.get(#binaryCode)"));
		assertExecution(DATABASE, 3, _staff, filter("GroupItem", "$x.get(#binaryCode) == 'a' or $x.get(#code) == 'a '"));
		assertExecution(DATABASE, 1, _staff, filter("GroupItem", "$x.get(#binaryCode) == '\u00e4\u20ac'"));
	}

	/**
	 * The state of the security storage is read once for all types and attributes of a query.
	 */
	public void testQueryStatements() throws Exception {
		String script = filter("ReportItem", "$x.get(#amount) >= 1 and $x.get(#name) != 'b'");
		assertEquals(1, stateReads(statementsOf(_staff, script)));
		assertEquals("Read again for each execution.", 1, stateReads(statementsOf(_staff, script)));
		for (Person user : List.of(_areaReader, _nobody, _root)) {
			assertEquals(user.getName(), 0, stateReads(statementsOf(user, script)));
		}
		// The query, and the check of the roles.
		assertEquals(1, statementsOf(_root, script).size());
		assertTrue(statementsOf(_staff, script).size() <= 7);
	}

	private static long stateReads(List<String> statements) {
		return statements.stream().filter(sql -> sql.contains("TL_PROPERTIES")).count();
	}

	/** The database counts without loading an object, if it can decide alone. */
	public void testCountStatements() throws Exception {
		String script = filter("GroupItem", "$x.get(#amount) >= 2");
		for (String pattern : List.of("%s.size()", "size(%s)", "%s.isEmpty()", "!isEmpty(%s)")) {
			for (Person user : List.of(_staff, _root)) {
				assertCounted(1, user, pattern.formatted(script));
			}
			// The visible objects must be found.
			assertCounted(0, _areaReader, pattern.formatted(script));
			// Nothing is queried.
			assertCounted(0, _nobody, pattern.formatted(script));
			// A function the database cannot evaluate.
			assertCounted(0, _root, pattern.formatted(filter("GroupItem", "$x.get(#name).toUpperCase() == 'A'")));
		}
	}

	private void assertCounted(int expected, Person user, String script) throws Exception {
		assertCounted(expected, 0, user, script);
	}

	/** Asserts the numbers of statements that count and, if any does, of those that load items. */
	private void assertCounted(int expected, int loading, Person user, String script) throws Exception {
		List<String> statements = statementsOf(user, script);
		assertEquals(script + "\n" + statements, expected,
			statements.stream().filter(sql -> sql.contains("SELECT count(")).count());
		if (expected > 0) {
			assertEquals(script + "\n" + statements, loading,
				statements.stream().filter(sql -> sql.startsWith("SELECT t0.") && sql.contains(ITEM_TABLE)).count());
		}
	}

	/** The objects of several tables are counted, each one once. */
	public void testCountSeveralTables() throws Exception {
		inTransaction(() -> {
			for (String type : List.of("PaperRecord", "PaperRecord", "FileRecord")) {
				TLObject record = DynamicModelService.getFactoryFor(MODULE).createObject(type(type));
				record.tUpdateByName("name", type);
			}
			return null;
		});
		String records = ALL.formatted("Record");
		String files = ALL.formatted("FileRecord");
		String papers = ALL.formatted("PaperRecord");
		String reports = ALL.formatted("ReportItem");
		for (Person user : List.of(_staff, _root)) {
			assertCount(user, 2, 3, records);
			assertCount(user, 1, 1, files);
			assertCount(user, 2, 3, "union(" + files + ", " + papers + ")");
			assertCount(user, 2, 3, "union(union(" + files + ", []), " + papers + ")");

			// The same table twice.
			assertCount(user, 0, 3, "union(" + records + ", " + files + ")");
			assertCount(user, 0, 1, "union(" + files + ", " + files + ")");
			// Another collection.
			assertCount(user, 0, 4, "union(" + records + ", ['x'])");
			// Compared in memory in one table only.
			assertCount(user, records + ".filter(x -> $x.get(`TestAccessScope:Record#name`) != 'PaperRecord')", 1);
			assertCount(user, records + ".filter(x -> $x.get(`TestAccessScope:Record#name`) == 'PaperRecord')", 2);

			becomeUser(user);
			assertEquals(Double.valueOf(15), execute("%s.size() + %s.size()".formatted(records, reports)));
		}
		assertCount(_nobody, 0, 0, records);
		assertCount(_areaReader, 0, 0, records);
	}

	/** Without security, a filter the database cannot evaluate is applied before counting. */
	public void testCountWithoutSecurity() throws Exception {
		becomeUser(_nobody);
		for (String condition : List.of("$x.get(#name) == 'a'", "$x.get(#name).toUpperCase() == 'A'")) {
			QueryExecutor count =
				QueryExecutor.compile(kb(), model(), search(filter("OpenItem", condition) + ".size()"));
			count.disableSecurity();
			assertEquals(condition, Double.valueOf(1), count.execute());
		}
	}

	/** A result built for counting is subject to the limits of the evaluation, counting is not. */
	public void testCountLimit() throws Exception {
		String script = ALL.formatted("GroupItem") + ".size()";
		CancelScope scope = new CancelScope();
		scope.setMaxElements(1);
		try (ThreadLocalBinding<CancelScope>.Handle handle = EvalCancelScope.bind(scope)) {
			becomeUser(_staff);
			assertEquals(Double.valueOf(4), execute(script));
			becomeUser(_areaReader);
			try {
				fail("The visible objects are more than allowed, got: " + execute(script));
			} catch (AbortExecutionException ex) {
				assertTrue(ex.getMessage(), ex.getMessage().contains("3"));
			}
		}
	}

	/** A script with side effects is not simplified before its execution. */
	public void testCountWithSideEffects() throws Exception {
		String script = "{info('count'); " + ALL.formatted("GroupItem") + ".size();}";
		assertCounted(1, _staff, script);
		assertCounted(0, _areaReader, script);
		becomeUser(_staff);
		assertEquals(Double.valueOf(4), execute(script));
	}

	/** Objects deleted in the current transaction are counted like they are found. */
	public void testCountUncommittedChanges() throws Exception {
		String script = ALL.formatted("GroupItem");
		for (Person user : List.of(_root, _staff)) {
			try (Transaction tx = begin()) {
				anyInstance("GroupItem").tDelete();
				create("GroupItem", "new", null, null);
				becomeUser(user);
				Object hits = QueryExecutor.compile(kb(), model(), search(script)).executeIntermediate();
				assertEquals(Double.valueOf(((Collection<?>) hits).size()), execute(script + ".size()"));
				tx.rollback();
			}
		}
	}

	private void assertCount(Person user, int statements, int size, String script) throws Exception {
		assertCount(user, script, size);
		List<String> sent = statementsOf(user, script + ".size()");
		assertEquals(script, statements, sent.stream().filter(sql -> sql.contains("SELECT count(")).count());
	}

	private void assertCount(Person user, String script, int size) throws Exception {
		becomeUser(user);
		Object hits = QueryExecutor.compile(kb(), model(), search(script)).executeIntermediate();
		assertEquals(script, size, ((Collection<?>) hits).size());
		assertCount(size, script);
	}

	/**
	 * The statements sent to the database by an execution of the given script, without the quotes of
	 * identifiers, which differ between the databases.
	 */
	private List<String> statementsOf(Person user, String script) throws Exception {
		QueryExecutor query = QueryExecutor.compile(kb(), model(), search(script));
		// The answers about roles kept for the interaction are only valid for one revision.
		inTransaction(() -> create("Area", "other", null, null));
		becomeUser(user);

		ConnectionPool pool = KBUtils.getConnectionPool(kb());
		Assume.assumeTrue("The statements can be observed.", pool.getDataSource() instanceof LoggingDataSourceProxy);
		LoggingDataSourceProxy dataSource = (LoggingDataSourceProxy) pool.getDataSource();
		AggregatingAnalyzer analyzer = new AggregatingAnalyzer(true);
		dataSource.setAnalyzer(analyzer);
		pool.clear();
		try {
			query.executeIntermediate();
			List<String> result = new ArrayList<>();
			for (Map.Entry<String, Statistics> entry : analyzer.take()) {
				result.addAll(Collections.nCopies(entry.getValue().getCnt(), entry.getKey().replaceAll("[\"`\\[\\]]", "")));
			}
			return result;
		} finally {
			dataSource.setAnalyzer(null);
			pool.clear();
		}
	}

	private void createTexts(String name, String code) {
		TLObject item = create("GroupItem", name, null, null);
		item.tUpdateByName("code", code);
		item.tUpdateByName("binaryCode", code);
		item.tUpdateByName("largeText", code);
	}

	/** The database cannot compare a large object exactly. */
	public void testQueryLargeText() throws Exception {
		inTransaction(() -> {
			createTexts("a", "a");
			createTexts("a", "A");
			createTexts("a", "");
			return null;
		});
		assertExecution(MEMORY, 1, _staff, filter("GroupItem", "$x.get(#largeText) == 'a'"));
		assertExecution(MEMORY, 6, _staff, filter("GroupItem", "$x.get(#largeText) != 'a'"));
		assertExecution(MEMORY, 1, _staff, "n -> " + filter("GroupItem", "$n == $x.get(#largeText)"), "a");
		assertExecution(DATABASE, 5, _staff, filter("GroupItem", "$x.get(#largeText) == null"));
		assertExecution(DATABASE, 2, _staff, filter("GroupItem", "$x.get(#largeText) != null"));
	}

	/** A type overriding an attribute computes a value the column does not hold. */
	public void testQueryOtherValue() throws Exception {
		assertExecution(MEMORY, 4, _staff, filter("ComputedItem", "$x.get(#code) == 'computed'"));
		assertExecution(MEMORY, 0, _staff, filter("ComputedItem", "$x.get(#code) == null"));
		assertExecution(MEMORY, 4, _root, filter("ComputedItem", "$x.get(#code) == 'computed'"));
		// Only one of the types computes the value.
		assertExecution(MEMORY, 4, _root, filter("Item", "$x.get(#code) == 'computed'"));
	}

	/** The value read by a script is not the text in the column. */
	public void testQueryConvertedValue() throws Exception {
		inTransaction(() -> {
			TLObject item = create("GroupItem", "e", null, null);
			item.tUpdateByName("scope", AccessScope.ALL);
			assertEquals("ALL", item.tHandle().getAttributeValue("scope"));
			return null;
		});
		for (Person user : List.of(_staff, _root)) {
			int all = user == _root ? 13 : 5;
			assertExecution(MEMORY, 0, user, filter("GroupItem", "$x.get(#scope) == 'ALL'"));
			assertExecution(MEMORY, all, user, filter("GroupItem", "$x.get(#scope) != 'ALL'"));
			assertExecution(MEMORY, 1, user, "s -> " + filter("GroupItem", "$x.get(#scope) == $s"), AccessScope.ALL);
			assertExecution(MEMORY, all - 1, user, filter("GroupItem", "$x.get(#scope) == null"));
		}
	}

	public void testQueryBooleanFilter() throws Exception {
		// The column of the last object is empty, but a script reads false from it.
		inTransaction(() -> {
			TLObject item = create("GroupItem", "e", null, null);
			item.tHandle().setAttributeValue("flag", null);
			return null;
		});
		assertExecution(DATABASE, 4, _staff, filter("GroupItem", "$x.get(#flag) == false"));
		assertExecution(DATABASE, 1, _staff, filter("GroupItem", "$x.get(#flag) != false"));
		assertExecution(DATABASE, 1, _staff, filter("GroupItem", "$x.get(#flag) == true"));
		assertExecution(DATABASE, 4, _staff, filter("GroupItem", "$x.get(#flag) != true"));
		assertExecution(DATABASE, 4, _staff, "f -> " + filter("GroupItem", "$x.get(#flag) == $f"), Boolean.FALSE);
		assertExecution(DATABASE, 0, _staff, "f -> " + filter("GroupItem", "$x.get(#flag) == $f"), (Object) null);
		assertExecution(DATABASE, 1, _staff, filter("GroupItem", "$x.get(#flag)"));
		assertExecution(DATABASE, 4, _staff, filter("GroupItem", "!($x.get(#flag))"));
		assertExecution(DATABASE, 0, _staff, filter("GroupItem", "$x.get(#flag) == null"));
		// A missing partner has no flag, the flag of the area is false.
		assertExecution(MEMORY, 1, _root, filter("OpenItem", "$x.get(#partner).get(#flag) == false"));
	}

	/** A filter reading what the user may not read drops the hit. */
	public void testQueryUnreadableAttribute() throws Exception {
		assertExecution(MEMORY, 0, _staff, filter("GroupItem", "$x.get(#secret) == null"));
		assertExecution(MEMORY, 0, _staff, filter("GroupItem", "$x.get(#hidden) == null"));
		assertExecution(MEMORY, 0, _staff, filter("DiscoverItem", "$x.get(#amount) == null"));
		assertExecution(DATABASE, 1, _staff, filter("DiscoverItem", "$x.get(#flag)"));
		assertExecution(DATABASE, 12, _root, filter("GroupItem", "$x.get(#secret) == null"));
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
		assertEquals(3, query.instances().types().size());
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
		assertExecution(MEMORY, 0, _root, byArea, _area1.tHandle());
		assertExecution(MEMORY, 4, _root, "a -> " + filter("OpenItem", "$x.get(#area) != $a"), _area1.tHandle());
		becomeUser(_nobody);
		assertNotSame(DATABASE, executionOf(byArea, _area1.tHandle()));
		becomeUser(_areaReader);
		assertEquals(MEMORY, executionOf(byArea, _area1.tHandle()));
		assertEquals(Collections.emptySet(), evalAsSet(byArea, _area1.tHandle()));
	}

	/** The access rights are defined for the data of the trunk. */
	public void testQueryBranch() throws Exception {
		if (!kb().getMORepository().multipleBranches()) {
			// This test uses branches, but there is no multiple branch support.
			return;
		}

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

	/** A query whose result is only a condition, or is compared with an empty value, is counted. */
	public void testConditionStatements() throws Exception {
		String some = filter("GroupItem", "$x.get(#amount) >= 2");
		String none = filter("GroupItem", "$x.get(#amount) >= 20");
		for (String query : List.of(some, none)) {
			for (String pattern : List.of("%s ? 'yes' : 'no'", "!%s", "!(!%s)", "%s && true", "true && %s", "%s && ($x == null)", "toBoolean(%s)",
				"($x == null) && %s",
				"%s == null", "null == %s", "%s != null", "%s == []", "[] == %s", "%s != []",
				"(%s || false) ? 'yes' : 'no'", "(false || %s) ? 'yes' : 'no'",
				"{info('condition'); %s ? 'yes' : 'no';}", "{info('condition'); !(%s || $x);}",
				"{info('condition'); %s == [];}")) {
				String script = "x -> " + pattern.formatted(query);
				assertLikeInMemory(script);
				String applied = "(" + script + ")(null)";
				for (Person user : List.of(_staff, _root)) {
					assertCounted(1, user, applied);
				}
				// The visible objects must be found.
				assertCounted(0, _areaReader, applied);
				// Nothing is queried.
				assertCounted(0, _nobody, applied);
			}
			assertLikeInMemory("%s && !%s".formatted(some, query));
			assertLikeInMemory("(%s || %s) ? 'yes' : 'no'".formatted(none, query));
		}
		// The operands are evaluated from the left, until the result is known.
		assertCounted(1, _staff, "%s && %s".formatted(none, some));
		assertCounted(2, _staff, "%s && %s".formatted(some, some));
		assertCounted(1, _staff, "(%s || %s) ? 'yes' : 'no'".formatted(some, none));
		assertCounted(2, _staff, "(%s || %s) ? 'yes' : 'no'".formatted(none, some));
	}

	/** An expression that uses the value of a query is evaluated. */
	public void testConditionValue() throws Exception {
		String some = filter("GroupItem", "$x.get(#name) == 'a'");
		String none = filter("GroupItem", "$x.get(#name) == 'z'");
		for (String script : List.of("%s || 'unknown'", "false || %s", "%s == ''", "'' == %s", "%s == ['x']",
			"%s == 'x'", "%s == false", "x -> %s == $x", "%s == " + some)) {
			for (String query : List.of(some, none)) {
				assertLikeInMemory(script.formatted(query));
				assertCounted(0, _staff, script.formatted(query));
			}
		}
		becomeUser(_staff);
		assertEquals("unknown", execute(none + " || 'unknown'"));
		assertEquals(1, ((Collection<?>) execute(some + " || 'unknown'")).size());
	}

	public void testConditionSeveralTables() throws Exception {
		String records = ALL.formatted("Record");
		String twice = "union(" + records + ", " + records + ")";
		for (int n = 0; n < 2; n++) {
			for (String pattern : List.of("%s ? 'yes' : 'no'", "!%s", "%s == null", "(%s && true) ? 'yes' : 'no'")) {
				assertLikeInMemory(pattern.formatted(records));
				assertCounted(2, _staff, pattern.formatted(records));
				assertLikeInMemory(pattern.formatted(twice));
				assertCounted(0, _staff, pattern.formatted(twice));
			}
			inTransaction(() -> DynamicModelService.getFactoryFor(MODULE).createObject(type("PaperRecord")));
		}
	}

	/** A query that is the result of a filter function is a condition. */
	public void testConditionOfFilterFunction() throws Exception {
		String same = filter("GroupItem", "$x.get(#partner) == $y");
		String all = ALL.formatted("GroupItem");
		for (String script : List.of("%s.filter(y -> %s)", "%s.filter(y -> !%s)", "%s.filter(y -> true && %s)",
			"%s.filter(y -> false || %s)", "x -> {f = y -> %2$s; %1$s.filter($f);}",
			"{info('condition'); %s.filter(y -> %s);}")) {
			String applied = script.formatted(all, same);
			assertLikeInMemory(applied);
			applied = applied.startsWith("x -> ") ? "(" + applied + ")(null)" : applied;
			// The function is applied to each visible object.
			assertCounted(4, 1, _staff, applied);
			assertCounted(12, 1, _root, applied);
			assertCounted(0, _areaReader, applied);
		}
		assertLikeInMemory("[1, 2, 3].filter(y -> " + filter("GroupItem", "$x.get(#amount) == $y") + ")");
		// The database cannot compare with an attribute of the outer object.
		String sameAmount = filter("GroupItem", "$x.get(#amount) == $y.get(#amount)");
		assertLikeInMemory("%s.filter(y -> %s)".formatted(all, sameAmount));
		assertCounted(0, _staff, "%s.filter(y -> %s)".formatted(all, sameAmount));
		// Only a function without further parameters is a condition.
		assertLikeInMemory("%s.filter(y -> z -> %s)".formatted(all, same));
		// A denied read drops the object, also if it is read by the inner query.
		assertLikeInMemory(ALL.formatted("DiscoverItem") + ".filter(y -> " + same + ")");
		assertLikeInMemory(ALL.formatted("DiscoverItem") + ".filter(y -> !" + same + ")");
	}

	private static final String AMOUNT = "$x.get(`TestAccessScope:%s#amount`)";

	/** Comparison functions the database can apply, for an attribute of the type <code>%s</code>. */
	private static final List<String> SORTED_IN_DATABASE = List.of(
		"comparator(x -> " + AMOUNT + ")",
		"comparator(x -> desc(" + AMOUNT + "))",
		"desc(comparator(x -> " + AMOUNT + "))",
		"desc(comparator(x -> desc(" + AMOUNT + ")))",
		"desc(desc(comparator(x -> " + AMOUNT + ")))",
		"comparator(x -> " + AMOUNT.replace("amount", "due") + ")",
		"comparator(x -> desc(" + AMOUNT.replace("amount", "due") + "))",
		"comparator(x -> " + AMOUNT.replace("amount", "ratio") + ")",
		"desc(comparator(x -> " + AMOUNT.replace("amount", "ratio") + "))",
		"x -> y -> compare(" + AMOUNT + ", " + AMOUNT.replace("$x", "$y") + ")",
		"x -> y -> {a = " + AMOUNT + "; b = " + AMOUNT.replace("$x", "$y") + "; compare($a, $b);}");

	/** Comparison functions only the evaluation in memory can apply. */
	private static final List<String> SORTED_IN_MEMORY = List.of(
		"comparator(x -> " + AMOUNT.replace("amount", "name") + ")",
		"comparator(x -> [" + AMOUNT + ", " + AMOUNT.replace("amount", "ratio") + "])",
		"comparator(x -> desc(desc(" + AMOUNT + ")))",
		"comparator(x -> " + AMOUNT + " == null ? 2 : " + AMOUNT + ")",
		"x -> y -> compare(" + AMOUNT.replace("$x", "$y") + ", " + AMOUNT + ")",
		"x -> y -> compare(" + AMOUNT + ", " + AMOUNT + ")",
		"x -> y -> compare(" + AMOUNT + ", " + AMOUNT.replace("$x", "$y").replace("amount", "ratio") + ")",
		"x -> y -> compare(" + AMOUNT + ", 2)",
		"x -> y -> -1",
		"x -> 0");

	/** Ranges with a known number of requested objects. */
	private static final List<String> LIMITED =
		List.of("firstElement()", "subList(0, 1)", "subList(0, 3)", "subList(2, 5)", "subList(3, 3)",
			"subList(1, 100)", "subList(50, 60)");

	/** Ranges that depend on the size of the result. */
	private static final List<String> UNLIMITED = List.of("subList(0)", "subList(2)", "subList(-3)", "subList(1, -1)",
		"subList(-4, -2)", "subList(-4, 5)", "subList(2, 0)", "subList(3, 1)", "subList(40, 30)", "lastElement()",
		"reverse().firstElement()");

	private void createVouchers() {
		Integer[] amounts = { 3, null, 1, 3, 2, null, 1, 7, 3, 1, null, 2, 5, 3 };
		List<String> types = List.of("FileVoucher", "PaperVoucher", "LooseVoucher", "PaperVoucher", "FileVoucher");
		inTransaction(() -> {
			for (int n = 0; n < amounts.length; n++) {
				TLObject voucher =
					DynamicModelService.getFactoryFor(MODULE).createObject(type(types.get(n % types.size())));
				Integer amount = amounts[n];
				voucher.tUpdateByName("name", "voucher" + n % 4);
				voucher.tUpdateByName("amount", amount);
				voucher.tUpdateByName("due", amount == null ? null : new Date(1700000000000L - amount * 1001));
				voucher.tUpdateByName("ratio", amount == null ? null : Double.valueOf(amount / -4.0));
				voucher.tUpdateByName("total", amount == null ? null : Long.valueOf(amount * 5000000000L));
				voucher.tUpdateByName("rate", amount == null ? null : Float.valueOf(amount / 10f));
				voucher.tUpdateByName("flag", n % 3 == 0 ? null : Boolean.valueOf(n % 3 == 1));
				if (n % 5 == 3) {
					voucher.tUpdateByName("kind", kind("A"));
				} else if (n > 5 && n % 5 == 1) {
					voucher.tUpdateByName("kind", kind("B"));
				}
			}
			return null;
		});
	}

	/** The database delivers the first objects of a sorted result. */
	public void testSort() throws Exception {
		createVouchers();
		for (String comparator : SORTED_IN_DATABASE) {
			String papers = sorted("PaperVoucher", "Voucher", comparator);
			String vouchers = sorted("Voucher", "Voucher", comparator);
			for (String range : LIMITED) {
				assertSameOrder(papers, range);
				assertSameOrder(vouchers, range);
			}
			for (String range : UNLIMITED) {
				assertSameOrder(papers, range);
				assertSameOrder(vouchers, range);
			}
			for (Person user : List.of(_staff, _root)) {
				assertLimited(1, user, papers + "firstElement()");
				assertLimited(1, user, papers + "subList(2, 5)");
				// The database does not know the values of the third table.
				assertLimited(2, user, vouchers + "firstElement()");
				assertLimited(2, user, vouchers + "subList(2, 5)");
			}
			// Nothing is queried.
			assertLimited(0, _nobody, vouchers + "firstElement()");
		}
		String papers = sorted("PaperVoucher", "Voucher", SORTED_IN_DATABASE.get(0));
		for (String range : UNLIMITED) {
			if (valueOrFailure(() -> execute(papers + range)) instanceof Class) {
				// Not a valid range.
				continue;
			}
			assertLimited(0, _staff, papers + range);
		}
		assertLimited(0, _staff, papers + "subList(0, 0)");
		assertSameOrder(papers, "subList(0, 0)");
		assertSameOrder(papers, "firstElement() == null ? 'none' : 'some'");
		assertLimited(1, _staff, papers + "firstElement() == null ? 'none' : 'some'");
	}

	/** An order the database does not know is established in memory. */
	public void testSortInMemory() throws Exception {
		createVouchers();
		for (String comparator : SORTED_IN_MEMORY) {
			for (String range : LIMITED) {
				String sorted = sorted("Voucher", "Voucher", comparator);
				assertSameOrder(false, sorted, range);
				assertLimited(0, _staff, sorted + range);
			}
		}
		String amounts = filter("GroupItem", "$x.get(#amount) <= 2");
		assertLimited(1, _staff, amounts + ".sort(" + SORTED_IN_DATABASE.get(0).formatted("Item") + ").firstElement()");
		for (String sorted : List.of(
			amounts + ".sort(x -> y -> compare(" + AMOUNT.formatted("Item") + ", desc("
				+ AMOUNT.formatted("Item").replace("$x", "$y") + "))).",
			ALL.formatted("Voucher") + ".sort().",
			"[].sort(" + SORTED_IN_DATABASE.get(0).formatted("Voucher") + ").")) {
			assertSameOrder(false, sorted, "firstElement()");
			assertLimited(0, _staff, sorted + "firstElement()");
		}
	}

	/** The first objects a user sees are not the first ones of the database. */
	public void testSortRights() throws Exception {
		for (String comparator : SORTED_IN_DATABASE) {
			if (!comparator.contains("amount")) {
				// No attribute of the items.
				continue;
			}
			for (String type : List.of("GroupItem", "Item", "ReportItem", "AreaParentItem", "RevokedItem")) {
				for (String range : LIMITED) {
					assertSameOrder(sorted(type, "Item", comparator), range);
				}
			}
			String script = sorted("GroupItem", "Item", comparator) + "subList(0, 2)";
			assertLimited(1, _staff, script);
			assertLimited(1, _root, script);
			assertLimited(0, _areaReader, sorted("AreaParentItem", "Item", comparator) + "subList(0, 2)");
			assertLimited(0, _nobody, script);
			// The objects are visible, but not the attribute.
			String unreadable = sorted("DiscoverItem", "Item", comparator) + "subList(0, 2)";
			assertSameOrder(sorted("DiscoverItem", "Item", comparator), "subList(0, 2)");
			assertSameOrder(sorted("DiscoverItem", "Item", comparator), "firstElement()");
			assertLimited(1, _root, unreadable);
		}
	}

	/** Filters are applied before the first objects are selected. */
	public void testSortFiltered() throws Exception {
		String sort = ".sort(" + SORTED_IN_DATABASE.get(1).formatted("Item") + ").";
		String range = "subList(0, 2)";
		String inDatabase = filter("GroupItem", "$x.get(#amount) <= 2") + sort;
		assertSameOrder(inDatabase, range);
		assertLimited(1, _staff, inDatabase + range);
		// The filter uses another table row.
		String joined = filter("OpenItem", "$x.get(#area).get(#name) == 'area1'") + sort;
		assertSameOrder(joined, range);
		assertLimited(1, _root, joined + range);
		String inMemory = filter("GroupItem", "$x.get(#name).toUpperCase() != 'D'") + sort;
		assertSameOrder(inMemory, range);
		assertLimited(0, _staff, inMemory + range);
		assertLimited(0, _root, inMemory + range);
	}

	/** Changes that are not yet committed are unknown to the database. */
	public void testSortUncommittedChanges() throws Exception {
		String script = sorted("GroupItem", "Item", SORTED_IN_DATABASE.get(0)) + "subList(0, 2)";
		for (Person user : List.of(_root, _staff)) {
			try (Transaction tx = begin()) {
				for (TLObject item : instances(type("GroupItem"))) {
					Integer amount = (Integer) item.tValueByName("amount");
					item.tUpdateByName("amount", amount == null ? null : Integer.valueOf(-amount.intValue()));
				}
				becomeUser(user);
				for (boolean security : List.of(true, false)) {
					QueryExecutor query = QueryExecutor.compile(kb(), model(), search(script));
					if (!security) {
						query.disableSecurity();
					}
					List<?> result = (List<?>) query.execute();
					assertEquals(Integer.valueOf(-4), ((TLObject) result.get(0)).tValueByName("amount"));
				}
				assertEquals(executeInterpreted(search(script)), execute(script));
				tx.rollback();
			}
		}
	}

	/** Without security, the rights of the user are not relevant. */
	public void testSortWithoutSecurity() throws Exception {
		String script = sorted("GroupItem", "Item", SORTED_IN_DATABASE.get(1)) + "subList(0, 2)";
		becomeUser(_root);
		Object expected = execute(script);
		becomeUser(_nobody);
		QueryExecutor query = QueryExecutor.compile(kb(), model(), search(script));
		query.disableSecurity();
		assertEquals(expected, query.execute());
	}

	/** The database does not reveal the order of values that must be checked, even if the query is not secured. */
	public void testSortSecuredAccess() throws Exception {
		SearchExpression script = QueryExecutor.compileExpr(kb(), model(),
			search(sorted("DiscoverItem", "Item", SORTED_IN_DATABASE.get(0)) + "firstElement()"));
		Sort sort = (Sort) ((FunctionCall) script).arguments().get(0);
		QueryExecutor query = QueryExecutor.interpret(kb(), model(), withoutSecurity(script, sort.list()));
		becomeUser(_root);
		assertEquals("a", ((TLObject) query.execute()).tValueByName("name"));
		becomeUser(_staff);
		try {
			fail("The attribute is not readable, got: " + query.execute());
		} catch (ReadDenied ex) {
			// Expected.
		}
	}

	/** The elements of a union are in the order of its operands. */
	public void testUnionOrder() throws Exception {
		createVouchers();
		String papers = ALL.formatted("PaperVoucher");
		String files = ALL.formatted("FileVoucher");
		becomeUser(_staff);
		List<Object> expected = new ArrayList<>((Collection<?>) execute(papers));
		expected.addAll((Collection<?>) execute(files));
		assertEquals(expected,
			new ArrayList<>((Collection<?>) execute("union(" + papers + ", " + files + ")")));
	}

	/** Only the delivered objects are subject to the limits of the evaluation. */
	public void testSortLimit() throws Exception {
		String script = sorted("GroupItem", "Item", SORTED_IN_DATABASE.get(0)) + "subList(0, 2)";
		CancelScope scope = new CancelScope();
		scope.setMaxElements(2);
		try (ThreadLocalBinding<CancelScope>.Handle handle = EvalCancelScope.bind(scope)) {
			becomeUser(_staff);
			assertEquals(2, ((Collection<?>) execute(script)).size());
			becomeUser(_areaReader);
			try {
				fail("The visible objects are more than allowed, got: " + execute(script));
			} catch (AbortExecutionException ex) {
				assertTrue(ex.getMessage(), ex.getMessage().contains("3"));
			}
		}
	}

	/** The bounds are evaluated once, and a script with side effects is not simplified. */
	public void testSortWithSideEffects() throws Exception {
		String sorted = sorted("GroupItem", "Item", SORTED_IN_DATABASE.get(0));
		String script = "n -> {info('sort'); " + sorted + "subList({info('begin'); 0;}, $n);}";
		assertLimited(1, _staff, "(" + script + ")(2)");
		becomeUser(_staff);
		assertEquals(2, ((Collection<?>) execute(script, Double.valueOf(2))).size());
		assertEquals(3, ((Collection<?>) execute(script, Double.valueOf(-1))).size());
	}

	private static String sorted(String type, String attributeOwner, String comparator) {
		return ALL.formatted(type) + ".sort(" + comparator.replace("%s", attributeOwner) + ").";
	}

	/**
	 * Asserts for each user that the range of the sorted query, given up to the final dot, is the range of
	 * its complete result, and that the interpreted evaluation finds the same values in the same order.
	 */
	private void assertSameOrder(String sorted, String range) throws Exception {
		assertSameOrder(true, sorted, range);
	}

	/**
	 * @param unique
	 *        Whether objects with the same key also have the same values. Otherwise, the interpreted
	 *        evaluation may find them in another order, since the database delivers them unordered.
	 */
	private void assertSameOrder(boolean unique, String sorted, String range) throws Exception {
		assertTrue(sorted, sorted.endsWith("."));
		String query = sorted.substring(0, sorted.length() - 1);
		String script = sorted + range;
		SearchExpression interpretedRange = search("list -> $list." + range);
		for (Person user : List.of(_root, _staff, _rootReader, _areaReader, _owner, _nobody, _restricted)) {
			becomeUser(user);
			String message = user.getName() + ": " + script;
			Object actual = valueOrFailure(() -> execute(script));
			Object complete = valueOrFailure(() -> execute(query));
			Object expected = complete instanceof Class ? complete
				: valueOrFailure(() -> executeInterpreted(interpretedRange, complete));
			assertEquals(message, expected, actual);
			// Without compilation, objects with the same key are found in another order.
			Object interpreted = valueOrFailure(() -> executeInterpreted(search(script)));
			if (unique) {
				assertEquals(message, amounts(interpreted), amounts(actual));
			} else {
				assertEquals(message, sizeOf(interpreted), sizeOf(actual));
			}
		}
	}

	private static int sizeOf(Object value) {
		return value instanceof Collection<?> values ? values.size() : value == null ? 0 : 1;
	}

	private static Object amounts(Object value) {
		if (value instanceof Collection<?> values) {
			return values.stream().map(TestAccessScope::amounts).toList();
		}
		return value instanceof TLObject object ? object.tValueByName("amount") : value;
	}

	private static Object valueOrFailure(Callable<?> script) throws Exception {
		try {
			return script.call();
		} catch (RuntimeException ex) {
			return ex.getClass();
		}
	}

	/** The restriction to the first rows in the languages of the databases. */
	private static final Pattern LIMIT = Pattern.compile(" LIMIT | TOP \\(| ROWNUM <= ");

	/** Asserts the number of statements that request only the first objects. */
	private void assertLimited(int expected, Person user, String script) throws Exception {
		List<String> limited = statementsOf(user, script).stream()
			.filter(sql -> sql.contains("T_TYPE_ID") && LIMIT.matcher(sql).find()).toList();
		assertEquals(script + "\n" + limited, expected, limited.size());
		for (String sql : limited) {
			assertTrue(sql, sql.contains(" ORDER BY CASE WHEN "));
		}
	}

	/** Asserts for each user that the script delivers the same value as its evaluation in memory. */
	private void assertLikeInMemory(String script) throws Exception {
		for (Person user : List.of(_root, _staff, _rootReader, _areaReader, _owner, _nobody, _restricted)) {
			becomeUser(user);
			Object expected = executeInterpreted(search(script), (Object) null);
			Object actual = execute(script, (Object) null);
			if (expected instanceof Collection<?>) {
				assertEquals(script, asSet(expected), asSet(actual));
			} else {
				assertEquals(script, expected, actual);
			}
		}
	}

	private static TLClassifier kind(String name) {
		return ((TLEnumeration) module().getType("Kind")).getClassifier(name);
	}

	/** Access to the attribute <code>%s</code> of all elements of a list. */
	private static final List<String> VALUES = List.of(".get(`TestAccessScope:Voucher#%s`)",
		".map(x -> $x.get(`TestAccessScope:Voucher#%s`))", ".foreach(x -> $x.get(`TestAccessScope:Voucher#%s`))");

	private static final List<String> REDUCTIONS = List.of("%s.sum()", "sum(%s)", "%s.average()", "%s.min()",
		"%s.max()", "max(%s)");

	/** The database summarizes the numbers in an attribute. */
	public void testAggregate() throws Exception {
		createVouchers();
		String papers = ALL.formatted("PaperVoucher");
		String files = ALL.formatted("FileVoucher");
		String several = "union(" + papers + ", " + files + ")";
		// Four of the values are empty, and all of them.
		String someEmpty = papers + ".filter(x -> $x.get(`TestAccessScope:Voucher#name`) != 'voucher0')";
		String onlyEmpty = papers + ".filter(x -> $x.get(`TestAccessScope:Voucher#amount`) == null)";
		String nothing = papers + ".filter(x -> $x.get(`TestAccessScope:Voucher#name`) == 'none')";
		for (String attribute : List.of("amount", "total")) {
			for (String reduction : REDUCTIONS) {
				for (String values : VALUES) {
					String script = reduction.formatted("%s" + values.formatted(attribute));
					for (String objects : List.of(papers, several, someEmpty, onlyEmpty, nothing)) {
						assertLikeInMemory(script.formatted(objects));
					}
					// The database does not know the values of the third table.
					assertLikeInMemory(script.formatted(ALL.formatted("Voucher")));
				}
				String script = reduction.formatted("%s" + VALUES.get(0).formatted(attribute));
				for (Person user : List.of(_staff, _root)) {
					assertAggregated(1, 0, user, script.formatted(papers));
					assertAggregated(1, 0, user, script.formatted(nothing));
					assertAggregated(2, 0, user, script.formatted(several));
				}
				// Nothing is queried.
				assertAggregated(0, 0, _nobody, script.formatted(papers));
				// The visible objects must be found.
				assertAggregated(0, 1, _areaReader, script.formatted(papers));
			}
		}
		becomeUser(_staff);
		String amounts = VALUES.get(0).formatted("amount");
		assertEquals(Double.valueOf(6), execute(files + amounts + ".sum()"));
		// Two of the vouchers have no value.
		assertEquals(Double.valueOf(2), execute(files + amounts + ".average()"));
		assertEquals(Double.valueOf(0), execute(nothing + amounts + ".sum()"));
		assertNull(execute(nothing + amounts + ".average()"));
		assertNull(execute(onlyEmpty + amounts + ".min()"));
		assertNull(execute(onlyEmpty + amounts + ".max()"));
	}

	/** Numbers for which a computation in the database could have another result. */
	public void testAggregateInMemory() throws Exception {
		createVouchers();
		String papers = ALL.formatted("PaperVoucher");
		for (String attribute : List.of("ratio", "rate")) {
			for (String reduction : REDUCTIONS) {
				boolean inDatabase = attribute.equals("ratio") && !reduction.matches(".*(sum|average).*");
				for (String values : VALUES) {
					String script = reduction.formatted(papers + values.formatted(attribute));
					assertLikeInMemory(script);
					assertAggregated(inDatabase ? 1 : 0, inDatabase ? 0 : 1, _staff, script);
				}
			}
		}
		for (String script : List.of(
			// The date is no number.
			papers + VALUES.get(0).formatted("due") + ".max()",
			// Not only the values of the attribute.
			papers + ".map(x -> $x.get(`TestAccessScope:Voucher#amount`) + 1).sum()",
			"sum(" + papers + VALUES.get(0).formatted("amount") + ", 1)")) {
			assertLikeFailing(script);
		}
		// The numbers of the same objects are summed up once.
		String twice = "union(" + papers + ", " + papers + ")" + VALUES.get(0).formatted("amount") + ".sum()";
		assertLikeInMemory(twice);
		assertAggregated(0, 2, _staff, twice);
	}

	private void assertLikeFailing(String script) throws Exception {
		for (Person user : List.of(_root, _staff, _nobody)) {
			becomeUser(user);
			assertEquals(script, valueOrFailure(() -> executeInterpreted(search(script))),
				valueOrFailure(() -> execute(script)));
		}
	}

	/** Special values are treated like in memory. */
	public void testAggregateSpecialValues() throws Exception {
		String papers = ALL.formatted("PaperVoucher");
		String totals = papers + VALUES.get(0).formatted("total");
		String ratios = papers + VALUES.get(0).formatted("ratio");
		long exact = 1L << 53;

		assertSpecialValues("total", 1, totals, exact / 2, exact / 2);
		assertSpecialValues("total", 1, totals, exact / 4, -exact / 4, 7L);
		assertSpecialValues("total", 2, totals, Long.MAX_VALUE);
		// The sum has no exact representation, which depends on the order of the additions.
		assertSpecialValues("total", 2, totals, exact, 1L, 1L);
		assertSpecialValues("total", 2, totals, -exact, -1L, -1L);
		assertSpecialValues("total", 2, totals, Long.MAX_VALUE, Long.MAX_VALUE, 3L);

		assertSpecialValues("ratio", 1, ratios, 1.5, -0.25);
		assertSpecialValues("ratio", 1, ratios, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY);
		assertSpecialValues("ratio", 2, ratios, 0.0, -0.0);
		assertSpecialValues("ratio", 2, ratios, 0.0, 1.0);
		assertSpecialValues("ratio", 2, ratios, -1.0, -0.0);
		assertSpecialValues("ratio", 2, ratios, 1.0, Double.NaN, 2.0);
	}

	/**
	 * @param statements
	 *        <code>1</code>, if the result of the database can be used, <code>2</code>, if the objects must
	 *        be loaded, too.
	 */
	private void assertSpecialValues(String attribute, int statements, String values, Number... numbers)
			throws Exception {
		becomeUser(_root);
		Collection<TLObject> vouchers;
		try {
			vouchers = inTransaction(() -> createNumbers(attribute, numbers));
		} catch (KnowledgeBaseException ex) {
			assertTrue("A database may refuse special numbers only.", Stream.of(numbers)
				.anyMatch(number -> !Double.isFinite(number.doubleValue())));
			return;
		}
		for (String reduction : attribute.equals("ratio") ? List.of(".min()", ".max()")
			: List.of(".sum()", ".average()")) {
			assertLikeInMemory(values + reduction);
			assertAggregated(1, statements - 1, _staff, values + reduction);
		}
		assertLikeInMemory(values + ".min()");
		assertLikeInMemory(values + ".max()");
		becomeUser(_root);
		inTransaction(() -> {
			vouchers.forEach(TLObject::tDelete);
			return null;
		});
	}

	private Collection<TLObject> createNumbers(String attribute, Number... numbers) {
		List<TLObject> result = new ArrayList<>();
		for (Number number : numbers) {
			TLObject voucher = DynamicModelService.getFactoryFor(MODULE).createObject(type("PaperVoucher"));
			voucher.tUpdateByName(attribute, number);
			result.add(voucher);
		}
		return result;
	}

	/** A number is only summarized by the database, if the user may read it on each object. */
	public void testAggregateRights() throws Exception {
		String amounts = ".get(`TestAccessScope:Item#amount`)";
		for (String type : List.of("GroupItem", "Item", "ReportItem", "AreaParentItem", "RevokedItem", "DiscoverItem",
			"OpenItem")) {
			for (String reduction : REDUCTIONS) {
				assertLikeInMemory(reduction.formatted(ALL.formatted(type) + amounts));
			}
		}
		String sum = ALL.formatted("GroupItem") + amounts + ".sum()";
		assertAggregated(1, 0, _staff, sum);
		assertAggregated(1, 0, _root, sum);
		// The objects are visible, but not the attribute.
		String unreadable = ALL.formatted("DiscoverItem") + amounts + ".sum()";
		assertAggregated(0, 1, _staff, unreadable);
		assertAggregated(1, 0, _root, unreadable);
		becomeUser(_staff);
		assertEquals(Double.valueOf(0), execute(unreadable));

		// Compared in memory.
		String filtered = filter("GroupItem", "$x.get(#name).toUpperCase() != 'D'") + amounts + ".sum()";
		assertLikeInMemory(filtered);
		assertAggregated(0, 1, _root, filtered);
		// The filter uses another table row.
		String joined = filter("OpenItem", "$x.get(#area).get(#name) == 'area1'") + amounts + ".sum()";
		assertLikeInMemory(joined);
		assertAggregated(1, 0, _root, joined);
	}

	/** Without security, the rights of the user are not relevant. A secured access still checks them. */
	public void testAggregateWithoutSecurity() throws Exception {
		String numbers = ALL.formatted("DiscoverItem") + ".get(`TestAccessScope:Item#amount`)";
		String key = "x -> $x.get(`TestAccessScope:Item#amount`)";
		String sizes = "groupBy(" + ALL.formatted("DiscoverItem") + ", " + key + ", list -> $list.size())";
		for (String script : List.of(numbers + ".sum()", numbers + ".max()", sizes)) {
			becomeUser(_root);
			Object expected = execute(script);
			becomeUser(_nobody);
			QueryExecutor query = QueryExecutor.compile(kb(), model(), search(script));
			query.disableSecurity();
			assertEquals(expected, query.execute());
		}

		SearchExpression sum = QueryExecutor.compileExpr(kb(), model(), search(numbers + ".sum()"));
		SearchExpression summedObjects = ((Access) ((FunctionCall) sum).arguments().get(0)).self();
		assertSecuredAccess(withoutSecurity(sum, summedObjects), Double.valueOf(7), Double.valueOf(0));
		SearchExpression groups = QueryExecutor.compileExpr(kb(), model(), search(sizes));
		SearchExpression groupedObjects = ((FunctionCall) groups).arguments().get(0);
		assertSecuredAccess(withoutSecurity(groups, groupedObjects), 4, 0);
	}

	/** The given expression, in which the given part does not use security. */
	private static SearchExpression withoutSecurity(SearchExpression expr, SearchExpression part) {
		return expr == part ? UpdateSecurity.disableSecurity(part)
			: expr.mapParts(child -> withoutSecurity(child, part));
	}

	private void assertSecuredAccess(SearchExpression script, Object allowed, Object denied) throws Exception {
		QueryExecutor query = QueryExecutor.interpret(kb(), model(), script);
		becomeUser(_root);
		assertEquals(allowed, sizeOrValue(query.execute()));
		becomeUser(_staff);
		assertEquals(denied, sizeOrValue(query.execute()));
	}

	private static Object sizeOrValue(Object result) {
		return result instanceof Map<?, ?> map ? Integer.valueOf(map.size()) : result;
	}

	/** Changes that are not yet committed are unknown to the database. */
	public void testAggregateUncommittedChanges() throws Exception {
		String items = ALL.formatted("GroupItem");
		String numbers = items + ".get(`TestAccessScope:Item#amount`)";
		String key = "x -> $x.get(`TestAccessScope:Item#amount`)";
		List<String> scripts = List.of(numbers + ".sum()", numbers + ".max()",
			"groupBy(" + items + ", " + key + ", list -> $list.size())");
		for (Person user : List.of(_root, _staff)) {
			try (Transaction tx = begin()) {
				for (TLClass type : itemTypes()) {
					for (TLObject item : instances(type)) {
						item.tUpdateByName("amount", Integer.valueOf(20));
					}
				}
				becomeUser(user);
				for (boolean security : List.of(true, false)) {
					QueryExecutor all = QueryExecutor.compile(kb(), model(), search(items));
					if (!security) {
						all.disableSecurity();
					}
					int size = ((Collection<?>) all.execute()).size();
					assertTrue(size > 0);
					List<Object> expected = List.of(Double.valueOf(20 * size), Double.valueOf(20),
						Map.of(Double.valueOf(20), Double.valueOf(size)));
					for (int n = 0; n < scripts.size(); n++) {
						QueryExecutor query = QueryExecutor.compile(kb(), model(), search(scripts.get(n)));
						if (!security) {
							query.disableSecurity();
						}
						assertEquals(expected.get(n), query.execute());
					}
				}
				tx.rollback();
			}
		}
	}

	/** Counting the objects of each group. */
	private static final String SIZES =
		"groupBy(%s, x -> $x.get(`TestAccessScope:%s`), list -> $list.size())";

	/** The database counts the objects with the same value. */
	public void testGroupSizes() throws Exception {
		createVouchers();
		String papers = ALL.formatted("PaperVoucher");
		String several = "union(" + ALL.formatted("FileVoucher") + ", " + papers + ")";
		for (String attribute : List.of("name", "amount", "total", "due", "flag")) {
			assertSameGroups(papers, "Voucher#" + attribute);
			assertSameGroups(several, "Voucher#" + attribute);
			assertSameGroups(ALL.formatted("Voucher"), "Voucher#" + attribute);
			assertSameGroups(papers + ".filter(x -> $x.get(`TestAccessScope:Voucher#name`) != 'voucher0')",
				"Voucher#" + attribute);
			if (attribute.equals("name") && !textsInDatabase()) {
				continue;
			}
			for (Person user : List.of(_staff, _root)) {
				assertAggregated(1, 0, user, SIZES.formatted(papers, "Voucher#" + attribute));
				assertAggregated(2, 0, user, SIZES.formatted(several, "Voucher#" + attribute));
				// The database does not know the values of the third table.
				assertAggregated(2, 1, user, SIZES.formatted(ALL.formatted("Voucher"), "Voucher#" + attribute));
			}
			assertAggregated(0, 0, _nobody, SIZES.formatted(papers, "Voucher#" + attribute));
			assertAggregated(0, 1, _areaReader, SIZES.formatted(papers, "Voucher#" + attribute));
		}
		assertSameGroups(papers, "PaperVoucher#kind");
		assertAggregated(1, 0, _staff, SIZES.formatted(papers, "PaperVoucher#kind"));
		becomeUser(_staff);
		assertEquals(3, ((Map<?, ?>) execute(SIZES.formatted(papers, "PaperVoucher#kind"))).size());
		// Other ways to write the function.
		assertAggregated(1, 0, _staff,
			papers + ".groupBy(x -> {y = $x; $y.get(`TestAccessScope:Voucher#amount`)}, list -> size($list))");
	}

	/** Values that are equal in only one of the evaluations, and functions the database does not know. */
	public void testGroupSizesInMemory() throws Exception {
		createVouchers();
		String papers = ALL.formatted("PaperVoucher");
		for (String attribute : List.of("ratio", "rate")) {
			assertSameGroups(papers, "Voucher#" + attribute);
			assertSameGroups(papers + ".filter(x -> $x.get(`TestAccessScope:Voucher#name`) != 'voucher0')",
				"Voucher#" + attribute);
			String script = SIZES.formatted(papers, "Voucher#" + attribute);
			assertAggregated(0, 1, _staff, script);
			assertEquals("The groups are in the order of their first objects.", 1, statementsOf(_staff, script).stream()
				.filter(sql -> sql.contains("T_TYPE_ID") && sql.contains(" ORDER BY ")).count());
		}
		String name = "$x.get(`TestAccessScope:Voucher#name`)";
		for (String functions : List.of(
			"x -> " + name + ".toUpperCase(), list -> $list.size()",
			"x -> " + name + ", list -> $list.size() + 1",
			"x -> " + name + ", list -> 3",
			"x -> " + name + ", list -> [$list].size()",
			"x -> " + name + ", null",
			"x -> " + name)) {
			String script = papers + ".groupBy(" + functions + ")";
			assertLikeInMemory(script);
			assertAggregated(0, 1, _staff, script);
		}
		assertLikeInMemory(papers + ".groupBy(x -> " + name + ", list -> all(`TestAccessScope:FileVoucher`).size())");
	}

	/** Whether the database distinguishes the empty text from a missing one. */
	private boolean textsInDatabase() throws SQLException {
		return KBUtils.getConnectionPool(kb()).getSQLDialect().supportsEmptyText();
	}

	/** Texts are only equal, if they consist of the same characters. */
	public void testGroupSizesOfTexts() throws Exception {
		List<String> texts = List.of("a", "A", "a ", "\u00e4", "a", "", "\u00c4", "A");
		inTransaction(() -> {
			for (String text : texts) {
				DynamicModelService.getFactoryFor(MODULE).createObject(type("PaperVoucher")).tUpdateByName("name", text);
			}
			DynamicModelService.getFactoryFor(MODULE).createObject(type("PaperVoucher"));
			return null;
		});
		assertSameGroups(ALL.formatted("PaperVoucher"), "Voucher#name");
		boolean inDatabase = textsInDatabase();
		assertAggregated(inDatabase ? 1 : 0, inDatabase ? 0 : 1, _staff,
			SIZES.formatted(ALL.formatted("PaperVoucher"), "Voucher#name"));
		becomeUser(_staff);
		Map<?, ?> sizes = (Map<?, ?>) execute(SIZES.formatted(ALL.formatted("PaperVoucher"), "Voucher#name"));
		assertEquals(Double.valueOf(2), sizes.get("a"));
		assertEquals(Double.valueOf(2), sizes.get("A"));
		assertEquals(Double.valueOf(1), sizes.get("a "));
		assertEquals(Double.valueOf(1), sizes.get("\u00e4"));
	}

	/** The groups do not reveal anything the user must not see. */
	public void testGroupSizesRights() throws Exception {
		for (String type : List.of("GroupItem", "Item", "ReportItem", "AreaParentItem", "RevokedItem", "DiscoverItem",
			"OpenItem")) {
			for (String attribute : List.of("name", "amount", "flag", "area", "hiddenArea", "partner")) {
				assertSameGroups(ALL.formatted(type), "Item#" + attribute);
			}
		}
		// The user may read the reference, but not see each of its targets.
		String byArea = SIZES.formatted(ALL.formatted("OpenItem"), "Item#area");
		for (Person user : List.of(_root, _areaReader, _nobody)) {
			assertAggregated(1, 0, user, byArea);
		}
		becomeUser(_root);
		assertEquals(Map.of(_area1, Double.valueOf(2), _area2, Double.valueOf(1)), withoutNull(execute(byArea)));
		assertEquals(Double.valueOf(1), ((Map<?, ?>) execute(byArea)).get(null));
		becomeUser(_areaReader);
		assertEquals(Map.of(_area1, Double.valueOf(2)), withoutNull(execute(byArea)));
		assertEquals(Double.valueOf(2), ((Map<?, ?>) execute(byArea)).get(null));
		becomeUser(_nobody);
		assertEquals(Collections.singletonMap(null, Double.valueOf(4)), execute(byArea));

		// The user may not read the attribute.
		String unreadable = SIZES.formatted(ALL.formatted("DiscoverItem"), "Item#amount");
		assertAggregated(0, 1, _staff, unreadable);
		assertAggregated(1, 0, _root, unreadable);
		becomeUser(_staff);
		assertEquals(Map.of(), execute(unreadable));
	}

	private static Map<?, ?> withoutNull(Object sizes) {
		Map<Object, Object> result = new HashMap<>((Map<?, ?>) sizes);
		result.remove(null);
		return result;
	}

	/** Only the elements of a result that is built are subject to the limits of the evaluation. */
	public void testAggregateLimit() throws Exception {
		String items = ALL.formatted("GroupItem");
		for (String script : List.of(items + ".get(`TestAccessScope:Item#amount`).sum()",
			SIZES.formatted(items, "Item#flag"))) {
			CancelScope scope = new CancelScope();
			scope.setMaxElements(2);
			try (ThreadLocalBinding<CancelScope>.Handle handle = EvalCancelScope.bind(scope)) {
				becomeUser(_staff);
				assertNotNull(execute(script));
				becomeUser(_areaReader);
				try {
					fail("The visible objects are more than allowed, got: " + execute(script));
				} catch (AbortExecutionException ex) {
					assertTrue(ex.getMessage(), ex.getMessage().contains("3"));
				}
			}
		}
		CancelScope scope = new CancelScope();
		scope.setMaxElements(3);
		try (ThreadLocalBinding<CancelScope>.Handle handle = EvalCancelScope.bind(scope)) {
			becomeUser(_staff);
			fail("The groups are more than allowed, got: " + execute(SIZES.formatted(items, "Item#amount")));
		} catch (AbortExecutionException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("4"));
		}
	}

	/**
	 * Asserts for each user that counting the objects of each group delivers the same as building the
	 * groups, in the order of the smallest identifier of each group in each table.
	 */
	private void assertSameGroups(String objects, String attribute) throws Exception {
		String script = SIZES.formatted(objects, attribute);
		SearchExpression grouping = search("list -> " + SIZES.formatted("$list", attribute));
		for (Person user : List.of(_root, _staff, _rootReader, _areaReader, _owner, _nobody, _restricted)) {
			becomeUser(user);
			String message = user.getName() + ": " + script;
			Map<?, ?> actual = (Map<?, ?>) execute(script);
			assertEquals(message, executeInterpreted(search(script)), actual);

			List<TLObject> sorted = new ArrayList<>();
			for (Object object : (Collection<?>) execute(objects)) {
				sorted.add((TLObject) object);
			}
			List<Object> tables = sorted.stream().map(object -> (Object) object.tTable()).distinct().toList();
			sorted.sort(Comparator.<TLObject> comparingInt(object -> tables.indexOf(object.tTable()))
				.thenComparing(object -> object.tIdLocal()));
			Map<?, ?> expected = (Map<?, ?>) executeInterpreted(grouping, sorted);
			assertEquals(message, new ArrayList<>(expected.entrySet()), new ArrayList<>(actual.entrySet()));
		}
	}

	/**
	 * Asserts the numbers of statements that summarize or group, and of those that find objects to load.
	 */
	private void assertAggregated(int expected, int loading, Person user, String script) throws Exception {
		List<String> statements = statementsOf(user, script);
		String message = user.getName() + ": " + script + "\n" + statements;
		assertEquals(message, expected,
			statements.stream().filter(sql -> sql.contains(" max(") || sql.contains(" GROUP BY ")).count());
		assertEquals(message, loading, statements.stream()
			.filter(sql -> !sql.contains(" max(") && !sql.contains(" GROUP BY ") && sql.matches(".* WHERE .*T_TYPE_ID.*"))
			.count());
	}

	/** An attribute computed by a kept script takes a change of the model into account. */
	public void testComputedAttributeAfterNewType() throws Exception {
		String query = filter("GroupItem", "$x.get(#code) == 'computed'");
		TLProperty attribute =
			inTransaction(() -> compute(type("Root"), "late", query + ".isEmpty() ? 'none' : 'some'"));
		List<TLClass> types = new ArrayList<>();
		try {
			assertEquals("none", _rootObject.tValue(attribute));
			types.add(inTransaction(() -> {
				TLClass type = specialize("GroupItem", "LateItem");
				computeCode(type);
				create("LateItem", "a", null, null);
				return type;
			}));
			assertEquals("some", _rootObject.tValue(attribute));
		} finally {
			deleteModel(List.of(attribute));
			deleteModel(types);
		}
		assertCount(_root, query, 0);
	}

	/** A script using a deleted type or attribute only fails, where it evaluates them. */
	public void testQueryAfterDeletedType() throws Exception {
		TLClass type = inTransaction(() -> {
			TLClass result = specialize("GroupItem", "LateItem");
			TLModelUtil.addProperty(result, "extra", TLModelUtil.findType(TypeSpec.STRING_TYPE));
			return result;
		});
		QueryExecutor byType;
		QueryExecutor byAttribute;
		try {
			byType = compile("late -> $late ? all(`TestAccessScope:LateItem`) : 'none'", true);
			byAttribute = compile("late -> " + ALL.formatted("GroupItem")
				+ ".filter(x -> $late && $x.get(`TestAccessScope:LateItem#extra`) == 'a').size()", true);
			becomeUser(_staff);
			assertEquals(Set.of(), asSet(byType.execute(Boolean.TRUE)));
		} finally {
			deleteModel(List.of(type));
		}
		becomeUser(_staff);
		assertEquals("none", byType.execute(Boolean.FALSE));
		assertEquals(Double.valueOf(0), byAttribute.execute(Boolean.FALSE));
	}

	/**
	 * Queries compiled before a change of the model find the objects of a specialization created later,
	 * also if it computes an attribute the filter compares in the database.
	 */
	public void testQueryAfterNewType() throws Exception {
		assertAfterModelChange(() -> {
			TLClass items = specialize("GroupItem", "LateItem");
			computeCode(items);
			TLClass areas = specialize("Area", "LateArea");
			computeCode(areas);
			TLClass records = specialize("Record", "LateRecord");
			TLAnnotations.setTable(records, "TLScopeItem");

			TLObject area = create("LateArea", "area", null, null);
			create("LateItem", "a", area, null);
			TLObject record = DynamicModelService.getFactoryFor(MODULE).createObject(records);
			record.tUpdateByName("name", "a");
			return List.of(items, areas, records);
		});
	}

	/** Like {@link #testQueryAfterNewType()} for a type that starts to compute an attribute. */
	public void testQueryAfterNewOverride() throws Exception {
		assertAfterModelChange(() -> List.of(
			computeCode(type("AssignedItem")),
			computeCode(type("Area")),
			compute(type("PaperRecord"), "name", "'computed'")));
	}

	/**
	 * Executes the same compiled queries before the given model change, in its transaction, after it, and
	 * after its removal, and compares them with an evaluation in memory.
	 *
	 * @param change
	 *        Changes the model and creates objects, delivers the created model elements.
	 */
	private void assertAfterModelChange(Supplier<List<? extends TLModelPart>> change) throws Exception {
		inTransaction(() -> {
			TLObject record = DynamicModelService.getFactoryFor(MODULE).createObject(type("PaperRecord"));
			record.tUpdateByName("name", "a");
			return null;
		});
		String records = ALL.formatted("Record") + ".filter(x -> $x.get(`TestAccessScope:Record#name`) == '%s')";
		List<String> scripts = List.of(
			ALL.formatted("GroupItem"),
			ALL.formatted("Record"),
			"testAccessScopeItems()",
			filter("GroupItem", "$x.get(#code) == 'computed'"),
			filter("GroupItem", "$x.get(#code) == null"),
			filter("GroupItem", "$x.get(#name) == 'a' && $x.get(#code) == 'computed'"),
			filter("GroupItem", "$x.get(#area).get(#code) == 'computed'"),
			records.formatted("a"),
			records.formatted("computed"));

		Map<String, Map<String, QueryExecutor>> executors = new LinkedHashMap<>();
		for (String script : scripts) {
			executors.put(script, Map.of("secured", compile(script, true), "unsecured", compile(script, false),
				"count", compile("(" + script + ").size()", false)));
		}
		assertCurrent(executors);

		QueryExecutor kept = compile(scripts.get(0), true);
		SearchExpression compiled = kept.getSearch();
		inTransaction(() -> {
			create("GroupItem", "data", null, null);
			assertSame("Data is no reason to compile again.", compiled, kept.getSearch());
			return null;
		});
		assertSame(compiled, kept.getSearch());

		List<? extends TLModelPart> parts;
		try (Transaction tx = begin()) {
			parts = change.get();
			assertCurrent(executors);
			tx.commit();
		}
		try {
			assertCurrent(executors);
			becomeUser(_root);
			assertFalse("The change is relevant.",
				((Collection<?>) executors.get(filter("GroupItem", "$x.get(#code) == 'computed'")).get("secured").execute()).isEmpty());
		} finally {
			deleteModel(parts);
		}
		assertCurrent(executors);
	}

	/** Deletes the given model elements with their instances. */
	private static void deleteModel(List<? extends TLModelPart> parts) {
		inTransaction(() -> {
			for (TLModelPart part : parts) {
				if (part instanceof TLClass type) {
					instances(type).forEach(TLObject::tDelete);
				}
			}
			for (TLModelPart part : parts) {
				TLModelUtil.deleteRecursive(part);
			}
			return null;
		});
	}

	/** Asserts that the compiled queries deliver what a new evaluation in memory delivers. */
	private void assertCurrent(Map<String, Map<String, QueryExecutor>> executors) throws Exception {
		for (Entry<String, Map<String, QueryExecutor>> entry : executors.entrySet()) {
			String script = entry.getKey();
			Map<String, QueryExecutor> compiled = entry.getValue();
			for (Person user : List.of(_root, _staff, _areaReader, _nobody)) {
				becomeUser(user);
				assertEquals(script, executeInterpretedAsSet(search(script)),
					asSet(compiled.get("secured").execute()));
			}
			becomeUser(_nobody);
			QueryExecutor interpreted = QueryExecutor.interpret(kb(), model(), search(script));
			interpreted.disableSecurity();
			Set<?> expected = asSet(interpreted.execute());
			assertEquals(script, expected, asSet(compiled.get("unsecured").execute()));
			assertEquals(script, Double.valueOf(expected.size()), compiled.get("count").execute());
		}
	}

	private static QueryExecutor compile(String script, boolean security) throws Exception {
		QueryExecutor result = QueryExecutor.compile(kb(), model(), search(script));
		if (!security) {
			result.disableSecurity();
		}
		return result;
	}

	private static TLClass specialize(String type, String name) {
		TLClass result = TLModelUtil.addClass(module(), name);
		result.getGeneralizations().add(type(type));
		TLAnnotations.setTable(result, TLAnnotations.getTable(type(type)));
		return result;
	}

	private static TLProperty computeCode(TLClass type) {
		return compute(type, "code", "'computed'");
	}

	private static TLProperty compute(TLClass type, String name, String script) {
		AttributeByExpression.Config<?> storage = TypedConfiguration.newConfigItem(AttributeByExpression.Config.class);
		PropertyDescriptor expr = storage.descriptor().getProperty(AttributeByExpression.Config.EXPR);
		try {
			storage.update(expr, parse("x -> " + script));
		} catch (ParseException ex) {
			throw new IllegalArgumentException(script, ex);
		}
		TLStorage annotation = TypedConfiguration.newConfigItem(TLStorage.class);
		annotation.setImplementation(storage);
		TLProperty result = TLModelUtil.addProperty(type, name, TLModelUtil.findType(TypeSpec.STRING_TYPE));
		result.setAnnotation(annotation);
		return result;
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

		assertCount(size, script, args);
	}

	/** Checks that counting the hits of the script gives the same as building the result. */
	private void assertCount(int size, String script, Object... args) throws Exception {
		assertEquals(script, Double.valueOf(size), execute(counting("(%s).size()", script), args));
		assertEquals(script, Double.valueOf(size), execute(counting("size(%s)", script), args));
		assertEquals(script, Boolean.valueOf(size == 0), execute(counting("(%s).isEmpty()", script), args));
	}

	/** Applies the pattern to the query, which is the body of the functions of the script. */
	private static String counting(String pattern, String script) {
		int body = script.startsWith("union(") ? 0 : script.indexOf("all(");
		return script.substring(0, body) + pattern.formatted(script.substring(body));
	}

	private static Object execute(String script, Object... args) throws Exception {
		return QueryExecutor.compile(kb(), model(), search(script)).execute(args);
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
		return KBSetup.withAndWithoutBranches(TestAccessScope::kbTest);
	}

	private static Test kbTest() {
		return suite(TestAccessScope.class,
			AccessManager.Module.INSTANCE,
			TLSecurityDeviceManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE);
	}

}
