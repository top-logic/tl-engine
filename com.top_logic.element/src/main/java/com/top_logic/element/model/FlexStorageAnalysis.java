/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.element.meta.kbbased.storage.ColumnStorage;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.util.TLModelUtil;

/**
 * Analysis which properties of a model store their values in the generic attribute tables, although
 * the objects have a table of their own.
 *
 * <p>
 * A property with a {@link ColumnStorage} stores its value in the column with the name of its
 * {@link ColumnStorage#getStorageAttribute(MetaObject) storage attribute}, if the table of the object has
 * such a column. Otherwise, the value is a row of {@value AbstractFlexDataManager#FLEX_DATA_DB_NAME}
 * or, for a binary value, of {@value AbstractFlexDataManager#FLEX_BINARY_DATA_DB_NAME}. The table is
 * the one of the concrete type of the object. The same inherited property can therefore have a
 * column for the objects of one type and none for the objects of another type.
 * </p>
 *
 * <p>
 * Types in the table {@value TLAnnotations#GENERIC_TABLE_NAME} are not considered: this table has no
 * columns for properties.
 * </p>
 */
public class FlexStorageAnalysis {

	/**
	 * A table with the types storing their objects there, and the properties of these types without
	 * a column.
	 *
	 * @param table
	 *        The analyzed table.
	 * @param types
	 *        The concrete types that store their objects in the table.
	 * @param flexData
	 *        The properties of the types with values in
	 *        {@value AbstractFlexDataManager#FLEX_DATA_DB_NAME}. An inherited property is the one of
	 *        the declaring type and is contained only once.
	 * @param flexBinary
	 *        The properties of the types with values in
	 *        {@value AbstractFlexDataManager#FLEX_BINARY_DATA_DB_NAME}.
	 */
	public record TableUsage(MOStructure table, List<TLClass> types, Set<TLProperty> flexData,
			Set<TLProperty> flexBinary) {

		/**
		 * Whether there is a property without a column in the {@link #table()}.
		 */
		public boolean hasFlexProperties() {
			return !flexData().isEmpty() || !flexBinary().isEmpty();
		}

		/**
		 * The number of columns of the {@link #table()} in the database.
		 */
		public int columnCount() {
			return table().getDBMapping().getDBAttributes().size();
		}

		/**
		 * Description of the properties without a column in a single line.
		 */
		public String describe() {
			List<String> storages = new ArrayList<>();
			addStorage(storages, AbstractFlexDataManager.FLEX_DATA_DB_NAME, flexData());
			addStorage(storages, AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME, flexBinary());
			return "Table '" + table().getDBMapping().getDBName() + "' with " + columnCount()
				+ " columns, properties without a column: " + (flexData().size() + flexBinary().size()) + ". "
				+ String.join(". ", storages) + ".";
		}

		private static void addStorage(List<String> storages, String storage, Collection<TLProperty> properties) {
			if (properties.isEmpty()) {
				return;
			}
			Map<String, List<String>> namesByOwner = new TreeMap<>();
			for (TLProperty property : properties) {
				namesByOwner.computeIfAbsent(TLModelUtil.qualifiedName(property.getOwner()), x -> new ArrayList<>())
					.add(property.getName());
			}
			storages.add("Stored in " + storage + ": " + namesByOwner.entrySet().stream()
				.map(entry -> entry.getKey() + " (" + String.join(", ", entry.getValue()) + ")")
				.collect(Collectors.joining(", ")));
		}

	}

	private final MORepository _repository;

	private final Map<String, TableUsage> _usages = new TreeMap<>();

	private FlexStorageAnalysis(MORepository repository) {
		_repository = repository;
	}

	/**
	 * Analyzes the given model.
	 *
	 * @param model
	 *        The model with the types to analyze.
	 * @param repository
	 *        The definitions of the tables that store the objects of the model.
	 * @return All tables other than {@value TLAnnotations#GENERIC_TABLE_NAME} that store objects of
	 *         concrete types, including those with a column for each property. The tables are
	 *         ordered by name.
	 */
	public static List<TableUsage> analyze(TLModel model, MORepository repository) {
		FlexStorageAnalysis analysis = new FlexStorageAnalysis(repository);
		for (TLModule module : model.getModules()) {
			for (TLType type : module.getTypes()) {
				if (type instanceof TLClass classType && !classType.isAbstract()) {
					analysis.addType(classType);
				}
			}
		}
		return new ArrayList<>(analysis._usages.values());
	}

	private void addType(TLClass type) {
		String tableName = TLAnnotations.getTable(type);
		if (TLAnnotations.GENERIC_TABLE_NAME.equals(tableName)
			|| !(_repository.getTypeOrNull(tableName) instanceof MOStructure table)) {
			return;
		}

		TableUsage usage = _usages.computeIfAbsent(tableName,
			x -> new TableUsage(table, new ArrayList<>(), new LinkedHashSet<>(), new LinkedHashSet<>()));
		usage.types().add(type);
		for (TLStructuredTypePart part : type.getAllParts()) {
			if (part instanceof TLProperty property && isFlexProperty(property, table)) {
				(isBinary(property) ? usage.flexBinary() : usage.flexData()).add(property);
			}
		}
	}

	/**
	 * Whether the given property of an object in the given table has its value in one of the generic
	 * attribute tables.
	 *
	 * @param property
	 *        A property of the concrete type of the object, may be inherited.
	 * @param table
	 *        The table of the concrete type of the object.
	 */
	private static boolean isFlexProperty(TLProperty property, MOStructure table) {
		if (property.isAbstract()) {
			return false;
		}
		try {
			// Note: Only the relevant storages are created. The storage of a derived property may
			// require services that are not yet started while the model is loaded.
			PolymorphicConfiguration<?> config = PrimitiveStorage.storageConfig(property);
			if (config == null || !ColumnStorage.class.isAssignableFrom(config.getImplementationClass())) {
				return false;
			}
			return property.getStorageImplementation() instanceof ColumnStorage storage
				&& !storage.isReadOnly()
				&& table.getAttributeOrNull(storage.getStorageAttribute(table)) == null;
		} catch (RuntimeException ex) {
			// Safety. An invalid property must not prevent the analysis of the others.
			Logger.warn("Cannot analyze the storage of property '" + TLModelUtil.qualifiedName(property) + "'.", ex,
				FlexStorageAnalysis.class);
			return false;
		}
	}

	private static boolean isBinary(TLProperty property) {
		// Note: A column storage encodes multiple values as text.
		return !property.isMultiple() && property.getType() instanceof TLPrimitive primitive
			&& primitive.getKind() == TLPrimitive.Kind.BINARY;
	}

}
