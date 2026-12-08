/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.react.document;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.document.DocumentType;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.TLContext;

/**
 * Offers to edit a document only to a user who may write its source attribute, and only for a
 * document whose source the form may write as it is.
 *
 * <p>
 * The form's own check asks for the right on the object; a document whose source attribute is
 * guarded on its own would otherwise offer an edit mode in which the source cannot be changed.
 * </p>
 *
 * <p>
 * A document of a kind that stores a file made of its source (kind <code>script</code>) is not
 * edited in the form: the form saves the attribute as it is, and the file would not be made again.
 * Its source is written only through the write rule of the document type, which makes the file
 * again.
 * </p>
 *
 * @see DocumentType#writeSource(TLObject, String)
 */
public class SourceWritableRule implements ViewExecutabilityRule {

	/**
	 * Configuration of {@link SourceWritableRule}.
	 */
	public interface Config extends PolymorphicConfiguration<SourceWritableRule> {

		@Override
		@ClassDefault(SourceWritableRule.class)
		Class<? extends SourceWritableRule> getImplementationClass();
	}

	/**
	 * Creates a {@link SourceWritableRule} from configuration.
	 */
	@CalledByReflection
	public SourceWritableRule(InstantiationContext context, Config config) {
		// Nothing configured.
	}

	@Override
	public ExecutableState isExecutable(Object input) {
		DocumentType type = DocumentType.of(input);
		if (type == null || type.storesFile((TLObject) input)) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		boolean allowed = ModelAccessRights.getInstance().isAllowed(TLContext.currentUser(), (TLObject) input,
			type.getSourceAttribute(), SimpleBoundCommandGroup.WRITE);
		return allowed ? ExecutableState.EXECUTABLE : ExecutableState.NOT_EXEC_HIDDEN;
	}

}
