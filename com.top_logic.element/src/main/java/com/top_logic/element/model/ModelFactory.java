/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model;

import com.top_logic.element.meta.MetaElementFactory;
import com.top_logic.element.structured.TLStructureFactory;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.factory.TLFactory;

/**
 * Base class for all factories creating objects in a dynamic model.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class ModelFactory implements TLStructureFactory {

	private TLModule _module;

	@Override
	public TLModule getModule() {
		return _module;
	}

	/**
	 * Starts this factory.
	 * 
	 * @param module
	 *        The module this factory is responsible for.
	 */
	public final void startUp(TLModule module) {
		_module = module;

		startUp();
	}

	@Override
	public final String getModuleName() {
		return _module.getName();
	}

	/**
	 * Hook that notifies an implementation about the startup.
	 */
	protected void startUp() {
		// Nothing to do by default.
	}

	/**
	 * Informs this factory that it is no longer active.
	 */
	public void shutDown() {
		_module = null;
	}

	/**
	 * Looks up the {@link TLClass concrete type} with the given name in the module of this factory.
	 * 
	 * @param elementName
	 *        The name of the type to resolve.
	 * @return The type with the given name.
	 * @throws IllegalArgumentException
	 *         If there is no class with the given name in the module of this factory.
	 */
	@Override
	public final TLClass getNodeType(String elementName) {
		return MetaElementFactory.getInstance().getGlobalMetaElement(getModuleName(), elementName);
	}

	/**
	 * Sets the default values for the given {@link TLObject} without create context.
	 * 
	 * @see TLFactory#setupDefaultValues(Object, TLObject, TLStructuredType)
	 * 
	 * @deprecated Use {@link TLFactory#setupDefaultValues(Object, TLObject, TLStructuredType)}
	 */
	@Deprecated
	protected final void setupDefaultValues(TLObject newWrapper, TLClass type) {
		TLFactory.setupDefaultValues(null, newWrapper, type);
	}

}
