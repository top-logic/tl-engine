/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.bpml.importer;

import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	public static ResKey1 INVALID_BPML_EXTENSION__NAME;

	/**
	 * @en The timer of the event "{0}" is defined by "{1}". Only a timer with a duration
	 *     (timeDuration) can be imported.
	 */
	public static ResKey2 ERROR_UNSUPPORTED_TIMER__EVENT_FORM;

	/**
	 * @en The timer of the event "{0}" has the duration "{1}". Only a fixed duration in weeks, days,
	 *     hours, minutes and seconds in the format of ISO 8601 can be imported, e.g. "P1DT12H" for one
	 *     day and twelve hours.
	 */
	public static ResKey2 ERROR_UNSUPPORTED_TIMER_DURATION__EVENT_VALUE;

	static {
		initConstants(I18NConstants.class);
	}
}
