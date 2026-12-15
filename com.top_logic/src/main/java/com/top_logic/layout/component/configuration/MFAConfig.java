/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.layout.component.configuration;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.format.MillisFormat;

/**
 * Configuration for time-based one-time password (TOTP) multi-factor authentication.
 *
 * @author    <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public interface MFAConfig extends ConfigurationItem {

	/**
	 * Configuration name of {@link #getSecondFactorTimeout()}.
	 */
	String SECOND_FACTOR_TIMEOUT = "second-factor-timeout";

	/**
	 * The number of digits in the generated one-time password.
	 */
	@IntDefault(6)
	int getDigits();

	/**
	 * The time period in seconds for which a generated one-time password is valid.
	 */
	@IntDefault(30)
	int getPeriod();

	/**
	 * The number of adjacent time periods (before and after the current one) that are also
	 * accepted during validation, to compensate for clock drift between client and server.
	 */
	@IntDefault(1)
	int getAllowedTimePeriodDiscrepancy();

	/**
	 * Time in milliseconds a login has, after the password check, to complete its further steps -
	 * the confirmation or set-up of the second factor and every step after it.
	 *
	 * <p>
	 * After this time, the login is cancelled and the user has to log in again with the password.
	 * </p>
	 */
	@Name(SECOND_FACTOR_TIMEOUT)
	@LongDefault(5 * 60 * 1000)
	@Format(MillisFormat.class)
	long getSecondFactorTimeout();

}
