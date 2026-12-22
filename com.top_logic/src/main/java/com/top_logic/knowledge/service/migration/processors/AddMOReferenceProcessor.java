/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration.processors;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.Log;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.DerivedRef;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOIndex;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.dob.sql.DBIndex;
import com.top_logic.dob.sql.DBTableMetaObject;
import com.top_logic.knowledge.KIReferenceConfig;
import com.top_logic.knowledge.KnowledgeReferenceStorageImpl;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;

/**
 * {@link MigrationProcessor} to add {@link MOReference} to a persistent object type.
 */
@Label("Add database reference")
public class AddMOReferenceProcessor extends AddMOAttributeProcessor {

	/**
	 * Configuration options for {@link AddMOReferenceProcessor}.
	 */
	@TagName("add-mo-reference")
	public interface Config<I extends AddMOReferenceProcessor> extends AddMOAttributeProcessor.Config<I> {

		/**
		 * Configuration name of {@link #getReference()}
		 */
		String REFERENCE = MetaObjectConfig.REFERENCE_ELEMENT_PROPERTY;

		/**
		 * Definition of the {@link MOReference} to add to the {@link MetaObject} with name
		 * {@link #getTable()}.
		 */
		@Mandatory
		@Name(REFERENCE)
		KIReferenceConfig getReference();

		@Override
		@DerivedRef(REFERENCE)
		AttributeConfig getAttribute();

	}

	/**
	 * Creates a {@link AddMOReferenceProcessor} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public AddMOReferenceProcessor(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	protected void updateDatabaseTable(MigrationContext context, Log log, PooledConnection connection, MOClass table) {
		String tableName = ((DBTableMetaObject) table).getDBName();
		MOReference reference = (MOReference) table.getAttribute(getConfig().getAttribute().getAttributeName());

		SQLProcessor processor = new SQLProcessor(connection);
		Map<DBAttribute, Object> fillValues = new LinkedHashMap<>();
		for (ReferencePart part : ReferencePart.values()) {
			if (part == ReferencePart.branch && !context.hasBranchSupport()) {
				continue;
			}
			fillValues.put(reference.getColumn(part),
				part == ReferencePart.type && reference.isMandatory() ? "dummyTypeValue" : nullValue(part));
		}
		createColumns(log, processor, tableName, fillValues);

		createIndex(log, context.getSQLDialect(), processor, table, tableName, reference);
	}

	/**
	 * The value of a column of a reference in a row without value.
	 *
	 * @return <code>null</code>, if the column is empty.
	 */
	public static Object nullValue(ReferencePart part) {
		return switch (part) {
			case type -> null;
			case name -> IdentifierUtil.nullIdForMandatoryDatabaseColumns();
			case revision, branch -> KnowledgeReferenceStorageImpl.NULL_REPLACEMENT;
		};
	}

	private void createIndex(Log log, DBHelper sqlDialect, SQLProcessor processor, MOClass table,
			String tableName, MOReference reference) {
		MOIndex moIndex = reference.getIndex();
		if (moIndex == null) {
			return;
		}
		DBIndex index = (DBIndex) moIndex.resolve(table);
		String[] indexColumns = SchemaSetup.getIndexStrategy(table).createIndexColumns(table, index)
			.stream()
			.map(DBAttribute::getDBName)
			.toArray(String[]::new);
		String indexName = sqlDialect.qualifiedName(tableName, index.getDBName());
		try {
			processor.execute(
				addIndex(table(tableName), indexName, index.isUnique(), indexColumns));
			log.info("Created index '" + indexName + "' in table '" + tableName + "'.");
		} catch (SQLException ex) {
			log.error("Unable to create index '" + indexName + "' in table '" + tableName + "'.", ex);
		}
	}

}
