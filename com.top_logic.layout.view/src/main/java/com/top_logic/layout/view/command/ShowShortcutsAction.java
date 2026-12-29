/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.protocol.ShowShortcutsEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;

/**
 * {@link ViewAction} that opens the overview of the keyboard shortcuts in the browser: the keys in
 * force where the user is, with what they do. It is the overview the key {@code ?} opens.
 *
 * <p>
 * Example: the entry of the user menu:
 * </p>
 *
 * <pre>
 * &lt;generic-command image="css:bi bi-keyboard"&gt;
 *   &lt;label&gt;&lt;en&gt;Keyboard shortcuts&lt;/en&gt;&lt;de&gt;Tastenkürzel&lt;/de&gt;&lt;/label&gt;
 *   &lt;show-shortcuts/&gt;
 * &lt;/generic-command&gt;
 * </pre>
 *
 * <p>
 * The chain goes on with the value the action processes.
 * </p>
 *
 * @implNote Sends a {@link ShowShortcutsEvent} through {@link SSEUpdateQueue#showShortcuts()}.
 */
@InApp
public class ShowShortcutsAction implements ViewAction {

	/**
	 * Configuration for {@link ShowShortcutsAction}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<ShowShortcutsAction> {

		/** The tag name of the action in a view. */
		String TAG_NAME = "show-shortcuts";

		@Override
		@ClassDefault(ShowShortcutsAction.class)
		Class<? extends ShowShortcutsAction> getImplementationClass();
	}

	/**
	 * Creates a new {@link ShowShortcutsAction} from configuration.
	 */
	@CalledByReflection
	public ShowShortcutsAction(InstantiationContext context, Config config) {
		this();
	}

	/**
	 * Creates a {@link ShowShortcutsAction}.
	 */
	public ShowShortcutsAction() {
		// No configuration.
	}

	@Override
	public Object execute(ReactContext context, Object input) {
		SSEUpdateQueue queue = context.getSSEQueue();
		if (queue == null) {
			// A chain running headless has no browser to show the overview in.
			Logger.info("No window to show the keyboard shortcuts in.", ShowShortcutsAction.class);
		} else {
			queue.showShortcuts();
		}
		return input;
	}

	/**
	 * Opens a dialog in the client.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
