/*
 * SPDX-FileCopyrightText: 2010 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.model.util;

import static com.top_logic.basic.db.model.DBSchemaFactory.*;

import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.NamedConstant;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBIndex;
import com.top_logic.basic.db.model.DBIndex.Kind;
import com.top_logic.basic.db.model.DBPrimary;
import com.top_logic.basic.db.model.DBSchema;
import com.top_logic.basic.db.model.DBSchemaFactory;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;

/**
 * Creation of a {@link DBSchema} definition from an existing JDBC data source.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class SchemaExtraction {
	
	private static final NamedConstant NONE = new NamedConstant("none");

	/**
	 * Error signaling that the schema could not be extracted from the database.
	 */
	public static class ExtractionError extends RuntimeException {

		public ExtractionError() {
			super();
		}

		public ExtractionError(String message, Throwable cause) {
			super(message, cause);
		}

		public ExtractionError(String message) {
			super(message);
		}

		public ExtractionError(Throwable cause) {
			super(cause);
		}

	}

	private final DatabaseMetaData metaData;

	private final DBHelper sqlDialect;

	/**
	 * Creates a {@link SchemaExtraction}.
	 * 
	 * @param metaData
	 *        The {@link DatabaseMetaData} to interpret.
	 * @param sqlDialect
	 *        The SQL dialect of the source database.
	 */
	public SchemaExtraction(DatabaseMetaData metaData, DBHelper sqlDialect) {
		this.metaData = metaData;
		this.sqlDialect = sqlDialect;
	}

	/**
	 * Extract the definition of all tables from the underlying meta data and
	 * adds it to the given {@link DBSchema}.
	 * 
	 * @param schema
	 *        The schema to create the extracted table in.
	 * @throws SQLException
	 *         If access to the source database fails.
	 */
	public void addTables(DBSchema schema) throws SQLException {
		String sourceCatalog = metaData.getConnection().getCatalog();
		String sourceSchema = sqlDialect.getCurrentSchema(metaData.getConnection());
		String[] types = {"TABLE"};
		try (ResultSet tables = metaData.getTables(sourceCatalog, sourceSchema, "%", types)) {
			int TABLE_NAME = 3;
			int REMARKS = 5;
			
			while (tables.next()) {
				String tableName = tables.getString(TABLE_NAME);
				if (sqlDialect.isSystemTable(tableName)) {
					continue;
				}
				String comment = tables.getString(REMARKS);
				
				DBTable table = addTable(schema, tableName);
				table.setComment(comment);
			}
		}
	}
	
	/**
	 * Extract the definition of the table with the given name from the
	 * underlying meta data and adds it to the given {@link DBSchema}.
	 * 
	 * @param schema
	 *        The schema to create the extracted table in.
	 * @param tableName
	 *        The name of the table to extract.
	 * @return The extracted table.
	 * @throws SQLException
	 *         If access to the source database fails.
	 */
	public DBTable addTable(DBSchema schema, String tableName) throws SQLException {
		DBTable table = DBSchemaFactory.createTable(tableName);
		String sourceCatalog = metaData.getConnection().getCatalog();
		String sourceSchema = sqlDialect.getCurrentSchema(metaData.getConnection());
		String metaDataTableName = sqlDialect.tablePattern(tableName);
		try (ResultSet columns =
			metaData.getColumns(sourceCatalog, sourceSchema, metaDataTableName, "%")) {
			int TABLE_NAME = 3;
			int COLUMN_NAME = 4;
			int DATA_TYPE = 5;
			int TYPE_NAME = 6;
			int COLUMN_SIZE = 7;
			int DECIMAL_DIGITS = 9;
			int NULLABLE = 11;
			int REMARKS = 12;
			int CHAR_OCTET_LENGTH = 16;
			
			while (columns.next()) {
				// Note: The table name argument is a pattern in which '_' matches any character.
				if (!metaDataTableName.equalsIgnoreCase(columns.getString(TABLE_NAME))) {
					continue;
				}
				String columnName = columns.getString(COLUMN_NAME);
				String comment = columns.getString(REMARKS);
				
				int sqlType = columns.getInt(DATA_TYPE);
				String sqlTypeName = columns.getString(TYPE_NAME);
				int nullable = columns.getInt(NULLABLE);
				int size = columns.getInt(COLUMN_SIZE);
				int scale = columns.getInt(DECIMAL_DIGITS);
				
				DBType dbType = sqlDialect.analyzeSqlType(sqlType, sqlTypeName, size, scale);
				DBColumn column = DBSchemaFactory.createColumn(columnName);
				column.setType(dbType);
				
				if (dbType.binaryParam) {
					int octetSize = columns.getInt(CHAR_OCTET_LENGTH);
					boolean binary = sqlDialect.analyzeSqlTypeBinary(sqlType, sqlTypeName, size, octetSize);
					column.setBinary(binary);
				}
	
				column.setMandatory(nullable == DatabaseMetaData.columnNoNulls);
				column.setComment(comment);
				
				if (dbType.sizeParam) {
					column.setSize(size);
				}
				
				if (dbType.precisionParam) {
					column.setPrecision(scale);
				}
				
				table.getColumns().add(column);
			}
		}
		assert table.getColumns().size() > 0 : "No columns found for table: " + tableName;
		
		String pkName = null;
		List<DBColumn> keyColumns = new ArrayList<>(); 
		try (ResultSet primaryKeys =
			metaData.getPrimaryKeys(sourceCatalog, sourceSchema, metaDataTableName)) {
			final int COLUMN_NAME = 4; 
			final int KEY_SEQ = 5;
			final int PK_NAME = 6;
			
			int keySize = 0;
			while (primaryKeys.next()) {
				pkName = primaryKeys.getString(PK_NAME);
				
				int order = primaryKeys.getShort(KEY_SEQ);
				String columnName = primaryKeys.getString(COLUMN_NAME);
				
				DBColumn column = table.getColumn(columnName);
				if (column == null) {
					throw new ExtractionError("Column '" + columnName + "' does not exist in extracted table.");
				}
				
				while (keyColumns.size() < order) {
					keyColumns.add(null);
				}
				
				DBColumn clash = keyColumns.set(order - 1, column);
				if (clash != null) {
					throw new ExtractionError("Same index '" + order + "' seen twice for column '" + clash.getName() + "' and '" + column.getName() + "'.");
				}
				
				keySize++;
			}
			
			if (keySize < keyColumns.size()) {
				throw new ExtractionError("Missing columns in index of size '" + keyColumns.size() + "', only '" + keySize + "' seen.");
			}
		}

		if (! keyColumns.isEmpty()) {
			DBPrimary primaryKey = DBSchemaFactory.createPrimary();
			primaryKey.setName(pkName);
			primaryKey.setKind(Kind.PRIMARY);
			primaryKey.getColumnRefs().addAll(refs(keyColumns));
			table.setPrimaryKey(primaryKey);
		}
		
		boolean primaryKeyIndexSkipped = false;
		// Note: Requesting exact statistics lets some databases (e.g. Oracle) analyze the whole table,
		// but only the definitions of the indexes are used.
		try (ResultSet indexInfo = metaData.getIndexInfo(sourceCatalog, sourceSchema, metaDataTableName, /* unique */ false,
			/* approximate */ true)) {
			Object currentIndexName = NONE;
			DBIndex currentIndex = null;
			while (indexInfo.next()) {
				final int NON_UNIQUE = 4; 
				// final int INDEX_QUALIFIER = 5; 
				final int INDEX_NAME = 6; 
				final int TYPE = 7; 
				// final int ORDINAL_POSITION = 8; 
				final int COLUMN_NAME = 9; 

				short type = indexInfo.getShort(TYPE);
				if (type == DatabaseMetaData.tableIndexStatistic) {
					continue;
				}
				
				// Separate indices.
				String indexName = indexInfo.getString(INDEX_NAME);
				
				// Skip primary key.
				if (StringServices.equals(indexName, pkName)) {
					primaryKeyIndexSkipped = true;
					continue;
				}
				
				if (! StringServices.equals(indexName, currentIndexName)) {
					currentIndexName = indexName;
					
					currentIndex = DBSchemaFactory.createIndex(indexName);
					table.getIndices().add(currentIndex);
					
					boolean nonUnique = indexInfo.getBoolean(NON_UNIQUE);
					currentIndex.setKind(nonUnique ? Kind.DEFAULT : Kind.UNIQUE);
				}
				
				assert currentIndex != null : "Index is allocated in first iteration.";
				
				String columnName = indexInfo.getString(COLUMN_NAME);
				DBColumn column = table.getColumn(columnName);
				if (column == null) {
					throw new ExtractionError("Column '" + columnName + "' does not exist in extracted table.");
				}
				currentIndex.getColumnRefs().add(ref(column));
			}
		}
		if (!primaryKeyIndexSkipped) {
			removePrimaryKeyIndex(table);
		}
		
		// TODO: Import foreign keys.
		// TODO: Import after all relevant tables have been imported (that are referenced in foreign keys).
		//
//		ResultSet crossReference = metaData.getCrossReference(sourceCatalog, sourceSchema, "%", sourceCatalog, sourceSchema, tableName);
//		try {
//			final int PKTABLE_NAME = 3; 
//			final int PKCOLUMN_NAME = 4; 
//			final int FKTABLE_CAT = 5;
//			final int FKTABLE_SCHEM = 6; 
//			final int FKTABLE_NAME = 7; 
//			final int FKCOLUMN_NAME = 8; 
//			final int KEY_SEQ = 9; 
//			final int UPDATE_RULE = 10; 
//			final int DELETE_RULE = 11; 
//			final int FK_NAME = 12; 
//			final int PK_NAME = 13;
//			
//		} finally {
//			crossReference.close();
//		}
		schema.getTables().add(table);
		
		return table;
	}

	/**
	 * Removes the index that implements the primary key of the given table from its indexes.
	 * 
	 * <p>
	 * Some databases (e.g. H2) name this index differently than the constraint. Dropping it like
	 * another index would drop the primary key.
	 * </p>
	 */
	private static void removePrimaryKeyIndex(DBTable table) {
		DBPrimary primaryKey = table.getPrimaryKey();
		if (primaryKey == null) {
			return;
		}
		for (DBIndex index : table.getIndices()) {
			if (index.isUnique() && index.getColumns().equals(primaryKey.getColumns())) {
				table.getIndices().remove(index);
				return;
			}
		}
	}
}
