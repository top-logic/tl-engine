/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;

import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.responsive.DisplayClassModel.DisplayClassListener;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ObservingChannels;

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

	private final DisplayClassModel _displayModel;

	/** The display class whose content is shown, {@code null} before the first build. */
	private DisplayClass _shownClass;

	/** Whether this control is displayed and the channels of its view have their current values. */
	private boolean _displayed;

	/**
	 * Creates a new {@link ReactDisplaySwitchControl}.
	 *
	 * @param context
	 *        The context used to build the content.
	 * @param regular
	 *        The content shown for {@link DisplayClass#REGULAR} (may be empty).
	 * @param compact
	 *        The content shown for {@link DisplayClass#COMPACT} (may be empty).
	 */
	ReactDisplaySwitchControl(ViewContext context, List<UIElement> regular, List<UIElement> compact) {
		super(context);
		_regular = regular;
		_compact = compact;
		_displayModel = context.getDisplayClassModel();

		DisplayClassListener displayListener = (sender, oldValue, newValue) -> {
			if (_displayed) {
				renderActive();
			}
		};
		_displayModel.addListener(DisplayClassModel.DISPLAY_CLASS, displayListener);
		addCleanupAction(() -> _displayModel.removeListener(DisplayClassModel.DISPLAY_CLASS, displayListener));

		renderActive();
	}

	/**
	 * Swaps the content if the display class changed while this control was not displayed, before the
	 * content is displayed.
	 *
	 * @implNote Not in {@link #onAttach()}: where this control is the outermost one of a view, the
	 *           channels of the view get their current values in attach listeners of this control, see
	 *           {@link ObservingChannels}.
	 */
	@Override
	protected void propagateAttach() {
		_displayed = true;
		renderActive();
		super.propagateAttach();
	}

	@Override
	protected void onDetach() {
		_displayed = false;
		super.onDetach();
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
		String segment = compact ? COMPACT_SEGMENT : REGULAR_SEGMENT;
		ViewContext contentContext = getViewContext().childContext(DISPLAY_SWITCH_SEGMENT).childContext(segment)
			.withChildSlotPath(segment);
		showContent(compact ? _compact : _regular, contentContext, null);
	}

}
