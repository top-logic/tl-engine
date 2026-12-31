/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.encryption.data;

import java.io.IOException;
import java.io.InputStream;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.attr.AbstractBinaryAttribute;
import com.top_logic.dob.attr.storage.BinaryColumnsStorage;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.SerializingTransformer;

/**
 * Access of a migration to the rows of the table {@link AbstractFlexDataManager#FLEX_BINARY_DATA}
 * that hold the encrypted attribute values of an object.
 *
 * <p>
 * The {@link EncryptedValuesCodec} is created when values are read or written first. Without such
 * values, no key is required.
 * </p>
 *
 * @see EncryptedValuesCodec
 */
public class EncryptedValuesTable {

	private final PooledConnection _connection;

	private final DBHelper _sql;

	private final String _branchColumn;

	private final MOStructure _type;

	private EncryptedValuesCodec _codec;

	/**
	 * Creates an {@link EncryptedValuesTable}.
	 *
	 * @param connection
	 *        The connection to the migrated database.
	 * @param repository
	 *        The types of the migrated database.
	 * @param branchColumn
	 *        The name of the branch column of all tables, <code>null</code> without branch support.
	 */
	public EncryptedValuesTable(PooledConnection connection, MORepository repository, String branchColumn)
			throws SQLException {
		_connection = connection;
		_sql = connection.getSQLDialect();
		_branchColumn = branchColumn;
		_type = (MOStructure) repository.getTypeOrNull(AbstractFlexDataManager.FLEX_BINARY_DATA);
	}

	/**
	 * The names of the columns to select for {@link #read(ResultSet, int)}.
	 */
	public List<String> getContentColumns() throws SQLException {
		List<String> result = new ArrayList<>();
		for (DBAttribute column : content().getDbMapping()) {
			result.add(column.getDBName());
		}
		return result;
	}

	/**
	 * Reads the encrypted values of the current row.
	 *
	 * @param rows
	 *        The result of a query selecting the {@link #getContentColumns()}, one after the other.
	 * @param firstColumn
	 *        The index of the first of the {@link #getContentColumns()} in the result.
	 * @return The values by attribute name.
	 * @throws IOException
	 *         If the content cannot be decrypted with the key of the application.
	 * @throws IllegalStateException
	 *         If there is no key.
	 */
	public Map<String, Object> read(ResultSet rows, int firstColumn)
			throws SQLException, IOException, IllegalStateException {
		AbstractBinaryAttribute content = content();
		Map<DBAttribute, Integer> index = new HashMap<>();
		int column = firstColumn;
		for (DBAttribute contentColumn : content.getDbMapping()) {
			index.put(contentColumn, Integer.valueOf(column++));
		}
		return codec().decode(readContent(rows, content, index));
	}

	private BinaryData readContent(ResultSet rows, AbstractBinaryAttribute content, Map<DBAttribute, Integer> index)
			throws SQLException, IOException {
		BinaryData reference = BinaryColumnsStorage.fetchReference(rows, content, index::get);
		if (reference != null) {
			return reference;
		}
		DBAttribute data = content.getDataColumn();
		try (InputStream stream = data == null ? null : _sql.getBinaryStream(rows, index.get(data))) {
			if (stream == null) {
				throw new IOException("The row has no content.");
			}
			return BinaryDataFactory.createBinaryData(StreamUtilities.readStreamContents(stream));
		}
	}

	/**
	 * Inserts a row with the encrypted values of an object.
	 *
	 * @param type
	 *        The name of the table of the object.
	 * @param branch
	 *        The branch of the object, ignored without branch support.
	 * @param id
	 *        The identifier of the object.
	 * @param revMin
	 *        The first revision, in which the object has the values.
	 * @param revMax
	 *        The last revision, in which the object has the values.
	 * @param values
	 *        The values by attribute name, must not be empty.
	 */
	public void insert(String type, long branch, long id, long revMin, long revMax, Map<String, Object> values)
			throws SQLException {
		AbstractBinaryAttribute content = content();
		DBAttribute[] contentColumns = content.getDbMapping();
		Object[] contentValues = BinaryColumnsStorage.columnValues(content, codec().encode(values));

		List<String> columns = new ArrayList<>();
		List<Object> keys = new ArrayList<>();
		if (_branchColumn != null) {
			columns.add(_branchColumn);
			keys.add(branch);
		}
		columns.addAll(List.of(AbstractFlexDataManager.IDENTIFIER_DBNAME, AbstractFlexDataManager.TYPE_DBNAME,
			AbstractFlexDataManager.ATTRIBUTE_DBNAME, BasicTypes.REV_MIN_DB_NAME, BasicTypes.REV_MAX_DB_NAME));
		keys.addAll(List.of(id, type, SerializingTransformer.ENCODED_ATTRIBUTE, revMin, revMax));
		columns.addAll(getContentColumns());

		String sql = "INSERT INTO " + _sql.tableRef(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME) + " ("
			+ String.join(", ", columns.stream().map(_sql::columnRef).toList()) + ") VALUES ("
			+ String.join(", ", Collections.nCopies(columns.size(), "?")) + ")";
		try (PreparedStatement statement = _connection.prepareStatement(sql)) {
			int index = 1;
			for (Object key : keys) {
				statement.setObject(index++, key);
			}
			for (int n = 0; n < contentColumns.length; n++) {
				_sql.setFromJava(statement, contentValues[n], index++, contentColumns[n].getSQLType());
			}
			statement.executeUpdate();
		}
	}

	private EncryptedValuesCodec codec() {
		if (_codec == null) {
			_codec = new EncryptedValuesCodec();
		}
		return _codec;
	}

	/**
	 * The attribute storing the content in the table of binary values.
	 */
	private AbstractBinaryAttribute content() throws SQLException {
		if (_type == null) {
			throw new SQLException("The stored schema does not contain the table '"
				+ AbstractFlexDataManager.FLEX_BINARY_DATA + "' with the encrypted attribute values.");
		}
		return (AbstractBinaryAttribute) _type.getAttributeOrNull(AbstractFlexDataManager.CONTENT);
	}

}
