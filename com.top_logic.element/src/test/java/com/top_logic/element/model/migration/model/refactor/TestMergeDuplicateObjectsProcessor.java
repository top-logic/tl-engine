/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model.refactor;

import static com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil.*;

import java.sql.Clob;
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
import test.com.top_logic.element.model.migration.AbstractLinkTableMigrationTest;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.LongID;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.attr.BlobReferenceAttribute;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.schema.config.IndexConfig;
import com.top_logic.dob.schema.config.IndexPartConfig;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.element.model.i18n.I18NAttributeStorage;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.processors.AlignIndexesProcessor;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of {@link MergeDuplicateObjectsProcessor} on the tables of a knowledge base.
 *
 * <p>
 * The objects, their values and the links between them are written with SQL, since the knowledge
 * base does not let an application create the rows of the objects in chosen revisions.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestMergeDuplicateObjectsProcessor extends AbstractLinkTableMigrationTest {

	private static final Class<TestMergeDuplicateObjectsProcessor> THIS_CLASS =
		TestMergeDuplicateObjectsProcessor.class;

	private static final String MODULE = "TestMergeDuplicateObjects";

	private static final String ITEM = MODULE + ":Item";

	private static final String SPECIAL_ITEM = MODULE + ":SpecialItem";

	private static final String OWNER_TYPE = MODULE + ":Owner";

	private static final String OBJECTS = TLAnnotations.GENERIC_TABLE_NAME;

	/** A table with the column {@link #NAME}. */
	private static final String NAMED_OBJECTS = "Product";

	/** A table referenced by the foreign key {@link #FOREIGN_KEY} of {@link #REFERRERS}. */
	private static final String REFERENCED_OBJECTS = "Ticket28519_A";

	private static final String REFERRERS = "Ticket28519_B";

	/** A table with the number column {@link #NUMBER}. */
	private static final String NUMBERED_OBJECTS = "PreloadTest";

	private static final String NUMBER = "listOrder";

	private static final String FOREIGN_KEY = "referrer";

	private static final String LINKS = WRAPPER_ATTRIBUTE_ASSOCIATION;

	private static final String BAG_LINKS = WRAPPER_ATTRIBUTE_BAG_ASSOCIATION;

	private static final String HISTORIC_LINKS = HISTORIC_WRAPPER_ATTRIBUTE_ASSOCIATION;

	private static final String MIXED_LINKS = MIXED_WRAPPER_ATTRIBUTE_ASSOCIATION;

	private static final String TEXTS = I18NAttributeStorage.I18N_STORAGE_KO_TYPE;

	private static final String FLEX = AbstractFlexDataManager.FLEX_DATA;

	private static final String FLEX_BINARY = AbstractFlexDataManager.FLEX_BINARY_DATA;

	/**
	 * A table with the binary column {@link #CONTENT}, declared in
	 * <code>TestMergeDuplicateObjectsProcessorMeta.xml</code>.
	 */
	private static final String DOCUMENTS = "TestMergeDocument";

	private static final String CONTENT = "content";

	private static final String NAME = "name";

	private static final String VERSION = "version";

	private static final String NOTE = "note";

	private static final String COMMENT = "comment";

	private static final String UNIQUE_NAME_INDEX = "uniqueName";

	private static final String ID = BasicTypes.IDENTIFIER_DB_NAME;

	private static final String BRANCH = BasicTypes.BRANCH_DB_NAME;

	private static final long TRUNK = 1;

	private static final long OTHER_BRANCH = 2;

	private static final String REV_MIN = BasicTypes.REV_MIN_DB_NAME;

	private static final String REV_MAX = BasicTypes.REV_MAX_DB_NAME;

	private static final String FLEX_ATTRIBUTE = AbstractFlexDataManager.ATTRIBUTE_DBNAME;

	private static final String FLEX_VALUE = AbstractFlexDataManager.VARCHAR_DATA_DBNAME;

	/**
	 * (a), (d): Of three objects with the same key, the one created first remains, among the
	 * objects created in the same revision the one with the lowest identifier. The rows of the
	 * others are deleted in all revisions, together with their values and their links.
	 */
	public void testOldestRemains() throws Exception {
		long item = type(ITEM);
		long parts = attribute(ITEM + "#parts");

		// The lowest identifier, but the youngest object.
		object(OBJECTS, id(1), item, 9, 9, 12, Map.of());
		object(OBJECTS, id(1), item, 9, 13, MAX, Map.of());
		object(OBJECTS, id(2), item, 5, MAX);
		// Created together with object 2.
		object(OBJECTS, id(3), item, 5, MAX);
		// Another key.
		object(OBJECTS, id(4), item, 1, MAX);
		flex(id(1), NAME, "a", 9, 12);
		flex(id(1), NAME, "a", 13, MAX);
		flex(id(2), NAME, "a", 5, MAX);
		flex(id(3), NAME, "a", 5, MAX);
		flex(id(4), NAME, "b", 1, MAX);
		// A value the remaining object has itself.
		flex(id(1), NOTE, "note of 1", 9, MAX);
		flex(id(2), NOTE, "note of 2", 5, MAX);
		// Links the remaining object has itself in the same reference.
		link(LINKS, id(20), 5, MAX, id(2), parts, id(4));
		link(LINKS, id(21), 9, 12, id(1), parts, id(4));
		link(LINKS, id(22), 5, MAX, id(3), parts, id(4));

		BufferingProtocol log = migrate(merge(OBJECTS, ITEM, NAME, false), null);

		assertEquals(List.of("#2 5 MAX", "#4 1 MAX"), read(OBJECTS, ID, REV_MIN, REV_MAX));
		assertEquals(List.of("#2 name a", "#2 note note of 2", "#4 name b"), read(FLEX, ID, FLEX_ATTRIBUTE, FLEX_VALUE));
		assertEquals(List.of("#20 #2 #4"), read(LINKS, ID, source(LINKS), dest(LINKS)));

		assertInfo(log, "Merging object " + id(1) + " of type '" + ITEM + "' with name 'a' into object " + id(2) + ".");
		assertInfo(log, "Merging object " + id(3) + " of type '" + ITEM + "' with name 'a' into object " + id(2) + ".");
		assertInfo(log, "Merged 2 duplicate objects of type '" + ITEM + "' in table '" + OBJECTS + "'.");
	}

	/**
	 * (b): Links to a duplicate point to the remaining object in all revisions. An owner that
	 * referenced the remaining object and a duplicate in a reference without duplicates references
	 * the remaining object once, in a reference with duplicates twice.
	 */
	public void testRedirectLinks() throws Exception {
		long item = type(ITEM);
		long owner = type(OWNER_TYPE);
		long items = attribute(OWNER_TYPE + "#items");
		long bag = attribute(OWNER_TYPE + "#bag");

		object(OBJECTS, id(1), item, 1, MAX);
		object(OBJECTS, id(2), item, 2, MAX);
		flex(id(1), NAME, "a", 1, MAX);
		flex(id(2), NAME, "a", 2, MAX);
		object(OBJECTS, id(10), owner, 1, MAX);
		object(OBJECTS, id(11), owner, 1, MAX);

		// An owner of the duplicate only, with a link that ended.
		link(LINKS, id(20), 3, 6, id(10), items, id(2));
		link(LINKS, id(21), 8, MAX, id(10), items, id(2));
		// An owner of both.
		link(LINKS, id(22), 3, MAX, id(11), items, id(1));
		link(LINKS, id(23), 4, MAX, id(11), items, id(2));
		link(BAG_LINKS, id(24), 3, MAX, id(11), bag, id(1));
		link(BAG_LINKS, id(25), 4, MAX, id(11), bag, id(2));

		migrate(merge(OBJECTS, ITEM, NAME, false), null);

		assertEquals(List.of("#1 1 MAX", "#10 1 MAX", "#11 1 MAX"), read(OBJECTS, ID, REV_MIN, REV_MAX));
		assertEquals(List.of(
			"#20 3 6 #10 #1",
			"#21 8 MAX #10 #1",
			"#22 3 MAX #11 #1"), read(LINKS, ID, REV_MIN, REV_MAX, source(LINKS), dest(LINKS)));
		assertEquals(List.of(
			"#24 3 MAX #11 #1",
			"#25 4 MAX #11 #1"), read(BAG_LINKS, ID, REV_MIN, REV_MAX, source(BAG_LINKS), dest(BAG_LINKS)));
	}

	/**
	 * (b): A foreign key column pointing to a duplicate points to the remaining object.
	 */
	public void testRedirectForeignKey() throws Exception {
		long item = type(ITEM);

		object(REFERENCED_OBJECTS, id(1), item, 1, MAX);
		object(REFERENCED_OBJECTS, id(2), item, 2, MAX);
		flex(REFERENCED_OBJECTS, id(1), NAME, "a", 1, MAX);
		flex(REFERENCED_OBJECTS, id(2), NAME, "a", 2, MAX);

		Map<String, Object> toDuplicate = new LinkedHashMap<>();
		putReference(toDuplicate, reference(REFERRERS, FOREIGN_KEY), REFERENCED_OBJECTS, id(2), 0);
		object(REFERRERS, id(10), item, 3, 3, MAX, toDuplicate);
		Map<String, Object> toRemaining = new LinkedHashMap<>();
		putReference(toRemaining, reference(REFERRERS, FOREIGN_KEY), REFERENCED_OBJECTS, id(1), 0);
		object(REFERRERS, id(11), item, 3, 3, MAX, toRemaining);

		migrate(merge(REFERENCED_OBJECTS, ITEM, NAME, false), null);

		assertEquals(List.of("#1"), read(REFERENCED_OBJECTS, ID));
		assertEquals(List.of("#10 #1", "#11 #1"), read(REFERRERS, ID, column(REFERRERS, FOREIGN_KEY)));
	}

	/**
	 * (b): Links of a reference to a specific revision of its value are redirected in each of their
	 * rows. Links to different revisions of the value are different values; an owner of the same
	 * revision of the remaining object and of a duplicate references it once.
	 */
	public void testRedirectHistoricLinks() throws Exception {
		long item = type(ITEM);
		long historic = attribute(OWNER_TYPE + "#historic");
		long mixed = attribute(OWNER_TYPE + "#mixed");

		object(OBJECTS, id(1), item, 1, MAX);
		object(OBJECTS, id(2), item, 2, MAX);
		flex(id(1), NAME, "a", 1, MAX);
		flex(id(2), NAME, "a", 2, MAX);

		// An owner of the duplicate only, whose link has two rows.
		link(HISTORIC_LINKS, id(20), 3, 6, id(10), historic, id(2), 5);
		link(HISTORIC_LINKS, id(20), 7, MAX, id(10), historic, id(2), 5);
		// An owner of the same revision of both: The link to the duplicate is the older one.
		link(HISTORIC_LINKS, id(21), 5, MAX, id(11), historic, id(1), 5);
		link(HISTORIC_LINKS, id(22), 3, 6, id(11), historic, id(2), 5);
		link(HISTORIC_LINKS, id(22), 7, MAX, id(11), historic, id(2), 5);
		// An owner of different revisions of both.
		link(HISTORIC_LINKS, id(23), 4, MAX, id(12), historic, id(1), 5);
		link(HISTORIC_LINKS, id(24), 4, MAX, id(12), historic, id(2), 7);

		// The current state and a specific revision of the duplicate.
		link(MIXED_LINKS, id(30), 3, MAX, id(10), mixed, id(2), MAX);
		link(MIXED_LINKS, id(31), 3, MAX, id(10), mixed, id(2), 5);
		// An owner of the current state of both and of a specific revision of the duplicate.
		link(MIXED_LINKS, id(32), 3, MAX, id(11), mixed, id(1), MAX);
		link(MIXED_LINKS, id(33), 4, MAX, id(11), mixed, id(2), MAX);
		link(MIXED_LINKS, id(34), 4, MAX, id(11), mixed, id(2), 5);

		migrate(merge(OBJECTS, ITEM, NAME, false), null);

		assertEquals(List.of("#1"), read(OBJECTS, ID));
		assertEquals(List.of(
			"#20 3 6 #10 #1 5",
			"#20 7 MAX #10 #1 5",
			"#21 7 MAX #11 #1 5",
			"#22 3 6 #11 #1 5",
			"#23 4 MAX #12 #1 5",
			"#24 4 MAX #12 #1 7"), read(HISTORIC_LINKS, ID, REV_MIN, REV_MAX, source(HISTORIC_LINKS),
				dest(HISTORIC_LINKS), destRevision(HISTORIC_LINKS)));
		assertEquals(List.of(
			"#30 3 MAX #10 #1 MAX",
			"#31 3 MAX #10 #1 5",
			"#32 3 MAX #11 #1 MAX",
			"#34 4 MAX #11 #1 5"), read(MIXED_LINKS, ID, REV_MIN, REV_MAX, source(MIXED_LINKS), dest(MIXED_LINKS),
				destRevision(MIXED_LINKS)));
	}

	/**
	 * Keys in the generic attribute table that are no strings: Objects with the same number,
	 * boolean, date or empty string are merged. Values of different types are different keys, even
	 * if they are stored as the same number.
	 */
	public void testTypedKeys() throws Exception {
		long item = type(ITEM);
		long date = 1_700_000_000_000L;

		for (int n = 1; n <= 15; n++) {
			object(OBJECTS, id(n), item, n, MAX);
		}
		key(id(1), AbstractFlexDataManager.LONG_TYPE, 1L, null, null);
		key(id(2), AbstractFlexDataManager.LONG_TYPE, 1L, null, null);
		key(id(3), AbstractFlexDataManager.STRING_TYPE, null, null, "1");
		key(id(4), AbstractFlexDataManager.DOUBLE_TYPE, null, 1.0d, null);
		key(id(5), AbstractFlexDataManager.DOUBLE_TYPE, null, 1.0d, null);
		key(id(6), AbstractFlexDataManager.INTEGER_TYPE, 1L, null, null);
		key(id(7), AbstractFlexDataManager.BOOLEAN_TRUE, null, null, null);
		key(id(8), AbstractFlexDataManager.BOOLEAN_TRUE, null, null, null);
		key(id(9), AbstractFlexDataManager.BOOLEAN_FALSE, null, null, null);
		key(id(10), AbstractFlexDataManager.DATE_TYPE, date, null, null);
		key(id(11), AbstractFlexDataManager.DATE_TYPE, date, null, null);
		key(id(12), AbstractFlexDataManager.DATE_TYPE, date + 1, null, null);
		key(id(13), AbstractFlexDataManager.LONG_TYPE, date, null, null);
		key(id(14), AbstractFlexDataManager.EMPTY_STRING_TYPE, null, null, null);
		key(id(15), AbstractFlexDataManager.EMPTY_STRING_TYPE, null, null, null);

		BufferingProtocol log = migrate(merge(OBJECTS, ITEM, NAME, false), null);

		assertEquals(List.of("#1", "#10", "#12", "#13", "#14", "#3", "#4", "#6", "#7", "#9"), read(OBJECTS, ID));
		assertInfo(log, "Merging object " + id(2) + " of type '" + ITEM + "' with name '1' into object " + id(1) + ".");
		assertInfo(log, "Merging object " + id(8) + " of type '" + ITEM + "' with name 'true' into object " + id(7)
			+ ".");
		assertInfo(log, "Merging object " + id(15) + " of type '" + ITEM + "' with name '' into object " + id(14)
			+ ".");
		assertInfo(log, "Merged 5 duplicate objects");
	}

	/**
	 * A key attribute stored as large text is reported once as error and no object of the type is
	 * touched.
	 */
	public void testLargeTextKey() throws Exception {
		long item = type(ITEM);

		for (int n = 1; n <= 3; n++) {
			object(OBJECTS, id(n), item, n, MAX);
			Map<String, Object> values = new LinkedHashMap<>();
			values.put(AbstractFlexDataManager.BRANCH_DBNAME, TRUNK);
			values.put(AbstractFlexDataManager.TYPE_DBNAME, OBJECTS);
			values.put(AbstractFlexDataManager.IDENTIFIER_DBNAME, id(n));
			values.put(BasicTypes.REV_MIN_DB_NAME, (long) n);
			values.put(BasicTypes.REV_MAX_DB_NAME, MAX);
			values.put(AbstractFlexDataManager.ATTRIBUTE_DBNAME, NAME);
			values.put(AbstractFlexDataManager.DATA_TYPE_DBNAME, AbstractFlexDataManager.CLOB_TYPE);
			values.put(AbstractFlexDataManager.CLOB_DATA_DBNAME, "a");
			insertRow(FLEX, values);
		}
		// Objects with a comparable second key attribute.
		flex(id(1), VERSION, "1", 1, MAX);
		flex(id(2), VERSION, "1", 2, MAX);
		List<String> before = snapshot();

		BufferingProtocol log = run(merge(OBJECTS, ITEM, VERSION + ", " + NAME, false), null);

		assertEquals(before, snapshot());
		assertEquals(log.getErrors().toString(), 1, log.getErrors().size());
		assertContains("Key attribute '" + NAME + "' of type '" + ITEM + "' in table '" + OBJECTS
			+ "' is stored as large text or binary value, which is no key. No objects of the type merged.",
			log.getErrors().get(0));
		assertFalse(log.getInfos().toString(), log.getInfos().stream().anyMatch(info -> info.contains("Merg")));
	}

	/**
	 * A key attribute stored as binary value is reported as error, in the generic attribute table as
	 * well as in the columns of the table.
	 */
	public void testBinaryKey() throws Exception {
		long item = type(ITEM);

		for (int n = 1; n <= 2; n++) {
			object(OBJECTS, id(n), item, n, MAX);
			insertFlexBinary(OBJECTS, TRUNK, id(n), CONTENT, "same", n, MAX);
		}
		List<String> before = snapshot();

		assertBinaryKey(OBJECTS, run(merge(OBJECTS, ITEM, CONTENT, false), null));
		assertBinaryKey(DOCUMENTS, run(merge(DOCUMENTS, ITEM, CONTENT, false), null));

		assertEquals(before, snapshot());
	}

	private static void assertBinaryKey(String table, BufferingProtocol log) {
		assertEquals(log.getErrors().toString(), 1, log.getErrors().size());
		assertContains("Key attribute '" + CONTENT + "' of type '" + ITEM + "' in table '" + table
			+ "' is stored as large text or binary value, which is no key. No objects of the type merged.",
			log.getErrors().get(0));
	}

	/**
	 * (c): Binary values are taken over by the same rule as all other values. The values that are
	 * not taken over are deleted.
	 */
	public void testTakeOverBinaryValues() throws Exception {
		long item = type(ITEM);

		object(OBJECTS, id(1), item, 1, MAX);
		object(OBJECTS, id(2), item, 2, MAX);
		object(OBJECTS, id(3), item, 1, MAX);
		flex(id(1), NAME, "a", 1, MAX);
		flex(id(2), NAME, "a", 2, MAX);
		flex(id(3), NAME, "b", 1, MAX);

		// A value only the duplicate has, with a former value.
		insertFlexBinary(OBJECTS, TRUNK, id(2), "onlyDuplicate", "former", 2, 3);
		insertFlexBinary(OBJECTS, TRUNK, id(2), "onlyDuplicate", "current", 4, MAX);
		// A value both have.
		insertFlexBinary(OBJECTS, TRUNK, id(1), "both", "of1", 3, MAX);
		insertFlexBinary(OBJECTS, TRUNK, id(2), "both", "of2", 4, MAX);
		// A value the remaining object had until revision 6.
		insertFlexBinary(OBJECTS, TRUNK, id(1), "ended", "of1", 1, 6);
		insertFlexBinary(OBJECTS, TRUNK, id(2), "ended", "of2", 4, MAX);
		// A value of another object.
		insertFlexBinary(OBJECTS, TRUNK, id(3), "both", "of3", 1, MAX);

		migrate(merge(OBJECTS, ITEM, NAME, false), null);

		BlobReferenceAttribute content =
			(BlobReferenceAttribute) table(FLEX_BINARY).getAttribute(AbstractFlexDataManager.CONTENT);
		assertEquals(List.of(
			"#1 both of1 3 MAX",
			"#1 ended of1 1 6",
			"#1 ended of2 7 MAX",
			"#1 onlyDuplicate current 4 MAX",
			"#3 both of3 1 MAX"),
			read(FLEX_BINARY, ID, FLEX_ATTRIBUTE, content.getKeyColumn().getDBName(), REV_MIN, REV_MAX));
	}

	/**
	 * A key in a table column that is no string: Objects with the same number are merged, an
	 * object without number is not.
	 */
	public void testNumberColumnKey() throws Exception {
		long item = type(ITEM);
		String number = column(NUMBERED_OBJECTS, NUMBER);

		Integer[] numbers = { 7, 7, 8, null, null };
		for (int n = 1; n <= numbers.length; n++) {
			Map<String, Object> columns = new LinkedHashMap<>();
			// The mandatory references of the table point to no object.
			for (MOAttribute attribute : table(NUMBERED_OBJECTS).getAttributes()) {
				if (attribute instanceof MOReference reference && !PersistentObject.TYPE_REF.equals(reference.getName())) {
					putReference(columns, reference, NUMBERED_OBJECTS, 0, 0);
				}
			}
			columns.put(number, numbers[n - 1]);
			object(NUMBERED_OBJECTS, id(n), item, n, n, MAX, columns);
		}

		BufferingProtocol log = migrate(merge(NUMBERED_OBJECTS, ITEM, NUMBER, false), null);

		assertEquals(List.of("#1 7", "#3 8", "#4 null", "#5 null"), read(NUMBERED_OBJECTS, ID, number));
		assertInfo(log, "Merging object " + id(2) + " of type '" + ITEM + "' with " + NUMBER + " '7' into object "
			+ id(1) + ".");
	}

	/**
	 * Objects of different branches are not merged, objects of one branch are. The values of an
	 * object with the identifier of a duplicate in another branch stay.
	 */
	public void testBranches() throws Exception {
		long item = type(ITEM);

		// The same object in two branches.
		object(OBJECTS, TRUNK, id(1), item, 1, 1, MAX, Map.of());
		object(OBJECTS, OTHER_BRANCH, id(1), item, 1, 4, MAX, Map.of());
		flex(OBJECTS, TRUNK, id(1), NAME, "a", 1, MAX);
		flex(OBJECTS, OTHER_BRANCH, id(1), NAME, "a", 4, MAX);
		// An object with the same key that only lives in the other branch.
		object(OBJECTS, OTHER_BRANCH, id(2), item, 5, 5, MAX, Map.of());
		flex(OBJECTS, OTHER_BRANCH, id(2), NAME, "a", 5, MAX);
		flex(OBJECTS, OTHER_BRANCH, id(2), NOTE, "note of 2", 5, MAX);
		// An object with another key in the other branch, that has the key in the trunk.
		object(OBJECTS, TRUNK, id(3), item, 2, 2, MAX, Map.of());
		object(OBJECTS, OTHER_BRANCH, id(3), item, 2, 4, MAX, Map.of());
		flex(OBJECTS, TRUNK, id(3), NAME, "b", 2, MAX);
		flex(OBJECTS, OTHER_BRANCH, id(3), NAME, "c", 4, MAX);
		object(OBJECTS, TRUNK, id(4), item, 3, 3, MAX, Map.of());
		flex(OBJECTS, TRUNK, id(4), NAME, "c", 3, MAX);

		BufferingProtocol log = migrate(merge(OBJECTS, ITEM, NAME, false), (context, protocol, connection) -> {
			assertTrue("Test needs a database with branches.", context.hasBranchSupport());
		});

		assertEquals(List.of("1 #1", "1 #3", "1 #4", "2 #1", "2 #3"), read(OBJECTS, BRANCH, ID));
		assertEquals(List.of(
			"1 #1 name a",
			"1 #3 name b",
			"1 #4 name c",
			"2 #1 name a",
			"2 #1 note note of 2",
			"2 #3 name c"), read(FLEX, AbstractFlexDataManager.BRANCH_DBNAME, ID, FLEX_ATTRIBUTE, FLEX_VALUE));
		assertInfo(log, "Merged 1 duplicate objects");
	}

	/**
	 * (c): The remaining object takes over the values of a duplicate it has no value for (a
	 * primitive value, a multilingual text, the links of a reference) and keeps its own values.
	 */
	public void testTakeOverValues() throws Exception {
		long item = type(ITEM);
		long title = attribute(ITEM + "#title");
		long description = attribute(ITEM + "#description");
		long parts = attribute(ITEM + "#parts");
		long related = attribute(ITEM + "#related");

		object(OBJECTS, id(1), item, 1, MAX);
		object(OBJECTS, id(2), item, 2, MAX);
		object(OBJECTS, id(3), item, 1, MAX);
		flex(id(1), NAME, "a", 1, MAX);
		flex(id(2), NAME, "a", 2, MAX);
		flex(id(3), NAME, "b", 1, MAX);

		// A value only the duplicate has.
		flex(id(2), NOTE, "note of 2", 4, MAX);
		// A value both have.
		flex(id(1), COMMENT, "comment of 1", 3, MAX);
		flex(id(2), COMMENT, "comment of 2", 4, MAX);
		// A value the remaining object had until revision 6.
		flex(id(1), VERSION, "version of 1", 1, 6);
		flex(id(2), VERSION, "version of 2", 4, MAX);

		// A text only the duplicate has.
		text(id(30), 4, id(2), title, "en", "title of 2");
		text(id(31), 4, id(2), title, "de", "Titel von 2");
		// A text both have.
		text(id(32), 3, id(1), description, "en", "description of 1");
		text(id(33), 4, id(2), description, "en", "description of 2");
		text(id(34), 4, id(2), description, "de", "Beschreibung von 2");

		// Links only the duplicate has.
		link(LINKS, id(40), 4, MAX, id(2), parts, id(3));
		// Links both have.
		link(LINKS, id(41), 3, MAX, id(1), related, id(3));
		link(LINKS, id(42), 4, MAX, id(2), related, id(3));

		migrate(merge(OBJECTS, ITEM, NAME, false), null);

		assertEquals(List.of("#1", "#3"), read(OBJECTS, ID));
		assertEquals(List.of(
			"#1 comment comment of 1 3 MAX",
			"#1 name a 1 MAX",
			"#1 note note of 2 4 MAX",
			"#1 version version of 1 1 6",
			"#1 version version of 2 7 MAX",
			"#3 name b 1 MAX"), read(FLEX, ID, FLEX_ATTRIBUTE, FLEX_VALUE, REV_MIN, REV_MAX));
		assertEquals(List.of(
			"#30 #1 title of 2",
			"#31 #1 Titel von 2",
			"#32 #1 description of 1"), read(TEXTS, ID, column(TEXTS, I18NAttributeStorage.OBJECT_ATTRIBUTE_NAME),
				column(TEXTS, I18NAttributeStorage.VALUE_ATTRIBUTE_NAME)));
		assertEquals(List.of(
			"#40 #1 #3",
			"#41 #1 #3"), read(LINKS, ID, source(LINKS), dest(LINKS)));
	}

	/**
	 * (e): With a key of two attributes, objects are merged that have the same value in both of
	 * them. An object lacking one of the values is not merged.
	 */
	public void testCompositeKey() throws Exception {
		long item = type(ITEM);

		for (int n = 1; n <= 5; n++) {
			object(OBJECTS, id(n), item, n, MAX);
			flex(id(n), NAME, "a", n, MAX);
		}
		flex(id(1), VERSION, "1", 1, MAX);
		// Same first, other second component.
		flex(id(2), VERSION, "2", 2, MAX);
		flex(id(3), VERSION, "1", 3, MAX);
		// Objects 4 and 5 have no second component.

		BufferingProtocol log = migrate(merge(OBJECTS, ITEM, NAME + ", " + VERSION, false), null);

		assertEquals(List.of("#1", "#2", "#4", "#5"), read(OBJECTS, ID));
		assertInfo(log, "Merging object " + id(3) + " of type '" + ITEM + "' with name 'a', version '1' into object "
			+ id(1) + ".");
		assertInfo(log, "Merged 1 duplicate objects");
	}

	/**
	 * (f): Without {@link MergeDuplicateObjectsProcessor.Config#getIncludeSubtypes()}, each type
	 * has its own keys and objects of a subtype of the given type are not touched. With the
	 * option, the objects of a type and its subtypes are merged.
	 */
	public void testIncludeSubtypes() throws Exception {
		long item = type(ITEM);
		long specialItem = type(SPECIAL_ITEM);

		object(OBJECTS, id(1), item, 1, MAX);
		object(OBJECTS, id(2), specialItem, 2, MAX);
		flex(id(1), NAME, "a", 1, MAX);
		flex(id(2), NAME, "a", 2, MAX);

		migrate(merge(OBJECTS, ITEM, NAME, false), null);
		assertEquals(List.of("#1", "#2"), read(OBJECTS, ID));

		migrate(merge(OBJECTS, ITEM + ", " + SPECIAL_ITEM, NAME, false), null);
		assertEquals(List.of("#1", "#2"), read(OBJECTS, ID));

		BufferingProtocol log = migrate(merge(OBJECTS, ITEM, NAME, true), null);
		assertEquals(List.of("#1"), read(OBJECTS, ID));
		assertInfo(log, "Merging object " + id(2) + " of type '" + ITEM + "' with name 'a' into object " + id(1) + ".");
	}

	/**
	 * (g): Objects without key are not merged.
	 */
	public void testNoKey() throws Exception {
		long item = type(ITEM);

		object(OBJECTS, id(1), item, 1, MAX);
		object(OBJECTS, id(2), item, 2, MAX);
		// A value that ended is no key.
		flex(id(1), NAME, "a", 1, 5);
		flex(id(2), NAME, "a", 2, 5);
		List<String> before = snapshot();

		BufferingProtocol log = migrate(merge(OBJECTS, ITEM, NAME, false), null);

		assertEquals(before, snapshot());
		assertInfo(log, "Merged 0 duplicate objects of type '" + ITEM + "' in table '" + OBJECTS + "'.");
	}

	/**
	 * (g): A database without duplicates is not changed.
	 */
	public void testNoDuplicates() throws Exception {
		long item = type(ITEM);
		long owner = type(OWNER_TYPE);
		long items = attribute(OWNER_TYPE + "#items");
		long title = attribute(ITEM + "#title");

		object(OBJECTS, id(1), item, 1, MAX);
		object(OBJECTS, id(2), item, 2, MAX);
		// An object that was deleted is no duplicate.
		object(OBJECTS, id(3), item, 3, 6);
		flex(id(1), NAME, "a", 1, MAX);
		flex(id(2), NAME, "b", 2, MAX);
		flex(id(3), NAME, "a", 3, 6);
		flex(id(2), NOTE, "note of 2", 2, MAX);
		text(id(30), 2, id(2), title, "en", "title of 2");
		object(OBJECTS, id(10), owner, 1, MAX);
		link(LINKS, id(20), 1, MAX, id(10), items, id(1));
		link(LINKS, id(21), 2, MAX, id(10), items, id(2));
		link(LINKS, id(22), 3, 6, id(10), items, id(3));
		List<String> before = snapshot();

		BufferingProtocol log = migrate(merge(OBJECTS, ITEM, NAME, false), null);

		assertEquals(before, snapshot());
		assertInfo(log, "Merged 0 duplicate objects of type '" + ITEM + "' in table '" + OBJECTS + "'.");
	}

	/**
	 * (g): A type that does not exist is reported and no object is touched.
	 */
	public void testUnknownType() throws Exception {
		long item = type(ITEM);

		object(OBJECTS, id(1), item, 1, MAX);
		object(OBJECTS, id(2), item, 2, MAX);
		flex(id(1), NAME, "a", 1, MAX);
		flex(id(2), NAME, "a", 2, MAX);
		List<String> before = snapshot();

		BufferingProtocol unknownType = migrate(merge(OBJECTS, MODULE + ":NoSuchType", NAME, false), null);
		assertInfo(unknownType, "Merging duplicate objects in table '" + OBJECTS + "' skipped: No type '" + MODULE
			+ ":NoSuchType' found.");

		BufferingProtocol unknownModule = migrate(merge(OBJECTS, "no.such.module:Item", NAME, false), null);
		assertInfo(unknownModule, "Merging duplicate objects in table '" + OBJECTS
			+ "' skipped: No module with name 'no.such.module' found.");

		assertEquals(before, snapshot());
	}

	/**
	 * (g): A table that does not exist is reported as error.
	 */
	public void testUnknownTable() throws Exception {
		BufferingProtocol log = run(merge("NoSuchTable", ITEM, NAME, false), null);

		assertEquals(1, log.getErrors().size());
		assertContains("Table 'NoSuchTable' does not exist, no objects merged.", log.getErrors().get(0));
	}

	/**
	 * A processor without key attribute is rejected.
	 */
	public void testNoKeyAttributes() {
		try {
			merge(OBJECTS, ITEM, "", false);
			fail("Processor without key attributes created.");
		} catch (ConfigurationException | RuntimeException ex) {
			// Expected: The configuration is reported as invalid.
		}
	}

	/**
	 * (h): After the processor, {@link AlignIndexesProcessor} creates a unique index over the key
	 * column.
	 */
	public void testUniqueIndex() throws Exception {
		long item = type(ITEM);

		object(NAMED_OBJECTS, id(1), item, 1, 1, MAX, Map.of(column(NAMED_OBJECTS, NAME), "a"));
		object(NAMED_OBJECTS, id(2), item, 2, 2, MAX, Map.of(column(NAMED_OBJECTS, NAME), "a"));
		object(NAMED_OBJECTS, id(3), item, 3, 3, MAX, Map.of(column(NAMED_OBJECTS, NAME), "b"));

		SchemaConfiguration[] declared = new SchemaConfiguration[1];
		try {
			BufferingProtocol log = migrate(merge(NAMED_OBJECTS, ITEM, NAME, false), (context, protocol, connection) -> {
				declared[0] = context.getApplicationSchema();
				storeSchema(connection, declared[0]);
				alignIndexes(withUniqueName(declared[0]), protocol, connection);
			});

			assertEquals(List.of("#1 a", "#3 b"), read(NAMED_OBJECTS, ID, column(NAMED_OBJECTS, NAME)));
			assertInfo(log, "Merging object " + id(2) + " of type '" + ITEM + "' with name 'a' into object " + id(1) + ".");
			assertInfo(log, "Aligned the indexes of 1 of 1 tables.");

			try {
				object(NAMED_OBJECTS, id(4), item, 4, 4, MAX, Map.of(column(NAMED_OBJECTS, NAME), "a"));
				fail("Duplicate name accepted by '" + NAMED_OBJECTS + "'.");
			} catch (SQLException ex) {
				// Expected: The unique index rejects the duplicate.
			}
			object(NAMED_OBJECTS, id(4), item, 4, 4, MAX, Map.of(column(NAMED_OBJECTS, NAME), "c"));
		} finally {
			if (declared[0] != null) {
				// Drop the index of the test.
				BufferingProtocol log = migrate(noProcessor(), (context, protocol, connection) -> {
					storeSchema(connection, withUniqueName(declared[0]));
					alignIndexes(declared[0], protocol, connection);
					storeSchema(connection, declared[0]);
				});
				assertInfo(log, "Aligned the indexes of 1 of 1 tables.");
			}
		}
	}

	/**
	 * Aligns the indexes of {@link #NAMED_OBJECTS} with the given schema.
	 */
	private static void alignIndexes(SchemaConfiguration target, BufferingProtocol log, PooledConnection connection) {
		MigrationContext context = new MigrationContext(log, connection) {
			@Override
			public SchemaConfiguration getApplicationSchema() {
				return target;
			}
		};
		AlignIndexesProcessor.Config config = TypedConfiguration.newConfigItem(AlignIndexesProcessor.Config.class);
		config.setTables(List.of(NAMED_OBJECTS));
		TypedConfigUtil.createInstance(config).doMigration(context, log, connection);
	}

	/**
	 * The given schema with a unique index over the column {@link #NAME} of
	 * {@link #NAMED_OBJECTS}.
	 */
	private static SchemaConfiguration withUniqueName(SchemaConfiguration schema) {
		SchemaConfiguration result = TypedConfiguration.copy(schema);
		MetaObjectConfig type = (MetaObjectConfig) result.getMetaObjects().getTypes().get(NAMED_OBJECTS);
		IndexConfig index = TypedConfiguration.newConfigItem(IndexConfig.class);
		index.setName(UNIQUE_NAME_INDEX);
		IndexPartConfig part = TypedConfiguration.newConfigItem(IndexPartConfig.class);
		part.setName(NAME);
		index.getIndexParts().add(part);
		type.getIndex().add(index);
		return result;
	}

	private static void storeSchema(PooledConnection connection, SchemaConfiguration schema) throws SQLException {
		KBSchemaUtil.storeSchema(connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME, schema);
	}

	/**
	 * The processor configured with the tag of its configuration.
	 */
	private static MigrationProcessor merge(String table, String types, String keyAttributes, boolean includeSubtypes)
			throws ConfigurationException {
		MigrationConfig migration = migration("<merge-duplicate-objects"
			+ " " + MergeDuplicateObjectsProcessor.Config.TABLE + "=\"" + table + "\""
			+ " " + MergeDuplicateObjectsProcessor.Config.TYPES + "=\"" + types + "\""
			+ " " + MergeDuplicateObjectsProcessor.Config.KEY_ATTRIBUTES + "=\"" + keyAttributes + "\""
			+ (includeSubtypes ? " " + MergeDuplicateObjectsProcessor.Config.INCLUDE_SUBTYPES + "=\"true\"" : "")
			+ "/>");
		InstantiationContext context = new DefaultInstantiationContext(THIS_CLASS);
		MigrationProcessor result = context.getInstance(migration.getProcessors().get(0));
		context.checkErrors();
		return result;
	}

	private static long id(int number) {
		return FIRST_ID + number;
	}

	private static long type(String qualifiedName) {
		return id(TLModelUtil.findType(qualifiedName));
	}

	private static long attribute(String qualifiedName) {
		return id(((TLStructuredTypePart) TLModelUtil.findPart(qualifiedName)).getDefinition());
	}

	private static long id(TLObject object) {
		return ((LongID) object.tId().getObjectName()).longValue();
	}

	/**
	 * Writes the only row of an object of the given model type.
	 */
	private void object(String table, long id, long type, long revMin, long revMax) throws SQLException {
		object(table, id, type, revMin, revMin, revMax, Map.of());
	}

	/**
	 * Writes a row of an object of the given model type.
	 *
	 * @param columns
	 *        Values of further columns by their database name.
	 */
	private void object(String table, long id, long type, long revCreate, long revMin, long revMax,
			Map<String, Object> columns) throws SQLException {
		object(table, TRUNK, id, type, revCreate, revMin, revMax, columns);
	}

	/**
	 * Writes a row of an object of the given model type in the given branch.
	 *
	 * @param columns
	 *        Values of further columns by their database name.
	 */
	private void object(String table, long branch, long id, long type, long revCreate, long revMin, long revMax,
			Map<String, Object> columns) throws SQLException {
		Map<String, Object> values = new LinkedHashMap<>(columns);
		values.put(BasicTypes.IDENTIFIER_DB_NAME, id);
		values.put(BasicTypes.REV_MIN_DB_NAME, revMin);
		values.put(BasicTypes.REV_MAX_DB_NAME, revMax);
		values.put(BasicTypes.REV_CREATE_DB_NAME, revCreate);
		values.put(BasicTypes.BRANCH_DB_NAME, branch);
		putReference(values, reference(table, PersistentObject.TYPE_REF), META_ELEMENT_OBJECT_TYPE, type, 0);
		insertRow(table, values);
	}

	private void flex(long object, String attribute, String value, long revMin, long revMax) throws SQLException {
		flex(OBJECTS, object, attribute, value, revMin, revMax);
	}

	/**
	 * Writes the text of a primitive attribute of an object of the given table in the trunk to the
	 * generic attribute table.
	 */
	private void flex(String table, long object, String attribute, String value, long revMin, long revMax)
			throws SQLException {
		flex(table, TRUNK, object, attribute, value, revMin, revMax);
	}

	private void flex(String table, long branch, long object, String attribute, String value, long revMin,
			long revMax) throws SQLException {
		flex(table, branch, object, attribute, AbstractFlexDataManager.STRING_TYPE, null, null, value, revMin, revMax);
	}

	/**
	 * Writes the current value of the attribute {@link #NAME} of an object in {@link #OBJECTS}.
	 */
	private void key(long object, byte dataType, Long longData, Double doubleData, String varcharData)
			throws SQLException {
		flex(OBJECTS, TRUNK, object, NAME, dataType, longData, doubleData, varcharData, 1, MAX);
	}

	/**
	 * Writes a row of the generic attribute table.
	 *
	 * @param dataType
	 *        The type of the value, see {@link AbstractFlexDataManager#DATA_TYPE}.
	 */
	private void flex(String table, long branch, long object, String attribute, byte dataType, Long longData,
			Double doubleData, String varcharData, long revMin, long revMax) throws SQLException {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put(AbstractFlexDataManager.BRANCH_DBNAME, branch);
		values.put(AbstractFlexDataManager.TYPE_DBNAME, table);
		values.put(AbstractFlexDataManager.IDENTIFIER_DBNAME, object);
		values.put(BasicTypes.REV_MIN_DB_NAME, revMin);
		values.put(BasicTypes.REV_MAX_DB_NAME, revMax);
		values.put(AbstractFlexDataManager.ATTRIBUTE_DBNAME, attribute);
		values.put(AbstractFlexDataManager.DATA_TYPE_DBNAME, dataType);
		values.put(AbstractFlexDataManager.LONG_DATA_DBNAME, longData);
		values.put(AbstractFlexDataManager.DOUBLE_DATA_DBNAME, doubleData);
		values.put(AbstractFlexDataManager.VARCHAR_DATA_DBNAME, varcharData);
		insertRow(FLEX, values);
	}

	/**
	 * Writes the current text of a multilingual attribute of an object in {@link #OBJECTS}.
	 */
	private void text(long id, long revMin, long object, long attribute, String language, String text)
			throws SQLException {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put(BasicTypes.IDENTIFIER_DB_NAME, id);
		values.put(BasicTypes.REV_MIN_DB_NAME, revMin);
		values.put(BasicTypes.REV_MAX_DB_NAME, MAX);
		values.put(BasicTypes.REV_CREATE_DB_NAME, revMin);
		values.put(BasicTypes.BRANCH_DB_NAME, 1L);
		putReference(values, reference(TEXTS, I18NAttributeStorage.OBJECT_ATTRIBUTE_NAME), OBJECTS, object, 0);
		putReference(values, reference(TEXTS, I18NAttributeStorage.META_ATTRIBUTE_ATTRIBUTE_NAME),
			META_ATTRIBUTE_OBJECT_TYPE, attribute, 0);
		values.put(column(TEXTS, I18NAttributeStorage.LANGUAGE_ATTRIBUTE_NAME), language);
		values.put(column(TEXTS, I18NAttributeStorage.VALUE_ATTRIBUTE_NAME), text);
		insertRow(TEXTS, values);
	}

	/**
	 * Writes a link between objects in {@link #OBJECTS}.
	 */
	private void link(String table, long id, long revMin, long revMax, long source, long attribute, long dest)
			throws SQLException {
		link(table, id, revMin, revMax, source, attribute, dest, 0);
	}

	/**
	 * Writes a link between objects in {@link #OBJECTS} to the given revision of the value.
	 */
	private void link(String table, long id, long revMin, long revMax, long source, long attribute, long dest,
			long valueRevision) throws SQLException {
		insertLink(table, id, revMin, revMax, OBJECTS, source, attribute, OBJECTS, dest, valueRevision);
	}

	private static MOReference reference(String table, String attribute) {
		return (MOReference) table(table).getAttribute(attribute);
	}

	/**
	 * The database name of the column of the given attribute, for a reference the column holding
	 * the identifier of the referenced object.
	 */
	private static String column(String table, String attribute) {
		if (table(table).getAttribute(attribute) instanceof MOReference reference) {
			return reference.getColumn(ReferencePart.name).getDBName();
		}
		return table(table).getAttribute(attribute).getDbMapping()[0].getDBName();
	}

	private static String source(String table) {
		return column(table, DBKnowledgeAssociation.REFERENCE_SOURCE_NAME);
	}

	private static String dest(String table) {
		return column(table, DBKnowledgeAssociation.REFERENCE_DEST_NAME);
	}

	/**
	 * The column holding the revision in which the value of a link is referenced.
	 */
	private static String destRevision(String table) {
		return reference(table, DBKnowledgeAssociation.REFERENCE_DEST_NAME).getColumn(ReferencePart.revision)
			.getDBName();
	}

	/**
	 * Reads the given columns of the rows of the test in the given table.
	 *
	 * @return The values of each row separated by blanks, ordered by the given columns. An
	 *         identifier of the test is given as <code>#</code> followed by its number, the
	 *         revision of the current state as <code>MAX</code>.
	 */
	private List<String> read(String table, String... columns) throws SQLException {
		List<String> result = new ArrayList<>();
		PooledConnection connection = pool().borrowReadConnection();
		try (Statement statement = connection.createStatement()) {
			DBHelper sqlDialect = connection.getSQLDialect();
			List<String> columnRefs = new ArrayList<>();
			for (String column : columns) {
				columnRefs.add(sqlDialect.columnRef(column));
			}
			String columnList = columns.length == 0 ? "*" : String.join(", ", columnRefs);
			MOClass type = table(table);
			String sql = "SELECT " + columnList + " FROM " + sqlDialect.tableRef(type.getDBMapping().getDBName())
				+ " WHERE " + sqlDialect.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " >= " + FIRST_ID;
			try (ResultSet rows = statement.executeQuery(sql)) {
				int count = rows.getMetaData().getColumnCount();
				while (rows.next()) {
					StringBuilder row = new StringBuilder();
					for (int n = 1; n <= count; n++) {
						Object value = rows.getObject(n);
						if (value instanceof Clob clob) {
							value = clob.getSubString(1, (int) clob.length());
						}
						row.append(n == 1 ? "" : " ").append(label(value));
					}
					result.add(row.toString());
				}
			}
		} finally {
			pool().releaseReadConnection(connection);
		}
		result.sort(null);
		return result;
	}

	private static String label(Object value) {
		if (value instanceof Number number) {
			long id = number.longValue();
			if (id == MAX) {
				return "MAX";
			}
			if (id >= FIRST_ID) {
				return "#" + (id - FIRST_ID);
			}
		}
		return String.valueOf(value);
	}

	/**
	 * All rows of the test in the tables the processor may change.
	 */
	private List<String> snapshot() throws SQLException {
		List<String> result = new ArrayList<>();
		for (String table : List.of(OBJECTS, FLEX, FLEX_BINARY, LINKS, BAG_LINKS, HISTORIC_LINKS, MIXED_LINKS, TEXTS)) {
			for (String row : read(table)) {
				result.add(table + ": " + row);
			}
		}
		return result;
	}

	public static Test suite() {
		Test kbSetup = KBSetup.getSingleKBTest(THIS_CLASS);
		String configFileName = THIS_CLASS.getSimpleName() + FileUtilities.XML_FILE_ENDING;
		String createFilePath = CustomPropertiesDecorator.createFileName(THIS_CLASS, configFileName);
		Test customConfigSetup = TestUtils.doNotMerge(new CustomPropertiesSetup(kbSetup, createFilePath, true));
		return TLTestSetup.createTLTestSetup(customConfigSetup);
	}

}
