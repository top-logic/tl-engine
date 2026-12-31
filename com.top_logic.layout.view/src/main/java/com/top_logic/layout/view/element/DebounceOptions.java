/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.format.MillisFormat;

/**
 * The typing delay of an input the user types a value into.
 */
public interface DebounceOptions extends ConfigurationItem {

	/** Configuration name for {@link #getDebounce()}. */
	String DEBOUNCE = "debounce";

	/**
	 * How long the input waits after the last keystroke before the typed value is taken over - into
	 * the channel, or into the object edited in the form -, written as a duration ({@code 300ms},
	 * {@code 1s}).
	 *
	 * <p>
	 * A shorter wait makes whatever is computed from the value - the rows a search narrows to, a
	 * total in the form - follow the typing more closely, at the price of one round-trip per pause; a
	 * longer one waits for the user to stop. Empty for the default behavior of the input.
	 * </p>
	 *
	 * <p>
	 * Only a value that is typed waits at all; a value that is picked - from a dropdown, a date
	 * picker, a checkbox - is taken over with the choice.
	 * </p>
	 *
	 * <p>
	 * A number, also a duration or a number with a unit, is taken over when the input is left or Enter
	 * is pressed. With a wait stated here, this happens after each pause in typing as well: the text
	 * stays as typed until the input is left, and a text that is no number yet leaves the value as it
	 * is. An empty input means no value.
	 * </p>
	 *
	 * <p>
	 * A date, a stored password, a web address and a text with a value normalizer are taken over when
	 * the input is left or Enter is pressed, since a value typed halfway cannot be told from a
	 * complete one.
	 * </p>
	 */
	@Name(DEBOUNCE)
	@Nullable
	@Format(MillisFormat.class)
	Long getDebounce();

}
