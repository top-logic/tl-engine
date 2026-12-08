/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta;

import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.ModelCategory;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.model.TLAssociation;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLScope;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;
import com.top_logic.util.model.TL5Types;

/**
 * Creates model classes in their defining scopes.
 *
 * @author    <a href="mailto:kbu@top-logic.com></a>
 */
@ServiceDependencies(PersistencyLayer.Module.class)
@Label("Model class factory")
@ServiceCategory.Of(ModelCategory.class)
public abstract class MetaElementFactory extends ManagedClass {

	/**
	 * Configuration options for {@link MetaElementFactory}.
	 */
	public interface Config extends ServiceConfiguration<MetaElementFactory> {
		// No additional options.
	}

	/**
	 * Creates a {@link MetaElementFactory} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public MetaElementFactory(InstantiationContext context, Config config) {
		super(context, config);
	}

    /**
	 * Create a {@link TLClass} in the given scope
     * @param module
     *        The defining module.
	 * @param scope
	 *        The defining scope, <code>null</code> to create global types.
	 * @param className
	 *        The {@link TLClass} name (must be unique in the given scope). Must not be
	 *        <code>null</code>.
	 * 
	 * @return The created {@link TLClass}.
	 * @throws MetaElementException
	 *         if creation fails or the name is not unique for the given scope.
	 */
	public final TLClass createMetaElement(TLModule module, TLScope scope, String className)
			throws MetaElementException {
		KnowledgeBase theKB = PersistencyLayer.getKnowledgeBase();
		return this.createMetaElement(module, scope, className, theKB);
	}

    /**
	 * Create a {@link TLClass} in the given scope
	 * @param module
	 *        The defining module.
	 * @param scope
	 *        The defining scope, <code>null</code> to create global types.
	 * @param className
	 *        The {@link TLClass} name (must be unique in the given scope). Must not be
	 *        <code>null</code>.
	 * @param kb
	 *        The {@link KnowledgeBase} in which to create the {@link TLClass}.
	 * 
	 * @return The created {@link TLClass}.
	 * @throws MetaElementException
	 *         if creation fails or the name is not unique for the given scope.
	 */
	public abstract TLClass createMetaElement(TLModule module, TLScope scope,
			String className, KnowledgeBase kb) throws MetaElementException;

	/**
	 * Create a {@link TLClass} in the given scope that represents a {@link TLAssociation}.
	 * 
	 * @param module
	 *        The defining module.
	 * @param scope
	 *        The defining scope, <code>null</code> to create global types.
	 * @param className
	 *        The {@link TLClass} name (must be unique in the given scope). Must not be
	 *        <code>null</code>.
	 * @param kb
	 *        The {@link KnowledgeBase} in which to create the {@link TLClass}.
	 * 
	 * @return The created {@link TLClass}.
	 * 
	 * @throws MetaElementException
	 *         if creation fails or the name is not unique for the given scope.
	 */
	public abstract TLClass createAssociationMetaElement(TLModule module, TLScope scope,
			String className, KnowledgeBase kb) throws MetaElementException;

	/**
	 * Get all {@link TLClass}s that in the global scope.
	 * 
	 * @return The {@link TLClass}s in global scope.
	 */
	public abstract Set<TLClass> getGlobalMetaElements();

    /**
	 * Get all {@link TLClass}s.
	 * 
	 * @return All {@link TLClass}s.
	 */
	public abstract Set<TLClass> getAllMetaElements();

    /**
	 * Get the {@link TLClass} with the given name from global scope.
	 * 
	 * @param moduleName
	 *        The module that defines the given type.
	 * @param className
	 *        The {@link TLClass#getName()} to look up.
	 * 
	 * @return The {@link TLClass}, or <code>null</code>, if there is not global {@link TLClass}
	 *         with the given name.
	 */
	public abstract TLClass lookupGlobalMetaElement(String moduleName, String className);

    /**
	 * Exactly the same as {@link #lookupGlobalMetaElement(String)}, but may never return
	 * <code>null</code>.
	 * 
	 * @throws IllegalArgumentException
	 *         in case there is no global meta element for the given name.
	 */
	@Deprecated
	public final TLClass getGlobalMetaElement(String meName) throws IllegalArgumentException {
		TLClass result = lookupGlobalMetaElement(meName);
		if (result == null) {
			throw new IllegalArgumentException(
				"There is no global interface definition with the given name: " + meName);
		}
		return result;
	}

	/**
	 * TODO #6121: Delete TL 5.8.0 deprecation
	 * 
	 * @deprecated Use {@link TLModelUtil#findType(String)}.
	 */
	@Deprecated
	public final TLClass lookupGlobalMetaElement(String meName) {
		try {
			String interfaceName;
			if (meName.indexOf(TLModelUtil.QUALIFIED_NAME_SEPARATOR) == -1) {
				interfaceName = TL5Types.meTypeSpec(meName);
			} else {
				interfaceName = meName;
			}
			return (TLClass) TLModelUtil.findType(interfaceName);
		} catch (TopLogicException ex) {
			return null;
		}
	}

	/**
	 * Resolves the class with the given name in the given module.
	 *
	 * @param moduleName
	 *        The name of the module.
	 * @param interfaceName
	 *        The name of the class in the module.
	 * @return The class, never {@code null}.
	 * @throws IllegalArgumentException
	 *         If there is no such module or no such class in it.
	 */
	public final TLClass getGlobalMetaElement(String moduleName, String interfaceName)
			throws IllegalArgumentException {
		TLModule module = ModelService.getApplicationModel().getModule(moduleName);
		if (module == null) {
			throw new IllegalArgumentException("There is no module '" + moduleName + "' with the given name.");

		}
		TLClass result = (TLClass) module.getType(interfaceName);
        if (result == null) {
            throw new IllegalArgumentException(
				"There is no interface definition in module '" + moduleName + "' with the given name: " + interfaceName);
        }
        return result;
    }

	/**
	 * The singleton service instance
	 */
    public static MetaElementFactory getInstance () {
    	return Module.INSTANCE.getImplementationInstance();
    }
    
	/**
	 * TODO #6121: Delete TL 5.8.0 deprecation
	 * 
	 * @deprecated Use {@link #createMetaElement(TLModule, TLScope, String)} and optionally set a
	 *             generalization.
	 */
	@Deprecated
	public final TLClass createMetaElement(TLScope scope, String className,
			TLClass superType) throws MetaElementException {
		TLClass result = this.createMetaElement((TLModule) scope, scope, className);
		MetaElementUtil.setSuperMetaElement(result, superType);
		return result;
	}

	/**
	 * TODO #6121: Delete TL 5.8.0 deprecation
	 * 
	 * @deprecated Use {@link #createMetaElement(TLModule, TLScope, String, KnowledgeBase)} and
	 *             optionally set a super type.
	 */
	@Deprecated
	public final TLClass createMetaElement(TLScope scope, String className,
			TLClass superType, KnowledgeBase kb) throws MetaElementException {
		TLClass result = createMetaElement((TLModule) scope, scope, className, kb);
		MetaElementUtil.setSuperMetaElement(result, superType);
		return result;
	}

	/**
	 * Singleton reference for the {@link MetaElementFactory} service.
	 */
	public static final class Module extends TypedRuntimeModule<MetaElementFactory> {

		/**
		 * Singleton {@link Module} instance.
		 */
		public static final Module INSTANCE = new Module();

		@Override
		public Class<MetaElementFactory> getImplementation() {
			return MetaElementFactory.class;
		}

	}

}
