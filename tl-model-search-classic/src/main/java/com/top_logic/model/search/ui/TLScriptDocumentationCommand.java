/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.ui;

import java.util.Map;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.Control;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.ControlCommand;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * Command looking up the documentation that a link in the help of the
 * {@link TLScriptCodeEditorControl} refers to.
 */
public class TLScriptDocumentationCommand extends ControlCommand {

	private static final String COMMAND_ID = "tlScriptDocumentation";

	/** Argument with the name of the linked function or help page. */
	private static final String PAGE_ARG = "page";

	/**
	 * Creates a {@link TLScriptDocumentationCommand}.
	 */
	public TLScriptDocumentationCommand() {
		super(COMMAND_ID);
	}

	@Override
	public ResKey getI18NKey() {
		return I18NConstants.SHOW_TL_SCRIPT_DOCUMENTATION;
	}

	@Override
	protected HandlerResult execute(DisplayContext commandContext, Control control, Map<String, Object> arguments) {
		String page = (String) arguments.get(PAGE_ARG);
		TLScriptDocumentation.documentation(commandContext, page)
			.ifPresent(((TLScriptCodeEditorControl) control)::sendDocumentation);
		return HandlerResult.DEFAULT_RESULT;
	}

}
