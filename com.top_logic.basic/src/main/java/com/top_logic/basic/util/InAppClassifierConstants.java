/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.util;

import com.top_logic.basic.annotation.InApp;

/**
 * Constants for {@link InApp#classifiers()}.
 * 
 * @see InApp
 * 
 * @author <a href="mailto:sfo@top-logic.com">sfo</a>
 */
public interface InAppClassifierConstants {

	/**
	 * Form relevant classifier.
	 */
	public static final String FORM_RELEVANT = "formRelevant";

	/**
	 * Classifier of an implementation that is only meaningful for a column of a table.
	 */
	public static final String TABLE_COLUMN = "tableColumn";

}
