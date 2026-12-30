/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

import com.top_logic.basic.Log;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.schema.config.MetaObjectName;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.migration.ContributedAttributes;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.processors.AddMOAttributeProcessor;
import com.top_logic.knowledge.service.migration.processors.AddMOReferenceProcessor;
import com.top_logic.knowledge.service.xml.annotation.InlineReferences;
import com.top_logic.knowledge.service.xml.annotation.InlineReferences.InlineReference;
import com.top_logic.model.TLReference;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.MigrationException;
import com.top_logic.model.migration.data.Module;
import com.top_logic.model.migration.data.QualifiedPartName;
import com.top_logic.model.migration.data.Type;
import com.top_logic.model.migration.data.TypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContext;

/**
 * Updates the {@link InlineReferences references stored in columns} of the stored schema, when a
 * migration changes the model.
 *
 * <p>
 * Only the assignment of the references to their columns is updated. The columns are adapted to the
 * model at the end of the migration.
 * </p>
 */
class InlineReferenceMigration {

	private final MigrationContext _context;

	private final Log _log;

	private final PooledConnection _connection;

	private final Util _util;

	private final SchemaConfiguration _schema;

	private MORepository _repository;

	/**
	 * Creates an {@link InlineReferenceMigration}.
	 */
	InlineReferenceMigration(MigrationContext context, Log log, PooledConnection connection) {
		_context = context;
		_log = log;
		_connection = connection;
		_util = context.getSQLUtils();
		_schema = context.getPersistentSchema();
	}

	/**
	 * Updates the name of a renamed or moved {@link TLReference}.
	 */
	void renameReference(String oldName, String newName) {
		rename(name -> name.equals(oldName) ? newName : name);
	}

	/**
	 * Updates the names of the references of a renamed or moved type.
	 */
	void renameType(String oldName, String newName) {
		String oldPrefix = TLModelUtil.qualifiedTypePartName(oldName, "");
		String newPrefix = TLModelUtil.qualifiedTypePartName(newName, "");
		rename(name -> name.startsWith(oldPrefix) ? newPrefix + name.substring(oldPrefix.length()) : name);
	}

	private void rename(UnaryOperator<String> names) {
		boolean changed = false;
		for (InlineReference reference : references()) {
			String name = reference.getName();
			String newName = names.apply(name);
			if (!newName.equals(name)) {
				reference.setName(newName);
				_log.info("Renamed the reference '" + name + "' stored in columns to '" + newName + "'.");
				changed = true;
			}
		}
		if (changed) {
			storeSchema();
		}
	}

	private void storeSchema() {
		AddMOAttributeProcessor.updateStoredSchema(_log, _connection, _schema);
		_context.reloadPersistentSchemaState();
		_repository = null;
	}

	/** The tables of the stored schema with references in their columns. */
	private List<MetaObjectConfig> tables() {
		List<MetaObjectConfig> result = new ArrayList<>();
		if (_schema != null) {
			for (MetaObjectName type : _schema.getMetaObjects().getTypes().values()) {
				if (type instanceof MetaObjectConfig table && !ContributedAttributes.references(table).isEmpty()) {
					result.add(table);
				}
			}
		}
		return result;
	}

	private List<InlineReference> references() {
		return tables().stream().flatMap(table -> ContributedAttributes.references(table).stream()).toList();
	}

	/**
	 * Clears the columns of deleted references.
	 *
	 * @param branch
	 *        The branch in which the references are deleted.
	 * @param references
	 *        The deleted references that are their own definition.
	 */
	void deleteReferences(long branch, Collection<? extends TypePart> references) throws SQLException {
		if (tables().isEmpty()) {
			return;
		}
		Map<String, TLID> definitions = new LinkedHashMap<>();
		for (TypePart reference : references) {
			Type owner = reference.getOwner();
			definitions.put(TLModelUtil.qualifiedTypePartName(owner.getModule().getModuleName(), owner.getTypeName(),
				reference.getPartName()), reference.getID());
		}
		boolean changed = false;
		for (MetaObjectConfig table : tables()) {
			List<InlineReference> stored = ContributedAttributes.references(table);
			for (InlineReference reference : List.copyOf(stored)) {
				TLID definition = definitions.get(reference.getName());
				if (definition == null) {
					continue;
				}
				stored.remove(reference);
				changed = true;
				for (MOClass type : concreteTables(table.getObjectName())) {
					clear(branch, type, InlineReference.attributes(reference), InlineReference.isStoredInTarget(reference)
						? eqSQL(id(type, reference.getReferenceColumn()), literalID(definition))
						: ofDeletedOwners(type, stored, reference.getColumn()));
				}
			}
		}
		if (changed) {
			storeSchema();
		}
	}

	/**
	 * The objects that do not use the given column for one of the given references.
	 */
	private SQLExpression ofDeletedOwners(MOClass table, List<InlineReference> others, String column)
			throws SQLException {
		Set<TLID> users = new HashSet<>();
		for (InlineReference other : others) {
			if (!InlineReference.attributes(other).contains(column)) {
				continue;
			}
			QualifiedPartName name = TypedConfiguration.newConfigItem(QualifiedPartName.class);
			name.setName(other.getName());
			try {
				Module module = _util.getTLModule(_connection, TLContext.TRUNK_ID, name.getModuleName());
				Type owner = module == null ? null : _util.getTLTypeOrNull(_connection, module, name.getTypeName());
				if (owner != null) {
					users.addAll(_util.getTransitiveSpecializations(_connection, owner));
				}
			} catch (MigrationException ex) {
				throw new SQLException("Cannot find the owner of the reference '" + other.getName() + "'.", ex);
			}
		}
		return users.isEmpty() ? literalTrueLogical()
			: not(inSet(id(table, PersistentObject.TYPE_REF), new ArrayList<>(users), DBType.ID));
	}

	/**
	 * Clears all columns of the references that are stored in the given column.
	 *
	 * @param branch
	 *        The branch to change.
	 * @param tableName
	 *        The name of the concrete table.
	 * @param column
	 *        The name of the {@link InlineReference#getColumn() attribute with the referenced object}.
	 * @param condition
	 *        The condition on the rows to clear.
	 * @return Whether the given column stores a reference.
	 */
	boolean clearColumn(long branch, String tableName, String column, SQLExpression condition) throws SQLException {
		MOClass type = (MOClass) repository().getType(tableName);
		Set<String> attributes = new LinkedHashSet<>();
		for (MetaObjectConfig table : tables()) {
			if (!type.isSubtypeOf(repository().getTypeOrNull(table.getObjectName()))) {
				continue;
			}
			for (InlineReference reference : ContributedAttributes.references(table)) {
				if (reference.getColumn().equals(column)) {
					attributes.addAll(InlineReference.attributes(reference));
				}
			}
		}
		if (attributes.isEmpty()) {
			return false;
		}
		clear(branch, type, attributes, condition);
		return true;
	}

	private void clear(long branch, MOClass table, Collection<String> attributes, SQLExpression condition)
			throws SQLException {
		List<String> columns = new ArrayList<>();
		List<SQLExpression> values = new ArrayList<>();
		for (String name : attributes) {
			MOAttribute attribute = table.getAttribute(name);
			if (attribute instanceof MOReference target) {
				for (ReferencePart part : ReferencePart.values()) {
					DBAttribute column = target.getColumn(part);
					if (column != null) {
						columns.add(column.getDBName());
						values.add(literal(column.getSQLType(), AddMOReferenceProcessor.nullValue(part)));
					}
				}
			} else {
				DBAttribute column = attribute.getDbMapping()[0];
				columns.add(column.getDBName());
				values.add(literalNull(column.getSQLType()));
			}
		}
		SQLExpression inBranch = _util.hasBranches()
			? eqSQL(column(BasicTypes.BRANCH_DB_NAME), literalLong(branch)) : literalTrueLogical();
		int rows = query(update(table(table.getDBMapping().getDBName()), and(inBranch, condition), columns, values))
			.toSql(_connection.getSQLDialect()).executeUpdate(_connection);
		_log.info("Cleared " + rows + " values in the columns " + columns + " of the table '" + table.getName() + "'.");
	}

	private static SQLExpression id(MOClass table, String reference) {
		return column(((MOReference) table.getAttribute(reference)).getColumn(ReferencePart.name).getDBName());
	}

	private MORepository repository() {
		if (_repository == null) {
			_repository = _context.getPersistentRepository();
		}
		return _repository;
	}

	/** The tables with the columns of the given one. */
	private List<MOClass> concreteTables(String name) {
		MetaObject owner = repository().getTypeOrNull(name);
		List<MOClass> result = new ArrayList<>();
		for (MetaObject type : repository().getMetaObjects()) {
			if (type instanceof MOClass table && !table.isAbstract() && table.isSubtypeOf(owner)) {
				result.add(table);
			}
		}
		return result;
	}

}
