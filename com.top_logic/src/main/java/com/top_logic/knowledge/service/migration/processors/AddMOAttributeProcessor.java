/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration.processors;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Log;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.db.sql.SQLTable;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.schema.config.MetaObjectName;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.knowledge.objects.meta.DefaultMOFactory;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;

/**
 * {@link MigrationProcessor} to add {@link MOReference} to a persistent object type.
 */
public abstract class AddMOAttributeProcessor
		extends AbstractConfiguredInstance<AddMOAttributeProcessor.Config<?>>
		implements MigrationProcessor {

	/**
	 * Configuration options for {@link AddMOAttributeProcessor}.
	 */
	@Abstract
	public interface Config<I extends AddMOAttributeProcessor> extends PolymorphicConfiguration<I> {

		/**
		 * The attribute to add to {@link #getTable()}.
		 */
		@Abstract
		@Hidden
		AttributeConfig getAttribute();

		/**
		 * Name of the attribute before which the {@link #getAttribute() attribute} must be
		 * inserted. If <code>null</code>, the attribute is added to the end of the attributes list.
		 */
		@Nullable
		String getBefore();

		/**
		 * Name of the {@link MetaObject} to which the {@link #getAttribute()} is added.
		 */
		@Mandatory
		String getTable();

		/**
		 * Whether to adjust the persistent schema stored in the database.
		 */
		@BooleanDefault(true)
		boolean getUpdateSchema();

		/**
		 * Whether to adjust the actual tables in the database.
		 */
		@BooleanDefault(true)
		boolean getUpdateData();
	}

	/**
	 * Creates a {@link AddMOAttributeProcessor} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public AddMOAttributeProcessor(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public void doMigration(MigrationContext context, Log log, PooledConnection connection) {
		Config<?> config = getConfig();
		
		SchemaConfiguration currentSchema = context.getPersistentSchema();
		Map<String, MetaObjectName> currentTypes = currentSchema.getMetaObjects().getTypes();
		MetaObjectName mo = currentTypes.get(config.getTable());
		if (mo == null) {
			log.info("Table '" + config.getTable() + "' does not exist, skipping addition of attribute '"
				+ config.getAttribute().getAttributeName() + "'.", Log.WARN);
			return;
		}
		if (!(mo instanceof MetaObjectConfig)) {
			log.error("Table '" + config.getTable() + "' is not a table definition.");
			return;
		}
		MetaObjectConfig tableDefinition = (MetaObjectConfig) mo;
		if (!addNewAttribute(log, tableDefinition)) {
			// The table already has the attribute, its columns exist.
			return;
		}
		
		SchemaSetup setup = new SchemaSetup(instantiationContext(), currentSchema);
		MORepository allTypes = setup.createMORepository(context.getSQLDialect(), DefaultMOFactory.INSTANCE);

		if (config.getUpdateData()) {
			AttributeConfig attribute = config.getAttribute();
			String attributeName = attribute.getAttributeName();
			
			Set<MOClass> forUpdate = getTablesForUpdate(allTypes);
			for (MOClass tableForUpdate : forUpdate) {
				if (tableForUpdate.isAbstract()) {
					log.info("Skipping abstract table '" + tableForUpdate.getName() + "'.");
					continue;
				}
				log.info("Adding attribute '" + attributeName + "' to table '" + tableForUpdate.getName() + "'.");
				updateDatabaseTable(context, log, connection, tableForUpdate);
			}
			
			if (attribute.isMandatory()) {
				log.info("Note: Attribute '" + attributeName + "' is mandatory. Existing rows in table '"
						+ tableDefinition.getObjectName() + "' are filled with dummy values!");
			}
		}

		if (config.getUpdateSchema()) {
			updateStoredSchema(log, connection, currentSchema);
		}
	}

	/**
	 * Updates the given database table.
	 * 
	 * @param table
	 *        Inherited subtype of {@link Config#getTable()}.
	 */
	protected abstract void updateDatabaseTable(MigrationContext context, Log log, PooledConnection connection,
			MOClass table);

	/**
	 * Collect all {@link MetaObject} to update: Not only the configured type, but also all subtypes
	 * need to get the new columns.
	 */
	private Set<MOClass> getTablesForUpdate(MORepository allTypes) {
		MOClass commonSuperType = (MOClass) allTypes.getMetaObject(getConfig().getTable());
		Set<MOClass> forUpdate = new LinkedHashSet<>();
		forUpdate.add(commonSuperType);
		while (true) {
			boolean breakLoop = true;
			for (MetaObject clazz : allTypes.getMetaObjects()) {
				if (clazz instanceof MOClass) {
					MOClass superClass = ((MOClass) clazz).getSuperclass();
					if (forUpdate.contains(superClass)) {
						// clazz must be processed
						boolean newlyScheduled = forUpdate.add((MOClass) clazz);
						if (newlyScheduled) {
							breakLoop = false;
						}
					}
				}
			}
			if (breakLoop) {
				break;
			}
		}
		return forUpdate;
	}

	/**
	 * Stores the given schema as new base-line to the database.
	 */
	public static void updateStoredSchema(Log log, PooledConnection connection, SchemaConfiguration currentSchema) {
		try {
			KBSchemaUtil.storeSchema(connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME, currentSchema);
			log.info("Updated persistent application schema.");
		} catch (SQLException ex) {
			log.error("Unable to update persistent application schema.", ex);
		}
	}

	/**
	 * Adds the new attribute to the given table definition.
	 * 
	 * @return Whether the attribute was added, <code>false</code> when the table definition already
	 *         has an attribute of this name.
	 */
	private boolean addNewAttribute(Log log, MetaObjectConfig tableDefinition) {
		AttributeConfig newAttribute = TypedConfiguration.copy(getConfig().getAttribute());

		String newAttributeName = newAttribute.getAttributeName();
		List<AttributeConfig> attributes = tableDefinition.getAttributes();
		Optional<AttributeConfig> existing =
			attributes.stream().filter(a -> a.getAttributeName().equals(newAttributeName)).findAny();
		if (existing.isPresent()) {
			log.info("Attribute '" + newAttributeName
				+ "' already present in table definition, skipping addition. Existing: " + existing.get());
			return false;
		}

		String beforeAttr = getConfig().getBefore();
		if (beforeAttr != null) {
			int beforeIndex = -1;
			for (int i = 0; i < attributes.size(); i++) {
				if (beforeAttr.equals(attributes.get(i).getAttributeName())) {
					beforeIndex = i;
					break;
				}
			}
			if (beforeIndex == -1) {
				log.info("No attribute '" + beforeAttr + "' found in '" + tableDefinition.getObjectName() + "'. Add '"
						+ newAttribute.getAttributeName() + "' at the end.",
					Protocol.WARN);
				beforeIndex = attributes.size();
			}
			attributes.add(beforeIndex, newAttribute);
		} else {
			attributes.add(newAttribute);
		}
		return true;
	}

	private InstantiationContext instantiationContext() {
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY;
	}

	/**
	 * Creates new columns for the given {@link DBAttribute}s.
	 *
	 * <p>
	 * The columns are created without a database default: Each column is first added as nullable
	 * column, existing rows are filled with the given value in a single <code>UPDATE</code>, and
	 * afterwards mandatory columns are made mandatory. This way, the result equals a column of a
	 * newly created table.
	 * </p>
	 *
	 * @param fillValues
	 *        The columns to create, mapped to the value existing rows are filled with, or
	 *        <code>null</code> if existing rows keep <code>null</code>.
	 */
	public static void createColumns(Log log, SQLProcessor processor, String tableName,
			Map<DBAttribute, Object> fillValues) {
		SQLTable table = table(tableName);
		List<DBColumn> columns = new ArrayList<>();
		List<String> fillColumns = new ArrayList<>();
		List<SQLExpression> fillExpressions = new ArrayList<>();
		for (Entry<DBAttribute, Object> entry : fillValues.entrySet()) {
			DBAttribute attribute = entry.getKey();
			if (attribute == null) {
				continue;
			}
			DBColumn column = SchemaSetup.createColumn(attribute);
			columns.add(column);
			Object fillValue = entry.getValue();
			if (fillValue != null) {
				fillColumns.add(column.getDBName());
				fillExpressions.add(literal(column.getType(), fillValue));
			}
		}

		String currentStep = null;
		try {
			for (DBColumn column : columns) {
				currentStep = "create column '" + column.getDBName() + "'";
				processor.execute(addColumn(table, column).setMandatory(false));
				log.info("Created column '" + column.getDBName() + "' in table '" + tableName + "'.");
			}
			if (!fillColumns.isEmpty()) {
				currentStep = "fill columns " + fillColumns;
				int rows = processor.execute(update(table, literalTrueLogical(), fillColumns, fillExpressions));
				log.info("Filled columns " + fillColumns + " of " + rows + " rows in table '" + tableName + "'.");
			}
			for (DBColumn column : columns) {
				if (!column.isMandatory()) {
					continue;
				}
				currentStep = "make column '" + column.getDBName() + "' mandatory";
				processor.execute(modifyColumnMandatory(table, column));
			}
		} catch (SQLException ex) {
			log.error("Unable to " + currentStep + " in table '" + tableName + "'.", ex);
		}
	}

}
