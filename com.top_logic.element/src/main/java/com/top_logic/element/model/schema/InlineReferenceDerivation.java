/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.sql.DBType;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.DeletionPolicy;
import com.top_logic.dob.meta.MOReference.HistoryType;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.PrimitiveAttributeConfig;
import com.top_logic.dob.xml.DOXMLConstants;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.meta.StorageImplementation;
import com.top_logic.element.meta.kbbased.StorageImplementationFactory;
import com.top_logic.element.meta.kbbased.storage.LinkStorage.LinkStorageConfig;
import com.top_logic.element.meta.kbbased.storage.ListStorage;
import com.top_logic.element.meta.kbbased.storage.SetStorage;
import com.top_logic.element.meta.kbbased.storage.SingletonLinkStorage;
import com.top_logic.knowledge.KIReferenceConfig;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.service.xml.annotation.InlineReferences.InlineReference;
import com.top_logic.knowledge.wrap.list.FastListElement;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.util.DBColumnRequests;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.config.annotation.WithDBColumns;
import com.top_logic.model.util.TLModelUtil;

/**
 * Derivation of the columns for the references with a {@link WithDBColumns} annotation.
 *
 * <p>
 * A single reference that is no composition gets a reference to its target in each table that stores
 * owners of the reference. Its definition has the properties of the link table that stores the
 * reference without the annotation: what happens when the target is deleted, and which revision of
 * the target is referenced.
 * </p>
 *
 * <p>
 * The columns of a composition are part of the table of its parts: a reference to the container, one
 * to the composition itself, and the position in an ordered composition. All annotated compositions
 * with parts in the same table share these columns, since a part has only one container.
 * </p>
 */
class InlineReferenceDerivation {

	/** Name of the attribute with the container of a part, for all compositions sharing it. */
	static final String CONTAINER = "container";

	/** Name of the attribute with the composition containing a part. */
	static final String CONTAINER_REFERENCE = "containerReference";

	/** Name of the attribute with the position of a part in its container. */
	static final String CONTAINER_ORDER = "containerOrder";

	/** Suffix for the composition in the columns requested for a single composition. */
	private static final String REFERENCE_SUFFIX = "_REFERENCE";

	/** Suffix for the position in the columns requested for a single composition. */
	private static final String ORDER_SUFFIX = "_ORDER";

	/** Name of the table type that is the generalization of all referenced objects. */
	static final String ANY_OBJECT = "Object";

	/**
	 * The place of the values of a reference that is not requested by the model any longer.
	 *
	 * @param columns
	 *        The columns used so far.
	 * @param explicitNames
	 *        The names of those columns that are database names.
	 */
	record Retained(InlineReference columns, Set<String> explicitNames) {
		// Pure data.
	}

	/**
	 * What an attribute stores.
	 */
	private enum Role {
		TARGET, CONTAINER, COMPOSITION, ORDER;
	}

	/**
	 * The properties of a reference between two objects, taken from the link table.
	 */
	private record Semantics(HistoryType historyType, boolean branchGlobal, DeletionPolicy deletionPolicy) {

		static final Semantics OWNED =
			new Semantics(HistoryType.CURRENT, false, DeletionPolicy.DELETE_REFERER);

		@Override
		public String toString() {
			return "history type '" + historyType().getExternalName() + "', deletion policy '"
				+ deletionPolicy().getExternalName() + "'" + (branchGlobal() ? ", global" : "");
		}
	}

	/**
	 * An attribute storing a part of the value of a reference.
	 */
	static class InlineColumn {

		final String _name;

		private final boolean _explicitName;

		private final Role _role;

		private final Semantics _semantics;

		/** The references stored in the attribute. */
		final Set<TLReference> _users = new LinkedHashSet<>();

		/** The tables of the referenced objects. */
		private final Set<String> _targetTables = new TreeSet<>();

		InlineColumn(String name, boolean explicitName, Role role, Semantics semantics) {
			_name = name;
			_explicitName = explicitName;
			_role = role;
			_semantics = semantics;
		}

		TLReference user() {
			return _users.iterator().next();
		}

		void addUsers(InlineColumn other) {
			_users.addAll(other._users);
			_targetTables.addAll(other._targetTables);
		}

		AttributeConfig createDefinition() {
			String dbName = _explicitName ? _name : null;
			if (_role == Role.ORDER) {
				PrimitiveAttributeConfig order = TypedConfiguration.newConfigItem(PrimitiveAttributeConfig.class);
				order.setAttributeName(_name);
				DBColumnDerivation.set(order, DOXMLConstants.DB_NAME_ATTRIBUTE, dbName);
				order.setValueType(MOPrimitive.INTEGER);
				order.setDBType(DBType.INT);
				order.setContributed(true);
				return order;
			}
			KIReferenceConfig result = TypedConfiguration.newConfigItem(KIReferenceConfig.class);
			result.setAttributeName(_name);
			result.setDBName(dbName);
			boolean monomorphic = _role != Role.CONTAINER && _targetTables.size() == 1;
			result.setMonomorphic(monomorphic);
			result.setValueType(monomorphic ? _targetTables.iterator().next() : ANY_OBJECT);
			result.setHistoryType(_semantics.historyType());
			result.setBranchGlobal(_semantics.branchGlobal());
			result.setDeletionPolicy(_semantics.deletionPolicy());
			result.setContributed(true);
			return result;
		}
	}

	/**
	 * The storage of a reference in a link table.
	 */
	private record LinkTable(String name, MOReference source, MOReference dest) {

		/** Whether a composition with these links can be stored in the table of its parts. */
		boolean isPlainComposition() {
			return dest().getHistoryType() == HistoryType.CURRENT && !dest().isBranchGlobal()
				&& dest().getDeletionPolicy() == DeletionPolicy.DELETE_REFERER && !source().isContainer();
		}

		Semantics semantics() {
			DeletionPolicy policy = switch (dest().getDeletionPolicy()) {
				case VETO -> DeletionPolicy.VETO;
				case STABILISE_REFERENCE -> DeletionPolicy.STABILISE_REFERENCE;
				case CLEAR_REFERENCE, DELETE_REFERER ->
					// Deleting the target deletes the link, and the link deletes its container.
					source().isContainer() ? DeletionPolicy.DELETE_REFERER : DeletionPolicy.CLEAR_REFERENCE;
			};
			return new Semantics(dest().getHistoryType(), dest().isBranchGlobal(), policy);
		}
	}

	private final DBColumnDerivation _derivation;

	private final MORepository _repository;

	private final Map<String, Retained> _retained;

	/** For each reference, whether it is stored inline. */
	private final Map<TLReference, Boolean> _inline = new HashMap<>();

	/** The requested attributes by table and name. */
	private final Map<String, Map<String, InlineColumn>> _columns = new TreeMap<>();

	/** The columns of the references by table and name of the reference. */
	private final Map<String, Map<String, InlineReference>> _references = new TreeMap<>();

	/** The single references with owners in the generic table, with the types of the owners. */
	private final Map<TLReference, Set<TLClass>> _genericOwners = new LinkedHashMap<>();

	private final Set<TLReference> _compositions = new LinkedHashSet<>();

	/**
	 * Creates a {@link InlineReferenceDerivation}.
	 *
	 * @param retained
	 *        The references that are stored inline without a request of the model, by qualified name.
	 */
	InlineReferenceDerivation(DBColumnDerivation derivation, MORepository repository, Map<String, Retained> retained) {
		_derivation = derivation;
		_repository = repository;
		_retained = retained;
	}

	/**
	 * The reference whose storage the given one uses.
	 *
	 * @return The given reference, if it has a storage of its own.
	 */
	static TLReference storagePart(TLReference reference) {
		return StorageImplementationFactory.storageTemplate(reference) instanceof TLReference template ? template
			: reference;
	}

	/**
	 * Checks the use of the annotation at the given reference.
	 */
	void check(TLReference reference) {
		WithDBColumns annotation = reference.getAnnotationLocal(WithDBColumns.class);
		boolean requested = DBColumnRequests.requestsInlineStorage(reference);
		TLReference storagePart = storagePart(reference);
		if (annotation != null && storagePart != reference
			&& requested != DBColumnRequests.requestsInlineStorage(storagePart)) {
			error("The annotation " + DBColumnDerivation.ANNOTATION + " of " + quoted(reference)
				+ " contradicts the overridden reference " + quoted(storagePart)
				+ ". An overriding reference stores its values in the same place, only the overridden one can be"
				+ " annotated.");
			return;
		}
		if (!requested || (annotation == null && storagePart != reference)) {
			return;
		}
		if (!TLModelUtil.isForwardReference(reference)) {
			error("The backward reference " + quoted(reference) + " cannot be stored in a column with "
				+ DBColumnDerivation.ANNOTATION + ": it has no values of its own. The forward reference must be"
				+ " annotated instead.");
			return;
		}
		if (reference.isMultiple() && !reference.isComposite()) {
			error("The reference " + quoted(reference) + " cannot be stored in a column with "
				+ DBColumnDerivation.ANNOTATION + ", since it has multiple values and is no composition.");
			return;
		}
		if (reference.isAbstract() || storagePart != reference) {
			return;
		}
		String explicitStorage = "The annotation " + DBColumnDerivation.ANNOTATION + " of the reference "
			+ quoted(reference) + " has no effect: ";
		if (reference.getAnnotation(TLStorage.class) != null) {
			_derivation.warn(explicitStorage + "its storage is configured explicitly.");
			return;
		}
		Optional<LinkTable> linkTable = linkTable(reference);
		if (linkTable.isEmpty()) {
			_derivation.warn(explicitStorage + "its values are not stored in a link table.");
			return;
		}
		checkComposition(reference, linkTable.get());
	}

	private void checkComposition(TLReference reference, LinkTable linkTable) {
		if (reference.isComposite() && !linkTable.isPlainComposition()) {
			error("The composition " + quoted(reference) + " cannot be stored in the table of its parts with "
				+ DBColumnDerivation.ANNOTATION + ": this requires the history type '"
				+ HistoryType.CURRENT.getExternalName() + "' and the deletion policy '"
				+ DeletionPolicy.CLEAR_REFERENCE.getExternalName() + "'.");
		}
	}

	/**
	 * The link table that stores the given reference without the annotation.
	 */
	private Optional<LinkTable> linkTable(TLReference reference) {
		String table = linkTable(reference, _repository);
		if (table == null || !(_repository.getTypeOrNull(table) instanceof MOClass type)) {
			return Optional.empty();
		}
		return Optional.of(new LinkTable(table,
			(MOReference) type.getAttribute(DBKnowledgeAssociation.REFERENCE_SOURCE_NAME),
			(MOReference) type.getAttribute(DBKnowledgeAssociation.REFERENCE_DEST_NAME)));
	}

	/**
	 * The link table that stores the given reference without storage configuration.
	 *
	 * @return <code>null</code>, if the reference is not stored in a link table.
	 */
	static String linkTable(TLReference reference, MORepository repository) {
		boolean unversioned = repository.getTypeOrNull(TLAnnotations.getTable(reference.getOwner())) != null
			&& StorageImplementationFactory.unversionedStorage(reference, repository);
		PolymorphicConfiguration<? extends StorageImplementation> storage =
			StorageImplementationFactory.defaultReferenceStorage(reference, unversioned);
		Class<?> implementation = storage.getImplementationClass();
		return storage instanceof LinkStorageConfig links && (implementation == SingletonLinkStorage.class
			|| implementation == SetStorage.class || implementation == ListStorage.class) ? links.getTable() : null;
	}

	/**
	 * Adds the references of the objects of the given type.
	 *
	 * @param table
	 *        The table of the objects.
	 */
	void addType(TLClass type, String table) {
		for (TLStructuredTypePart part : type.getAllParts()) {
			if (!(part instanceof TLReference reference) || reference.isAbstract()) {
				continue;
			}
			TLReference stored = storagePart(reference);
			if (!_inline.computeIfAbsent(stored, this::isInline).booleanValue()) {
				continue;
			}
			if (stored.isComposite()) {
				if (_compositions.add(stored)) {
					addComposition(stored);
				}
			} else if (TLAnnotations.GENERIC_TABLE_NAME.equals(table)) {
				_genericOwners.computeIfAbsent(stored, key -> new LinkedHashSet<>()).add(type);
			} else {
				addReference(stored, table);
			}
		}
	}

	private Boolean isInline(TLReference reference) {
		boolean requested = DBColumnRequests.requestsInlineStorage(reference);
		if (!requested && !_retained.containsKey(TLModelUtil.qualifiedName(reference))) {
			return Boolean.FALSE;
		}
		if (!TLModelUtil.isForwardReference(reference) || reference.getAnnotation(TLStorage.class) != null
			|| linkTable(reference).isEmpty()) {
			return Boolean.FALSE;
		}
		if (!requested) {
			// Not checked as annotated reference.
			if (reference.isMultiple() && !reference.isComposite()) {
				error("The reference " + quoted(reference)
					+ " is stored in a column, but has multiple values now. A migration is required.");
				return Boolean.FALSE;
			}
			checkComposition(reference, linkTable(reference).get());
		}
		return Boolean.TRUE;
	}

	private void addReference(TLReference reference, String table) {
		InlineReference columns = columns(reference);
		String name = columns.getColumn();
		InlineColumn column = new InlineColumn(name, isExplicitName(reference, name), Role.TARGET,
			linkTable(reference).get().semantics());
		column._users.add(reference);
		column._targetTables.addAll(targetTables(reference));
		addColumn(table, column);
		_references.computeIfAbsent(table, key -> new TreeMap<>()).put(columns.getName(), columns);
	}

	private void addComposition(TLReference reference) {
		Map<String, Set<TLClass>> parts = new TreeMap<>();
		for (TLClass type : concreteTypes(reference.getType())) {
			parts.computeIfAbsent(TLAnnotations.getTable(type), key -> new LinkedHashSet<>()).add(type);
		}
		if (parts.isEmpty()) {
			_derivation.warn("The annotation " + DBColumnDerivation.ANNOTATION + " of the composition "
				+ quoted(reference) + " has no effect: there is no concrete type of its parts.");
			return;
		}
		if (parts.size() > 1 || parts.containsKey(TLAnnotations.GENERIC_TABLE_NAME)) {
			error("The composition " + quoted(reference) + " cannot be stored in the table of its parts with "
				+ DBColumnDerivation.ANNOTATION + ", since " + (parts.size() > 1
					? "the parts are stored in several tables: "
					: "the table of the parts has no columns for references: ")
				+ parts.entrySet().stream().map(entry -> types(entry.getValue()) + " in '" + entry.getKey() + "'")
					.collect(Collectors.joining(", "))
				+ ". The annotation <table> of the types selects the table.");
			return;
		}

		String table = parts.keySet().iterator().next();
		if (!isUnversioned(table)) {
			Set<TLClass> owners = concreteTypes(reference.getOwner()).stream()
				.filter(type -> isUnversioned(TLAnnotations.getTable(type)))
				.collect(Collectors.toCollection(LinkedHashSet::new));
			if (!owners.isEmpty()) {
				error("The composition " + quoted(reference) + " cannot be stored in the table '" + table
					+ "' of its parts with " + DBColumnDerivation.ANNOTATION + ", since this table is versioned, but the"
					+ " objects of " + types(owners) + " are stored without history. An object with a history cannot"
					+ " refer to a container without history.");
				return;
			}
		}
		InlineReference columns = columns(reference);
		addContainerColumn(table, reference, columns.getColumn(), Role.CONTAINER);
		addContainerColumn(table, reference, columns.getReferenceColumn(), Role.COMPOSITION);
		if (columns.getOrderColumn() != null) {
			addContainerColumn(table, reference, columns.getOrderColumn(), Role.ORDER);
		}
		_references.computeIfAbsent(table, key -> new TreeMap<>()).put(columns.getName(), columns);
	}

	private void addContainerColumn(String table, TLReference reference, String name, Role role) {
		InlineColumn column = new InlineColumn(name, isExplicitName(reference, name), role, Semantics.OWNED);
		column._users.add(reference);
		if (role == Role.COMPOSITION) {
			column._targetTables.add(ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE);
		}
		addColumn(table, column);
	}

	/**
	 * The names of the attributes that store the given reference.
	 */
	private InlineReference columns(TLReference reference) {
		String name = TLModelUtil.qualifiedName(reference);
		boolean ordered = reference.isComposite() && reference.isMultiple() && reference.isOrdered();
		Retained retained = _retained.get(name);
		if (retained != null && !DBColumnRequests.requestsInlineStorage(reference)) {
			InlineReference columns = retained.columns();
			if (InlineReference.isStoredInTarget(columns) != reference.isComposite()
				|| ordered && columns.getOrderColumn() == null) {
				error("The columns storing the reference " + quoted(reference)
					+ " do not fit to its current definition. A migration is required.");
			}
			return TypedConfiguration.copy(columns);
		}

		InlineReference result = TypedConfiguration.newConfigItem(InlineReference.class);
		result.setName(name);
		String prefix = DBColumnRequests.getColumnName(reference);
		if (!reference.isComposite()) {
			result.setColumn(prefix == null ? reference.getName() : prefix);
			return result;
		}
		result.setColumn(prefix == null ? CONTAINER : prefix);
		result.setReferenceColumn(prefix == null ? CONTAINER_REFERENCE : prefix + REFERENCE_SUFFIX);
		if (ordered) {
			result.setOrderColumn(prefix == null ? CONTAINER_ORDER : prefix + ORDER_SUFFIX);
		}
		return result;
	}

	private boolean isExplicitName(TLReference reference, String column) {
		if (DBColumnRequests.requestsInlineStorage(reference)) {
			return DBColumnRequests.getColumnName(reference) != null;
		}
		return _retained.get(TLModelUtil.qualifiedName(reference)).explicitNames().contains(column);
	}

	private boolean isUnversioned(String table) {
		return _repository.getTypeOrNull(table) instanceof MOClass type && !type.isVersioned();
	}

	private Set<String> targetTables(TLReference reference) {
		if (reference.getType() instanceof TLEnumeration) {
			return Set.of(FastListElement.OBJECT_NAME);
		}
		return concreteTypes(reference.getType()).stream().map(TLAnnotations::getTable)
			.collect(Collectors.toCollection(TreeSet::new));
	}

	private static List<TLClass> concreteTypes(TLType type) {
		if (!(type instanceof TLClass classType)) {
			return List.of();
		}
		return TLModelUtil.getReflexiveTransitiveSpecializations(List.of(classType)).stream()
			.filter(specialization -> !specialization.isAbstract()).collect(Collectors.toList());
	}

	private void addColumn(String table, InlineColumn column) {
		InlineColumn existing =
			_columns.computeIfAbsent(table, key -> new TreeMap<>()).putIfAbsent(column._name, column);
		if (existing != null) {
			merge(table, existing, column);
		}
	}

	private void merge(String table, InlineColumn column, InlineColumn other) {
		boolean sameReference = column._users.containsAll(other._users);
		if (!sameReference && column._role == Role.TARGET && other._role == Role.TARGET
			&& haveCommonOwner(column._users, other._users)) {
			error("The references " + quoted(column.user()) + " and " + quoted(other.user())
				+ " are stored in the same column '" + column._name + "' of the table '" + table + "'. "
				+ DBColumnDerivation.suggestName(other.user()));
		} else if (column._role != other._role || !column._semantics.equals(other._semantics)) {
			error("The references " + quoted(column.user()) + " (" + column._semantics + ") and " + quoted(other.user())
				+ " (" + other._semantics + ") use the same column '" + column._name + "' of the table '" + table
				+ "' in different ways. " + DBColumnDerivation.suggestName(other.user()));
		}
		column.addUsers(other);
	}

	/**
	 * Whether there are objects with both kinds of references.
	 */
	private static boolean haveCommonOwner(Set<TLReference> left, Set<TLReference> right) {
		for (TLReference first : left) {
			for (TLReference second : right) {
				if (first.getDefinition() == second.getDefinition()) {
					continue;
				}
				for (TLClass type : concreteTypes(first.getOwner())) {
					if (type.getAllParts().contains(first) && type.getAllParts().contains(second)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/**
	 * Reports the problems found after all types are added.
	 */
	void checkOwners() {
		_genericOwners.forEach((reference, types) -> error("The reference " + quoted(reference)
			+ " cannot be stored in a column with " + DBColumnDerivation.ANNOTATION + ", since the objects of "
			+ types(types) + " are stored in the table '" + TLAnnotations.GENERIC_TABLE_NAME
			+ "', which has no columns for references. The annotation <table> of the types selects the table."));
	}

	/**
	 * The names of all tables with inline references.
	 */
	Set<String> tables() {
		return _references.keySet();
	}

	/**
	 * The references stored in the given table.
	 */
	Collection<InlineReference> references(String table) {
		return _references.getOrDefault(table, Map.of()).values();
	}

	/**
	 * Computes the attributes that must be added to the given table.
	 */
	void deriveColumns(DBColumnDerivation.Table table) {
		for (InlineColumn column : _columns.getOrDefault(table._name, Map.of()).values()) {
			MOAttribute declared = table._declaration.getAttributeOrNull(column._name);
			if (declared != null) {
				if (!fits(column, declared)) {
					error("The reference " + quoted(column.user()) + " cannot be stored in the declared attribute '"
						+ column._name + "' of the table '" + table._name + "': the declaration does not fit. "
						+ DBColumnDerivation.suggestName(column.user()));
				}
				continue;
			}
			InlineColumn inherited = _derivation.inherited(table, other -> other._inlineColumns.get(column._name));
			if (inherited == null) {
				table._inlineColumns.put(column._name, column);
			} else {
				merge(table._name, inherited, column);
			}
		}
	}

	private static boolean fits(InlineColumn column, MOAttribute declared) {
		if (column._role == Role.ORDER) {
			return declared.getMetaObject() == MOPrimitive.INTEGER;
		}
		if (!(declared instanceof MOReference reference)
			|| reference.getHistoryType() != column._semantics.historyType()) {
			return false;
		}
		return !reference.isMonomorphic() || (column._role != Role.CONTAINER
			&& column._targetTables.equals(Set.of(reference.getMetaObject().getName())));
	}

	/**
	 * Checks that no property is stored under the name of an attribute with a reference.
	 */
	void checkProperties(DBColumnDerivation.Table table) {
		for (Map.Entry<String, TLStructuredTypePart> property : table._propertyNames.entrySet()) {
			String name = property.getKey();
			InlineColumn column = table._inlineColumns.get(name);
			if (column == null) {
				column = _derivation.inherited(table, other -> other._inlineColumns.get(name));
			}
			if (column != null) {
				error("The property " + DBColumnDerivation.quoted(property.getValue()) + " has the same name as the column '" + name
					+ "' of the reference " + quoted(column.user()) + " in the table '" + table._name + "'. "
					+ DBColumnDerivation.suggestName(column.user()));
			}
		}
	}

	private static String types(Collection<TLClass> types) {
		return types.stream().map(DBColumnDerivation::quoted).collect(Collectors.joining(", "));
	}

	private void error(String message) {
		_derivation.error(message);
	}

	private static String quoted(TLReference reference) {
		return DBColumnDerivation.quoted(reference);
	}

}
