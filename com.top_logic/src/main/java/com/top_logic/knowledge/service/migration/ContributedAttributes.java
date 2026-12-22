/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.equal.ConfigEquality;
import com.top_logic.basic.db.schema.setup.config.KeyAttributes;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.DBConfiguration;
import com.top_logic.dob.schema.config.IndexConfig;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.schema.config.PrimitiveAttributeConfig;
import com.top_logic.dob.schema.config.ReferenceAttributeConfig;
import com.top_logic.knowledge.service.xml.annotation.InlineReferences;
import com.top_logic.knowledge.service.xml.annotation.InlineReferences.InlineReference;

/**
 * Comparison of the {@link AttributeConfig#isContributed() contributed} attributes and
 * {@link IndexConfig#isContributed() indexes} of a stored schema with those of the configured one.
 *
 * <p>
 * A contributed attribute appears in the configured schema when the application requests it. It is
 * neither dropped nor made smaller when the application does not request it any longer: its column
 * contains data. A contributed index is dropped in this case. The
 * {@link #target(SchemaConfiguration, SchemaConfiguration) target schema}
 * therefore describes the tables an existing database has after its automatic adaption.
 * </p>
 *
 * @see SchemaAdaption
 * @see MigrationContext#getTargetSchema()
 */
public class ContributedAttributes {

	/**
	 * The schema of an existing database after its automatic adaption.
	 *
	 * <p>
	 * The result is the configured schema with the following additions: a contributed attribute that
	 * only the stored schema has is retained together with the {@link InlineReferences model
	 * references} stored in it. A contributed text attribute keeps the size of the stored schema, if
	 * this is larger, a contributed reference still stores the type of the referenced object. The
	 * contributed indexes are those of the configured schema.
	 * </p>
	 *
	 * @param stored
	 *        The schema describing the existing tables. Not modified.
	 * @param configured
	 *        The schema of the application. Not modified.
	 * @return The given configured schema, if neither schema has contributed parts.
	 */
	public static SchemaConfiguration target(SchemaConfiguration stored, SchemaConfiguration configured) {
		if (!hasContributed(stored) && !hasContributed(configured)) {
			return configured;
		}
		SchemaConfiguration target = TypedConfiguration.copy(configured);
		for (MetaObjectConfig targetType : superTypesFirst(target)) {
			MetaObjectConfig storedType = type(stored, targetType.getObjectName());
			if (storedType != null) {
				for (AttributeConfig attribute : targetType.getAttributes()) {
					if (attribute.isContributed()) {
						enlarge(attribute, attribute(storedType, attribute.getAttributeName()));
					}
				}
				for (AttributeConfig storedAttribute : storedType.getAttributes()) {
					if (storedAttribute.isContributed()) {
						retain(target, targetType, storedAttribute);
					}
				}
			}
			targetType.getAttributes().removeIf(attribute -> attribute.isContributed()
				&& mergeIntoSuperType(target, targetType, attribute));
			if (storedType != null) {
				retainReferences(target, targetType, storedType);
			}
		}
		completeKeyAttributes(target);
		return target;
	}

	/**
	 * Keeps storing the model references of the stored type in its columns.
	 */
	private static void retainReferences(SchemaConfiguration target, MetaObjectConfig targetType,
			MetaObjectConfig storedType) {
		for (InlineReference reference : references(storedType)) {
			if (reference(targetType, reference.getName()) == null && InlineReference.attributes(reference).stream()
				.allMatch(name -> inheritedAttribute(target, targetType, name) != null)) {
				addReference(targetType, TypedConfiguration.copy(reference));
			}
		}
	}

	private static void retain(SchemaConfiguration target, MetaObjectConfig targetType, AttributeConfig attribute) {
		if (attribute(targetType, attribute.getAttributeName()) != null
			|| mergeIntoSuperType(target, targetType, attribute)) {
			return;
		}
		if (columnOwner(target, targetType, attribute) != null) {
			// Another attribute uses the column.
			return;
		}
		targetType.getAttributes().add(TypedConfiguration.copy(attribute));
	}

	/**
	 * Whether a super type of the given type has the given attribute.
	 */
	private static boolean mergeIntoSuperType(SchemaConfiguration target, MetaObjectConfig type,
			AttributeConfig attribute) {
		MetaObjectConfig ancestor = superType(target, type);
		while (ancestor != null) {
			AttributeConfig inherited = attribute(ancestor, attribute.getAttributeName());
			if (inherited != null) {
				if (inherited.isContributed()) {
					enlarge(inherited, attribute);
				}
				return true;
			}
			ancestor = superType(target, ancestor);
		}
		return false;
	}

	/**
	 * Extends the attribute to store all values of the other one: a text gets the size of the other
	 * one, if this is larger, a reference becomes polymorphic, if the other one is.
	 */
	public static void enlarge(AttributeConfig attribute, AttributeConfig other) {
		if (attribute instanceof PrimitiveAttributeConfig text && other instanceof PrimitiveAttributeConfig otherText
			&& dbType(text) == DBType.STRING && dbType(otherText) == DBType.STRING && size(otherText) > size(text)) {
			text.setDBSize(Integer.valueOf(size(otherText)));
		}
		if (attribute instanceof ReferenceAttributeConfig reference
			&& other instanceof ReferenceAttributeConfig otherReference && reference.isMonomorphic()
			&& !otherReference.isMonomorphic()) {
			reference.setMonomorphic(false);
			reference.setValueType(otherReference.getValueType());
		}
	}

	private static DBType dbType(PrimitiveAttributeConfig attribute) {
		DBType result = attribute.getDBType();
		return result == null && attribute.getValueType() instanceof MOPrimitive primitive
			? primitive.getDefaultSQLType() : result;
	}

	private static int size(PrimitiveAttributeConfig attribute) {
		Integer result = attribute.getDBSize();
		if (result != null) {
			return result.intValue();
		}
		return attribute.getValueType() instanceof MOPrimitive primitive ? primitive.getDefaultSQLSize() : 0;
	}

	/**
	 * The stored schema with the contributed attributes and indexes of the given
	 * {@link #target(SchemaConfiguration, SchemaConfiguration) target schema}.
	 *
	 * <p>
	 * All declared parts are those of the stored schema, also if they differ from the target schema.
	 * Types that only one schema has are not changed.
	 * </p>
	 *
	 * @param stored
	 *        The schema describing the existing tables. Not modified.
	 * @param target
	 *        The result of {@link #target(SchemaConfiguration, SchemaConfiguration)} for the stored
	 *        schema. Not modified.
	 * @return The given stored schema, if there is no difference.
	 */
	public static SchemaConfiguration adopt(SchemaConfiguration stored, SchemaConfiguration target) {
		if (stored == target || !hasContributed(target) && !hasContributed(stored)) {
			return stored;
		}
		SchemaConfiguration result = null;
		for (String name : List.copyOf(stored.getMetaObjects().getTypes().keySet())) {
			MetaObjectConfig storedType = type(stored, name);
			MetaObjectConfig targetType = type(target, name);
			if (storedType == null || targetType == null) {
				continue;
			}
			List<AttributeConfig> attributes = new ArrayList<>();
			for (AttributeConfig attribute : storedType.getAttributes()) {
				if (!isReplaced(target, targetType, attribute)) {
					attributes.add(attribute);
				}
			}
			for (AttributeConfig attribute : targetType.getAttributes()) {
				if (attribute.isContributed()) {
					attributes.add(attribute);
				}
			}
			boolean sameAttributes = same(storedType.getAttributes(), attributes);
			boolean sameReferences = same(references(storedType), references(targetType));
			List<IndexConfig> indexes = adoptedIndexes(storedType, targetType);
			boolean sameIndexes = same(storedType.getIndex(), indexes);
			if (sameAttributes && sameReferences && sameIndexes) {
				continue;
			}
			if (result == null) {
				result = TypedConfiguration.copy(stored);
			}
			MetaObjectConfig adoptedType = type(result, name);
			if (!sameAttributes) {
				List<AttributeConfig> adopted = adoptedType.getAttributes();
				adopted.clear();
				for (AttributeConfig attribute : attributes) {
					adopted.add(TypedConfiguration.copy(attribute));
				}
			}
			if (!sameIndexes) {
				List<IndexConfig> adopted = adoptedType.getIndex();
				adopted.clear();
				for (IndexConfig index : indexes) {
					adopted.add(TypedConfiguration.copy(index));
				}
			}
			if (!sameReferences) {
				adoptedType.getAnnotations().removeIf(InlineReferences.class::isInstance);
				references(targetType)
					.forEach(reference -> addReference(adoptedType, TypedConfiguration.copy(reference)));
			}
		}
		if (result == null) {
			return stored;
		}
		completeKeyAttributes(result);
		return result;
	}

	/**
	 * The declared indexes of the stored type and the contributed ones of the target type.
	 */
	private static List<IndexConfig> adoptedIndexes(MetaObjectConfig storedType, MetaObjectConfig targetType) {
		List<IndexConfig> result = new ArrayList<>();
		Set<String> declared = new HashSet<>();
		for (IndexConfig index : storedType.getIndex()) {
			if (!index.isContributed()) {
				result.add(index);
				declared.add(index.getName());
			}
		}
		for (IndexConfig index : targetType.getIndex()) {
			if (index.isContributed() && !declared.contains(index.getName())) {
				result.add(index);
			}
		}
		return result;
	}

	/**
	 * The model references that the given type stores in its columns.
	 */
	public static List<InlineReference> references(MetaObjectConfig type) {
		InlineReferences annotation = type.getAnnotation(InlineReferences.class);
		return annotation == null ? List.of() : annotation.getReferences();
	}

	/**
	 * The columns of the given type for the model reference with the given name, <code>null</code> if
	 * the type does not store it.
	 */
	public static InlineReference reference(MetaObjectConfig type, String name) {
		return references(type).stream().filter(reference -> name.equals(reference.getName())).findFirst()
			.orElse(null);
	}

	/**
	 * Adds a model reference that the given type stores in its columns.
	 */
	public static void addReference(MetaObjectConfig type, InlineReference reference) {
		InlineReferences annotation = type.getAnnotation(InlineReferences.class);
		if (annotation == null) {
			annotation = TypedConfiguration.newConfigItem(InlineReferences.class);
			type.getAnnotations().add(annotation);
		}
		annotation.getReferences().add(reference);
	}

	/**
	 * Makes the columns with the container of a part {@link KeyAttributes key attributes}.
	 *
	 * <p>
	 * Each change of a part must contain its container and the composition: a change of the order is a
	 * change of the container.
	 * </p>
	 *
	 * @param schema
	 *        The schema to modify.
	 */
	public static void completeKeyAttributes(SchemaConfiguration schema) {
		List<MetaObjectConfig> types = null;
		for (MetaObjectConfig type : superTypesFirst(schema)) {
			Set<String> required = new LinkedHashSet<>();
			for (InlineReference reference : references(type)) {
				if (InlineReference.isStoredInTarget(reference)) {
					required.add(reference.getColumn());
					required.add(reference.getReferenceColumn());
				}
			}
			if (required.isEmpty()) {
				continue;
			}
			if (types == null) {
				types = superTypesFirst(schema);
			}
			for (MetaObjectConfig subType : types) {
				// Only the most specific annotation counts.
				if (subType == type
					|| subType.getAnnotation(KeyAttributes.class) != null && isSubType(schema, subType, type)) {
					addKeyAttributes(schema, subType, required);
				}
			}
		}
	}

	private static void addKeyAttributes(SchemaConfiguration schema, MetaObjectConfig type, Set<String> required) {
		KeyAttributes effective = null;
		for (MetaObjectConfig owner = type; owner != null && effective == null; owner = superType(schema, owner)) {
			effective = owner.getAnnotation(KeyAttributes.class);
		}
		Set<String> attributes = new LinkedHashSet<>();
		if (effective != null) {
			attributes.addAll(effective.getAttributes());
		}
		if (!attributes.addAll(required)) {
			return;
		}
		KeyAttributes annotation = type.getAnnotation(KeyAttributes.class);
		if (annotation == null) {
			annotation = TypedConfiguration.newConfigItem(KeyAttributes.class);
			type.getAnnotations().add(annotation);
		}
		annotation.setAttributes(attributes);
	}

	/**
	 * Whether the given type is the given super type or inherits from it.
	 */
	public static boolean isSubType(SchemaConfiguration schema, MetaObjectConfig type, MetaObjectConfig superType) {
		for (MetaObjectConfig ancestor = type; ancestor != null; ancestor = superType(schema, ancestor)) {
			if (ancestor == superType) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether a contributed attribute of the target schema replaces the given stored one.
	 */
	private static boolean isReplaced(SchemaConfiguration target, MetaObjectConfig targetType,
			AttributeConfig stored) {
		for (MetaObjectConfig type = targetType; type != null; type = superType(target, type)) {
			AttributeConfig attribute = attribute(type, stored.getAttributeName());
			if (attribute != null) {
				return attribute.isContributed();
			}
		}
		AttributeConfig columnOwner = columnOwner(target, targetType, stored);
		return columnOwner != null && columnOwner.isContributed();
	}

	/**
	 * The attribute of the given type or its super types that uses the same column as the given one.
	 */
	private static AttributeConfig columnOwner(SchemaConfiguration schema, MetaObjectConfig type,
			AttributeConfig attribute) {
		Set<String> columns = columnNames(attribute);
		if (columns.isEmpty()) {
			return null;
		}
		for (MetaObjectConfig owner = type; owner != null; owner = superType(schema, owner)) {
			for (AttributeConfig candidate : owner.getAttributes()) {
				if (!Collections.disjoint(columnNames(candidate), columns)) {
					return candidate;
				}
			}
		}
		return null;
	}

	/**
	 * The names of the database columns of the given attribute in a form that ignores the case.
	 *
	 * @return All columns a reference may have, also if its definition does not need them.
	 */
	public static Set<String> columnNames(AttributeConfig attribute) {
		Set<String> result = new HashSet<>();
		if (attribute instanceof DBConfiguration column) {
			result.add(column.getDBNameEffective().toUpperCase(Locale.ROOT));
		} else if (attribute instanceof ReferenceAttributeConfig reference) {
			String prefix = StringServices.isEmpty(reference.getDBName())
				? SQLH.mangleDBName(reference.getAttributeName()) : reference.getDBName();
			for (ReferencePart part : ReferencePart.values()) {
				result.add(part.getReferenceAspectColumnName(prefix).toUpperCase(Locale.ROOT));
			}
		}
		return result;
	}

	private static boolean same(List<? extends ConfigurationItem> left, List<? extends ConfigurationItem> right) {
		if (left.size() != right.size()) {
			return false;
		}
		for (int n = 0; n < left.size(); n++) {
			if (!ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(left.get(n), right.get(n))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Whether the given schema has a contributed attribute or index, or stores a model reference
	 * inline.
	 */
	public static boolean hasContributed(SchemaConfiguration schema) {
		return schema.getMetaObjects().getTypes().values().stream()
			.anyMatch(type -> type instanceof MetaObjectConfig table
				&& (!references(table).isEmpty()
					|| table.getAttributes().stream().anyMatch(AttributeConfig::isContributed)
					|| table.getIndex().stream().anyMatch(IndexConfig::isContributed)));
	}

	/**
	 * The definition of the type with the given name, <code>null</code> if there is none.
	 */
	public static MetaObjectConfig type(SchemaConfiguration schema, String name) {
		return name != null && schema.getMetaObjects().getTypes().get(name) instanceof MetaObjectConfig type ? type
			: null;
	}

	/**
	 * The attribute the given type itself defines, <code>null</code> if there is none.
	 */
	public static AttributeConfig attribute(MetaObjectConfig type, String name) {
		return type.getAttributes().stream().filter(attribute -> name.equals(attribute.getAttributeName())).findFirst()
			.orElse(null);
	}

	/**
	 * The name of the type that defines the given contributed attribute for the given type.
	 *
	 * @return The given type or one of its super types, <code>null</code> if the attribute does not
	 *         exist or is not contributed.
	 */
	public static MetaObjectConfig contributedOwner(SchemaConfiguration schema, String typeName, String attributeName) {
		for (MetaObjectConfig type = type(schema, typeName); type != null; type = superType(schema, type)) {
			AttributeConfig attribute = attribute(type, attributeName);
			if (attribute != null) {
				return attribute.isContributed() ? type : null;
			}
		}
		return null;
	}

	/**
	 * The attribute with the given name of the given type or its super types, <code>null</code> if
	 * there is none.
	 */
	public static AttributeConfig inheritedAttribute(SchemaConfiguration schema, MetaObjectConfig type,
			String name) {
		for (MetaObjectConfig owner = type; owner != null; owner = superType(schema, owner)) {
			AttributeConfig attribute = attribute(owner, name);
			if (attribute != null) {
				return attribute;
			}
		}
		return null;
	}

	private static MetaObjectConfig superType(SchemaConfiguration schema, MetaObjectConfig type) {
		return type(schema, type.getSuperClass());
	}

	private static List<MetaObjectConfig> superTypesFirst(SchemaConfiguration schema) {
		List<MetaObjectConfig> result = new ArrayList<>();
		Map<String, ?> types = schema.getMetaObjects().getTypes();
		for (String name : types.keySet()) {
			MetaObjectConfig type = type(schema, name);
			if (type != null) {
				result.add(type);
			}
		}
		result.sort(Comparator.comparingInt(type -> depth(schema, type)));
		return result;
	}

	private static int depth(SchemaConfiguration schema, MetaObjectConfig type) {
		Set<String> visited = new HashSet<>();
		for (MetaObjectConfig ancestor = type; ancestor != null && visited.add(ancestor.getObjectName()); ancestor =
			superType(schema, ancestor)) {
			// Count the ancestors.
		}
		return visited.size();
	}

}
