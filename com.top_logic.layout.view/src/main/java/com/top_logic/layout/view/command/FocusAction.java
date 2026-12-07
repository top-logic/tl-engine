/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.annotation.GlobalKey;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.misc.DescendingConfigurationItemVisitor;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ContentPartConfig;
import com.top_logic.layout.view.FocusTargets;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;

/**
 * {@link ViewAction} moving the keyboard focus to an element of the view the command belongs to.
 *
 * <p>
 * The element is addressed by its {@link UIElement.Config#getId() id}. It takes the focus with its
 * first input field (as a dialog does when it opens); an element may name another target, e.g. a
 * chat its input field. The id may also name a part of a container with content of its own - a
 * tab, a pane, a case of a {@code <switch>}, an item of a sidebar -, whose content then takes the
 * focus.
 * </p>
 *
 * <p>
 * Example: create an object, show it in the form {@code details}, and put the cursor into the
 * form:
 * </p>
 *
 * <pre>
 * &lt;write-channel name="selection"/&gt;
 * &lt;focus element="details"/&gt;
 * </pre>
 *
 * <p>
 * An element the same command builds first (by selecting a tab, by writing the channel of a
 * {@code <switch>}) takes the focus as soon as it is built. If it is not built, nothing is
 * focused. Every run of the action moves the focus, also twice in a row.
 * </p>
 *
 * <p>
 * The element is one of the view file the command is written in, its overlays included. Elements
 * of a view a {@code <view-ref>} embeds, of a dialog or of another window are not reached: an id is
 * unique within its view file only. An id that names no element of the view file is reported as
 * error when the view is loaded.
 * </p>
 *
 * @see FocusTargets
 */
@InApp
public class FocusAction implements ViewAction {

	/**
	 * Configuration for {@link FocusAction}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<FocusAction> {

		/** The tag name of the action. */
		String TAG_NAME = "focus";

		/** Configuration name for {@link #getElement()}. */
		String ELEMENT = "element";

		@Override
		@ClassDefault(FocusAction.class)
		Class<? extends FocusAction> getImplementationClass();

		/**
		 * The id of the element that takes the focus.
		 *
		 * <p>
		 * The {@link UIElement.Config#getId() id} of an element of the same view file, or the id of
		 * a tab, a pane, a case of a {@code <switch>} or an item of a sidebar, whose content then
		 * takes the focus.
		 * </p>
		 */
		@Name(ELEMENT)
		@Mandatory
		String getElement();
	}

	private final String _element;

	/**
	 * Creates a {@link FocusAction}.
	 */
	@CalledByReflection
	public FocusAction(InstantiationContext context, Config config) {
		_element = config.getElement();
	}

	@Override
	public Object execute(ReactContext context, Object input) {
		if (context instanceof ViewContext viewContext) {
			FocusTargets targets = viewContext.getScope(FocusTargets.class);
			if (targets != null) {
				targets.focus(_element);
			}
		}
		return input;
	}

	/**
	 * Moves the focus, which is a state of the view.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}

	/**
	 * Checks that every {@link FocusAction} of the given view names an element of the view that
	 * takes the focus.
	 *
	 * <p>
	 * An id names such an element if it is the {@link UIElement.Config#getId() id} of an element or
	 * of a {@link ContentPartConfig part of a container with content}. The ids of the view file are
	 * collected from the whole configuration tree, overlays included; a view a {@code <view-ref>}
	 * embeds is a file of its own and contributes none.
	 * </p>
	 *
	 * @param context
	 *        The context reporting an action that names no such element.
	 * @param view
	 *        The configuration of the view.
	 */
	public static void checkTargets(InstantiationContext context, ViewElement.Config view) {
		TargetCollector collector = new TargetCollector();
		collector.collect(view);
		for (Config focus : collector._actions) {
			String id = focus.getElement();
			if (id == null || id.isEmpty()) {
				// Reported as missing mandatory value.
				continue;
			}
			ConfigurationItem target = collector._ids.get(id);
			if (target == null) {
				context.error("A <" + Config.TAG_NAME + "> names the element '" + id
					+ "', but the view has no element with this id (at " + focus.location() + ").");
			} else if (!(target instanceof UIElement.Config) && !(target instanceof ContentPartConfig)) {
				context.error("A <" + Config.TAG_NAME + "> names '" + id + "', which is a "
					+ target.descriptor().getConfigurationInterface().getSimpleName()
					+ " without content of its own and cannot take the focus (at " + focus.location() + ").");
			}
		}
	}

	/**
	 * Collects the ids and the {@link FocusAction}s of a view configuration.
	 */
	private static final class TargetCollector extends DescendingConfigurationItemVisitor {

		final Map<String, ConfigurationItem> _ids = new HashMap<>();

		final List<Config> _actions = new ArrayList<>();

		void collect(ConfigurationItem root) {
			handleProperties(root);
		}

		@Override
		protected void handleProperties(ConfigurationItem config) {
			if (config == null) {
				return;
			}
			if (config instanceof Config focus) {
				_actions.add(focus);
			}
			super.handleProperties(config);
		}

		@Override
		protected void handlePlainProperty(ConfigurationItem config, PropertyDescriptor property) {
			if (property.getAnnotation(GlobalKey.class) != null) {
				Object key = config.value(property);
				if (key instanceof String id && !id.isEmpty()) {
					_ids.put(id, config);
				}
			}
		}
	}

}
