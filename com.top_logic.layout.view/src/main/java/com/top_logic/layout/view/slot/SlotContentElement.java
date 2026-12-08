/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.slot;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.slot.control.SlotContentControl;

/**
 * UIElement that contributes its children to the nearest matching {@link SlotElement}.
 *
 * <p>
 * The contribution renders nothing at its declared position; instead, the children are rendered
 * by the matched {@code <slot>} placeholder. The children are constructed in the declaring
 * view's {@link ViewContext}, so their channel references resolve locally.
 * </p>
 */
@InApp
public class SlotContentElement implements UIElement {

	/**
	 * Configuration for {@link SlotContentElement}.
	 */
	@TagName("slot-content")
	@TypeIcon("css:bi bi-puzzle-fill")
	public interface Config extends UIElement.Config {

		@Override
		@ClassDefault(SlotContentElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getTo()}. */
		String TO = "to";

		/** Configuration name for {@link #getChildren()}. */
		String CHILDREN = "children";

		/** Configuration name for {@link #isOptional()}. */
		String OPTIONAL = "optional";

		/**
		 * Name of the target {@code <slot>}. Contribution is routed to the nearest such slot in
		 * the tree.
		 *
		 * <p>
		 * Attribute is called {@code to} (not {@code slot}) to avoid ambiguity with the {@code
		 * <slot>} child tag name inside the default container.
		 * </p>
		 */
		@Name(TO)
		@Mandatory
		String getTo();

		/**
		 * Whether the content is meant to be shown only where an enclosing shell offers the slot.
		 *
		 * <p>
		 * Content that reaches no slot of its name is reported as a mistake: a warning in the log and
		 * a diagnostic in the UI inspector. Content that belongs to a slot only some shells offer -
		 * shown in an app bar where there is one, left out elsewhere - is marked optional, which
		 * suppresses the report.
		 * </p>
		 */
		@Name(OPTIONAL)
		boolean isOptional();

		/**
		 * The contributed child elements.
		 *
		 * @implNote Keyed by {@link UIElement.Config#ID} so that a same-path overlay can address
		 *           an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(CHILDREN)
		@DefaultContainer
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getChildren();
	}

	private final String _slotName;

	private final List<UIElement> _children;

	private final String _cssClass;

	private final boolean _optional;

	private final String _source;

	/**
	 * Creates a new {@link SlotContentElement} from configuration.
	 */
	@CalledByReflection
	public SlotContentElement(InstantiationContext context, Config config) {
		_slotName = config.getTo();
		_children = new ArrayList<>(config.getChildren().size());
		for (PolymorphicConfiguration<? extends UIElement> childConfig : config.getChildren()) {
			_children.add(context.getInstance(childConfig));
		}
		_cssClass = config.getCssClass();
		_optional = config.isOptional();
		_source = String.valueOf(config.location());
	}

	@Override
	public List<ChildGroup> getChildGroups() {
		return List.of(ChildGroup.elements(_children));
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		List<ReactControl> childControls = new ArrayList<>(_children.size());
		for (int i = 0; i < _children.size(); i++) {
			String segment = Integer.toString(i);
			ViewContext childContext = context.childContext(segment).withChildSlotPath(segment);
			childControls.add((ReactControl) childContext.createControl(_children.get(i)));
		}
		SlotContentControl result = new SlotContentControl(context, _slotName, context.getSlotPath(),
			context.getSlotRegistry(), childControls, _optional, _source);
		result.setCssClass(_cssClass);
		return result;
	}
}
