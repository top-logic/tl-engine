/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.storage;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.meta.kbbased.storage.TypedDerivedStorage;
import com.top_logic.knowledge.wrap.list.FastListElement;
import com.top_logic.model.TLClassifier;

/**
 * Computes {@link TLClassifier#DEFAULT_ATTR}, whether a classifier is the default of its
 * enumeration. The enumeration stores its default classifier, not the classifier itself.
 */
public class TLClassifierDefaultStorage extends TypedDerivedStorage<FastListElement> {

	/**
	 * Creates a {@link TLClassifierDefaultStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TLClassifierDefaultStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, FastListElement.class);
	}

	@Override
	protected Object getValue(FastListElement object) {
		return object.isDefault();
	}

}
