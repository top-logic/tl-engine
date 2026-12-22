/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.equal.ConfigEquality;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.sql.DBType;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.DBConfiguration;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.schema.config.PrimitiveAttributeConfig;

/**
 * Comparison of the {@link AttributeConfig#isContributed() contributed} attributes of a stored
 * schema with those of the configured one.
 *
 * <p>
 * A contributed attribute appears in the configured schema when the application requests it. It is
 * neither dropped nor made smaller when the application does not request it any longer: its column
 * contains data. The {@link #target(SchemaConfiguration, SchemaConfiguration) target schema}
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
	 * The result is the configured schema with two additions: a contributed attribute that only the
	 * stored schema has is retained, and a contributed text attribute keeps the size of the stored
	 * schema, if this is larger.
	 * </p>
	 *
	 * @param stored
	 *        The schema describing the existing tables. Not modified.
	 * @param configured
	 *        The schema of the application. Not modified.
	 * @return The given configured schema, if neither schema has contributed attributes.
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
		}
		return target;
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
	 * Gives the attribute the size of the other one, if both store texts and the other one is
	 * larger.
	 */
	public static void enlarge(AttributeConfig attribute, AttributeConfig other) {
		if (attribute instanceof PrimitiveAttributeConfig text && other instanceof PrimitiveAttributeConfig otherText
			&& dbType(text) == DBType.STRING && dbType(otherText) == DBType.STRING && size(otherText) > size(text)) {
			text.setDBSize(Integer.valueOf(size(otherText)));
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
	 * The stored schema with the contributed attributes of the given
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
		if (stored == target || !hasContributed(target)) {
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
			if (same(storedType.getAttributes(), attributes)) {
				continue;
			}
			if (result == null) {
				result = TypedConfiguration.copy(stored);
			}
			List<AttributeConfig> adopted = type(result, name).getAttributes();
			adopted.clear();
			for (AttributeConfig attribute : attributes) {
				adopted.add(TypedConfiguration.copy(attribute));
			}
		}
		return result == null ? stored : result;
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
		if (!(attribute instanceof DBConfiguration column)) {
			return null;
		}
		for (MetaObjectConfig owner = type; owner != null; owner = superType(schema, owner)) {
			for (AttributeConfig candidate : owner.getAttributes()) {
				if (candidate instanceof DBConfiguration other
					&& other.getDBNameEffective().equalsIgnoreCase(column.getDBNameEffective())) {
					return candidate;
				}
			}
		}
		return null;
	}

	private static boolean same(List<AttributeConfig> left, List<AttributeConfig> right) {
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
	 * Whether the given schema has a contributed attribute.
	 */
	public static boolean hasContributed(SchemaConfiguration schema) {
		return schema.getMetaObjects().getTypes().values().stream()
			.anyMatch(type -> type instanceof MetaObjectConfig table
				&& table.getAttributes().stream().anyMatch(AttributeConfig::isContributed));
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
