/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view.document;

import com.top_logic.ai.core.document.GeneratedDocuments;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.TLContext;

/**
 * Offers to edit a {@link GeneratedDocument} in the {@link DocumentViewControl} only to a user who
 * may write its source, and only for a document whose source is a text.
 *
 * <p>
 * The form's own check asks for the right on the object; a document whose source attribute is
 * guarded on its own would otherwise offer an edit mode in which the source cannot be changed.
 * </p>
 *
 * <p>
 * A document whose source is the script of a file (kind <code>script</code>) is not edited in the
 * view: it shows the file, not the script.
 * </p>
 *
 * @implNote A document stores a file when
 *           {@link GeneratedDocuments#storesFile(com.top_logic.model.TLClassifier)} is true for its
 *           kind.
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
		if (!(input instanceof GeneratedDocument document) || GeneratedDocuments.storesFile(document.getKind())) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		TLStructuredTypePart source = document.tType().getPart(GeneratedDocument.SOURCE_ATTR);
		boolean allowed = ModelAccessRights.getInstance().isAllowed(TLContext.currentUser(), document, source,
			SimpleBoundCommandGroup.WRITE);
		return allowed ? ExecutableState.EXECUTABLE : ExecutableState.NOT_EXEC_HIDDEN;
	}

}
