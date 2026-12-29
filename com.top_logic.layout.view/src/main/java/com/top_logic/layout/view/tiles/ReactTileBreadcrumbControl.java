/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.tiles;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.top_logic.basic.Logger;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.nav.ReactBreadcrumbControl;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.util.Resources;

/**
 * Server-side control of {@link TileBreadcrumbElement}: a {@link ReactBreadcrumbControl} over the
 * path of tile frames.
 *
 * <p>
 * The control maps the {@code List<TileFrame>} path to breadcrumb entries: the home crumb gets id
 * {@code "0"}; frame at path index {@code i} gets id {@code "<i+1>"}. The click handler interprets
 * the id as the target stack depth and writes the corresponding path prefix back to the channel.
 * </p>
 */
public class ReactTileBreadcrumbControl extends ReactBreadcrumbControl {

	private final ViewChannel _pathChannel;

	private final ResKey _homeLabel;

	/**
	 * Creates a new {@link ReactTileBreadcrumbControl}.
	 *
	 * @param context
	 *        The view context for ID allocation and SSE registration.
	 * @param pathChannel
	 *        The channel holding the {@code List<TileFrame>} path.
	 * @param homeLabel
	 *        Label for the home crumb, or {@code null} to fall back to a generic default.
	 */
	public ReactTileBreadcrumbControl(ReactContext context, ViewChannel pathChannel, ResKey homeLabel) {
		super(context, List.of(), itemId -> navigate(pathChannel, itemId));
		_pathChannel = pathChannel;
		_homeLabel = homeLabel;

		Registration pathRegistration =
			_pathChannel.addListener((sender, oldValue, newValue) -> updateItems(buildItems()));
		addCleanupAction(pathRegistration::dispose);

		updateItems(buildItems());
	}

	@SuppressWarnings("unchecked")
	private List<BreadcrumbEntry> buildItems() {
		Object value = _pathChannel.get();
		List<TileFrame> path = value instanceof List<?> list ? (List<TileFrame>) list : List.of();

		Resources resources = Resources.getInstance();
		List<BreadcrumbEntry> items = new ArrayList<>(path.size() + 1);
		items.add(new BreadcrumbEntry("0", homeText(resources)));
		for (int i = 0; i < path.size(); i++) {
			TileFrame frame = path.get(i);
			items.add(new BreadcrumbEntry(String.valueOf(i + 1), frameText(resources, frame)));
		}
		return items;
	}

	private String homeText(Resources resources) {
		if (_homeLabel != null) {
			return resources.getString(_homeLabel);
		}
		return "Home";
	}

	private String frameText(Resources resources, TileFrame frame) {
		ResKey label = frame.getLabel();
		if (label != null) {
			return resources.getString(label);
		}
		return frame.getViewRef();
	}

	/**
	 * Navigates to the crumb with the given id.
	 *
	 * <p>
	 * The id is the target stack depth as a string. Truncates the path channel to that length; the
	 * tile-stack listening on the same channel rebuilds its top frame accordingly.
	 * </p>
	 */
	private static void navigate(ViewChannel pathChannel, String itemId) {
		if (itemId == null) {
			Logger.warn("Missing breadcrumb item id.", ReactTileBreadcrumbControl.class);
			return;
		}
		int depth;
		try {
			depth = Integer.parseInt(itemId);
		} catch (NumberFormatException ex) {
			Logger.warn("Non-numeric breadcrumb itemId: " + itemId, ReactTileBreadcrumbControl.class);
			return;
		}

		@SuppressWarnings("unchecked")
		List<TileFrame> current = pathChannel.get() instanceof List<?> list
			? (List<TileFrame>) list
			: List.of();
		int target = Math.max(0, Math.min(depth, current.size()));
		if (target == current.size()) {
			return;
		}
		pathChannel.set(Collections.unmodifiableList(new ArrayList<>(current.subList(0, target))));
	}
}
