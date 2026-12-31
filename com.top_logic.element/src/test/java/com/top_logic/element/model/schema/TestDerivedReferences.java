/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import static com.top_logic.knowledge.service.KBUtils.*;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.knowledge.service.db2.H2QueryPlans;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.Logger;
import com.top_logic.basic.db.model.DBIndex;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.element.changelog.ChangeLogBuilder;
import com.top_logic.element.changelog.model.Change;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.element.changelog.model.Modification;
import com.top_logic.element.changelog.model.Update;
import com.top_logic.element.meta.kbbased.WrapperMetaAttributeUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.config.annotation.WithDBColumns;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Test of storing references in the columns that {@link WithDBColumns} requests, in a database that
 * is set up with the annotated model.
 */
@SuppressWarnings("javadoc")
public class TestDerivedReferences extends BasicTestCase {

	private static final Class<TestDerivedReferences> THIS_CLASS = TestDerivedReferences.class;

	private static final String MODULE = "TestDerivedReferences:";

	private static final String OWNER = "Owner";

	private static final String SPECIAL_OWNER = "SpecialOwner";

	private static final String TARGET = "Target";

	private static final String PART = "Part";

	/** The tables with links of references without annotation. */
	private static final List<String> LINK_TABLES = List.of("hasWrapperAttValue", "hasStructureChild",
		"hasWrapperDeleteReferer", "hasWrapperVeto", "hasHistoricValue", "hasMixedValue");

	private final List<TLObject> _objects = new ArrayList<>();

	@Override
	protected void tearDown() throws Exception {
		inTransaction(() -> {
			for (TLObject object : _objects) {
				if (object.tValid() && object.tType().getPart("veto") != null) {
					object.tUpdateByName("veto", null);
				}
			}
			for (TLObject object : _objects) {
				if (object.tValid()) {
					object.tDelete();
				}
			}
		});
		super.tearDown();
	}

	public void testSingleReferences() throws Exception {
		for (String type : List.of(OWNER, SPECIAL_OWNER)) {
			TLObject target = create(TARGET);
			TLObject other = create("OtherTarget");
			TLObject owner = create(type);
			long links = countLinks();
			for (String name : List.of("mono", "named", "delete", "veto", "mixed")) {
				inTransaction(() -> owner.tUpdateByName(name, target));
				assertEquals(name, target, owner.tValueByName(name));
				assertEquals(name, Set.of(owner), target.tReferers(reference(OWNER, name)));
			}
			inTransaction(() -> owner.tUpdateByName("poly", other));
			assertEquals(links, countLinks());

			PersistencyLayer.getKnowledgeBase().refetch();
			assertEquals(target, owner.tValueByName("mono"));
			assertEquals(other, owner.tValueByName("poly"));
			assertEquals(Set.of(owner), other.tReferers(reference(OWNER, "poly")));
			assertEquals(target.tIdLocal().toStorageValue(), columnValue(owner, "MONO_ID"));
			assertEquals(target.tIdLocal().toStorageValue(), columnValue(owner, "OWNER_ID"));
			assertEquals("TestDerivedReferencesOther", columnValue(owner, "POLY_TYPE"));

			Revision before = HistoryUtils.getLastRevision();
			inTransaction(() -> owner.tUpdateByName("poly", target));
			assertEquals(target, owner.tValueByName("poly"));
			inTransaction(() -> owner.tUpdateByName("poly", null));
			assertNull(owner.tValueByName("poly"));
			assertEquals(Set.of(), target.tReferers(reference(OWNER, "poly")));
			TLObject oldOwner = WrapperHistoryUtils.getWrapper(before, owner);
			assertEquals(WrapperHistoryUtils.getWrapper(before, other), oldOwner.tValueByName("poly"));

			// The reference without annotation uses a link.
			inTransaction(() -> owner.tUpdateByName("linked", target));
			assertEquals(links + 1, countLinks());
		}
	}

	/** The search for the objects with a certain target uses the index of the reference. */
	public void testIndexUsage() throws Exception {
		ConnectionPool pool = KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
		if (!H2QueryPlans.isSupported(pool)) {
			return;
		}
		List<TLObject> targets = new ArrayList<>();
		List<TLObject> owners = new ArrayList<>();
		for (int n = 0; n < 150; n++) {
			TLObject target = create(TARGET);
			TLObject owner = create(OWNER);
			inTransaction(() -> owner.tUpdateByName("mono", target));
			targets.add(target);
			owners.add(owner);
		}
		PersistencyLayer.getKnowledgeBase().refetch();
		try (H2QueryPlans plans = new H2QueryPlans(pool)) {
			assertEquals(Set.of(owners.get(42)), targets.get(42).tReferers(reference(OWNER, "mono")));
			Long current = Revision.CURRENT_REV;
			// Without a branch column, the requested branch is compared with the trunk.
			Long trunk = HistoryUtils.getTrunk().getBranchId();
			String plan = plans.explain(sql -> sql.startsWith("SELECT") && sql.contains("MONO_ID")
				&& sql.substring(sql.indexOf("WHERE")).contains("MONO_ID") && !sql.contains("SPECIAL"),
				current, current, trunk, trunk, targets.get(42).tIdLocal().toStorageValue(), current, current, trunk,
				trunk);
			Logger.info("Search for the owners of a target: " + plan, TestDerivedReferences.class);
			String condition = H2QueryPlans.indexCondition(plan);
			assertTrue(plan, condition.contains("_MONO"));
			assertTrue(plan, H2QueryPlans.scanCount(plan) <= 4);
		}
	}

	/** A historic reference keeps the version of the target. */
	public void testHistoricReference() throws Exception {
		TLObject target = create(TARGET);
		TLObject owner = create(OWNER);
		Revision revision = HistoryUtils.getLastRevision();
		TLObject oldTarget = WrapperHistoryUtils.getWrapper(revision, target);
		inTransaction(() -> {
			owner.tUpdateByName("historic", oldTarget);
			owner.tUpdateByName("mixed", oldTarget);
		});
		PersistencyLayer.getKnowledgeBase().refetch();
		assertEquals(oldTarget, owner.tValueByName("historic"));
		assertEquals(oldTarget, owner.tValueByName("mixed"));
		assertEquals(revision.getCommitNumber(), ((Number) columnValue(owner, "HISTORIC_REV")).longValue());

		inTransaction(() -> target.tDelete());
		assertEquals(oldTarget, owner.tValueByName("historic"));
	}

	public void testDeleteTarget() throws Exception {
		TLObject target = create(TARGET);
		TLObject deleting = create(TARGET);
		TLObject vetoing = create(TARGET);
		TLObject owner = create(OWNER);
		inTransaction(() -> {
			owner.tUpdateByName("mono", target);
			owner.tUpdateByName("delete", deleting);
			owner.tUpdateByName("veto", vetoing);
		});

		inTransaction(() -> target.tDelete());
		assertTrue(owner.tValid());
		assertNull(owner.tValueByName("mono"));

		try {
			inTransaction(() -> vetoing.tDelete());
			fail("The reference must prevent the deletion.");
		} catch (RuntimeException ex) {
			// Expected.
		}
		assertTrue(vetoing.tValid());

		inTransaction(() -> deleting.tDelete());
		assertFalse(owner.tValid());
	}

	public void testSingleComposition() throws Exception {
		TLObject owner = create(OWNER);
		TLObject first = create(PART);
		TLObject second = create(PART);
		long links = countLinks();
		inTransaction(() -> owner.tUpdateByName("single", first));
		assertContainer(owner, "single", first);
		assertEquals(first, owner.tValueByName("single"));

		inTransaction(() -> owner.tUpdateByName("single", second));
		assertEquals(second, owner.tValueByName("single"));
		assertContainer(owner, "single", second);
		assertEquals(links, countLinks());

		inTransaction(() -> owner.tDelete());
		assertFalse(second.tValid());
	}

	public void testSetComposition() throws Exception {
		doTestCollection("set");
	}

	public void testListComposition() throws Exception {
		doTestCollection("list");
	}

	public void testOwnColumns() throws Exception {
		doTestCollection("own");
	}

	private void doTestCollection(String name) throws Exception {
		TLObject owner = create(OWNER);
		TLObject a = create(PART);
		TLObject b = create(PART);
		TLObject c = create(PART);
		long links = countLinks();
		inTransaction(() -> owner.tUpdateByName(name, List.of(c, a, b)));
		assertParts(owner, name, c, a, b);
		Revision before = HistoryUtils.getLastRevision();

		inTransaction(() -> owner.tUpdateByName(name, List.of(b, c)));
		assertParts(owner, name, b, c);
		assertNull(a.tContainer());
		assertNull(a.tContainerReference());
		assertEquals(links, countLinks());

		// Changing the value directly.
		inTransaction(() -> {
			assertTrue(collection(owner, name).add(a));
			assertTrue(collection(owner, name).remove(b));
			assertFalse(collection(owner, name).remove(b));
		});
		assertParts(owner, name, c, a);

		PersistencyLayer.getKnowledgeBase().refetch();
		assertParts(owner, name, c, a);
		TLObject oldOwner = WrapperHistoryUtils.getWrapper(before, owner);
		assertParts(oldOwner, name, old(before, c), old(before, a), old(before, b));

		// Deleting a part and the container.
		inTransaction(() -> c.tDelete());
		assertParts(owner, name, a);
		assertTrue(owner.tValid());
		inTransaction(() -> owner.tDelete());
		assertFalse(a.tValid());
		assertTrue(b.tValid());
	}

	/** Parts of all compositions sharing the columns stay in their composition. */
	public void testSharedColumns() throws Exception {
		TLObject owner = create(OWNER);
		TLObject special = create(SPECIAL_OWNER);
		List<TLObject> parts = new ArrayList<>();
		for (int n = 0; n < 8; n++) {
			parts.add(create(PART));
		}
		inTransaction(() -> {
			owner.tUpdateByName("single", parts.get(0));
			owner.tUpdateByName("set", Set.of(parts.get(1), parts.get(2)));
			owner.tUpdateByName("list", List.of(parts.get(4), parts.get(3)));
			special.tUpdateByName("list", List.of(parts.get(5)));
			parts.get(5).tUpdateByName("children", List.of(parts.get(7), parts.get(6)));
		});
		PersistencyLayer.getKnowledgeBase().refetch();
		assertEquals(parts.get(0), owner.tValueByName("single"));
		assertParts(owner, "set", parts.get(1), parts.get(2));
		assertParts(owner, "list", parts.get(4), parts.get(3));
		assertParts(owner, "own");
		assertParts(special, "list", parts.get(5));
		assertParts(special, "set");
		assertParts(parts.get(5), "children", parts.get(7), parts.get(6));
	}

	/** Moving a part to another container in one transaction. */
	public void testMovePart() throws Exception {
		TLObject from = create(OWNER);
		TLObject to = create(OWNER);
		TLObject part = create(PART);
		inTransaction(() -> from.tUpdateByName("list", List.of(part)));
		inTransaction(() -> {
			from.tUpdateByName("list", List.of());
			to.tUpdateByName("set", List.of(part));
		});
		assertParts(from, "list");
		assertParts(to, "set", part);
	}

	/** Changes of parts are changes of the container. */
	public void testChangeLog() throws Exception {
		TLObject owner = create(OWNER);
		TLObject a = create(PART);
		TLObject b = create(PART);
		TLObject target = create(TARGET);
		inTransaction(() -> owner.tUpdateByName("list", List.of(a, b)));
		assertEquals(Set.of("list"), changedReferences(owner));
		inTransaction(() -> owner.tUpdateByName("list", List.of(b, a)));
		assertEquals(Set.of("list"), changedReferences(owner));
		inTransaction(() -> owner.tUpdateByName("list", List.of(b)));
		assertEquals(Set.of("list"), changedReferences(owner));
		inTransaction(() -> owner.tUpdateByName("single", a));
		assertEquals(Set.of("single"), changedReferences(owner));
		inTransaction(() -> owner.tUpdateByName("mono", target));
		assertEquals(Set.of("mono"), changedReferences(owner));
	}

	/** The names of the changed references of the given object in the last revision. */
	private static Set<String> changedReferences(TLObject object) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		Revision last = HistoryUtils.getLastRevision();
		Collection<ChangeSet> changes = new ChangeLogBuilder(kb, ModelService.getApplicationModel())
			.setStartRev(last).setStopRev(last).build();
		Set<String> result = new HashSet<>();
		for (ChangeSet changeSet : changes) {
			for (Change change : changeSet.getChanges()) {
				if (change instanceof Update update
					&& update.getObject().tIdLocal().equals(object.tIdLocal())) {
					for (Modification modification : update.getModifications()) {
						result.add(modification.getPart().getName());
					}
				}
			}
		}
		return result;
	}

	/** The tables have an index for the navigation to the parts and the owners. */
	public void testTables() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		KBSchemaUtil.checkTables(log, PersistencyLayer.getKnowledgeBase());
		assertEquals(List.of(), log.getErrors());

		String partTable = dbTable(PART);
		assertTrue(indexedColumns(partTable).toString(), indexedColumns(partTable).stream()
			.anyMatch(columns -> columns.contains("CONTAINER_ID")));
		assertTrue(indexedColumns(partTable).toString(), indexedColumns(partTable).stream()
			.anyMatch(columns -> columns.contains("MAIN_ID")));
		assertTrue(indexedColumns(dbTable(OWNER)).toString(), indexedColumns(dbTable(OWNER)).stream()
			.anyMatch(columns -> columns.contains("MONO_ID")));
	}

	private static List<List<String>> indexedColumns(String table) throws Exception {
		ConnectionPool pool = KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
		DBTable extracted = DBSchemaUtils.extractTable(pool, DBSchemaUtils.newDBSchema(), table);
		List<List<String>> result = new ArrayList<>();
		for (DBIndex index : extracted.getIndices()) {
			result.add(index.getColumns().stream().map(column -> column.getName().toUpperCase(Locale.ROOT))
				.collect(Collectors.toList()));
		}
		return result;
	}

	private static String dbTable(String type) {
		return ((MOClass) PersistencyLayer.getKnowledgeBase().getMORepository()
			.getMetaObject(TLAnnotations.getTable(type(type)))).getDBMapping().getDBName();
	}

	/** The modifiable value of the given reference. */
	@SuppressWarnings("unchecked")
	private static Collection<TLObject> collection(TLObject owner, String name) {
		return (Collection<TLObject>) WrapperMetaAttributeUtil.getLiveCollection(owner, owner.tType().getPart(name));
	}

	private static TLObject old(Revision revision, TLObject object) {
		return WrapperHistoryUtils.getWrapper(revision, object);
	}

	private static void assertParts(TLObject owner, String name, TLObject... parts) {
		Collection<?> value = (Collection<?>) owner.tValueByName(name);
		if (reference(owner.tType().getName(), name).isOrdered()) {
			assertEquals(Arrays.asList(parts), new ArrayList<>(value));
		} else {
			assertEquals(Set.of(parts), new HashSet<>(value));
		}
		for (TLObject part : parts) {
			assertContainer(owner, name, part);
		}
	}

	private static void assertContainer(TLObject owner, String name, TLObject part) {
		assertEquals(owner, part.tContainer());
		assertEquals(name, part.tContainerReference().getName());
		assertEquals(Set.of(owner), part.tReferers(reference(owner.tType().getName(), name)));
	}

	private TLObject create(String typeName) {
		TLObject[] result = new TLObject[1];
		inTransaction(() -> result[0] = DynamicModelService.getInstance().createObject(type(typeName)));
		_objects.add(result[0]);
		return result[0];
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(MODULE + name);
	}

	private static TLReference reference(String type, String name) {
		return (TLReference) type(type).getPart(name);
	}

	/** The number of links in the current revision. */
	private static long countLinks() throws Exception {
		long result = 0;
		for (String table : LINK_TABLES) {
			MOClass type = (MOClass) PersistencyLayer.getKnowledgeBase().getMORepository().getMetaObject(table);
			result += ((Number) query(type, sql -> "COUNT(1)", null)).longValue();
		}
		return result;
	}

	/** The value in the current row of the object. */
	private static Object columnValue(TLObject object, String column) throws Exception {
		return query((MOClass) object.tTable(), sql -> sql.columnRef(column), object);
	}

	/** Selects a value from the current rows, either from all of them or from the one of an object. */
	private static Object query(MOClass table, Function<DBHelper, String> column, TLObject object) throws Exception {
		ConnectionPool pool = KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
		PooledConnection connection = pool.borrowReadConnection();
		try {
			DBHelper sql = connection.getSQLDialect();
			try (PreparedStatement statement = connection.prepareStatement("SELECT " + column.apply(sql) + " FROM "
				+ sql.tableRef(table.getDBMapping().getDBName()) + " WHERE "
				+ sql.columnRef(BasicTypes.REV_MAX_DB_NAME) + "=?"
				+ (object == null ? "" : " AND " + sql.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + "=?"))) {
				statement.setLong(1, Revision.CURRENT_REV);
				if (object != null) {
					statement.setObject(2, object.tIdLocal().toStorageValue());
				}
				try (ResultSet result = statement.executeQuery()) {
					assertTrue(result.next());
					return result.getObject(1);
				}
			}
		} finally {
			pool.releaseReadConnection(connection);
		}
	}

	public static Test suite() {
		String configFileName = THIS_CLASS.getSimpleName() + FileUtilities.XML_FILE_ENDING;
		Test customConfigSetup = TestUtils.doNotMerge(new CustomPropertiesSetup(KBSetup.getSingleKBTest(THIS_CLASS),
			CustomPropertiesDecorator.createFileName(THIS_CLASS, configFileName), true));
		return TLTestSetup.createTLTestSetup(customConfigSetup);
	}

}
