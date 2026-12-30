/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.Log;
import com.top_logic.basic.TLID;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.db.sql.SQLSelect;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.DeletionPolicy;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.service.db2.ItemTables;
import com.top_logic.knowledge.service.db2.NullReference;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.xml.annotation.InlineReferences;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.BranchIdType;
import com.top_logic.model.migration.data.TypePart;

/**
 * Deletes the data that belongs to model elements and objects removed by a migration.
 *
 * <p>
 * The values of references are stored in the link tables, the tables derived from
 * {@link ApplicationObjectUtil#WRAPPER_ATTRIBUTE_ASSOCIATION_BASE}. A migration does not know, in
 * which of these tables a reference stores its values. Therefore, all link tables of the
 * {@link MigrationContext#getPersistentRepository() stored schema} are cleaned. Values of references
 * that are {@link InlineReferences stored in columns} of the objects are cleared.
 * </p>
 */
public class ModelDataCleanup {

	private static final String OBJECTS_ALIAS = "obj";

	private final MigrationContext _context;

	private final Log _log;

	private final PooledConnection _connection;

	private final Util _util;

	private MORepository _repository;

	private List<MOClass> _linkTables;

	private ItemTables _itemTables;

	private final Map<String, Set<String>> _existingColumns = new HashMap<>();

	/**
	 * Creates a {@link ModelDataCleanup}.
	 *
	 * @param context
	 *        The context of the running migration.
	 * @param log
	 *        Receives information about the deleted rows.
	 * @param connection
	 *        The connection to the database to migrate.
	 */
	public ModelDataCleanup(MigrationContext context, Log log, PooledConnection connection) {
		_context = context;
		_log = log;
		_connection = connection;
		_util = context.getSQLUtils();
	}

	/**
	 * Deletes the values of the references among the given (already deleted) model parts.
	 *
	 * <p>
	 * Only references that are their own definition store values. Values of an overriding
	 * reference are stored with the identifier of its definition. All other parts are ignored.
	 * </p>
	 *
	 * @param branch
	 *        The branch in which the parts are deleted.
	 * @param parts
	 *        The deleted model parts.
	 */
	public void deleteReferenceValues(long branch, Collection<? extends TypePart> parts) throws SQLException {
		Set<TLID> references = parts.stream()
			.filter(part -> part.getKind() == TypePart.Kind.REFERENCE)
			.filter(part -> part.getID().equals(part.getDefinition()))
			.map(BranchIdType::getID)
			.collect(Collectors.toSet());
		if (references.isEmpty()) {
			return;
		}

		for (MOClass linkTable : linkTables()) {
			MOReference attributeRef = (MOReference) linkTable.getAttribute(ApplicationObjectUtil.META_ATTRIBUTE_ATTR);
			CompiledStatement delete = query(
				delete(
					table(linkTable.getDBMapping().getDBName()),
					and(
						eqBranch(branch),
						inSet(
							column(attributeRef.getColumn(ReferencePart.name).getDBName()),
							setLiteral(references, DBType.ID))))).toSql(_connection.getSQLDialect());

			int deletedRows = delete.executeUpdate(_connection);
			if (deletedRows > 0) {
				_context.invalidateXRef(linkTable);
				_log.info("Deleted " + deletedRows + " values of deleted references from table '"
					+ linkTable.getName() + "'.");
			}
		}
		new InlineReferenceMigration(_context, _log, _connection).deleteReferences(branch,
			parts.stream().filter(part -> references.contains(part.getID())).toList());
		// The stored schema was updated.
		_repository = null;
		_linkTables = null;
		_itemTables = null;
		_existingColumns.clear();
	}

	/**
	 * Deletes the objects of the given types stored in the given table, together with the values of
	 * their dynamic attributes in all {@link Util#getFlexTables(PooledConnection) tables storing such
	 * values} and all links from or to these objects. The columns that refer to them are treated as
	 * described at {@link #deleteObjects(long, String, Collection)}.
	 *
	 * <p>
	 * If the {@link MigrationContext#getPersistentRepository() stored schema} has no table with the
	 * given name, no object of this table exists. Then all values of dynamic attributes stored for
	 * this table and all links whose polymorphic end points to this table are deleted, because they
	 * belong to no existing object. The polymorphic columns of other tables that point to this table
	 * are treated in the same way as those pointing to deleted objects.
	 * </p>
	 *
	 * @param branch
	 *        The branch in which the objects are deleted.
	 * @param typeTableName
	 *        The name of the table in which the objects are stored.
	 * @param types
	 *        Identifiers of the types whose instances are deleted.
	 * @return The number of deleted rows in the given table.
	 */
	public int deleteInstances(long branch, String typeTableName, Collection<TLID> types) throws SQLException {
		if (types.isEmpty()) {
			return 0;
		}
		MetaObject type = repository().getTypeOrNull(typeTableName);
		if (!(type instanceof MOClass)) {
			deleteDataOfMissingTable(branch, typeTableName);
			return 0;
		}
		MOClass typeTable = (MOClass) type;
		MOReference typeRef = (MOReference) typeTable.getAttribute(PersistentObject.TYPE_REF);
		String typeColumn = typeRef.getColumn(ReferencePart.name).getDBName();
		String typeTableDBName = typeTable.getDBMapping().getDBName();
		SQLExpression objects = inSet(column(typeColumn), setLiteral(types, DBType.ID));
		// The derived table allows to update the table of the objects itself. MySQL requires that it
		// is not merged into the statement, therefore its rows are distinct.
		Function<String, SQLExpression> objectMatch = idColumn -> inSetSelect(
			column(idColumn),
			select(columns(columnDef(BasicTypes.IDENTIFIER_DB_NAME)),
				subQuery(selectObjects(branch, typeTableDBName, objects), OBJECTS_ALIAS)));

		return deleteObjects(branch, typeTable, objectMatch, objects);
	}

	/**
	 * Deletes the objects with the given identifiers from the given table in all their revisions,
	 * together with the values of their dynamic attributes and all links from or to these objects.
	 *
	 * <p>
	 * A column that refers to a deleted object is cleared, together with the other columns that store
	 * the same {@link InlineReferences reference}. If the column has the
	 * {@link DeletionPolicy#DELETE_REFERER deletion policy "delete-referer"}, the referring object is
	 * deleted as well, provided that its last state refers to the deleted object. If only former states
	 * do, the object stays: In these states, the column is cleared, or the state is deleted, if the
	 * column is mandatory.
	 * </p>
	 *
	 * <p>
	 * It is an error, if a mandatory column without this deletion policy refers to a deleted object.
	 * </p>
	 *
	 * @param branch
	 *        The branch in which the objects are deleted.
	 * @param tableName
	 *        The name of the table in which the objects are stored. If the
	 *        {@link MigrationContext#getPersistentRepository() stored schema} has no such table,
	 *        only the values, links and references left behind by the objects are deleted.
	 * @param ids
	 *        Identifiers of the objects to delete.
	 * @return The number of deleted rows in the given table.
	 *
	 * @see #deleteInstances(long, String, Collection)
	 */
	public int deleteObjects(long branch, String tableName, Collection<TLID> ids) throws SQLException {
		MOClass table = repository().getTypeOrNull(tableName) instanceof MOClass type ? type : null;
		int result = 0;
		Iterator<List<TLID>> chunks =
			CollectionUtil.chunk(_connection.getSQLDialect().getMaxSetSize(), ids.iterator());
		while (chunks.hasNext()) {
			List<TLID> chunk = chunks.next();
			Function<String, SQLExpression> objectMatch =
				idColumn -> inSet(column(idColumn), setLiteral(chunk, DBType.ID));
			if (table == null) {
				deleteFlexData(branch, tableName, objectMatch);
				deleteLinks(branch, null, tableName, objectMatch);
				deleteReferers(branch, tableName, clearReferences(branch, null, tableName, objectMatch));
			} else {
				result += deleteObjects(branch, table, objectMatch, objectMatch.apply(BasicTypes.IDENTIFIER_DB_NAME));
			}
		}
		return result;
	}

	/**
	 * Deletes objects with the values of their dynamic attributes and links.
	 *
	 * @param objectMatch
	 *        Function creating the condition selecting the objects, given the name of a column with
	 *        their identifier.
	 * @param rowMatch
	 *        The condition selecting the rows of the objects in the given table.
	 */
	private int deleteObjects(long branch, MOClass typeTable, Function<String, SQLExpression> objectMatch,
			SQLExpression rowMatch) throws SQLException {
		// Flex attributes and links must be deleted before the objects, because the objects to
		// delete may be selected through the table of the objects.
		deleteFlexData(branch, typeTable.getName(), objectMatch);
		deleteLinks(branch, typeTable, typeTable.getName(), objectMatch);
		Map<MOClass, Set<TLID>> referers = clearReferences(branch, typeTable, typeTable.getName(), objectMatch);

		CompiledStatement deleteObjects = query(
			delete(
				table(typeTable.getDBMapping().getDBName()),
				and(
					eqBranch(branch),
					rowMatch))).toSql(_connection.getSQLDialect());
		int deletedObjects = deleteObjects.executeUpdate(_connection);
		if (deletedObjects > 0) {
			_context.invalidateXRef(typeTable);
		}

		// The rows of the objects are gone, therefore objects referring to each other are no problem.
		deleteReferers(branch, typeTable.getName(), referers);
		return deletedObjects;
	}

	private void deleteReferers(long branch, String typeTableName, Map<MOClass, Set<TLID>> referers)
			throws SQLException {
		for (Entry<MOClass, Set<TLID>> entry : referers.entrySet()) {
			MOClass refererTable = entry.getKey();
			_log.info("Deleting " + entry.getValue().size() + " objects of table '" + refererTable.getName()
				+ "' that refer to a deleted object of table '" + typeTableName + "'.");
			deleteObjects(branch, refererTable.getName(), entry.getValue());
		}
	}

	/**
	 * Clears the columns that refer to objects that are about to be deleted.
	 *
	 * <p>
	 * The {@link #linkTables() link tables} are not considered. A reference of the stored schema is
	 * skipped, if the database does not have its columns: The stored schema of an old database may
	 * differ from its tables until a migration corrects it.
	 * </p>
	 *
	 * @param typeTable
	 *        The table of the objects, <code>null</code> if the stored schema has no such table.
	 * @param objectMatch
	 *        Function creating the condition selecting the objects, given the name of the column
	 *        referencing the object.
	 * @return The objects to delete together with the referenced objects, by their table.
	 */
	private Map<MOClass, Set<TLID>> clearReferences(long branch, MOClass typeTable, String typeTableName,
			Function<String, SQLExpression> objectMatch) throws SQLException {
		Map<MOClass, Set<TLID>> result = new LinkedHashMap<>();
		InlineReferenceMigration inlineReferences = new InlineReferenceMigration(_context, _log, _connection);
		for (ItemTables.Table table : itemTables().getItemTables()) {
			if (linkTables().contains(table.getType())) {
				continue;
			}
			for (ItemTables.Reference reference : table.getReferences()) {
				SQLExpression typeMatch = typeMatch(reference.getReference(), typeTable, typeTableName);
				if (typeMatch == null || !hasColumns(table, reference)) {
					continue;
				}
				SQLExpression rowMatch = and(
					eqBranch(branch),
					typeMatch,
					objectMatch.apply(reference.getIdColumn().getDBName()));
				Map<TLID, Long> referers = lastRevisions(table, rowMatch);
				if (referers.isEmpty()) {
					continue;
				}
				if (reference.getReference().getDeletionPolicy() == DeletionPolicy.DELETE_REFERER) {
					Set<TLID> toDelete = lastStateMatches(branch, table, referers);
					if (!toDelete.isEmpty()) {
						result.computeIfAbsent(table.getType(), x -> new LinkedHashSet<>()).addAll(toDelete);
					}
					if (toDelete.size() == referers.size()) {
						continue;
					}
					if (reference.isMandatory()) {
						deleteStates(table, reference, typeTableName, rowMatch);
						continue;
					}
				} else if (reference.isMandatory()) {
					_log.error("Cannot delete objects of table '" + typeTableName + "': The mandatory column '"
						+ reference.getName() + "' of table '" + table.getType().getName() + "' refers to them in "
						+ referers.size() + " objects.");
					continue;
				}
				if (!inlineReferences.clearColumn(branch, table.getType().getName(), reference.getName(), rowMatch)) {
					clearColumn(table, reference, typeTableName, rowMatch);
				}
			}
		}
		return result;
	}

	private boolean hasColumns(ItemTables.Table table, ItemTables.Reference reference) throws SQLException {
		Set<String> existing = _existingColumns.get(table.getDBName());
		if (existing == null) {
			existing = DBSchemaUtils.existingColumns(_connection, _connection.getSQLDialect(), table.getDBName());
			_existingColumns.put(table.getDBName(), existing);
		}
		for (DBAttribute column : reference.getReference().getDbMapping()) {
			if (!existing.contains(column.getDBName())) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The last revision of the matching rows of each object in the given table.
	 */
	private Map<TLID, Long> lastRevisions(ItemTables.Table table, SQLExpression rowMatch) throws SQLException {
		CompiledStatement select = query(
			select(
				columns(
					columnDef(table.getIdentifier().getDBName()),
					columnDef(table.getRevMax().getDBName())),
				table(table.getDBName()),
				rowMatch)).toSql(_connection.getSQLDialect());
		Map<TLID, Long> result = new LinkedHashMap<>();
		try (ResultSet rows = select.executeQuery(_connection)) {
			while (rows.next()) {
				result.merge(IdentifierUtil.getId(rows, 1), Long.valueOf(rows.getLong(2)), Math::max);
			}
		}
		return result;
	}

	/**
	 * The objects that have no row after the given revision.
	 *
	 * @param revisions
	 *        A revision for each object to check.
	 */
	private Set<TLID> lastStateMatches(long branch, ItemTables.Table table, Map<TLID, Long> revisions)
			throws SQLException {
		Set<TLID> result = new LinkedHashSet<>();
		Iterator<List<TLID>> chunks =
			CollectionUtil.chunk(_connection.getSQLDialect().getMaxSetSize(), revisions.keySet().iterator());
		while (chunks.hasNext()) {
			lastRevisions(table, and(
				eqBranch(branch),
				inSet(column(table.getIdentifier().getDBName()), setLiteral(chunks.next(), DBType.ID))))
					.forEach((id, last) -> {
						if (last.equals(revisions.get(id))) {
							result.add(id);
						}
					});
		}
		return result;
	}

	private void deleteStates(ItemTables.Table table, ItemTables.Reference reference, String typeTableName,
			SQLExpression rowMatch) throws SQLException {
		int deletedRows = query(delete(table(table.getDBName()), rowMatch))
			.toSql(_connection.getSQLDialect()).executeUpdate(_connection);
		_context.invalidateXRef(table.getType());
		_log.info("Deleted " + deletedRows + " states in table '" + table.getType().getName()
			+ "' whose mandatory column '" + reference.getName() + "' refers to a deleted object of table '"
			+ typeTableName + "'.");
	}

	private void clearColumn(ItemTables.Table table, ItemTables.Reference reference, String typeTableName,
			SQLExpression rowMatch) throws SQLException {
		NullReference noValue = NullReference.create(reference);
		int clearedRows =
			query(update(table(table.getDBName()), rowMatch, noValue.getColumnNames(), noValue.getValues()))
				.toSql(_connection.getSQLDialect()).executeUpdate(_connection);
		_log.info("Cleared column '" + reference.getName() + "' in " + clearedRows + " rows of table '"
			+ table.getType().getName() + "' that refer to a deleted object of table '" + typeTableName + "'.");
	}

	/**
	 * Deletes the values of the dynamic attributes of objects in all branches.
	 *
	 * @param table
	 *        The table of the objects.
	 * @param objects
	 *        The condition on the rows of the given table selecting the objects.
	 */
	public void deleteValues(MOStructure table, SQLExpression objects) throws SQLException {
		String tableDBName = table.getDBMapping().getDBName();
		List<Long> branches = new ArrayList<>();
		CompiledStatement selectBranches = query(
			selectDistinct(columns(_util.branchColumnDef()), table(tableDBName), objects))
				.toSql(_connection.getSQLDialect());
		try (ResultSet rows = selectBranches.executeQuery(_connection)) {
			while (rows.next()) {
				branches.add(Long.valueOf(rows.getLong(1)));
			}
		}
		for (Long branch : branches) {
			deleteFlexData(branch.longValue(), table.getName(), idColumn -> inSetSelect(
				column(idColumn),
				selectObjects(branch.longValue(), tableDBName, objects)));
		}
	}

	/**
	 * Deletes the values of dynamic attributes and links left behind by the objects of a table that
	 * is not part of the stored schema.
	 */
	private void deleteDataOfMissingTable(long branch, String typeTableName) throws SQLException {
		Function<String, SQLExpression> anyObject = idColumn -> literalTrueLogical();
		int deletedFlexData = deleteFlexData(branch, typeTableName, anyObject);
		int deletedLinks = deleteLinks(branch, null, typeTableName, anyObject);
		deleteReferers(branch, typeTableName, clearReferences(branch, null, typeTableName, anyObject));
		_log.info("No table '" + typeTableName + "' in the stored schema, deleted " + deletedFlexData
			+ " flex attribute values and " + deletedLinks + " links of its objects.");
	}

	/**
	 * Deletes the values of dynamic attributes of objects in the given table from all
	 * {@link Util#getFlexTables(PooledConnection) tables storing such values}.
	 *
	 * @param objectMatch
	 *        Function creating the condition selecting the objects whose values are deleted, given
	 *        the name of the identifier column.
	 * @return The number of deleted rows.
	 */
	private int deleteFlexData(long branch, String typeTableName, Function<String, SQLExpression> objectMatch)
			throws SQLException {
		int deletedFlexData = 0;
		for (String flexTable : Util.getFlexTables(_connection)) {
			CompiledStatement deleteFlexData = query(
				delete(
					table(flexTable),
					and(
						eqBranch(AbstractFlexDataManager.BRANCH_DBNAME, branch),
						eqSQL(
							column(AbstractFlexDataManager.TYPE_DBNAME),
							literal(DBType.STRING, typeTableName)),
						objectMatch.apply(AbstractFlexDataManager.IDENTIFIER_DBNAME))))
							.toSql(_connection.getSQLDialect());
			deletedFlexData += deleteFlexData.executeUpdate(_connection);
		}
		_log.info("Deleted " + deletedFlexData + " flex attribute values of objects in table '" + typeTableName
			+ "'.");
		return deletedFlexData;
	}

	/**
	 * Deletes all links from or to objects in the given table.
	 *
	 * @param typeTable
	 *        The table of the objects, <code>null</code> if the stored schema has no such table.
	 * @param objectMatch
	 *        Function creating the condition selecting the objects whose links are deleted, given
	 *        the name of the column referencing the object.
	 * @return The number of deleted rows.
	 */
	private int deleteLinks(long branch, MOClass typeTable, String typeTableName,
			Function<String, SQLExpression> objectMatch) throws SQLException {
		int result = 0;
		for (MOClass linkTable : linkTables()) {
			for (String end : new String[] { DBKnowledgeAssociation.REFERENCE_SOURCE_NAME,
				DBKnowledgeAssociation.REFERENCE_DEST_NAME }) {
				result += deleteLinks(branch, linkTable, (MOReference) linkTable.getAttribute(end), typeTable,
					typeTableName, objectMatch);
			}
		}
		return result;
	}

	private int deleteLinks(long branch, MOClass linkTable, MOReference end, MOClass typeTable,
			String typeTableName, Function<String, SQLExpression> objectMatch) throws SQLException {
		SQLExpression typeMatch = typeMatch(end, typeTable, typeTableName);
		if (typeMatch == null) {
			return 0;
		}

		CompiledStatement delete = query(
			delete(
				table(linkTable.getDBMapping().getDBName()),
				and(
					eqBranch(branch),
					typeMatch,
					objectMatch.apply(end.getColumn(ReferencePart.name).getDBName()))))
						.toSql(_connection.getSQLDialect());
		int deletedRows = delete.executeUpdate(_connection);
		if (deletedRows > 0) {
			_context.invalidateXRef(linkTable);
			_log.info("Deleted " + deletedRows + " links in table '" + linkTable.getName() + "' whose '"
				+ end.getName() + "' is a deleted object of table '" + typeTableName + "'.");
		}
		return deletedRows;
	}

	/**
	 * The condition that the given reference points to the given table.
	 *
	 * @param typeTable
	 *        The table, <code>null</code> if the stored schema has no table with the given name.
	 * @return <code>null</code>, if the reference can not point to the given table.
	 */
	private static SQLExpression typeMatch(MOReference reference, MOClass typeTable, String typeTableName) {
		DBAttribute typeColumn = reference.getColumn(ReferencePart.type);
		if (typeColumn == null) {
			// Monomorphic reference.
			if (typeTable == null || !typeTable.isSubtypeOf(reference.getMetaObject())) {
				return null;
			}
			return literalTrueLogical();
		}
		return eqSQL(
			column(typeColumn.getDBName()),
			literal(DBType.STRING, typeTableName));
	}

	private SQLSelect selectObjects(long branch, String tableDBName, SQLExpression objects) {
		return selectDistinct(
			columns(columnDef(BasicTypes.IDENTIFIER_DB_NAME)),
			table(tableDBName),
			and(
				eqBranch(branch),
				objects));
	}

	private SQLExpression eqBranch(long branch) {
		return eqBranch(BasicTypes.BRANCH_DB_NAME, branch);
	}

	private SQLExpression eqBranch(String branchColumn, long branch) {
		if (!_util.hasBranches()) {
			return literalTrueLogical();
		}
		return eqSQL(column(branchColumn), literalLong(branch));
	}

	private MORepository repository() {
		if (_repository == null) {
			_repository = _context.getPersistentRepository();
		}
		return _repository;
	}

	private ItemTables itemTables() {
		if (_itemTables == null) {
			_itemTables = new ItemTables(repository());
		}
		return _itemTables;
	}

	/**
	 * All concrete tables storing values of references.
	 */
	private List<MOClass> linkTables() {
		if (_linkTables == null) {
			List<MOClass> result = new ArrayList<>();
			MetaObject base = repository().getTypeOrNull(ApplicationObjectUtil.WRAPPER_ATTRIBUTE_ASSOCIATION_BASE);
			if (base != null) {
				for (MetaObject type : repository().getMetaObjects()) {
					if (!(type instanceof MOClass)) {
						continue;
					}
					MOClass table = (MOClass) type;
					if (table.isAbstract() || !table.isSubtypeOf(base)) {
						continue;
					}
					result.add(table);
				}
			}
			_linkTables = result;
		}
		return _linkTables;
	}

}
