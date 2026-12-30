/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;
import java.util.function.Supplier;

import com.top_logic.basic.config.Location;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.responsive.DisplayClassModel.DisplayClassListener;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewBuildObserver;
import com.top_logic.layout.view.ViewContext;

/**
 * Server-side control of {@link DisplaySwitchElement}: shows the content of the window's current
 * {@link DisplayClass} and swaps it when the {@link DisplayClassModel} reports another display
 * class.
 *
 * <p>
 * While this control is not displayed - its page is covered by another one -, a change of the display
 * class builds nothing. The content is swapped when the control is displayed again, after the channels
 * of the view, which follow the model only while the view is displayed, have their current values. When
 * the window has its former width again by then, the content stays.
 * </p>
 *
 * <p>
 * The content of a display class extends the {@link ViewContext#getPersonalizationKey()
 * personalization key} by {@link #DISPLAY_SWITCH_SEGMENT} followed by {@link #REGULAR_SEGMENT} or
 * {@link #COMPACT_SEGMENT}, so that the same element in both arrangements keeps apart
 * personalizations.
 * </p>
 */
public class ReactDisplaySwitchControl extends ReactContentSwapControl {

	/**
	 * Segment by which the content of a display class extends the personalization key, followed by
	 * the segment of the display class.
	 */
	static final String DISPLAY_SWITCH_SEGMENT = "display-switch";

	/**
	 * Segment naming the content of {@link DisplayClass#REGULAR}.
	 */
	static final String REGULAR_SEGMENT = DisplaySwitchElement.Config.REGULAR;

	/**
	 * Segment naming the content of {@link DisplayClass#COMPACT}.
	 */
	static final String COMPACT_SEGMENT = DisplaySwitchElement.Config.COMPACT;

	private final List<UIElement> _regular;

	private final List<UIElement> _compact;

	/** Builds the content of {@link DisplayClass#REGULAR}. */
	private final Supplier<ReactControl> _regularContent;

	/** Builds the content of {@link DisplayClass#COMPACT}. */
	private final Supplier<ReactControl> _compactContent;

	private final DisplayClassModel _displayModel;

	/** The display class whose content is shown, {@code null} before the first build. */
	private DisplayClass _shownClass;

	/**
	 * Creates a new {@link ReactDisplaySwitchControl}.
	 *
	 * @param context
	 *        The context used to build the content.
	 * @param location
	 *        Where the element is configured.
	 * @param regular
	 *        The content shown for {@link DisplayClass#REGULAR} (may be empty).
	 * @param compact
	 *        The content shown for {@link DisplayClass#COMPACT} (may be empty).
	 */
	ReactDisplaySwitchControl(ViewContext context, Location location, List<UIElement> regular,
			List<UIElement> compact) {
		super(context);
		_regular = regular;
		_compact = compact;
		// Both, so that an observer learns of the one not shown.
		_regularContent = announce(location, regular, REGULAR_SEGMENT);
		_compactContent = announce(location, compact, COMPACT_SEGMENT);
		_displayModel = context.getDisplayClassModel();

		DisplayClassListener displayListener = (sender, oldValue, newValue) -> {
			if (isAttached() && !isDisplayPending()) {
				renderActive();
			}
		};
		_displayModel.addListener(DisplayClassModel.DISPLAY_CLASS, displayListener);
		addCleanupAction(() -> _displayModel.removeListener(DisplayClassModel.DISPLAY_CLASS, displayListener));

		renderActive();
	}

	private Supplier<ReactControl> announce(Location location, List<UIElement> elements, String segment) {
		return ViewBuildObserver.announce(contentContext(segment), location,
			() -> createContent(elements, contentContext(segment), null));
	}

	private ViewContext contentContext(String segment) {
		return getViewContext().childContext(DISPLAY_SWITCH_SEGMENT).childContext(segment).withChildSlotPath(segment);
	}

	/**
	 * Swaps the content if the display class changed while this control was not displayed.
	 */
	@Override
	protected void beforeContentDisplayed() {
		super.beforeContentDisplayed();
		renderActive();
	}

	private void renderActive() {
		if (isDisposed()) {
			return;
		}
		DisplayClass displayClass = _displayModel.getDisplayClass();
		if (displayClass == _shownClass) {
			return;
		}
		_shownClass = displayClass;

		boolean compact = displayClass == DisplayClass.COMPACT;
		exchangeContent((compact ? _compactContent : _regularContent).get(), (compact ? _compact : _regular).isEmpty());
	}

}
