/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.security;

import java.util.Collection;
import java.util.Collections;

import com.top_logic.element.meta.kbbased.AttributedWrapper;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.tool.boundsec.BoundObject;

/**
 * An object that computes its role parents itself instead of using the configured rules: it has none.
 *
 * @see TestAccessScope
 */
public class OwnRoleParents extends AttributedWrapper {

	/**
	 * Creates a {@link OwnRoleParents}.
	 */
	public OwnRoleParents(KnowledgeObject ko) {
		super(ko);
	}

	@Override
	public Collection<? extends BoundObject> getSecurityParents() {
		return Collections.emptyList();
	}

}
