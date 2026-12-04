/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.element.meta.kbbased.PersistentTLScope;
import com.top_logic.element.structured.wrap.AttributedStructuredElementWrapper;
import com.top_logic.knowledge.objects.KnowledgeObject;

/**
 * Implementation of the type <code>TestSearchExpression:S</code> that serves as scope of the types
 * {@link TestSearchExpression} creates in the scope of an object.
 */
public class ScopeElement extends AttributedStructuredElementWrapper implements PersistentTLScope {

	/**
	 * Creates a {@link ScopeElement} for the given {@link KnowledgeObject}.
	 */
	@CalledByReflection
	public ScopeElement(KnowledgeObject ko) {
		super(ko);
	}

}
