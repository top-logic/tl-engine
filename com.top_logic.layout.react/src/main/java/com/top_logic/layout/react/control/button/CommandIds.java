/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.button;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The IDs by which the client recognizes the same command at the several places offering it.
 *
 * <p>
 * A command may be shown by more than one control: a model shared by two buttons, a button and an
 * entry of a context menu, or a further model of the same {@link CommandModel#getOriginal()
 * original}. Each of these controls publishes the ID of its command, so that the client refuses a
 * second activation while the command is processed, whichever of them it comes from.
 * </p>
 */
public final class CommandIds {

	private static final String PREFIX = "command-";

	private static final AtomicLong NEXT = new AtomicLong();

	/** The IDs given so far; an entry lives as long as its command. */
	private static final Map<CommandModel, String> IDS = Collections.synchronizedMap(new WeakHashMap<>());

	private CommandIds() {
		// Only static access.
	}

	/**
	 * The ID of the command the given model offers: the same for all models with the same
	 * {@link CommandModel#getOriginal() original}, and different from the ID of every other command.
	 */
	public static String idOf(CommandModel model) {
		return IDS.computeIfAbsent(model.getOriginal(), original -> PREFIX + NEXT.incrementAndGet());
	}

}
