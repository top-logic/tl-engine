/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.table;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.react.control.ReactCommand;

/**
 * Typed arguments of the {@link TableViewControl} {@code moveRow} command: the direction the
 * cursor row is moved in by the keyboard.
 *
 * <p>
 * The {@link Label} doubles as the {@link com.top_logic.layout.form.values.edit.ConfigLabelProvider}
 * template that renders a recorded step for humans.
 * </p>
 */
@Label("Move row {direction}")
public interface MoveRowArguments extends ReactCommand {

	/** @see #getDirection() */
	String DIRECTION = "direction";

	/** The {@link #getDirection() direction} moving the row before the one above it. */
	String UP = "up";

	/** The {@link #getDirection() direction} moving the row behind the one below it. */
	String DOWN = "down";

	/**
	 * The direction to move the row in: {@link #UP} or {@link #DOWN}.
	 */
	@Name(DIRECTION)
	@Mandatory
	String getDirection();

}
