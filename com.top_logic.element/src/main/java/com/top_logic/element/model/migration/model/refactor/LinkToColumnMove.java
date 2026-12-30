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
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.Log;
import com.top_logic.basic.TLID;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.db.sql.SQLColumnDefinition;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.element.meta.kbbased.storage.LinkStorage;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLReference;

/**
 * Move of the links of references to columns of the objects at one end of the links.
 *
 * <p>
 * The columns are part of the table of the source objects, if each object has at most one link, or
 * of the table of the target objects, if each target has at most one container.
 * </p>
 *
 * @see LinkColumns
 */
public class LinkToColumnMove extends ValuesToColumnsMove {

	/**
	 * The link between two objects from the view of the object that stores it.
	 *
	 * @param definition
	 *        The identifier of the {@link TLReference#getDefinition() definition} of the reference.
	 * @param type
	 *        The table of the object at the other end.
	 * @param id
	 *        The identifier of the object at the other end.
	 * @param revision
	 *        The referenced revision of the object at the other end, {@link Revision#CURRENT_REV} for
	 *        the current one.
	 * @param branch
	 *        The branch of the object at the other end.
	 * @param order
	 *        The position of the link in an ordered reference, or <code>null</code>.
	 */
	public record Link(TLID definition, String type, TLID id, long revision, long branch, Integer order) {
		// Pure data.
	}

	/**
	 * A version of a link.
	 */
	public static final class LinkValue extends SourceValue {

		private final TLID _linkId;

		private TLID _otherType;

		LinkValue(long branch, TLID objectId, TLID linkId, long revMin, long revMax, Link link) {
			super(branch, objectId, IdentifierUtil.toExternalForm(link.definition()), revMin, revMax);
			setValue(link);
			_linkId = linkId;
		}

		/** The identifier of the link object. */
		public TLID getLinkId() {
			return _linkId;
		}

		/** The link. */
		public Link getLink() {
			return (Link) getValue();
		}

		/**
		 * The identifier of the type of the object at the other end.
		 *
		 * @return <code>null</code>, if the object does not exist.
		 *
		 * @see LinkToColumnMove#loadOtherTypes(MORepository)
		 */
		public TLID getOtherType() {
			return _otherType;
		}

	}

	/**
	 * Decision about the links to move.
	 */
	public interface Assignment {

		/**
		 * The target of a link.
		 *
		 * @param type
		 *        The identifier of the type of the object that stores the link.
		 * @return <code>null</code>, if the link is not moved.
		 */
		Target getTarget(TLID type, LinkValue link);

	}

	private final MOClass _linkTable;

	private final Collection<TLID> _definitions;

	private final Assignment _assignment;

	private final MOReference _object;

	private final MOReference _other;

	private final DBAttribute _definition;

	private final DBAttribute _order;

	private MORepository _otherTables;

	/**
	 * Creates a {@link LinkToColumnMove}.
	 *
	 * @param table
	 *        The table that gets the values.
	 * @param linkTable
	 *        The table with the links.
	 * @param storeInTarget
	 *        Whether the targets of the links store the values, not their sources.
	 * @param definitions
	 *        The identifiers of the {@link TLReference#getDefinition() definitions} of the references to
	 *        move.
	 * @param assignment
	 *        The columns for each link.
	 */
	public LinkToColumnMove(MigrationContext context, Log log, PooledConnection connection, MOStructure table,
			MOClass linkTable, boolean storeInTarget, Collection<TLID> definitions, Assignment assignment)
			throws SQLException {
		super(context, log, connection, table);
		_linkTable = linkTable;
		_definitions = definitions;
		_assignment = assignment;
		MOReference source = (MOReference) linkTable.getAttribute(DBKnowledgeAssociation.REFERENCE_SOURCE_NAME);
		MOReference target = (MOReference) linkTable.getAttribute(DBKnowledgeAssociation.REFERENCE_DEST_NAME);
		_object = storeInTarget ? target : source;
		_other = storeInTarget ? source : target;
		_definition = ((MOReference) linkTable.getAttribute(ApplicationObjectUtil.META_ATTRIBUTE_ATTR))
			.getColumn(ReferencePart.name);
		MOAttribute order = linkTable.getAttributeOrNull(LinkStorage.SORT_ORDER);
		_order = order == null ? null : order.getDbMapping()[0];
	}

	/**
	 * Determines the types of the objects at the other end for the {@link Assignment}.
	 *
	 * @param tables
	 *        The tables of the objects.
	 */
	public void loadOtherTypes(MORepository tables) {
		_otherTables = tables;
	}

	@Override
	protected Target getTarget(TLID type, SourceValue value) {
		return _assignment.getTarget(type, (LinkValue) value);
	}

	@Override
	protected String getSourceDescription() {
		return "links of " + _definitions.size() + " references in the table '" + linkTableName() + "'";
	}

	private String linkTableName() {
		return _linkTable.getDBMapping().getDBName();
	}

	@Override
	protected Map<TLID, List<SourceValue>> readValues(long branch, List<TLID> ids) throws SQLException {
		if (_definitions.isEmpty()) {
			return Map.of();
		}
		List<SQLColumnDefinition> columns = new ArrayList<>();
		columns.add(columnDef(BasicTypes.IDENTIFIER_DB_NAME));
		columns.add(columnDef(BasicTypes.REV_MIN_DB_NAME));
		columns.add(columnDef(BasicTypes.REV_MAX_DB_NAME));
		columns.add(columnDef(_object.getColumn(ReferencePart.name).getDBName()));
		columns.add(columnDef(_definition.getDBName()));
		columns.add(columnDef(_other.getColumn(ReferencePart.name).getDBName()));
		int typeIndex = add(columns, _other.getColumn(ReferencePart.type));
		int revisionIndex = add(columns, _other.getColumn(ReferencePart.revision));
		int branchIndex = add(columns, _other.getColumn(ReferencePart.branch));
		int orderIndex = add(columns, _order);

		SQLExpression condition = and(
			sqlUtil().eqBranch(),
			inSet(column(_object.getColumn(ReferencePart.name).getDBName()), ids, DBType.ID),
			inSet(column(_definition.getDBName()), _definitions, DBType.ID));
		DBAttribute objectType = _object.getColumn(ReferencePart.type);
		if (objectType != null) {
			condition = and(condition, eqSQL(column(objectType.getDBName()), literalString(objectTable().getName())));
		}
		CompiledStatement statement =
			query(parameters(sqlUtil().branchParamDef()), select(columns, table(linkTableName()), condition,
				orders(order(column(BasicTypes.REV_MIN_DB_NAME))))).toSql(connection().getSQLDialect());

		Map<TLID, List<SourceValue>> result = new LinkedHashMap<>();
		List<LinkValue> all = new ArrayList<>();
		try (ResultSet rows = statement.executeQuery(connection(), Long.valueOf(branch))) {
			while (rows.next()) {
				Link link = new Link(
					IdentifierUtil.getId(rows, 5),
					typeIndex == 0 ? _other.getMetaObject().getName() : rows.getString(typeIndex),
					IdentifierUtil.getId(rows, 6),
					revisionIndex == 0 ? Revision.CURRENT_REV : rows.getLong(revisionIndex),
					branchIndex == 0 ? branch : rows.getLong(branchIndex),
					orderIndex == 0 ? null : integer(rows, orderIndex));
				LinkValue value = new LinkValue(branch, IdentifierUtil.getId(rows, 4), IdentifierUtil.getId(rows, 1),
					rows.getLong(2), rows.getLong(3), link);
				result.computeIfAbsent(value.getId(), key -> new ArrayList<>()).add(value);
				all.add(value);
			}
		}
		if (_otherTables != null) {
			readOtherTypes(all);
		}
		return result;
	}

	/**
	 * Adds an optional column.
	 *
	 * @return The index in the result, <code>0</code> without column.
	 */
	private static int add(List<SQLColumnDefinition> columns, DBAttribute column) {
		if (column == null) {
			return 0;
		}
		columns.add(columnDef(column.getDBName()));
		return columns.size();
	}

	private static Integer integer(ResultSet rows, int index) throws SQLException {
		int result = rows.getInt(index);
		return rows.wasNull() ? null : Integer.valueOf(result);
	}

	private void readOtherTypes(List<LinkValue> links) throws SQLException {
		Map<String, Set<TLID>> idsByTable = new HashMap<>();
		for (LinkValue link : links) {
			idsByTable.computeIfAbsent(link.getLink().type(), key -> new HashSet<>()).add(link.getLink().id());
		}
		Map<String, Map<TLID, TLID>> types = new HashMap<>();
		for (Entry<String, Set<TLID>> entry : idsByTable.entrySet()) {
			types.put(entry.getKey(), readTypes((MOStructure) _otherTables.getTypeOrNull(entry.getKey()),
				new ArrayList<>(entry.getValue())));
		}
		for (LinkValue link : links) {
			link._otherType = types.get(link.getLink().type()).get(link.getLink().id());
		}
	}

	private Map<TLID, TLID> readTypes(MOStructure table, List<TLID> ids) throws SQLException {
		if (table == null || !(table.getAttributeOrNull(PersistentObject.TYPE_REF) instanceof MOReference type)) {
			return Map.of();
		}
		Map<TLID, TLID> result = new HashMap<>();
		int setSize = connection().getSQLDialect().getMaxSetSize();
		for (int start = 0; start < ids.size(); start += setSize) {
			CompiledStatement statement = query(selectDistinct(
				columns(
					columnDef(BasicTypes.IDENTIFIER_DB_NAME),
					columnDef(type.getColumn(ReferencePart.name).getDBName())),
				table(table.getDBMapping().getDBName()),
				inSet(column(BasicTypes.IDENTIFIER_DB_NAME), ids.subList(start, Math.min(ids.size(), start + setSize)),
					DBType.ID))).toSql(connection().getSQLDialect());
			try (ResultSet rows = statement.executeQuery(connection())) {
				while (rows.next()) {
					result.put(IdentifierUtil.getId(rows, 1), IdentifierUtil.getId(rows, 2));
				}
			}
		}
		return result;
	}

	@Override
	protected CompiledStatement deleteStatement() throws SQLException {
		return query(
			parameters(
				sqlUtil().branchParamDef(),
				parameterDef(DBType.ID, "id"),
				parameterDef(DBType.LONG, "revMax")),
			delete(table(linkTableName()),
				and(
					sqlUtil().eqBranch(),
					eqSQL(column(BasicTypes.IDENTIFIER_DB_NAME), parameter(DBType.ID, "id")),
					eqSQL(column(BasicTypes.REV_MAX_DB_NAME), parameter(DBType.LONG, "revMax")))))
						.toSql(connection().getSQLDialect());
	}

	@Override
	protected Object[] deleteArguments(SourceValue value) {
		return new Object[] { Long.valueOf(value.getBranch()), ((LinkValue) value).getLinkId(),
			Long.valueOf(value.getRevMax()) };
	}

}
