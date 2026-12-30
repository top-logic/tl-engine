/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.designer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.configedit.ConfigEditorControl;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.ViewChannel;

/**
 * A {@link UIElement} that renders a config-editor form for the selected {@link DesignTreeNode}.
 *
 * <p>
 * Reads a {@link DesignTreeNode} from an input channel and renders a {@link ConfigEditorControl}
 * for its configuration properties. When the selection changes, the editor is rebuilt to reflect
 * the newly selected node.
 * </p>
 */
public class ConfigEditorElement implements UIElement {

	/**
	 * Configuration for {@link ConfigEditorElement}.
	 */
	@TagName("config-editor")
	public interface Config extends UIElement.Config {

		/** Configuration name for {@link #getInput()}. */
		String INPUT = "input";

		@Override
		@ClassDefault(ConfigEditorElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * Reference to the channel providing the currently selected {@link DesignTreeNode}.
		 */
		@Name(INPUT)
		@Mandatory
		@Format(ChannelRefFormat.class)
		ChannelRef getInput();
	}

	private final Config _config;

	/**
	 * Creates a new {@link ConfigEditorElement} from configuration.
	 */
	@CalledByReflection
	public ConfigEditorElement(InstantiationContext context, Config config) {
		_config = config;
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		ViewChannel inputChannel = context.resolveChannel(_config.getInput());

		ReactStackControl wrapper = new ReactStackControl(context, editors(context, inputChannel.get()));
		wrapper.setCssClass(_config.getCssClass());

		// Listen for selection changes and rebuild the editor.
		ViewChannel.ChannelListener selectionListener = (sender, oldValue, newValue) -> {
			List<ReactControl> previous = new ArrayList<>(wrapper.getChildren());
			wrapper.setChildren(editors(context, newValue));
			TeardownScope.run(() -> {
				for (ReactControl old : previous) {
					old.cleanupTree();
				}
			});
		};
		Registration selectionRegistration = inputChannel.addListener(selectionListener);
		wrapper.addCleanupAction(selectionRegistration::dispose);

		return wrapper;
	}

	/**
	 * The editor to display for the given selection: one for a selected configuration node, none
	 * otherwise.
	 */
	private static List<ReactControl> editors(ViewContext context, Object selection) {
		if (selection instanceof ConfigDesignTreeNode node) {
			return List.of(new ConfigEditorControl(context, node.getConfig(), Collections.emptySet(), true));
		}
		return List.of();
	}

}
