/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.Log;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.db.sql.SQLSelect;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.DeletionPolicy;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.IndexConfig;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.schema.config.MetaObjectName;
import com.top_logic.dob.schema.config.PrimitiveAttributeConfig;
import com.top_logic.dob.schema.config.ReferenceAttributeConfig;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.meta.kbbased.storage.ForeignKeyStorage;
import com.top_logic.element.meta.kbbased.storage.HistoricStorage;
import com.top_logic.element.meta.kbbased.storage.InlineCollectionStorage.StoreInTargetConfig;
import com.top_logic.element.meta.kbbased.storage.InlineListStorage;
import com.top_logic.element.meta.kbbased.storage.LinkStorage;
import com.top_logic.element.model.migration.MoveHistoricReferenceToColumn;
import com.top_logic.element.model.migration.model.refactor.LinkColumns;
import com.top_logic.element.model.migration.model.refactor.LinkToColumnMove;
import com.top_logic.element.model.schema.InlineReferenceDerivation.Retained;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.migration.ContributedAttributes;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.processors.AlignTableLayoutProcessor;
import com.top_logic.knowledge.service.xml.annotation.InlineReferences;
import com.top_logic.knowledge.service.xml.annotation.InlineReferences.InlineReference;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.util.DBColumnRequests;
import com.top_logic.model.migration.data.MigrationException;
import com.top_logic.model.migration.data.Type;
import com.top_logic.model.migration.data.TypePart;
import com.top_logic.model.util.TLModelUtil;

/**
 * The part of a {@link ColumnAdaptionPlan} for the references that are stored in columns.
 *
 * <p>
 * For each reference, the {@link InlineReferences columns} in the stored schema are compared with
 * the ones in the schema of the application. The links of a reference without columns are moved to
 * the columns that the application uses. A reference that has columns but is not requested to have
 * them keeps its columns.
 * </p>
 */
class ReferenceAdaption {

	private static final String LEFT = "l";

	private static final String RIGHT = "r";

	private static final String COUNT_ALIAS = "cnt";

	/**
	 * Links that are moved from the same link table to the same table.
	 *
	 * @param storeInTarget
	 *        Whether the target table stores the parts of compositions.
	 */
	private record MoveId(String table, String linkTable, boolean storeInTarget) {
		// Pure data.
	}

	/**
	 * The links of a reference to move.
	 */
	private static class MovedReference {

		final TLReference _reference;

		final TLID _definition;

		/** The columns by the type of the owners of the reference. */
		final Map<TLID, InlineReference> _columnsByOwner = new HashMap<>();

		MovedReference(TLReference reference, TLID definition) {
			_reference = reference;
			_definition = definition;
		}
	}

	private final ColumnAdaptionPlan _plan;

	private final MigrationContext _context;

	private final Log _log;

	private final PooledConnection _connection;

	private final TLModel _model;

	private final SchemaConfiguration _stored;

	private final MORepository _storedTypes;

	private final Map<String, InlineReference> _storedReferences;

	/** The references of the application, <code>null</code> before {@link #complete(SchemaConfiguration)}. */
	private Map<String, InlineReference> _references;

	/** The tables of the parts by the name of the composition. */
	private final Map<String, String> _partTables = new HashMap<>();

	private final Map<MoveId, Map<TLID, MovedReference>> _moves = new LinkedHashMap<>();

	/** The types of the model that have objects. */
	private final Map<TLID, Type> _modelTypes = new HashMap<>();

	private MORepository _adoptedTypes;

	/**
	 * Creates a {@link ReferenceAdaption}.
	 *
	 * @param model
	 *        The model the application starts with.
	 */
	ReferenceAdaption(ColumnAdaptionPlan plan, MigrationContext context, Log log, PooledConnection connection,
			TLModel model, SchemaConfiguration stored, MORepository storedTypes) {
		_plan = plan;
		_context = context;
		_log = log;
		_connection = connection;
		_model = model;
		_stored = stored;
		_storedTypes = storedTypes;
		_storedReferences = references(stored);
	}

	private static Map<String, InlineReference> references(SchemaConfiguration schema) {
		Map<String, InlineReference> result = new HashMap<>();
		for (MetaObjectConfig type : tables(schema)) {
			for (InlineReference reference : ContributedAttributes.references(type)) {
				result.put(reference.getName(), reference);
			}
		}
		return result;
	}

	private static List<MetaObjectConfig> tables(SchemaConfiguration schema) {
		List<MetaObjectConfig> result = new ArrayList<>();
		for (MetaObjectName type : schema.getMetaObjects().getTypes().values()) {
			if (type instanceof MetaObjectConfig table) {
				result.add(table);
			}
		}
		return result;
	}

	/**
	 * Adds the columns of the references that are only stored in columns, because they were requested
	 * by a former model.
	 *
	 * @param configured
	 *        The schema of the application.
	 * @return The schema the application uses with the columns of these references.
	 */
	SchemaConfiguration complete(SchemaConfiguration configured) throws SQLException {
		SchemaConfiguration result = configured;
		Map<String, Retained> retained = retained();
		if (!retained.isEmpty()) {
			result = TypedConfiguration.copy(configured);
			for (MetaObjectConfig table : tables(result)) {
				table.getAttributes().removeIf(AttributeConfig::isContributed);
				table.getIndex().removeIf(IndexConfig::isContributed);
				table.getAnnotations().removeIf(InlineReferences.class::isInstance);
			}
			BufferingProtocol problems = new BufferingProtocol();
			List<MetaObjectConfig> derived =
				DBColumnDerivation.derive(problems, _model, result, _connection.getSQLDialect(), retained);
			problems.getErrors().forEach(_plan::addProblem);
			DBColumnDerivation.addTo(result, derived);
		}
		_references = references(result);
		for (MetaObjectConfig table : tables(result)) {
			for (InlineReference reference : ContributedAttributes.references(table)) {
				_partTables.put(reference.getName(), table.getObjectName());
			}
		}
		return result;
	}

	private Map<String, Retained> retained() {
		Map<String, Retained> result = new HashMap<>();
		if (_storedReferences.isEmpty()) {
			return result;
		}
		for (MetaObjectConfig table : tables(_stored)) {
			for (InlineReference columns : ContributedAttributes.references(table)) {
				TLReference reference = reference(columns.getName());
				if (reference == null || DBColumnRequests.requestsInlineStorage(reference)) {
					continue;
				}
				Set<String> explicitNames = new HashSet<>();
				for (String name : InlineReference.attributes(columns)) {
					if (hasExplicitName(ContributedAttributes.inheritedAttribute(_stored, table, name))) {
						explicitNames.add(name);
					}
				}
				result.put(columns.getName(), new Retained(columns, explicitNames));
			}
		}
		return result;
	}

	/**
	 * Whether the names of the columns are not computed from the name of the attribute.
	 */
	static boolean hasExplicitName(AttributeConfig attribute) {
		if (attribute instanceof ReferenceAttributeConfig reference) {
			return reference.getDBName() != null;
		}
		return attribute instanceof PrimitiveAttributeConfig column && column.getDBName() != null;
	}

	/** The reference of the model with the given qualified name. */
	private TLReference reference(String qualifiedName) {
		for (TLModule module : _model.getModules()) {
			if (!qualifiedName.startsWith(module.getName())) {
				continue;
			}
			for (TLType type : module.getTypes()) {
				if (type instanceof TLClass classType && qualifiedName.startsWith(TLModelUtil.qualifiedName(type))) {
					for (TLStructuredTypePart part : classType.getLocalParts()) {
						if (part instanceof TLReference reference
							&& qualifiedName.equals(TLModelUtil.qualifiedName(reference))) {
							return reference;
						}
					}
				}
			}
		}
		return null;
	}

	/**
	 * Compares the storage of the references of a type.
	 *
	 * @param oldType
	 *        The type in the stored model.
	 * @param table
	 *        The table of the objects.
	 */
	void addType(TLClass oldType, TLClass type, String table) throws SQLException {
		if (_storedReferences.isEmpty() && _references.isEmpty()) {
			return;
		}
		Type typeId = _plan.typeId(type);
		if (typeId != null) {
			_modelTypes.put(typeId.getID(), typeId);
		}
		for (TLStructuredTypePart part : type.getAllParts()) {
			if (part instanceof TLReference reference && !reference.isAbstract()
				&& oldType.getPart(part.getName()) instanceof TLReference oldReference && !oldReference.isAbstract()) {
				addReference(type, table, InlineReferenceDerivation.storagePart(oldReference),
					InlineReferenceDerivation.storagePart(reference));
			}
		}
	}

	private void addReference(TLClass type, String table, TLReference oldReference, TLReference reference)
			throws SQLException {
		InlineReference oldColumns = _storedReferences.get(TLModelUtil.qualifiedName(oldReference));
		InlineReference columns = _references.get(TLModelUtil.qualifiedName(reference));
		if (oldColumns == null && columns == null) {
			return;
		}
		if (columns == null) {
			if (!usesColumns(reference, oldColumns) && hasValues(type, table, oldReference, oldColumns)) {
				problem(reference, "is stored in columns of the table, but has another storage now");
			}
			return;
		}
		if (oldColumns != null) {
			addColumnChange(type, table, oldReference, oldColumns, reference, columns);
		} else {
			addMove(type, table, oldReference, reference, columns);
		}
	}

	private void addColumnChange(TLClass type, String table, TLReference oldReference, InlineReference oldColumns,
			TLReference reference, InlineReference columns) throws SQLException {
		boolean storedInTarget = InlineReference.isStoredInTarget(columns);
		if (storedInTarget != InlineReference.isStoredInTarget(oldColumns)
			|| columns.getOrderColumn() != null && oldColumns.getOrderColumn() == null) {
			if (hasValues(type, table, oldReference, oldColumns)) {
				problem(reference, "is stored in columns that do not fit to its current definition");
			}
			return;
		}
		if (!reference.isMultiple() && oldReference.isMultiple() && hasSeveralParts(oldReference, oldColumns)) {
			problem(reference, "has a single value now, but there are objects with several values");
			return;
		}
		boolean renamed = !InlineReference.attributes(columns).containsAll(InlineReference.attributes(oldColumns));
		if (renamed && !hasValues(type, table, oldReference, oldColumns)) {
			// Uses other columns from now on.
			return;
		}
		if (!storedInTarget) {
			_plan.addColumnUser(type, reference, table, oldColumns.getColumn(), columns.getColumn());
			return;
		}
		String partTable = _partTables.get(columns.getName());
		for (TLClass partType : concreteTypes(reference.getType())) {
			_plan.addColumnUser(partType, reference, partTable, oldColumns.getColumn(), columns.getColumn());
			_plan.addColumnUser(partType, reference, partTable, oldColumns.getReferenceColumn(),
				columns.getReferenceColumn());
			if (columns.getOrderColumn() != null) {
				_plan.addColumnUser(partType, reference, partTable, oldColumns.getOrderColumn(),
					columns.getOrderColumn());
			}
		}
	}

	private static List<TLClass> concreteTypes(TLType type) {
		return TLModelUtil.getReflexiveTransitiveSpecializations(List.of((TLClass) type)).stream()
			.filter(specialization -> !specialization.isAbstract()).collect(Collectors.toList());
	}

	private void addMove(TLClass type, String table, TLReference oldReference, TLReference reference,
			InlineReference columns) throws SQLException {
		if (usesColumns(oldReference, columns)) {
			// The application replaces an explicit storage configuration.
			return;
		}
		TLStorage oldStorage = oldReference.getAnnotation(TLStorage.class);
		if (oldStorage != null && oldStorage.getImplementation() instanceof HistoricStorage.Config<?>) {
			problem(reference, "requests columns, but its values are stored by a <" + HistoricStorage.Config.TAG_NAME
				+ ">", " Move the values with the processor <" + MoveHistoricReferenceToColumn.Config.TAG_NAME + ">.");
			return;
		}
		String linkTable = oldStorage != null ? null
			: InlineReferenceDerivation.linkTable(oldReference, _storedTypes);
		if (linkTable == null) {
			problem(reference, "requests columns, but its values are not stored in a link table");
			return;
		}
		Type typeId = _plan.typeId(type);
		TLID definition = definition(oldReference);
		if (typeId == null || definition == null) {
			// There are no objects.
			return;
		}
		boolean storeInTarget = InlineReference.isStoredInTarget(columns);
		MoveId id = new MoveId(storeInTarget ? _partTables.get(columns.getName()) : table, linkTable, storeInTarget);
		MovedReference moved = _moves.computeIfAbsent(id, key -> new LinkedHashMap<>()).computeIfAbsent(definition,
			key -> new MovedReference(reference, definition));
		moved._columnsByOwner.put(typeId.getID(), columns);
	}

	private TLID definition(TLReference reference) throws SQLException {
		TLStructuredTypePart definition = reference.getDefinition();
		Type owner = _plan.typeId((TLClass) definition.getOwner());
		if (owner == null) {
			return null;
		}
		try {
			TypePart part = _context.getSQLUtils().getTLTypePart(_connection, owner, definition.getName());
			return part == null ? null : part.getDefinition();
		} catch (MigrationException ex) {
			throw new SQLException("Cannot find the reference " + DBColumnDerivation.quoted(reference) + ".", ex);
		}
	}

	/**
	 * Whether the given reference has an explicit storage using the given columns.
	 */
	private static boolean usesColumns(TLReference reference, InlineReference columns) {
		TLStorage annotation = reference.getAnnotation(TLStorage.class);
		PolymorphicConfiguration<?> storage = annotation == null ? null : annotation.getImplementation();
		if (storage instanceof ForeignKeyStorage.Config<?> foreignKey) {
			String column = foreignKey.getStorageAttribute();
			return !InlineReference.isStoredInTarget(columns)
				&& columns.getColumn().equals(column == null ? reference.getName() : column);
		}
		if (storage instanceof StoreInTargetConfig inTarget) {
			return columns.getColumn().equals(inTarget.getContainerColumn())
				&& columns.getReferenceColumn() != null
				&& columns.getReferenceColumn().equals(inTarget.getReferenceColumn())
				&& (columns.getOrderColumn() == null || storage instanceof InlineListStorage.Config<?> list
					&& columns.getOrderColumn().equals(list.getOrderColumn()));
		}
		return false;
	}

	private void problem(TLReference reference, String description) {
		problem(reference, description, "");
	}

	private void problem(TLReference reference, String description, String solution) {
		_plan.addProblem("The reference " + DBColumnDerivation.quoted(reference) + " " + description + "."
			+ ColumnAdaptionPlan.MIGRATION_REQUIRED + solution);
	}

	/**
	 * Whether there are stored values of the given inline reference.
	 */
	private boolean hasValues(TLClass type, String table, TLReference reference, InlineReference columns)
			throws SQLException {
		if (!InlineReference.isStoredInTarget(columns)) {
			MOClass tableType = tableType(_storedTypes, table);
			Collection<TLID> types = _plan.specializations(type);
			MOReference typeRef = (MOReference) tableType.getAttribute(PersistentObject.TYPE_REF);
			return !types.isEmpty() && tableType.getAttributeOrNull(columns.getColumn()) != null
				&& _plan.exists(tableType, columns.getColumn(),
					inSet(column(id(typeRef)), new ArrayList<>(types), DBType.ID));
		}
		for (MOClass partTable : storedTables(columns)) {
			TLID definition = definition(reference);
			if (definition != null && _plan.exists(partTable, columns.getColumn(), eqSQL(
				column(id((MOReference) partTable.getAttribute(columns.getReferenceColumn()))),
				literalID(definition)))) {
				return true;
			}
		}
		return false;
	}

	/** The tables of the stored schema that define the given columns. */
	private List<MOClass> storedTables(InlineReference columns) {
		List<MOClass> result = new ArrayList<>();
		for (MetaObjectConfig table : tables(_stored)) {
			if (ContributedAttributes.reference(table, columns.getName()) != null) {
				result.add(tableType(_storedTypes, table.getObjectName()));
			}
		}
		return result;
	}

	private boolean hasSeveralParts(TLReference reference, InlineReference columns) throws SQLException {
		TLID definition = definition(reference);
		if (definition == null) {
			return false;
		}
		for (MOClass table : storedTables(columns)) {
			String definitionColumn = id((MOReference) table.getAttribute(columns.getReferenceColumn()));
			String container = id((MOReference) table.getAttribute(columns.getColumn()));
			if (_plan.hasColumns(table, columns.getColumn(), columns.getReferenceColumn())
				&& findOverlap(table, container, table, container, true, and(
					eqSQL(column(LEFT, definitionColumn), literalID(definition)),
					eqSQL(column(RIGHT, definitionColumn), literalID(definition)))) != null) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Removes the references that are not stored in columns any longer.
	 *
	 * @param target
	 *        The schema to modify.
	 */
	void removeUnused(SchemaConfiguration target) {
		for (MetaObjectConfig table : tables(target)) {
			List<InlineReference> removed = ContributedAttributes.references(table).stream()
				.filter(reference -> !_references.containsKey(reference.getName())).collect(Collectors.toList());
			if (removed.isEmpty()) {
				continue;
			}
			ContributedAttributes.references(table).removeAll(removed);
			for (InlineReference reference : removed) {
				if (!InlineReference.isStoredInTarget(reference) && reference(reference.getName()) == null) {
					releaseTargets(target, table, reference.getColumn());
				}
			}
		}
	}

	/**
	 * The values of a deleted reference must not influence the deletion of their targets.
	 */
	private static void releaseTargets(SchemaConfiguration target, MetaObjectConfig table, String column) {
		MetaObjectConfig owner = ContributedAttributes.contributedOwner(target, table.getObjectName(), column);
		if (owner == null) {
			return;
		}
		boolean used = tables(target).stream()
			.filter(other -> ContributedAttributes.contributedOwner(target, other.getObjectName(), column) == owner)
			.flatMap(other -> ContributedAttributes.references(other).stream())
			.anyMatch(reference -> InlineReference.attributes(reference).contains(column));
		if (!used && ContributedAttributes.attribute(owner, column) instanceof ReferenceAttributeConfig reference) {
			reference.setDeletionPolicy(DeletionPolicy.CLEAR_REFERENCE);
		}
	}

	/**
	 * Plans the moves to the columns of the given tables.
	 */
	void planMoves(MORepository adoptedTypes) throws SQLException {
		_adoptedTypes = adoptedTypes;
		for (Entry<MoveId, Map<TLID, MovedReference>> entry : _moves.entrySet()) {
			MOClass linkTable = tableType(_storedTypes, entry.getKey().linkTable());
			entry.getValue().keySet().retainAll(ids(linkTable, id(definitionOf(linkTable))));
			for (MovedReference moved : entry.getValue().values()) {
				// Types that exist only in the database use the columns of their generalizations.
				for (Entry<TLID, InlineReference> owner : List.copyOf(moved._columnsByOwner.entrySet())) {
					for (TLID specialization : _context.getSQLUtils().getTransitiveSpecializations(_connection,
						_modelTypes.get(owner.getKey()))) {
						if (!_modelTypes.containsKey(specialization)) {
							moved._columnsByOwner.putIfAbsent(specialization, owner.getValue());
						}
					}
				}
			}
		}
		_moves.values().removeIf(Map::isEmpty);
	}

	/** The identifiers in the given column. */
	private Set<TLID> ids(MOClass table, String column) throws SQLException {
		Set<TLID> result = new HashSet<>();
		try (ResultSet ids = query(selectDistinct(columns(columnDef(column)), table(dbName(table))))
			.toSql(_connection.getSQLDialect()).executeQuery(_connection)) {
			while (ids.next()) {
				result.add(IdentifierUtil.getId(ids, 1));
			}
		}
		return result;
	}

	/**
	 * Checks that all links can be moved.
	 */
	void check() throws SQLException {
		for (Entry<MoveId, Map<TLID, MovedReference>> entry : _moves.entrySet()) {
			MoveId id = entry.getKey();
			MOClass linkTable = tableType(_storedTypes, id.linkTable());
			for (MovedReference moved : entry.getValue().values()) {
				checkTables(id, linkTable, moved);
				checkSingle(linkTable, moved);
				checkOrder(linkTable, moved);
			}
			if (id.storeInTarget()) {
				checkContainers(id, linkTable, entry.getValue());
			}
		}
	}

	private void checkTables(MoveId id, MOClass linkTable, MovedReference moved) throws SQLException {
		if (id.storeInTarget()) {
			checkTables(linkTable, target(linkTable), moved, "targets", Set.of(id.table()));
			return;
		}
		Set<String> ownerTables = _moves.entrySet().stream()
			.filter(entry -> entry.getValue().containsKey(moved._definition)).map(entry -> entry.getKey().table())
			.collect(Collectors.toSet());
		checkTables(linkTable, source(linkTable), moved, "owners", ownerTables);
		Set<String> targetTables = new TreeSet<>();
		for (InlineReference columns : moved._columnsByOwner.values()) {
			MOReference reference =
				(MOReference) tableType(_adoptedTypes, id.table()).getAttribute(columns.getColumn());
			if (!reference.isMonomorphic()) {
				return;
			}
			targetTables.add(reference.getMetaObject().getName());
		}
		checkTables(linkTable, target(linkTable), moved, "targets", targetTables);
	}

	private void checkTables(MOClass linkTable, MOReference end, MovedReference moved, String role,
			Set<String> expected) throws SQLException {
		if (end.getColumn(ReferencePart.type) == null) {
			return;
		}
		String type = end.getColumn(ReferencePart.type).getDBName();
		Set<String> unexpected = new TreeSet<>();
		try (ResultSet tables =
			query(selectDistinct(columns(columnDef(type)), table(dbName(linkTable)), ofReference(linkTable, moved)))
				.toSql(_connection.getSQLDialect()).executeQuery(_connection)) {
			while (tables.next()) {
				unexpected.add(tables.getString(1));
			}
		}
		unexpected.removeAll(expected);
		if (!unexpected.isEmpty()) {
			linkProblem(moved, "there are links with " + role + " in the tables " + unexpected
				+ ", but only the tables " + new TreeSet<>(expected) + " are expected");
		}
	}

	private static SQLExpression ofReference(MOClass linkTable, MovedReference moved) {
		return eqSQL(column(id(definitionOf(linkTable))), literalID(moved._definition));
	}

	/** An object has at most one value of a reference that is not multiple. */
	private void checkSingle(MOClass linkTable, MovedReference moved) throws SQLException {
		if (moved._reference.isMultiple()) {
			return;
		}
		String definition = id(definitionOf(linkTable));
		String source = id(source(linkTable));
		TLID object = findOverlap(linkTable, source, linkTable, source, true,
			and(
				eqSQL(column(LEFT, definition), literalID(moved._definition)),
				eqSQL(column(RIGHT, definition), literalID(moved._definition))));
		if (object != null) {
			linkProblem(moved, "the object " + object + " has several values at the same time");
		}
	}

	private void checkOrder(MOClass linkTable, MovedReference moved) throws SQLException {
		if (moved._columnsByOwner.values().stream().allMatch(columns -> columns.getOrderColumn() == null)) {
			return;
		}
		MOAttribute order = linkTable.getAttributeOrNull(LinkStorage.SORT_ORDER);
		if (order == null || exists(linkTable,
			and(ofReference(linkTable, moved), isNull(column(order.getDbMapping()[0].getDBName()))))) {
			linkProblem(moved, "there are links without a position, although the reference is ordered");
		}
	}

	/** A part has at most one container. */
	private void checkContainers(MoveId id, MOClass linkTable, Map<TLID, MovedReference> references)
			throws SQLException {
		String part = id(target(linkTable));
		for (Entry<MoveId, Map<TLID, MovedReference>> entry : _moves.entrySet()) {
			MoveId otherId = entry.getKey();
			if (!otherId.storeInTarget() || !otherId.table().equals(id.table())
				|| otherId.linkTable().compareTo(id.linkTable()) < 0) {
				continue;
			}
			MOClass otherTable = tableType(_storedTypes, otherId.linkTable());
			TLID object = findOverlap(linkTable, part, otherTable, id(target(otherTable)),
				otherId.linkTable().equals(id.linkTable()), and(
					inSet(column(LEFT, id(definitionOf(linkTable))), new ArrayList<>(references.keySet()), DBType.ID),
					inSet(column(RIGHT, id(definitionOf(otherTable))), new ArrayList<>(entry.getValue().keySet()),
						DBType.ID)));
			if (object != null) {
				containerProblem(id, references.values(), object);
				return;
			}
		}

		MOClass partTable = tableType(_storedTypes, id.table());
		Set<String> containers = new TreeSet<>();
		for (InlineReference columns : _storedReferences.values()) {
			if (InlineReference.isStoredInTarget(columns)
				&& partTable.getAttributeOrNull(columns.getColumn()) instanceof MOReference
				&& _plan.hasColumns(partTable, columns.getColumn())) {
				containers.add(columns.getColumn());
			}
		}
		for (String container : containers) {
			TLID object = findOverlap(linkTable, part, partTable, BasicTypes.IDENTIFIER_DB_NAME, false, and(
				inSet(column(LEFT, id(definitionOf(linkTable))), new ArrayList<>(references.keySet()), DBType.ID),
				hasValue(column(RIGHT, id((MOReference) partTable.getAttribute(container))))));
			if (object != null) {
				containerProblem(id, references.values(), object);
				return;
			}
		}
	}

	private void containerProblem(MoveId id, Collection<MovedReference> references, TLID object) {
		_plan.addProblem("The compositions " + names(references) + " cannot be stored in the table '" + id.table()
			+ "' of their parts: the part " + object + " has two containers at the same time."
			+ ColumnAdaptionPlan.MIGRATION_REQUIRED);
	}

	private void linkProblem(MovedReference moved, String description) {
		problem(moved._reference, "cannot be stored in columns: " + description);
	}

	private static String names(Collection<MovedReference> references) {
		return references.stream().map(moved -> DBColumnDerivation.quoted(moved._reference)).sorted()
			.collect(Collectors.joining(", "));
	}

	/**
	 * Searches two rows of the given tables that belong to the same object in the same revision.
	 *
	 * @param leftObject
	 *        The column with the object.
	 * @param sameTable
	 *        Whether both tables are the same: a row is no conflict with other versions of itself.
	 * @param condition
	 *        Additional condition for the tables {@link #LEFT} and {@link #RIGHT}.
	 * @return The object, <code>null</code> if there is none.
	 */
	private TLID findOverlap(MOClass left, String leftObject, MOClass right, String rightObject, boolean sameTable,
			SQLExpression condition) throws SQLException {
		SQLExpression join = and(
			eqSQL(column(LEFT, leftObject), column(RIGHT, rightObject)),
			le(column(LEFT, BasicTypes.REV_MIN_DB_NAME), column(RIGHT, BasicTypes.REV_MAX_DB_NAME)),
			ge(column(LEFT, BasicTypes.REV_MAX_DB_NAME), column(RIGHT, BasicTypes.REV_MIN_DB_NAME)));
		if (_context.hasBranchSupport()) {
			join = and(join, eqSQL(column(LEFT, BasicTypes.BRANCH_DB_NAME), column(RIGHT, BasicTypes.BRANCH_DB_NAME)));
		}
		if (sameTable) {
			join = and(join, not(eqSQL(column(LEFT, BasicTypes.IDENTIFIER_DB_NAME),
				column(RIGHT, BasicTypes.IDENTIFIER_DB_NAME))));
		}
		SQLSelect select = select(
			columns(columnDef(column(LEFT, leftObject), leftObject)),
			innerJoin(table(dbName(left), LEFT), table(dbName(right), RIGHT), join),
			and(hasValue(column(LEFT, leftObject)), condition));
		select.setLimit(limit(literalInteger(0), literalInteger(1)));
		try (ResultSet result =
			query(select).toSql(_connection.getSQLDialect()).executeQuery(_connection)) {
			return result.next() ? IdentifierUtil.getId(result, 1) : null;
		}
	}

	private boolean exists(MOClass table, SQLExpression condition) throws SQLException {
		SQLSelect select =
			select(columns(columnDef(BasicTypes.IDENTIFIER_DB_NAME)), table(dbName(table)), condition);
		select.setLimit(limit(literalInteger(0), literalInteger(1)));
		try (ResultSet result =
			query(select).toSql(_connection.getSQLDialect()).executeQuery(_connection)) {
			return result.next();
		}
	}

	/**
	 * Condition for a column of a reference with an identifier.
	 */
	static SQLExpression hasValue(SQLExpression idColumn) {
		return not(eqSQL(idColumn, literalID(IdentifierUtil.nullIdForMandatoryDatabaseColumns())));
	}

	/**
	 * Moves the links.
	 */
	void move() throws SQLException {
		for (Entry<MoveId, Map<TLID, MovedReference>> entry : _moves.entrySet()) {
			move(entry.getKey(), entry.getValue());
		}
		Map<String, Set<TLID>> definitions = new LinkedHashMap<>();
		_moves.forEach((id, references) -> definitions.computeIfAbsent(id.linkTable(), key -> new LinkedHashSet<>())
			.addAll(references.keySet()));
		for (Entry<String, Set<TLID>> entry : definitions.entrySet()) {
			reportRemaining(tableType(_storedTypes, entry.getKey()), entry.getValue());
		}
	}

	private void reportRemaining(MOClass linkTable, Set<TLID> definitions) throws SQLException {
		SQLSelect select = select(columns(columnDef(count(literalInteger(1)), COUNT_ALIAS)), table(dbName(linkTable)),
			inSet(column(id(definitionOf(linkTable))), new ArrayList<>(definitions), DBType.ID));
		try (ResultSet result = query(select).toSql(_connection.getSQLDialect()).executeQuery(_connection)) {
			if (result.next() && result.getLong(1) > 0) {
				_log.info(result.getLong(1) + " links of references that are stored in columns remain in the table '"
					+ dbName(linkTable) + "', since their objects do not exist.", Log.WARN);
			}
		}
	}

	private void move(MoveId id, Map<TLID, MovedReference> references) throws SQLException {
		MOClass table = tableType(_adoptedTypes, id.table());
		Map<List<String>, LinkColumns> targets = new HashMap<>();
		Map<TLID, Map<TLID, LinkColumns>> assignment = new HashMap<>();
		for (MovedReference moved : references.values()) {
			Map<TLID, LinkColumns> byOwner = new HashMap<>();
			moved._columnsByOwner.forEach((owner, columns) -> byOwner.put(owner,
				targets.computeIfAbsent(InlineReference.attributes(columns), key -> id.storeInTarget()
					? LinkColumns.ofContainer(table, columns.getColumn(), columns.getReferenceColumn(),
						columns.getOrderColumn())
					: LinkColumns.ofTarget(table, columns.getColumn()))));
			assignment.put(moved._definition, byOwner);
		}
		LinkToColumnMove move = new LinkToColumnMove(_context, _log, _connection, table,
			tableType(_storedTypes, id.linkTable()), id.storeInTarget(), new LinkedHashSet<>(references.keySet()),
			(type, link) -> assignment.get(link.getLink().definition())
				.get(id.storeInTarget() ? link.getOtherType() : type));
		if (id.storeInTarget()) {
			move.loadOtherTypes(_adoptedTypes);
		}
		_log.info("Moving the values of the references " + names(references.values()) + " to the table '" + id.table()
			+ "'.");
		try {
			move.move();
		} catch (IOException ex) {
			throw new SQLException("Cannot move the links to the table '" + id.table() + "'.", ex);
		}
	}

	private static MOReference source(MOClass linkTable) {
		return (MOReference) linkTable.getAttribute(DBKnowledgeAssociation.REFERENCE_SOURCE_NAME);
	}

	private static MOReference target(MOClass linkTable) {
		return (MOReference) linkTable.getAttribute(DBKnowledgeAssociation.REFERENCE_DEST_NAME);
	}

	private static MOReference definitionOf(MOClass linkTable) {
		return (MOReference) linkTable.getAttribute(ApplicationObjectUtil.META_ATTRIBUTE_ATTR);
	}

	private static String id(MOReference reference) {
		return reference.getColumn(ReferencePart.name).getDBName();
	}

	private static String dbName(MOClass table) {
		return table.getDBMapping().getDBName();
	}

	private static MOClass tableType(MORepository types, String name) {
		MetaObject type = types.getTypeOrNull(name);
		return AlignTableLayoutProcessor.tableType(type);
	}

}
