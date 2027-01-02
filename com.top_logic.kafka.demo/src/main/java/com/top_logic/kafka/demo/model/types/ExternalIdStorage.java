/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.kafka.demo.model.types;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.knowledge.service.ExtIDFactory;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * Computes {@link RemoteNode#EXTERNAL_ID_ATTR}, the identifier a {@link RemoteNode} has in the
 * system it was imported from.
 *
 * @implNote The import stores the identifier in {@link ExtIDFactory#DEFAULT_EXTERNAL_ID_ATTR}, which
 *           is no attribute of the model.
 */
public class ExternalIdStorage extends AbstractDerivedStorage<AbstractDerivedStorage.Config<?>> {

	/**
	 * Creates a {@link ExternalIdStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ExternalIdStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config);
	}

	@Override
	public Object getAttributeValue(TLObject object, TLStructuredTypePart attribute) {
		return object.tGetData(ExtIDFactory.DEFAULT_EXTERNAL_ID_ATTR);
	}

}
