/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.layout;

import java.util.LinkedHashMap;
import java.util.Map;

import com.top_logic.layout.react.control.button.CommandIds;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;

/**
 * What activating an element of a layout offers - an item of an activatable
 * {@link ReactLayoutControl}, a tile of a {@link ReactDashboardControl}: the name the element is
 * announced under, whether the activation is currently refused, and the text explaining it.
 *
 * <p>
 * The client draws every activatable element the same way from the {@link #toState() state} of
 * its action.
 * </p>
 *
 * @param label
 *        The name the activation is offered under, {@code null} for none.
 * @param disabled
 *        Whether the activation is currently refused: the element shows it, and activating it has
 *        no effect.
 * @param tooltip
 *        The text explaining the activation - why it is refused, for a disabled one; {@code null}
 *        for none.
 * @param fileChooser
 *        The file chooser the activation opens, for a command that uploads files; {@code null} for
 *        none.
 * @param commandId
 *        The {@link CommandIds#idOf(CommandModel) ID} of the command the activation runs, by which
 *        the client recognizes it at its other places; {@code null} for an activation that runs its
 *        command with the object of the element.
 */
public record ItemAction(String label, boolean disabled, String tooltip, FileChooserDisplay fileChooser,
		String commandId) {

	/** State key holding the {@link #label()}. */
	public static final String LABEL = "label";

	/** State key holding whether the activation is {@link #disabled()}. */
	public static final String DISABLED = "disabled";

	/** State key holding the {@link #tooltip()}. */
	public static final String TOOLTIP = "tooltip";

	/**
	 * State key holding the {@link FileChooserDisplay#toState() state} of the {@link #fileChooser()},
	 * absent for none.
	 */
	public static final String FILE_CHOOSER = "fileChooser";

	/** State key holding the {@link #commandId()}, absent for none. */
	public static final String COMMAND_ID = "commandId";

	/**
	 * Creates an {@link ItemAction} for the object of an element.
	 */
	public ItemAction(String label, boolean disabled, String tooltip, FileChooserDisplay fileChooser) {
		this(label, disabled, tooltip, fileChooser, null);
	}

	/**
	 * Creates an {@link ItemAction} that uploads no files.
	 */
	public ItemAction(String label, boolean disabled, String tooltip) {
		this(label, disabled, tooltip, null);
	}

	/**
	 * The client state of this action.
	 */
	public Map<String, Object> toState() {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(LABEL, label);
		result.put(DISABLED, Boolean.valueOf(disabled));
		result.put(TOOLTIP, tooltip);
		if (fileChooser != null) {
			result.put(FILE_CHOOSER, fileChooser.toState());
		}
		if (commandId != null) {
			result.put(COMMAND_ID, commandId);
		}
		return result;
	}

}
