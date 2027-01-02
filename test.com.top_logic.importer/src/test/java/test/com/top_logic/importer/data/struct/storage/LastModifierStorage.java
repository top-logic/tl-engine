/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.importer.data.struct.storage;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.meta.kbbased.storage.TypedDerivedStorage;
import com.top_logic.model.TLObject;

/**
 * Computes the account that changed an object last.
 */
public class LastModifierStorage extends TypedDerivedStorage<TLObject> {

	/**
	 * Creates a {@link LastModifierStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public LastModifierStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, TLObject.class);
	}

	@Override
	protected Object getValue(TLObject object) {
		return object.tLastModifier();
	}

}
