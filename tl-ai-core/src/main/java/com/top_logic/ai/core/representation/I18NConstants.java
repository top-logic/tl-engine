/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.representation;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey2;

/**
 * I18N constants of the representation of objects for a language model.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * {@link AgentRepresentationFunctions#representation(com.top_logic.model.TLObject, String)} was
	 * called with a level it does not know.
	 *
	 * @en Unknown representation level "{0}", expected one of: {1}
	 * @de Unbekannte Darstellungsstufe "{0}", erwartet wird eine von: {1}
	 */
	public static ResKey2 ERROR_UNKNOWN_LEVEL__LEVEL_EXPECTED;

	static {
		initConstants(I18NConstants.class);
	}
}
