/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;

/**
 * Shows a control only while a region of the display anchors a value under a key.
 *
 * <p>
 * Whether the region anchors such a value is decided by a {@link VisibleTree#lookup(ReactControl,
 * String) lookup in its visible tree}: what the user does not see - a tab that is not selected, a
 * covered frame of a tile stack - does not count. The decision follows the display: it is made
 * when the region is displayed and again after every interaction that changed what its window
 * displays (see {@link SSEUpdateQueue#addDisplayListener(Runnable)}), so the control appears and
 * disappears as the user moves through the region.
 * </p>
 *
 * <p>
 * Example: a dialog showing a help button in its title bar only while a view displayed in it names
 * a help page.
 * </p>
 */
public final class AnchoredValueVisibility {

	private final ReactControl _shown;

	private final String _key;

	private final ReactControl _region;

	private final Runnable _update = this::update;

	private AnchoredValueVisibility(ReactControl shown, String key, ReactControl region) {
		_shown = shown;
		_key = key;
		_region = region;
	}

	/**
	 * Shows the given control only while the given region anchors a value under the given key.
	 *
	 * <p>
	 * The control is hidden until the region is displayed. The binding follows the display while
	 * the region is {@link ReactControl#isAttached() attached}.
	 * </p>
	 *
	 * @param shown
	 *        The control to show or hide. It must not hide itself for other reasons, since its
	 *        {@link ReactControl#setHidden(boolean) hidden} state is set here; wrap a control that
	 *        does.
	 * @param key
	 *        The key of the value, see {@link ReactControl#anchorValue(String, Object)}.
	 * @param region
	 *        The control whose visible tree is searched, e.g. the window of a dialog.
	 */
	public static void bind(ReactControl shown, String key, ReactControl region) {
		AnchoredValueVisibility binding = new AnchoredValueVisibility(shown, key, region);
		shown.setHidden(true);
		region.addAttachListener(binding::start);
		region.addDetachListener(binding::stop);
	}

	private void start() {
		SSEUpdateQueue queue = _region.getReactContext().getSSEQueue();
		if (queue != null) {
			queue.addDisplayListener(_update);
		}
		// The region is being displayed as part of an interaction that is still building the display.
		DeliveryScope.afterInteraction(_update);
	}

	private void stop() {
		SSEUpdateQueue queue = _region.getReactContext().getSSEQueue();
		if (queue != null) {
			queue.removeDisplayListener(_update);
		}
	}

	private void update() {
		if (!_region.isAttached()) {
			return;
		}
		boolean present = VisibleTree.lookup(_region, _key) != null;
		if (_shown.isHidden() == present) {
			_shown.setHidden(!present);
		}
	}

}
