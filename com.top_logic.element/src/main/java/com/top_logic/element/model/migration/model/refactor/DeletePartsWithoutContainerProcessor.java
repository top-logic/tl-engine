/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model.refactor;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.Log;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.db.sql.SQLColumnDefinition;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.element.model.migration.InlineCompositionLinks;
import com.top_logic.element.model.migration.model.ModelDataCleanup;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.MigrationException;
import com.top_logic.model.migration.data.QualifiedTypeName;
import com.top_logic.model.migration.data.Type;

/**
 * {@link MigrationProcessor} deleting the parts of a composition that belong to no container.
 *
 * <p>
 * The container of a part is stored in a reference column of the table of the part, see
 * {@link Config#getContainer()}. A living part is deleted, if this column is empty or refers to an
 * object that does not exist any more. The part is deleted in all revisions, together with its
 * generic attribute values and the links from and to it. A column of another table that refers to it is
 * cleared, or the referring object is deleted, if the deletion policy of the column demands it. A
 * mandatory column without this policy is an error.
 * </p>
 *
 * <p>
 * Parts that are already deleted are not touched, their history is kept.
 * </p>
 *
 * <p>
 * For parts that are containers themselves, delete the outer parts first: the links of the inner
 * parts to a deleted part are deleted with it.
 * </p>
 *
 * @see InlineCompositionLinks
 */
public class DeletePartsWithoutContainerProcessor
		extends AbstractConfiguredInstance<DeletePartsWithoutContainerProcessor.Config<?>>
		implements MigrationProcessor {

	/**
	 * Configuration options for {@link DeletePartsWithoutContainerProcessor}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config<I extends DeletePartsWithoutContainerProcessor> extends PolymorphicConfiguration<I> {

		/**
		 * Tag name of {@link Config} in a migration script.
		 */
		String TAG_NAME = "delete-parts-without-container";

		/**
		 * Configuration name of {@link #getTable()}.
		 */
		String TABLE = "table";

		/**
		 * Configuration name of {@link #getType()}.
		 */
		String TYPE = "type";

		/**
		 * Configuration name of {@link #getContainer()}.
		 */
		String CONTAINER = "container";

		/**
		 * Name of the table where the parts are stored.
		 */
		@Mandatory
		@Name(TABLE)
		String getTable();

		/**
		 * The type of the parts. Parts of its sub-types are included.
		 */
		@Mandatory
		@Name(TYPE)
		QualifiedTypeName getType();

		/**
		 * Name of the {@link MOReference} of the {@link #getTable() table} that contains the
		 * container of a part.
		 */
		@Mandatory
		@Name(CONTAINER)
		String getContainer();
	}

	/**
	 * Creates a {@link DeletePartsWithoutContainerProcessor} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public DeletePartsWithoutContainerProcessor(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public void doMigration(MigrationContext context, Log log, PooledConnection connection) {
		String tableName = getConfig().getTable();
		String typeName = getConfig().getType().getName();
		MORepository repository = context.getPersistentRepository();
		if (!(repository.getTypeOrNull(tableName) instanceof MOClass table)) {
			log.info("Table '" + tableName + "' does not exist, no parts without container to delete.");
			return;
		}

		Util util = context.getSQLUtils();
		try {
			Type type = util.getTLTypeOrWarn(log, connection, getConfig().getType(),
				"Deleting parts without container of type '" + typeName + "'");
			if (type == null) {
				return;
			}

			Map<Long, List<TLID>> toDelete =
				partsWithoutContainer(util, connection, repository, table,
					util.getTransitiveSpecializations(connection, type));
			ModelDataCleanup cleanup = new ModelDataCleanup(context, log, connection);
			int cnt = 0;
			for (Entry<Long, List<TLID>> entry : toDelete.entrySet()) {
				cleanup.deleteObjects(entry.getKey().longValue(), table.getName(), entry.getValue());
				cnt += entry.getValue().size();
			}
			log.info("Deleted " + cnt + " parts of type '" + typeName + "' without a container from table '"
				+ tableName + "'.");
		} catch (SQLException | MigrationException ex) {
			log.error("Failed to delete parts of type '" + typeName + "' without a container from table '" + tableName
				+ "': " + ex.getMessage(), ex);
		}
	}

	/**
	 * The living parts without a living container, by branch.
	 */
	private Map<Long, List<TLID>> partsWithoutContainer(Util util, PooledConnection connection,
			MORepository repository, MOClass table, Set<TLID> types) throws SQLException {
		MOReference container = (MOReference) table.getAttribute(getConfig().getContainer());
		MOReference typeRef = (MOReference) table.getAttribute(PersistentObject.TYPE_REF);
		DBAttribute containerType = container.getColumn(ReferencePart.type);

		List<SQLColumnDefinition> columns = new ArrayList<>(List.of(
			util.branchColumnDef(),
			columnDef(BasicTypes.IDENTIFIER_DB_NAME),
			columnDef(container.getColumn(ReferencePart.name).getDBName())));
		if (containerType != null) {
			columns.add(columnDef(containerType.getDBName()));
		}
		CompiledStatement selectParts = query(
			select(
				columns,
				table(table.getDBMapping().getDBName()),
				and(
					eqSQL(column(BasicTypes.REV_MAX_DB_NAME), literalLong(Revision.CURRENT_REV)),
					inSet(column(typeRef.getColumn(ReferencePart.name).getDBName()), setLiteral(types, DBType.ID)))))
						.toSql(connection.getSQLDialect());

		Map<String, Map<Long, Set<TLID>>> containersByTable = new HashMap<>();
		Map<Long, List<TLID>> result = new LinkedHashMap<>();
		TLID nullId = IdentifierUtil.nullIdForMandatoryDatabaseColumns();
		List<Part> parts = new ArrayList<>();
		try (ResultSet rows = selectParts.executeQuery(connection)) {
			while (rows.next()) {
				parts.add(new Part(rows.getLong(1), IdentifierUtil.getId(rows, 2), IdentifierUtil.getId(rows, 3),
					containerType == null ? container.getMetaObject().getName() : rows.getString(4)));
			}
		}
		for (Part part : parts) {
			Long branch = Long.valueOf(part.branch());
			boolean hasContainer = part.container() != null && !nullId.equals(part.container());
			if (hasContainer) {
				Map<Long, Set<TLID>> containers = containersByTable.get(part.containerTable());
				if (containers == null) {
					containers = livingObjects(util, connection, repository, part.containerTable());
					containersByTable.put(part.containerTable(), containers);
				}
				hasContainer = containers.getOrDefault(branch, Set.of()).contains(part.container());
			}
			if (!hasContainer) {
				result.computeIfAbsent(branch, x -> new ArrayList<>()).add(part.id());
			}
		}
		return result;
	}

	/**
	 * The identifiers of the living objects in the given table, by branch.
	 */
	private static Map<Long, Set<TLID>> livingObjects(Util util, PooledConnection connection,
			MORepository repository, String tableName) throws SQLException {
		Map<Long, Set<TLID>> result = new HashMap<>();
		MetaObject type = tableName == null ? null : repository.getTypeOrNull(tableName);
		if (!(type instanceof MOClass table)) {
			return result;
		}
		CompiledStatement selectObjects = query(
			select(
				columns(
					util.branchColumnDef(),
					columnDef(BasicTypes.IDENTIFIER_DB_NAME)),
				table(table.getDBMapping().getDBName()),
				eqSQL(column(BasicTypes.REV_MAX_DB_NAME), literalLong(Revision.CURRENT_REV))))
					.toSql(connection.getSQLDialect());
		try (ResultSet rows = selectObjects.executeQuery(connection)) {
			while (rows.next()) {
				result.computeIfAbsent(Long.valueOf(rows.getLong(1)), x -> new HashSet<>())
					.add(IdentifierUtil.getId(rows, 2));
			}
		}
		return result;
	}

	/**
	 * A living part with the reference to its container.
	 *
	 * @param containerTable
	 *        Name of the table storing the container.
	 */
	private record Part(long branch, TLID id, TLID container, String containerTable) {
		// Pure value.
	}

}
