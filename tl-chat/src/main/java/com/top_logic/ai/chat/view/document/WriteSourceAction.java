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
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.command.StoreFormStateAction;
import com.top_logic.layout.view.command.ViewAction;

/**
 * Writes the source of the {@link GeneratedDocument} it gets through
 * {@link GeneratedDocuments#writeSource(GeneratedDocument, String)}, in the transaction of the
 * caller.
 *
 * <p>
 * Placed after the {@link StoreFormStateAction} in the save of the form of the
 * {@link DocumentViewControl}: the form stores the edited text, this action writes it the way every
 * write of a document's source goes. A refusal rolls the transaction back, and the form keeps its
 * input.
 * </p>
 */
public class WriteSourceAction implements ViewAction {

	/**
	 * Configuration of {@link WriteSourceAction}.
	 */
	public interface Config extends PolymorphicConfiguration<WriteSourceAction> {

		@Override
		@ClassDefault(WriteSourceAction.class)
		Class<? extends WriteSourceAction> getImplementationClass();
	}

	/**
	 * Creates a {@link WriteSourceAction} from configuration.
	 */
	@CalledByReflection
	public WriteSourceAction(InstantiationContext context, Config config) {
		// Nothing configured.
	}

	@Override
	public Object execute(ReactContext context, Object input) {
		if (input instanceof GeneratedDocument document) {
			GeneratedDocuments.writeSource(document, document.getSource());
		}
		return input;
	}

}
