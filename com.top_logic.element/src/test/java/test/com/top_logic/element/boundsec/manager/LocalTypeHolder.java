/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.boundsec.manager;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.element.meta.kbbased.AttributedWrapper;
import com.top_logic.element.meta.kbbased.PersistentTLScope;
import com.top_logic.knowledge.objects.KnowledgeObject;

/**
 * Implementation of the type <code>TestLocalTypeSecurity:Holder</code> that serves as scope of the
 * types {@link TestLocalTypeSecurity} creates for each holder.
 */
public class LocalTypeHolder extends AttributedWrapper implements PersistentTLScope {

	/**
	 * Creates a {@link LocalTypeHolder} for the given {@link KnowledgeObject}.
	 */
	@CalledByReflection
	public LocalTypeHolder(KnowledgeObject ko) {
		super(ko);
	}

}
