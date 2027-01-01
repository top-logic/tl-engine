/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.storage;

import java.util.stream.Collectors;

import test.com.top_logic.element.structured.model.BNode;
import test.com.top_logic.element.structured.model.TestTypesFactory;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.meta.kbbased.storage.TypedDerivedStorage;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;

/**
 * Computes the nodes whose {@link BNode#getStructure() structure} refers to a node that in turn refers
 * to the object.
 */
public class DoubleStructureReverseStorage extends TypedDerivedStorage<TLObject> {

	/**
	 * Creates a {@link DoubleStructureReverseStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public DoubleStructureReverseStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, TLObject.class);
	}

	@Override
	protected Object getValue(TLObject object) {
		TLReference structure = TestTypesFactory.getStructureBAttr();
		return object.tReferers(structure).stream()
			.flatMap(referer -> referer.tReferers(structure).stream())
			.collect(Collectors.toSet());
	}

}
