/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.monitoring.view;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for the {@link com.top_logic.monitoring.view} package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The range contains more than {0} periods. Choose a longer period or a shorter range.
	 */
	public static ResKey1 ERROR_TOO_MANY_PERIODS__MAX;

	/**
	 * @en Unknown period "{0}". Valid periods are hour, day, week, month and year.
	 */
	public static ResKey1 ERROR_UNKNOWN_PERIOD__PERIOD;

	/**
	 * @en {0}: {1}
	 */
	public static ResKey2 LINE__METRIC_PART;

	/**
	 * @en Limit for a warning
	 */
	public static ResKey LIMIT_WARNING;

	/**
	 * @en Limit for an error
	 */
	public static ResKey LIMIT_ERROR;

	/**
	 * @en Unknown metric "{0}".
	 */
	public static ResKey1 ERROR_UNKNOWN_METRIC__NAME;

	/**
	 * @en The metrics cannot be read from the database.
	 */
	public static ResKey ERROR_METRICS_NOT_READABLE;

	static {
		initConstants(I18NConstants.class);
	}
}
