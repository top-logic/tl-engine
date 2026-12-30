/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;
import java.util.stream.Collectors;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.Location;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;

/**
 * UIElement that arranges the same views differently in a wide and in a narrow window: it shows its
 * {@code <regular>} content while the window has the {@link DisplayClass#REGULAR regular} display
 * class, and its {@code <compact>} content while it has the {@link DisplayClass#COMPACT compact}
 * one.
 *
 * <p>
 * Only the content of the current display class is built. When the display class changes, e.g.
 * because the window is resized across the breakpoint or a tablet is rotated, the content of the
 * other display class is built and the previously shown content is disposed. Channels declared by
 * the enclosing view keep their values, so a selection made in one arrangement is shown by the other.
 * </p>
 *
 * <p>
 * A display class without content shows nothing: the switch is then hidden.
 * </p>
 *
 * @see ReactDisplaySwitchControl
 */
@InApp
public class DisplaySwitchElement implements UIElement {

	/**
	 * Configuration for {@link DisplaySwitchElement}.
	 */
	@TagName("display-switch")
	@TypeIcon("css:bi bi-phone-landscape")
	public interface Config extends UIElement.Config {

		/** Configuration name for {@link #getRegular()}. */
		String REGULAR = "regular";

		/** Configuration name for {@link #getCompact()}. */
		String COMPACT = "compact";

		@Override
		@ClassDefault(DisplaySwitchElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * Content shown in a wide window, e.g. a desktop browser; empty to show nothing there.
		 *
		 * @implNote Keyed by {@link UIElement.Config#ID} so that a same-path overlay can address
		 *           an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(REGULAR)
		@TreeProperty
		List<UIElement.Config> getRegular();

		/**
		 * Content shown in a narrow window, e.g. a smartphone; empty to show nothing there.
		 *
		 * @implNote Keyed by {@link UIElement.Config#ID} so that a same-path overlay can address
		 *           an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(COMPACT)
		@TreeProperty
		List<UIElement.Config> getCompact();
	}

	private final List<UIElement> _regular;

	private final List<UIElement> _compact;

	private final String _cssClass;

	private final Location _location;

	/**
	 * Creates a new {@link DisplaySwitchElement} from configuration.
	 */
	@CalledByReflection
	public DisplaySwitchElement(InstantiationContext context, Config config) {
		_regular = config.getRegular().stream().map(context::getInstance).collect(Collectors.toList());
		_compact = config.getCompact().stream().map(context::getInstance).collect(Collectors.toList());
		_cssClass = config.getCssClass();
		_location = config.location();
	}

	@Override
	public List<ChildGroup> getChildGroups() {
		return List.of(ChildGroup.elements(_regular), ChildGroup.elements(_compact));
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		ReactDisplaySwitchControl result = new ReactDisplaySwitchControl(context, _location, _regular, _compact);
		result.setCssClass(_cssClass);
		return result;
	}

}
