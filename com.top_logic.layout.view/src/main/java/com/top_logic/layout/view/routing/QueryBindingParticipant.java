/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.routing;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.layout.react.routing.RouteChangeListener;
import com.top_logic.layout.react.routing.RouteMatch;
import com.top_logic.layout.react.routing.RoutePattern;
import com.top_logic.layout.react.routing.RouteSegment;
import com.top_logic.layout.react.routing.RoutingParticipant;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.ViewServlet;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.util.Resources;

/**
 * {@link RoutingParticipant} that connects a view channel to a URL query parameter.
 *
 * <p>
 * Created by {@link com.top_logic.layout.view.ViewElement} for a configured
 * {@link QueryBindingConfig}. The binding works in both directions: the value of the channel becomes
 * the value of the parameter in the address bar, and the parameter of an opened URL becomes the
 * value of the channel.
 * </p>
 *
 * <p>
 * The binding occupies no path segment, so it does not depend on where in the URL it stands: the
 * name of the parameter identifies it, which is what a value refining the display - a filter term, a
 * sorting - needs, because it appears and disappears without moving anything else. A value the
 * channel does not hold leaves the parameter out of the URL, and a URL without the parameter says
 * nothing about the value: what the view establishes itself stands, and the address bar is completed
 * with it. A value an earlier URL delivered is not established by the view: once the display moves to
 * a URL without the parameter, the channel returns to the value the earlier URL replaced.
 * </p>
 *
 * <p>
 * The parameter {@link ViewServlet#WINDOW_PARAM} names the browser tab, not a value of the page, and
 * cannot be bound, see {@link #checkQueryParam(InstantiationContext, QueryBindingConfig)}.
 * </p>
 *
 * @see ParamBindingParticipant
 */
public class QueryBindingParticipant implements ChannelRouteParticipant {

	private final String _queryParamName;

	private final ViewChannel _channel;

	private final List<RouteChangeListener> _listeners = new ArrayList<>();

	/** Whether a URL delivered the value the channel was given last by this binding. */
	private boolean _delivered;

	/** The value the channel held after a URL {@link #_delivered delivered} one. */
	private Object _deliveredValue;

	/** The value the channel held before a URL {@link #_delivered delivered} one. */
	private Object _replacedValue;

	/**
	 * Reports a binding of a query parameter whose name is reserved as a configuration error.
	 *
	 * <p>
	 * The parameter {@link ViewServlet#WINDOW_PARAM} carries the name of the browser tab a page is
	 * requested for and never reaches the routing.
	 * </p>
	 *
	 * @param context
	 *        The context the binding is instantiated in, receiving the error.
	 * @param binding
	 *        The binding to check.
	 */
	public static void checkQueryParam(InstantiationContext context, QueryBindingConfig binding) {
		String name = binding.getQueryParam();
		if (ViewServlet.WINDOW_PARAM.equals(name)) {
			context.asI18NLog(Resources.getInstance()).error(
				I18NConstants.ERROR_RESERVED_QUERY_PARAM__NAME_LOCATION.fill(name, binding.location()));
		}
	}

	/**
	 * Creates a new {@link QueryBindingParticipant}.
	 *
	 * @param queryParamName
	 *        The name of the query parameter carrying the value.
	 * @param channel
	 *        The view channel bound to that parameter.
	 */
	public QueryBindingParticipant(String queryParamName, ViewChannel channel) {
		_queryParamName = queryParamName;
		_channel = channel;

		// Forward: the value the user produces reaches the address bar. A cleared channel is reported
		// as well, so that the parameter leaves the URL with the value it described.
		_channel.addListener((sender, oldValue, newValue) -> {
			RouteSegment segment = segment(newValue);
			RouteSegment reported = segment != null ? segment : new RouteSegment("");
			for (RouteChangeListener listener : new ArrayList<>(_listeners)) {
				listener.onRouteChange(this, reported);
			}
		});
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Empty: the binding consumes no path segment, so nothing of the path is its to take up.
	 * </p>
	 */
	@Override
	public List<RoutePattern> declaredRoutes() {
		return List.of();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Never called, because the binding {@link #declaredRoutes() declares no route} a path could
	 * match.
	 * </p>
	 */
	@Override
	public void activateRoute(RouteMatch match) {
		// Nothing to activate: the value of this binding travels in the query.
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A URL carrying no value for the bound parameter leaves the channel untouched: the URL says
	 * nothing about the value, so what the view establishes itself stands.
	 * </p>
	 */
	@Override
	public void activateQuery(Map<String, String> query) {
		String value = query.get(_queryParamName);
		if (value == null) {
			return;
		}
		Object before = _channel.get();
		boolean replacesDelivered = holdsDelivered();
		_channel.set(value);
		Object after = _channel.get();
		if (replacesDelivered) {
			// A URL after the other: neither value is one of the view.
			_deliveredValue = after;
		} else if (!Objects.equals(before, after)) {
			_delivered = true;
			_deliveredValue = after;
			_replacedValue = before;
		}
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The channel returns to the value it held before the earlier URL. A channel that was given
	 * another value since - by the user, or by the view - keeps it.
	 * </p>
	 */
	@Override
	public void resetQuery(Map<String, String> query) {
		if (query.containsKey(_queryParamName)) {
			return;
		}
		boolean reset = holdsDelivered();
		Object replaced = _replacedValue;
		_delivered = false;
		_deliveredValue = null;
		_replacedValue = null;
		if (reset) {
			_channel.set(replaced);
		}
	}

	/**
	 * Whether the channel still holds the value a URL delivered.
	 */
	private boolean holdsDelivered() {
		return _delivered && Objects.equals(_deliveredValue, _channel.get());
	}

	@Override
	public ViewChannel getChannel() {
		return _channel;
	}

	@Override
	public RouteSegment segment(Object value) {
		if (value == null) {
			return null;
		}
		String text = value.toString();
		if (text.isEmpty()) {
			return null;
		}
		return new RouteSegment("", Map.of(_queryParamName, text));
	}

	@Override
	public void addRouteChangeListener(RouteChangeListener listener) {
		_listeners.add(listener);
	}

	@Override
	public void removeRouteChangeListener(RouteChangeListener listener) {
		_listeners.remove(listener);
	}
}
