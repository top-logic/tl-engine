/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.LongID;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.element.meta.kbbased.storage.LinkStorage;
import com.top_logic.element.model.migration.InlineCompositionLinks;
import com.top_logic.element.model.migration.model.refactor.DeletePartsWithoutContainerProcessor;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.util.model.ModelService;

/**
 * Tests {@link InlineCompositionLinks} for links from the container to the part and from the part to
 * the container, and {@link DeletePartsWithoutContainerProcessor}.
 */
@SuppressWarnings("javadoc")
public class TestInlineCompositionLinks extends AbstractLinkTableMigrationTest {

	private static final Class<TestInlineCompositionLinks> THIS_CLASS = TestInlineCompositionLinks.class;

	private static final String MODULE = THIS_CLASS.getSimpleName();

	private static final String WHOLE_TABLE = "TestInlineWhole";

	private static final String PART_TABLE = "TestInlinePart";

	private static final String CONTAINER = "whole";

	private static final String CONTAINER_REFERENCE = "wholeReference";

	private static final String CONTAINER_ORDER = "wholeOrder";

	private static final String COMPOSITION = MODULE + ":Whole#parts";

	private static final String PART_REFERENCE = MODULE + ":Part#owner";

	private static final long TRUNK = 1;

	private static final long BRANCH = 2;

	private static final long A = FIRST_ID + 1;

	private static final long B = FIRST_ID + 2;

	private static final long P = FIRST_ID + 11;

	private static final long Q = FIRST_ID + 12;

	private static final long R = FIRST_ID + 13;

	/** The table with the links from the container to the part. */
	private static final String TO_PART = ApplicationObjectUtil.STRUCTURE_CHILD_ASSOCIATION;

	/** The table with the links from the part to the container. */
	private static final String TO_CONTAINER = ApplicationObjectUtil.WRAPPER_ATTRIBUTE_ASSOCIATION;

	private long _nextLink = FIRST_ID + 1000;

	/** Whether the links of the test point from the part to the container. */
	private boolean _toContainer;

	/** Runs the check with links in both directions. */
	private void inBothDirections(Check check) throws Exception {
		for (boolean toContainer : new boolean[] { false, true }) {
			_toContainer = toContainer;
			check.run();
			// Remove the rows of the first direction.
			tearDown();
			setUp();
		}
	}

	/** A part that changed its container refers in each revision to the container of that time. */
	public void testContainerChangedOverTime() throws Exception {
		inBothDirections(() -> {
			whole(TRUNK, A, 1, MAX);
			whole(TRUNK, B, 1, MAX);
			part(TRUNK, P, 10, MAX);
			link(TRUNK, 10, 19, A, P);
			link(TRUNK, 20, 29, B, P);
			link(TRUNK, 30, MAX, A, P);

			inline();

			assertParts(state(P, 10, 19, A), state(P, 20, 29, B), state(P, 30, MAX, A));
		});
	}

	/** The rows of a part are split only where its container changes. */
	public void testSeveralRevisionsOfThePart() throws Exception {
		inBothDirections(() -> {
			whole(TRUNK, A, 1, MAX);
			whole(TRUNK, B, 1, MAX);
			part(TRUNK, P, 10, 14);
			part(TRUNK, P, 15, 24);
			part(TRUNK, P, 25, MAX);
			link(TRUNK, 10, 19, A, P);
			link(TRUNK, 20, MAX, B, P);

			inline();

			assertParts(state(P, 10, 14, A), state(P, 15, 19, A), state(P, 20, 24, B), state(P, 25, MAX, B));
		});
	}

	/** A part that had a container for a while only, keeps it for exactly these revisions. */
	public void testLinkInTheMiddleOfARow() throws Exception {
		inBothDirections(() -> {
			whole(TRUNK, A, 1, MAX);
			whole(TRUNK, B, 1, MAX);
			part(TRUNK, P, 10, MAX);
			link(TRUNK, 20, 29, A, P);
			link(TRUNK, 40, 49, B, P);

			inline();

			assertParts(state(P, 10, 19, 0), state(P, 20, 29, A), state(P, 30, 39, 0), state(P, 40, 49, B),
				state(P, 50, MAX, 0));
		});
	}

	/** Deleted parts and containers keep their history. */
	public void testDeleted() throws Exception {
		inBothDirections(() -> {
			whole(TRUNK, A, 1, 29);
			whole(TRUNK, B, 1, MAX);
			// Deleted while the container stays.
			part(TRUNK, P, 10, 19);
			link(TRUNK, 10, 19, B, P);
			// Survives its container.
			part(TRUNK, Q, 10, MAX);
			link(TRUNK, 10, 29, A, Q);
			part(TRUNK, R, 10, MAX);
			link(TRUNK, 10, MAX, B, R);

			inline();

			assertParts(state(P, 10, 19, B), state(Q, 10, 29, A), state(Q, 30, MAX, 0), state(R, 10, MAX, B));
		});
	}

	/**
	 * A link without its part, or outliving it, does not keep the other links from being inlined. A
	 * link without its part stays in its table.
	 */
	public void testInconsistentLinks() throws Exception {
		inBothDirections(() -> {
			whole(TRUNK, A, 1, MAX);
			part(TRUNK, P, 10, 19);
			link(TRUNK, 10, MAX, A, P);
			part(TRUNK, R, 10, MAX);
			link(TRUNK, 10, MAX, A, R);
			long withoutPart = _nextLink;
			link(TRUNK, 10, MAX, A, Q);

			inline(row(withoutPart, 10, MAX));

			assertParts(state(P, 10, 19, A), state(R, 10, MAX, A));
		});
	}

	/** The same part has its own container in each branch. */
	public void testBranches() throws Exception {
		if (!types().multipleBranches()) {
			// This test uses branches, but there is no multiple branch support.
			return;
		}

		inBothDirections(() -> {
			for (long branch : new long[] { TRUNK, BRANCH }) {
				whole(branch, A, 1, MAX);
				whole(branch, B, 1, MAX);
				part(branch, P, 10, MAX);
			}
			link(TRUNK, 10, MAX, A, P);
			link(BRANCH, 10, 19, A, P);
			link(BRANCH, 20, MAX, B, P);

			inline();

			assertParts(state(P, 10, MAX, A));
			assertParts(BRANCH, state(P, 10, 19, A), state(P, 20, MAX, B));
		});
	}

	/** More parts than a database accepts in one set. */
	public void testManyParts() throws Exception {
		int cnt = pool().getSQLDialect().getMaxSetSize() + 5;
		inBothDirections(() -> {
			whole(TRUNK, A, 1, MAX);
			String[] expected = new String[cnt];
			for (int n = 0; n < cnt; n++) {
				long id = FIRST_ID + 10_000 + n;
				part(TRUNK, id, 10, MAX);
				link(TRUNK, 10, MAX, A, id);
				expected[n] = state(id, 10, MAX, A);
			}

			inline();

			assertParts(expected);
		});
	}

	/** The columns with the composition and the order are filled in both directions. */
	public void testReferenceAndOrder() throws Exception {
		inBothDirections(() -> {
			whole(TRUNK, A, 1, MAX);
			part(TRUNK, P, 10, MAX);
			link(TRUNK, 10, MAX, A, P);

			migrate(processors(migration(inlineXML(
				" container-reference='" + CONTAINER_REFERENCE + "' container-order='" + CONTAINER_ORDER + "'"))),
				null);

			assertParts(state(P, 10, MAX, A));
			String reference = column(CONTAINER_REFERENCE, ReferencePart.name);
			String order = table(PART_TABLE).getAttribute(CONTAINER_ORDER).getName();
			assertEquals(List.of(id(attribute("Whole", "parts")) + "/" + (_toContainer ? 0 : 7)),
				query("SELECT " + ref(reference) + ", " + ref(order(order)) + " FROM " + tableRef() + " WHERE "
					+ ref(BasicTypes.IDENTIFIER_DB_NAME) + " = " + P,
					row -> row.getLong(1) + "/" + row.getInt(2)));
		});
	}

	/** Inlining again changes nothing. */
	public void testRepeat() throws Exception {
		inBothDirections(() -> {
			whole(TRUNK, A, 1, MAX);
			part(TRUNK, P, 10, MAX);
			link(TRUNK, 20, MAX, A, P);

			inline();
			inline();

			assertParts(state(P, 10, 19, 0), state(P, 20, MAX, A));
		});
	}

	/** Living parts without a living container are deleted with their values, others stay. */
	public void testDeletePartsWithoutContainer() throws Exception {
		boolean branches = types().multipleBranches();
		_toContainer = true;
		long noLink = FIRST_ID + 21;
		long lostContainer = FIRST_ID + 22;
		long missingContainer = FIRST_ID + 23;
		long deletedPart = FIRST_ID + 24;
		long formerlyWithout = FIRST_ID + 25;
		long special = FIRST_ID + 26;
		long otherBranch = FIRST_ID + 27;
		whole(TRUNK, A, 1, MAX);
		whole(TRUNK, B, 1, 29);
		part(TRUNK, P, 10, MAX);
		link(TRUNK, 10, MAX, A, P);
		part(TRUNK, noLink, 10, 19);
		part(TRUNK, noLink, 20, MAX);
		part(TRUNK, lostContainer, 10, MAX);
		link(TRUNK, 10, 29, B, lostContainer);
		part(TRUNK, missingContainer, 10, MAX);
		link(TRUNK, 10, MAX, B, missingContainer);
		part(TRUNK, deletedPart, 10, 19);
		part(TRUNK, formerlyWithout, 10, MAX);
		link(TRUNK, 20, MAX, A, formerlyWithout);
		object(TRUNK, PART_TABLE, "SpecialPart", special, 10, MAX);
		if (branches) {
			whole(BRANCH, B, 1, MAX);
			part(BRANCH, otherBranch, 10, MAX);
			link(BRANCH, 10, MAX, B, otherBranch);
			part(BRANCH, noLink, 10, MAX);
		}
		insertFlexData(PART_TABLE, P);
		insertFlexData(PART_TABLE, noLink);

		inline();
		BufferingProtocol log = migrate(processors(migration(deleteXML(PART_TABLE, MODULE + ":Part"))),
			(context, contextLog, connection) -> context.revalidateXRef(contextLog, connection));

		assertParts(state(P, 10, MAX, A), state(deletedPart, 10, 19, 0), state(formerlyWithout, 10, 19, 0),
			state(formerlyWithout, 20, MAX, A));
		if (branches) {
			assertParts(BRANCH, state(otherBranch, 10, MAX, B));
		}
		assertEquals(List.of(row(P, 1, MAX)), rows(AbstractFlexDataManager.FLEX_DATA));
		assertTrue(log.getInfos().toString(), log.getInfos().toString().contains("Deleted " + (branches ? 5 : 4) + " parts"));
	}

	/** Without the table or the type, there is nothing to delete. */
	public void testDeletePartsWithoutTableOrType() throws Exception {
		migrate(processors(migration(deleteXML("NoSuchTable", MODULE + ":Part"))), null);
		migrate(processors(migration(deleteXML(PART_TABLE, MODULE + ":NoSuchType"))), null);
	}

	private static String deleteXML(String table, String type) {
		return "<delete-parts-without-container table='" + table + "' type='" + type + "' container='" + CONTAINER
			+ "'/>";
	}

	/**
	 * Inlines the links.
	 *
	 * @param remainingLinks
	 *        The expected {@link #rows(String) rows} of the link table afterwards.
	 */
	private void inline(String... remainingLinks) throws Exception {
		migrate(processors(migration(inlineXML(""))), null);
		assertEquals(List.of(remainingLinks), rows(linkTable()));
	}

	private String inlineXML(String options) {
		return "<inline-composition-links reference='" + COMPOSITION + "' container='" + CONTAINER + "'"
			+ " source-table='" + linkTable() + "'"
			+ (_toContainer ? " part-reference='" + PART_REFERENCE + "'" : "") + options + "/>";
	}

	private String linkTable() {
		return _toContainer ? TO_CONTAINER : TO_PART;
	}

	private void whole(long branch, long id, long revMin, long revMax) throws SQLException {
		object(branch, WHOLE_TABLE, "Whole", id, revMin, revMax);
	}

	private void part(long branch, long id, long revMin, long revMax) throws SQLException {
		object(branch, PART_TABLE, "Part", id, revMin, revMax);
	}

	private void object(long branch, String table, String type, long id, long revMin, long revMax)
			throws SQLException {
		Map<String, Object> values = lifeTime(branch, id, revMin, revMax);
		putReference(values, reference(table, PersistentObject.TYPE_REF),
			ApplicationObjectUtil.META_ELEMENT_OBJECT_TYPE, id(type(type)), 0);
		if (PART_TABLE.equals(table)) {
			putReference(values, reference(table, CONTAINER), WHOLE_TABLE, 0, 0);
			putReference(values, reference(table, CONTAINER_REFERENCE),
				ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE, 0, 0);
		}
		insertRow(table, values);
	}

	/** Connects the container with the part, in the direction of the test. */
	private void link(long branch, long revMin, long revMax, long whole, long part) throws SQLException {
		String table = linkTable();
		Map<String, Object> values = lifeTime(branch, _nextLink++, revMin, revMax);
		putReference(values, reference(table, DBKnowledgeAssociation.REFERENCE_SOURCE_NAME),
			_toContainer ? PART_TABLE : WHOLE_TABLE, _toContainer ? part : whole, 0);
		putReference(values, reference(table, DBKnowledgeAssociation.REFERENCE_DEST_NAME),
			_toContainer ? WHOLE_TABLE : PART_TABLE, _toContainer ? whole : part, 0);
		putReference(values, reference(table, ApplicationObjectUtil.META_ATTRIBUTE_ATTR),
			ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE,
			id(_toContainer ? attribute("Part", "owner") : attribute("Whole", "parts")), 0);
		values.put(order(LinkStorage.SORT_ORDER), _toContainer ? 0 : 7);
		insertRow(table, values);
	}

	private static Map<String, Object> lifeTime(long branch, long id, long revMin, long revMax) {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put(BasicTypes.IDENTIFIER_DB_NAME, id);
		values.put(BasicTypes.REV_MIN_DB_NAME, revMin);
		values.put(BasicTypes.REV_MAX_DB_NAME, revMax);
		values.put(BasicTypes.REV_CREATE_DB_NAME, revMin);
		values.put(BasicTypes.BRANCH_DB_NAME, branch);
		return values;
	}

	private void assertParts(String... expected) throws SQLException {
		assertParts(TRUNK, expected);
	}

	private void assertParts(long branch, String... expected) throws SQLException {
		String container = column(CONTAINER, ReferencePart.name);
		String containerType = column(CONTAINER, ReferencePart.type);
		String id = ref(BasicTypes.IDENTIFIER_DB_NAME);
		String revMin = ref(BasicTypes.REV_MIN_DB_NAME);
		String onBranch =
			types().multipleBranches() ? " AND " + ref(BasicTypes.BRANCH_DB_NAME) + " = " + branch : "";
		assertEquals(List.of(expected),
			query("SELECT " + id + ", " + revMin + ", " + ref(BasicTypes.REV_MAX_DB_NAME) + ", " + ref(container)
				+ ", " + ref(containerType) + " FROM " + tableRef() + " WHERE " + id + " >= " + FIRST_ID
				+ onBranch + " ORDER BY " + id + ", " + revMin,
				row -> {
					if (row.getLong(4) != 0) {
						assertEquals(WHOLE_TABLE, row.getString(5));
					}
					return state(row.getLong(1), row.getLong(2), row.getLong(3), row.getLong(4));
				}));
	}

	/** Description of a row of a part. */
	private static String state(long id, long revMin, long revMax, long container) {
		return row(id, revMin, revMax) + " in " + (container == 0 ? "none" : Long.toString(container - FIRST_ID));
	}

	private static List<String> query(String sql, RowReader reader) throws SQLException {
		List<String> result = new ArrayList<>();
		PooledConnection connection = pool().borrowReadConnection();
		try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
			while (rows.next()) {
				result.add(reader.read(rows));
			}
		} finally {
			pool().releaseReadConnection(connection);
		}
		return result;
	}

	private static String ref(String column) throws SQLException {
		DBHelper sqlDialect = pool().getSQLDialect();
		return sqlDialect.columnRef(column);
	}

	private static String tableRef() throws SQLException {
		MOClass table = table(PART_TABLE);
		return pool().getSQLDialect().tableRef(table.getDBMapping().getDBName());
	}

	private static String order(String attribute) {
		return SQLH.mangleDBName(attribute);
	}

	private static String column(String reference, ReferencePart part) {
		return reference(PART_TABLE, reference).getColumn(part).getDBName();
	}

	private static MOReference reference(String table, String reference) {
		return (MOReference) table(table).getAttribute(reference);
	}

	private static TLClass type(String name) {
		return (TLClass) ModelService.getInstance().getModel().getModule(MODULE).getType(name);
	}

	private static TLStructuredTypePart attribute(String type, String name) {
		return type(type).getPart(name);
	}

	private static long id(TLModelPart part) {
		return ((LongID) part.tId().getObjectName()).longValue();
	}

	private interface Check {
		void run() throws Exception;
	}

	private interface RowReader {
		String read(ResultSet row) throws SQLException;
	}

	public static Test suite() {
		return KBSetup.withAndWithoutBranches(TestInlineCompositionLinks::kbTest);
	}

	private static Test kbTest() {
		Test kbSetup = KBSetup.getSingleKBTest(THIS_CLASS);
		String configFileName = THIS_CLASS.getSimpleName() + FileUtilities.XML_FILE_ENDING;
		String createFilePath = CustomPropertiesDecorator.createFileName(THIS_CLASS, configFileName);
		Test customConfigSetup = TestUtils.doNotMerge(new CustomPropertiesSetup(kbSetup, createFilePath, true));
		return TLTestSetup.createTLTestSetup(customConfigSetup);
	}
}
