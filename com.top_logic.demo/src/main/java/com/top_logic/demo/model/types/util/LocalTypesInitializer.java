/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.model.types.util;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLScope;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.AnnotatedConfig;
import com.top_logic.model.config.TLTypeAnnotation;
import com.top_logic.model.initializer.TLObjectInitializer;
import com.top_logic.model.util.TLModelUtil;

/**
 * {@link TLObjectInitializer} that creates classes in the scope of a new object.
 *
 * <p>
 * The new object must be a {@link TLScope}. Each new object gets its own copies of the configured
 * {@link Config#getTypes() types}, defined in the module of the object's type. Optionally, one of
 * these types is stored in a reference of the new object, see {@link Config#getTypeReference()}.
 * </p>
 *
 * <p>
 * A type that already exists in the scope of the object is kept. This is the case for an object
 * that is not new but restored, e.g. by reverting its deletion: the types in its scope are restored
 * with it.
 * </p>
 */
public class LocalTypesInitializer extends AbstractConfiguredInstance<LocalTypesInitializer.Config>
		implements TLObjectInitializer {

	/**
	 * Configuration options for {@link LocalTypesInitializer}.
	 */
	public interface Config extends PolymorphicConfiguration<LocalTypesInitializer> {

		/**
		 * Configuration name of {@link #getTypes()}.
		 */
		String TYPES = "types";

		/**
		 * Configuration name of {@link #getTypeReference()}.
		 */
		String TYPE_REFERENCE = "type-reference";

		/**
		 * Configuration name of {@link #getReferencedType()}.
		 */
		String REFERENCED_TYPE = "referenced-type";

		/**
		 * The classes to create in the scope of the new object, in the order of creation.
		 */
		@Name(TYPES)
		@Key(LocalTypeConfig.NAME_ATTRIBUTE)
		@EntryTag("type")
		List<LocalTypeConfig> getTypes();

		/**
		 * Name of the reference of the new object that receives the {@link #getReferencedType()}.
		 *
		 * <p>
		 * If not given, no reference is set.
		 * </p>
		 */
		@Name(TYPE_REFERENCE)
		@Nullable
		String getTypeReference();

		/**
		 * Name of the class from {@link #getTypes()} that is stored in the
		 * {@link #getTypeReference()}.
		 */
		@Name(REFERENCED_TYPE)
		@Nullable
		String getReferencedType();
	}

	/**
	 * Definition of a class created in the scope of a new object.
	 */
	public interface LocalTypeConfig extends NamedConfigMandatory, AnnotatedConfig<TLTypeAnnotation> {

		/**
		 * Configuration name of {@link #isAbstract()}.
		 */
		String ABSTRACT = "abstract";

		/**
		 * Configuration name of {@link #getGeneralizations()}.
		 */
		String GENERALIZATIONS = "generalizations";

		/**
		 * Whether the class is abstract.
		 */
		@Name(ABSTRACT)
		boolean isAbstract();

		/**
		 * The generalizations of the class.
		 *
		 * <p>
		 * A qualified name (<code>module:Type</code>) names a global type, a plain name a type
		 * created before in the scope of the same object.
		 * </p>
		 */
		@Name(GENERALIZATIONS)
		@Format(CommaSeparatedStrings.class)
		List<String> getGeneralizations();
	}

	/**
	 * Creates a {@link LocalTypesInitializer} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public LocalTypesInitializer(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public void initializeObject(TLObject object) {
		TLScope scope = (TLScope) object;
		TLModule module = object.tType().getModule();

		for (LocalTypeConfig typeConfig : getConfig().getTypes()) {
			if (scope.getType(typeConfig.getName()) != null) {
				// The object is not new but restored (e.g. by reverting its deletion), together with
				// the types in its scope.
				continue;
			}
			TLClass type = TLModelUtil.addClass(module, scope, typeConfig.getName());
			type.setAbstract(typeConfig.isAbstract());
			for (TLTypeAnnotation annotation : typeConfig.getAnnotations()) {
				type.setAnnotation(TypedConfiguration.copy(annotation));
			}

			List<TLClass> generalizations = new ArrayList<>();
			for (String generalization : typeConfig.getGeneralizations()) {
				generalizations.add((TLClass) resolve(scope, generalization));
			}
			TLModelUtil.setGeneralizations(type, generalizations);
		}

		String typeReference = getConfig().getTypeReference();
		if (typeReference != null) {
			object.tUpdateByName(typeReference, resolve(scope, getConfig().getReferencedType()));
		}
	}

	private static TLType resolve(TLScope scope, String typeName) {
		if (typeName.indexOf(TLModelUtil.QUALIFIED_NAME_SEPARATOR) >= 0) {
			return TLModelUtil.findType(typeName);
		}
		TLType result = scope.getType(typeName);
		if (result == null) {
			throw new IllegalArgumentException("No type '" + typeName + "' in scope '" + scope + "'.");
		}
		return result;
	}

}
