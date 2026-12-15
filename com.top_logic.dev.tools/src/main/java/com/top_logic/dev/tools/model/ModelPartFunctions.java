/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.dev.tools.model;

import com.top_logic.base.config.i18n.Internationalized;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.element.layout.meta.TLMetaModelUtil;
import com.top_logic.model.TLNamedPart;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * TL-Script functions reading what the application resources say about a part of the application
 * model, e.g. to edit it in a {@code <config-form>} of the model editor.
 */
@ScriptPrefix("modelPart")
public class ModelPartFunctions extends TLScriptFunctions {

	/**
	 * The label and description of a model part as stored in the application resources.
	 *
	 * <p>
	 * Each language holds the text stored for it, without a fallback to another language or to the
	 * label derived from the technical name. Storing an edited copy is done by the
	 * {@link ModelEditAction} in mode {@link ModelEditAction.Mode#UPDATE_I18N}.
	 * </p>
	 *
	 * @param part
	 *        A module, type, attribute, reference or classifier.
	 * @return A new {@link Internationalized} configuration with the label and description of the
	 *         given part, {@code null} for anything else.
	 */
	@Label("Label and description of a model part")
	@SideEffectFree
	public static Internationalized i18n(Object part) {
		return part instanceof TLNamedPart named ? TLMetaModelUtil.loadI18NForPart(named) : null;
	}

}
