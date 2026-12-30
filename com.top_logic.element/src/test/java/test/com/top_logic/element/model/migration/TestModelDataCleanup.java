/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import static com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil.*;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import junit.framework.Test;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.LongID;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.blob.BlobInfo;
import com.top_logic.basic.io.blob.BlobStore;
import com.top_logic.basic.io.blob.FileSystemBlobStore;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.element.model.migration.model.ModelDataCleanup;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.blob.BlobGarbageCollector;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.model.migration.data.BranchIdType;
import com.top_logic.model.migration.data.Module;
import com.top_logic.model.migration.data.Type;
import com.top_logic.model.migration.data.TypePart;

/**
 * Test of {@link ModelDataCleanup}.
 */
@SuppressWarnings("javadoc")
public class TestModelDataCleanup extends AbstractLinkTableMigrationTest {

	private static final String OBJECT_TABLE = "GenericObject";

	private static final String MISSING_TABLE = "TableNotInStoredSchema";

	private static final long TRUNK = 1L;

	public void testDeleteReferenceValues() throws Exception {
		long reference = FIRST_ID + 100;
		long override = FIRST_ID + 101;
		long property = FIRST_ID + 102;
		long otherReference = FIRST_ID + 103;

		insertLink(WRAPPER_ATTRIBUTE_ASSOCIATION, FIRST_ID + 1, 1, MAX, 1, reference, 100, 0);
		insertLink(WRAPPER_ATTRIBUTE_ASSOCIATION, FIRST_ID + 2, 1, MAX, 1, override, 100, 0);
		insertLink(WRAPPER_ATTRIBUTE_ASSOCIATION, FIRST_ID + 3, 1, MAX, 1, property, 100, 0);
		insertLink(WRAPPER_ATTRIBUTE_ASSOCIATION, FIRST_ID + 4, 1, MAX, 1, otherReference, 100, 0);
		// Values of the reference are found in all link tables.
		insertLink(WRAPPER_ATTRIBUTE_BAG_ASSOCIATION, FIRST_ID + 5, 1, MAX, 1, reference, 100, 0);

		Type owner = BranchIdType.newInstance(Type.class, TRUNK, LongID.valueOf(FIRST_ID + 200), META_ELEMENT_OBJECT_TYPE);
		owner.setTypeName("Owner");
		Module module =
			BranchIdType.newInstance(Module.class, TRUNK, LongID.valueOf(FIRST_ID + 201), MODULE_OBJECT_TYPE);
		module.setModuleName("test.cleanup");
		owner.setModule(module);
		List<TypePart> parts = List.of(
			part(owner, reference, TypePart.Kind.REFERENCE, reference),
			// Values of an override are stored with the identifier of its definition.
			part(owner, override, TypePart.Kind.REFERENCE, otherReference),
			part(owner, property, TypePart.Kind.CLASS_PROPERTY, property));

		BufferingProtocol log = migrate((context, contextLog, connection) -> {
			try {
				new ModelDataCleanup(context, contextLog, connection).deleteReferenceValues(TRUNK, parts);
			} catch (SQLException ex) {
				throw new RuntimeException(ex);
			}
		}, TestModelDataCleanup::revalidate);

		assertEquals(
			List.of(row(FIRST_ID + 2, 1, MAX), row(FIRST_ID + 3, 1, MAX), row(FIRST_ID + 4, 1, MAX)),
			rows(WRAPPER_ATTRIBUTE_ASSOCIATION));
		assertEquals(List.of(), rows(WRAPPER_ATTRIBUTE_BAG_ASSOCIATION));
		assertInfo(log,
			"Deleted 1 values of deleted references from table '" + WRAPPER_ATTRIBUTE_ASSOCIATION + "'.");
		assertInfo(log,
			"Deleted 1 values of deleted references from table '" + WRAPPER_ATTRIBUTE_BAG_ASSOCIATION + "'.");
	}

	public void testDeleteInstances() throws Exception {
		long deletedType = FIRST_ID + 500;
		long otherType = FIRST_ID + 501;
		long deleted = FIRST_ID + 1;
		long other = FIRST_ID + 2;
		long attribute = FIRST_ID + 600;

		insertObject(OBJECT_TABLE, deleted, deletedType);
		insertObject(OBJECT_TABLE, other, otherType);
		insertFlexData(OBJECT_TABLE, deleted);
		insertFlexData(OBJECT_TABLE, other);
		insertFlexBinary(OBJECT_TABLE, deleted, "deleted");
		insertFlexBinary(OBJECT_TABLE, other, "other");

		String metaElement = META_ELEMENT_OBJECT_TYPE;
		insertLink(WRAPPER_ATTRIBUTE_ASSOCIATION, FIRST_ID + 10, 1, MAX, OBJECT_TABLE, deleted, attribute,
			metaElement, 7, 0);
		insertLink(WRAPPER_ATTRIBUTE_ASSOCIATION, FIRST_ID + 11, 1, MAX, metaElement, 7, attribute,
			OBJECT_TABLE, deleted, 0);
		insertLink(WRAPPER_ATTRIBUTE_ASSOCIATION, FIRST_ID + 12, 1, MAX, OBJECT_TABLE, other, attribute,
			OBJECT_TABLE, deleted, 0);
		insertLink(WRAPPER_ATTRIBUTE_ASSOCIATION, FIRST_ID + 13, 1, MAX, OBJECT_TABLE, other, attribute,
			OBJECT_TABLE, other, 0);

		int[] deletedObjects = { -1 };
		BufferingProtocol log = migrate((context, contextLog, connection) -> {
			try {
				Set<TLID> types = Set.of(LongID.valueOf(deletedType));
				deletedObjects[0] = new ModelDataCleanup(context, contextLog, connection)
					.deleteInstances(TRUNK, OBJECT_TABLE, types);
			} catch (SQLException ex) {
				throw new RuntimeException(ex);
			}
		}, TestModelDataCleanup::revalidate);

		assertEquals(1, deletedObjects[0]);
		assertEquals(List.of(row(other, 1, MAX)), rows(OBJECT_TABLE));
		assertEquals(List.of(row(other, 1, MAX)), rows(AbstractFlexDataManager.FLEX_DATA));
		assertEquals(List.of(row(other, 1, MAX)), rows(AbstractFlexDataManager.FLEX_BINARY_DATA));
		assertEquals(List.of(row(FIRST_ID + 13, 1, MAX)), rows(WRAPPER_ATTRIBUTE_ASSOCIATION));
		assertInfo(log, "Deleted 2 flex attribute values of objects in table '" + OBJECT_TABLE + "'.");
	}

	/** Only the objects with the given identifiers are deleted, more than fit into one set. */
	public void testDeleteObjects() throws Exception {
		long type = FIRST_ID + 500;
		long other = FIRST_ID + 1;
		int cnt = pool().getSQLDialect().getMaxSetSize() + 5;
		insertObject(OBJECT_TABLE, other, type);
		insertFlexData(OBJECT_TABLE, other);
		List<TLID> ids = new ArrayList<>();
		for (int n = 0; n < cnt; n++) {
			long id = FIRST_ID + 1000 + n;
			insertObject(OBJECT_TABLE, id, type);
			ids.add(LongID.valueOf(id));
		}
		long last = FIRST_ID + 1000 + cnt - 1;
		insertFlexData(OBJECT_TABLE, last);
		insertLink(WRAPPER_ATTRIBUTE_ASSOCIATION, FIRST_ID + 10, 1, MAX, OBJECT_TABLE, other, FIRST_ID + 600,
			OBJECT_TABLE, last, 0);

		int[] deletedObjects = { -1 };
		migrate((context, contextLog, connection) -> {
			try {
				deletedObjects[0] = new ModelDataCleanup(context, contextLog, connection)
					.deleteObjects(TRUNK, OBJECT_TABLE, ids);
			} catch (SQLException ex) {
				throw new RuntimeException(ex);
			}
		}, TestModelDataCleanup::revalidate);

		assertEquals(cnt, deletedObjects[0]);
		assertEquals(List.of(row(other, 1, MAX)), rows(OBJECT_TABLE));
		assertEquals(List.of(row(other, 1, MAX)), rows(AbstractFlexDataManager.FLEX_DATA));
		assertEquals(List.of(), rows(WRAPPER_ATTRIBUTE_ASSOCIATION));
	}

	public void testDeleteInstancesOfMissingTable() throws Exception {
		assertNull(types().getTypeOrNull(MISSING_TABLE));

		long orphan = FIRST_ID + 1;
		long other = FIRST_ID + 2;
		long attribute = FIRST_ID + 600;

		insertObject(OBJECT_TABLE, other, FIRST_ID + 501);
		insertFlexData(MISSING_TABLE, orphan);
		insertFlexData(OBJECT_TABLE, other);

		String metaElement = META_ELEMENT_OBJECT_TYPE;
		insertLink(WRAPPER_ATTRIBUTE_ASSOCIATION, FIRST_ID + 10, 1, MAX, MISSING_TABLE, orphan, attribute,
			metaElement, 7, 0);
		insertLink(WRAPPER_ATTRIBUTE_ASSOCIATION, FIRST_ID + 11, 1, MAX, OBJECT_TABLE, other, attribute,
			MISSING_TABLE, orphan, 0);
		// Same identifier as the orphan, but an object of an existing table.
		insertLink(WRAPPER_ATTRIBUTE_ASSOCIATION, FIRST_ID + 12, 1, MAX, OBJECT_TABLE, other, attribute + 1,
			OBJECT_TABLE, orphan, 0);
		insertLink(WRAPPER_ATTRIBUTE_ASSOCIATION, FIRST_ID + 13, 1, MAX, OBJECT_TABLE, other, attribute,
			OBJECT_TABLE, other, 0);

		int[] deletedObjects = { -1 };
		BufferingProtocol log = migrate((context, contextLog, connection) -> {
			try {
				Set<TLID> types = Set.of(LongID.valueOf(FIRST_ID + 500));
				deletedObjects[0] = new ModelDataCleanup(context, contextLog, connection)
					.deleteInstances(TRUNK, MISSING_TABLE, types);
			} catch (SQLException ex) {
				throw new RuntimeException(ex);
			}
		}, TestModelDataCleanup::revalidate);

		assertEquals(0, deletedObjects[0]);
		assertEquals(List.of(row(other, 1, MAX)), rows(OBJECT_TABLE));
		assertEquals(List.of(row(other, 1, MAX)), rows(AbstractFlexDataManager.FLEX_DATA));
		assertEquals(List.of(row(FIRST_ID + 12, 1, MAX), row(FIRST_ID + 13, 1, MAX)),
			rows(WRAPPER_ATTRIBUTE_ASSOCIATION));
		assertInfo(log, "No table '" + MISSING_TABLE + "' in the stored schema, deleted 1 flex attribute values"
			+ " and 2 links of its objects.");
	}

	/**
	 * The binary values of the deleted objects are deleted, and the garbage collection deletes
	 * their content from the blob store.
	 */
	public void testDeleteBinaryValues() throws Exception {
		long deletedType = FIRST_ID + 500;
		long deleted = FIRST_ID + 1;
		long other = FIRST_ID + 2;
		long orphan = FIRST_ID + 3;

		File root = createdCleanTestDir("model-data-cleanup");
		FileSystemBlobStore store = blobStore(root);
		try {
			String deletedKey = putBlob(store, 1);
			String otherKey = putBlob(store, 2);
			String orphanKey = putBlob(store, 3);

			insertObject(OBJECT_TABLE, deleted, deletedType);
			insertObject(OBJECT_TABLE, other, FIRST_ID + 501);
			insertFlexData(OBJECT_TABLE, deleted);
			insertFlexBinary(OBJECT_TABLE, deleted, deletedKey);
			insertFlexBinary(OBJECT_TABLE, other, otherKey);
			insertFlexBinary(MISSING_TABLE, orphan, orphanKey);
			assertEquals("All blobs are referenced.", 0, collectGarbage(store));

			BufferingProtocol log = migrate(deleteInstances(OBJECT_TABLE, deletedType),
				TestModelDataCleanup::revalidate);

			assertEquals(List.of(row(other, 1, MAX), row(orphan, 1, MAX)),
				rows(AbstractFlexDataManager.FLEX_BINARY_DATA));
			assertInfo(log, "Deleted 2 flex attribute values of objects in table '" + OBJECT_TABLE + "'.");
			assertEquals(1, collectGarbage(store));
			assertEquals(Set.of(otherKey, orphanKey), keys(store));

			log = migrate(deleteInstances(MISSING_TABLE, deletedType), TestModelDataCleanup::revalidate);

			assertEquals(List.of(row(other, 1, MAX)), rows(AbstractFlexDataManager.FLEX_BINARY_DATA));
			assertInfo(log,
				"No table '" + MISSING_TABLE + "' in the stored schema, deleted 1 flex attribute values");
			assertEquals(1, collectGarbage(store));
			assertEquals(Set.of(otherKey), keys(store));
		} finally {
			store.close();
			FileUtilities.deleteR(root);
		}
	}

	/** The database of an application that has no table for dynamic binary values yet. */
	public void testDeleteWithoutBinaryTable() throws Exception {
		long deletedType = FIRST_ID + 500;
		insertObject(OBJECT_TABLE, FIRST_ID + 1, deletedType);
		insertFlexData(OBJECT_TABLE, FIRST_ID + 1);
		insertFlexData(MISSING_TABLE, FIRST_ID + 2);

		String hiddenTable = "HIDDEN_FLEX_BINARY";
		renameTable(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME, hiddenTable);
		try {
			migrate(deleteInstances(OBJECT_TABLE, deletedType), TestModelDataCleanup::revalidate);
			migrate(deleteInstances(MISSING_TABLE, deletedType), TestModelDataCleanup::revalidate);
		} finally {
			renameTable(hiddenTable, AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME);
		}

		assertEquals(List.of(), rows(OBJECT_TABLE));
		assertEquals(List.of(), rows(AbstractFlexDataManager.FLEX_DATA));
	}

	private static MigrationProcessor deleteInstances(String table, long type) {
		return (context, log, connection) -> {
			try {
				new ModelDataCleanup(context, log, connection)
					.deleteInstances(TRUNK, table, Set.of(LongID.valueOf(type)));
			} catch (SQLException ex) {
				throw new RuntimeException(ex);
			}
		};
	}

	private static void renameTable(String oldName, String newName) throws SQLException {
		PooledConnection connection = pool().borrowWriteConnection();
		try (Statement statement = connection.createStatement()) {
			statement.execute(connection.getSQLDialect().renameTable(oldName, newName));
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	private static FileSystemBlobStore blobStore(File root) {
		FileSystemBlobStore.Config<?> config = TypedConfiguration.newConfigItem(FileSystemBlobStore.Config.class);
		config.setName("test");
		config.setRoot(root.getPath());
		return (FileSystemBlobStore) TypedConfigUtil.createInstance(config);
	}

	private static String putBlob(BlobStore store, int content) throws IOException {
		return store.put(new ByteArrayInputStream(new byte[] { (byte) content }), 1, "application/octet-stream");
	}

	private static Set<String> keys(BlobStore store) throws IOException {
		try (Stream<BlobInfo> blobs = store.list()) {
			return blobs.map(BlobInfo::key).collect(Collectors.toSet());
		}
	}

	/** Runs the garbage collection without grace period and returns the number of deleted blobs. */
	private static long collectGarbage(BlobStore store) throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		BlobGarbageCollector.Result result =
			BlobGarbageCollector.newInstance((DBKnowledgeBase) PersistencyLayer.getKnowledgeBase())
				.collect(store, Duration.ZERO, Instant.now().plusSeconds(60), log);
		assertFalse(log.getErrors().toString(), log.hasErrors());
		assertFalse(result.aborted());
		return result.deleted();
	}

	private static void revalidate(MigrationContext context, BufferingProtocol log, PooledConnection connection)
			throws SQLException {
		// Rebuilds the revision index of the tables the cleanup invalidated.
		context.revalidateXRef(log, connection);
	}

	private static TypePart part(Type owner, long id, TypePart.Kind kind, long definition) {
		return TypePart.newInstance(TRUNK, LongID.valueOf(id), "MetaAttribute", kind, owner, "part" + id,
			LongID.valueOf(definition), 0);
	}

	public static Test suite() {
		return suite(TestModelDataCleanup.class);
	}

}
