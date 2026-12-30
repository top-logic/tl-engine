/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.routing;

import com.top_logic.layout.react.routing.RouteSegment;
import com.top_logic.layout.react.routing.RoutingParticipant;
import com.top_logic.layout.view.channel.ViewChannel;

/**
 * A {@link RoutingParticipant} whose segment describes the value of a {@link ViewChannel}.
 */
public interface ChannelRouteParticipant extends RoutingParticipant {

	/**
	 * The channel whose value the segment describes.
	 */
	ViewChannel getChannel();

	/**
	 * The segment this participant contributes while its {@link #getChannel() channel} holds the given
	 * value, or {@code null} if the value contributes none.
	 */
	RouteSegment segment(Object value);

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The segment is the value the channel holds, not the one the URL delivered: a segment the
	 * binding resolved to nothing - a deleted object, a mistyped link - has no value to describe and
	 * must not stay in the address bar beside a view that does not display it.
	 * </p>
	 */
	@Override
	default RouteSegment activeRouteSegment() {
		return segment(getChannel().get());
	}

}
