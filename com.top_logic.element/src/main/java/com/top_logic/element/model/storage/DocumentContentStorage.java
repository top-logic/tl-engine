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
import com.top_logic.knowledge.wrap.Document;

/**
 * Computes {@link Document#CONTENT_ATTR}, the content of the current version of a {@link Document}
 * with the name of the document.
 */
public class DocumentContentStorage extends TypedDerivedStorage<Document> {

	/**
	 * Creates a {@link DocumentContentStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public DocumentContentStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, Document.class);
	}

	@Override
	protected Object getValue(Document object) {
		return object.getData();
	}

}
