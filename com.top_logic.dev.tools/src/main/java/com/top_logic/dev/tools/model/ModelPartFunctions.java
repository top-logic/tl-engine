/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.dev.tools.model;

import com.top_logic.base.config.i18n.Internationalized;
import com.top_logic.element.layout.meta.TLMetaModelUtil;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.model.TLNamedPart;

/**
 * The function of the view <code>admin/model/part-i18n.view.xml</code> of the model editor: what the
 * application resources say about a part of the application model, to edit it in a
 * <code>&lt;config-form&gt;</code>.
 *
 * @implNote The view references the public method (<code>class#method</code>). It does not check the
 *           rights of the current user: the model editor is offered to an administrator only.
 */
public class ModelPartFunctions {

	/** Name of the input holding the module, type, attribute, reference or classifier. */
	public static final String PART = "part";

	/**
	 * The label and description of a model part as stored in the application resources.
	 *
	 * <p>
	 * Each language holds the text stored for it, without a fallback to another language or to the
	 * label derived from the technical name. Storing an edited copy is done by the
	 * {@link ModelEditAction} in mode {@link ModelEditAction.Mode#UPDATE_I18N}.
	 * </p>
	 *
	 * @param inputs
	 *        The inputs of the view, of which {@link #PART} is read.
	 * @return A new {@link Internationalized} configuration with the label and description of the
	 *         part, <code>null</code> if there is none.
	 */
	public static Internationalized i18n(InputValues inputs) {
		return inputs.get(PART) instanceof TLNamedPart named ? TLMetaModelUtil.loadI18NForPart(named) : null;
	}

}
