/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.top_logic.basic.Log;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.db.sql.SQLSelect;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.element.model.migration.model.refactor.LinkColumns;
import com.top_logic.element.model.migration.model.refactor.LinkToColumnMove;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.MigrationException;
import com.top_logic.model.migration.data.TypePart;

/**
 * {@link MigrationProcessor} inlining composition links from a link table to the target table.
 * 
 * @see MoveCompositionLinks
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class InlineCompositionLinks extends AbstractConfiguredInstance<InlineCompositionLinks.Config>
		implements MigrationProcessor {

	private static final String LINK = "l";

	private static final String CONTAINER = "c";

	private static final String PART_TABLE = "partTable";

	/**
	 * Configuration of {@link InlineCompositionLinks}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	@TagName("inline-composition-links")
	public interface Config extends AbstractMoveCompositionLinks.Config<InlineCompositionLinks> {

		/**
		 * Name of the {@link MOReference} that contains the container element.
		 */
		@Mandatory
		String getContainer();

		/**
		 * Name of the {@link MOReference} that contains the composition reference.
		 */
		@Nullable
		String getContainerReference();

		/**
		 * Name of the {@link DBType#INT int} attribute containing the sort order of the element in
		 * its container.
		 */
		@Nullable
		String getContainerOrder();

	}

	/**
	 * Creates a new {@link InlineCompositionLinks} from the given configuration.
	 * 
	 * @param context
	 *        {@link InstantiationContext} to instantiate sub configurations.
	 * @param config
	 *        Configuration for this {@link InlineCompositionLinks}.
	 */
	public InlineCompositionLinks(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public void doMigration(MigrationContext context, Log log, PooledConnection connection) {
		try {
			moveLinks(context, log, connection);
		} catch (SQLException | IOException | MigrationException ex) {
			log.error("Failed to inline the links of the composition '" + getConfig().getReference().getName() + "'.",
				ex);
		}
	}

	private void moveLinks(MigrationContext context, Log log, PooledConnection connection)
			throws SQLException, IOException, MigrationException {
		Util util = context.getSQLUtils();
		TypePart composition = util.getTLTypePartOrFail(connection, getConfig().getReference());
		Set<TLID> containerTypes = util.getTransitiveSpecializations(connection, composition.getOwner());
		MORepository tables = context.getPersistentRepository();
		MOClass linkTable = (MOClass) tables.getMetaObject(getConfig().getSourceTable());
		Set<String> partTables =
			partTables(connection, tables, linkTable, composition.getDefinition(), containerTypes);
		log.info("Moving the links of the composition '" + getConfig().getReference().getName() + "' from the table '"
			+ getConfig().getSourceTable() + "' to the tables of the parts " + partTables + ".");
		for (String partTable : partTables) {
			MOStructure table = (MOStructure) tables.getMetaObject(partTable);
			LinkColumns target = LinkColumns.ofContainer(table, getConfig().getContainer(),
				getConfig().getContainerReference(), getConfig().getContainerOrder());
			LinkToColumnMove move = new LinkToColumnMove(context, log, connection, table, linkTable, true,
				List.of(composition.getDefinition()),
				(type, link) -> containerTypes.contains(link.getOtherType()) ? target : null);
			move.loadOtherTypes(tables);
			move.move();
		}
	}

	/**
	 * The tables of the parts in containers of the given types.
	 *
	 * <p>
	 * The links of all references with the same definition are stored with the identifier of this
	 * definition. The parts of other containers may be stored in tables without container columns.
	 * </p>
	 */
	private static Set<String> partTables(PooledConnection connection, MORepository tables, MOClass linkTable,
			TLID definition, Set<TLID> containerTypes) throws SQLException {
		MOReference container = (MOReference) linkTable.getAttribute(DBKnowledgeAssociation.REFERENCE_SOURCE_NAME);
		MOReference part = (MOReference) linkTable.getAttribute(DBKnowledgeAssociation.REFERENCE_DEST_NAME);
		MOReference reference = (MOReference) linkTable.getAttribute(ApplicationObjectUtil.META_ATTRIBUTE_ATTR);
		String linkTableName = linkTable.getDBMapping().getDBName();
		String containerTypeColumn = container.getColumn(ReferencePart.type).getDBName();
		String definitionColumn = reference.getColumn(ReferencePart.name).getDBName();

		Set<String> containerTables = readNames(connection, selectDistinct(
			columns(columnDef(containerTypeColumn)),
			table(linkTableName),
			eqSQL(column(definitionColumn), literal(DBType.ID, definition))));

		Set<String> result = new TreeSet<>();
		for (String containerTable : containerTables) {
			if (!(tables.getTypeOrNull(containerTable) instanceof MOStructure table)
				|| !(table.getAttributeOrNull(PersistentObject.TYPE_REF) instanceof MOReference type)) {
				continue;
			}
			result.addAll(readNames(connection, selectDistinct(
				columns(columnDef(part.getColumn(ReferencePart.type).getDBName(), LINK, PART_TABLE)),
				innerJoin(
					table(linkTableName, LINK),
					table(table.getDBMapping().getDBName(), CONTAINER),
					eqSQL(
						column(LINK, container.getColumn(ReferencePart.name).getDBName()),
						column(CONTAINER, BasicTypes.IDENTIFIER_DB_NAME))),
				and(
					eqSQL(column(LINK, definitionColumn), literal(DBType.ID, definition)),
					eqSQL(column(LINK, containerTypeColumn), literalString(containerTable)),
					inSet(column(CONTAINER, type.getColumn(ReferencePart.name).getDBName()), containerTypes,
						DBType.ID)))));
		}
		return result;
	}

	private static Set<String> readNames(PooledConnection connection, SQLSelect select) throws SQLException {
		Set<String> result = new TreeSet<>();
		try (ResultSet rows = query(select).toSql(connection.getSQLDialect()).executeQuery(connection)) {
			while (rows.next()) {
				result.add(rows.getString(1));
			}
		}
		return result;
	}

}
