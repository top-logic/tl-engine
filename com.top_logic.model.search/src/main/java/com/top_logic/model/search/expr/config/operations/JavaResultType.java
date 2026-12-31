/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.awt.Color;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.text.Format;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.element.changelog.model.TlChangelogFactory;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLType;
import com.top_logic.model.core.TlCoreFactory;
import com.top_logic.model.impl.generated.TlModelFactory;
import com.top_logic.model.search.expr.interpreter.TypeResolver;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * The model type of the result of a TL-Script function, derived from the return type of the Java
 * method implementing it.
 *
 * <p>
 * The type of a function returning a collection is the type of its elements, in the same way as for all
 * other expressions, see {@link TypeResolver}.
 * </p>
 */
interface JavaResultType {

	/** The type is not known. */
	JavaResultType UNKNOWN = argumentTypes -> null;

	/**
	 * The model types corresponding to Java types.
	 */
	Map<Class<?>, Supplier<TLType>> TYPES = Map.ofEntries(
		entry(boolean.class, TypeSpec.BOOLEAN_TYPE),
		entry(Boolean.class, TypeSpec.BOOLEAN_TYPE),
		entry(byte.class, TypeSpec.INTEGER_TYPE),
		entry(Byte.class, TypeSpec.INTEGER_TYPE),
		entry(short.class, TypeSpec.INTEGER_TYPE),
		entry(Short.class, TypeSpec.INTEGER_TYPE),
		entry(int.class, TypeSpec.INTEGER_TYPE),
		entry(Integer.class, TypeSpec.INTEGER_TYPE),
		entry(long.class, TypeSpec.LONG_TYPE),
		entry(Long.class, TypeSpec.LONG_TYPE),
		entry(float.class, TypeSpec.DOUBLE_TYPE),
		entry(Float.class, TypeSpec.DOUBLE_TYPE),
		entry(double.class, TypeSpec.DOUBLE_TYPE),
		entry(Double.class, TypeSpec.DOUBLE_TYPE),
		entry(String.class, TypeSpec.STRING_TYPE),
		entry(Date.class, TypeSpec.DATE_TIME_TYPE),
		entry(Calendar.class, TypeSpec.DATE_TIME_TYPE),
		entry(BinaryDataSource.class, TypeSpec.BINARY_TYPE),
		entry(BinaryData.class, TypeSpec.BINARY_TYPE),
		entry(ThemeImage.class, TypeSpec.ICON_TYPE),
		entry(Color.class, TypeSpec.COLOR_TYPE),
		Map.entry(Revision.class, TlCoreFactory::getRevisionType),
		Map.entry(ChangeSet.class, TlChangelogFactory::getChangeSetType),
		entry(Person.class, Person.PERSON_TYPE),
		Map.entry(TLClass.class, TlModelFactory::getTLClassType),
		Map.entry(TLProperty.class, TlModelFactory::getTLPropertyType),
		Map.entry(TLModelPart.class, TlModelFactory::getTLModelPartType));

	/**
	 * The type of the result of a call.
	 *
	 * @param argumentTypes
	 *        The types of the arguments of the call. The type of an argument may be
	 *        <code>null</code>.
	 * @return The type of the result or of its elements, <code>null</code> if it is not known.
	 */
	TLType getType(List<TLType> argumentTypes);

	/** Types of values that are no business objects and do not contain any. */
	List<Class<?>> VALUE_TYPES = List.of(String.class, Number.class, Date.class,
		Calendar.class, TimeZone.class, Format.class, Pattern.class, Color.class);

	/**
	 * The {@link JavaResultType} of a method.
	 *
	 * <p>
	 * A type variable stands for the type of the argument that determines it: the first one passed to a
	 * parameter of the type of the variable, or to a collection, an array, or variable arguments with
	 * elements of this type.
	 * </p>
	 *
	 * @param returnType
	 *        The generic return type of the method.
	 * @param scriptParameters
	 *        The parameters of the method a script passes arguments to.
	 */
	static JavaResultType of(Type returnType, List<Parameter> scriptParameters) {
		Type type = elementType(returnType);
		if (type instanceof WildcardType wildcard) {
			type = wildcard.getUpperBounds()[0];
		}
		if (type instanceof TypeVariable<?> variable) {
			for (int n = 0; n < scriptParameters.size(); n++) {
				if (determines(scriptParameters.get(n).getParameterizedType(), variable)) {
					return ofArgument(n);
				}
			}
			type = variable.getBounds()[0];
		}
		Supplier<TLType> modelType = type instanceof Class<?> javaClass ? TYPES.get(javaClass) : null;
		return modelType == null ? UNKNOWN : ofModel(modelType);
	}

	/**
	 * The {@link JavaResultType} declared with the given annotation.
	 */
	static JavaResultType declared(ResultType annotation) {
		int index = annotation.ofArgument();
		return index == ResultType.NO_ARGUMENT ? ofModel(() -> TLModelUtil.findType(annotation.value()))
			: ofArgument(index);
	}

	/**
	 * A type of the application model, which is not known, if the application has none, e.g. in a tool
	 * evaluating scripts with a model of its own.
	 */
	private static JavaResultType ofModel(Supplier<TLType> modelType) {
		return argumentTypes -> ModelService.Module.INSTANCE.isActive() ? modelType.get() : null;
	}

	private static JavaResultType ofArgument(int index) {
		return argumentTypes -> index < argumentTypes.size() ? argumentTypes.get(index) : null;
	}

	private static boolean determines(Type parameterType, TypeVariable<?> variable) {
		Type type = elementType(parameterType);
		if (type instanceof WildcardType wildcard) {
			type = wildcard.getUpperBounds()[0];
		}
		return type.equals(variable);
	}

	/**
	 * The element type of a collection or an array type, the given type itself otherwise.
	 */
	static Type elementType(Type type) {
		if (type instanceof GenericArrayType array) {
			return array.getGenericComponentType();
		}
		if (type instanceof Class<?> javaClass && javaClass.isArray()) {
			return javaClass.getComponentType();
		}
		if (type instanceof ParameterizedType parameterized
			&& parameterized.getRawType() instanceof Class<?> rawType
			&& Collection.class.isAssignableFrom(rawType)
			&& parameterized.getActualTypeArguments().length == 1) {
			return parameterized.getActualTypeArguments()[0];
		}
		return type;
	}

	/**
	 * Whether a value of the given Java type may be a business object, or contain one.
	 */
	static boolean mayContainObjects(Class<?> type) {
		return !(type.isPrimitive() || type == Boolean.class
			|| VALUE_TYPES.stream().anyMatch(valueType -> valueType.isAssignableFrom(type)));
	}

	private static Map.Entry<Class<?>, Supplier<TLType>> entry(Class<?> javaClass, String modelType) {
		return Map.entry(javaClass, () -> TLModelUtil.findType(modelType));
	}

}
