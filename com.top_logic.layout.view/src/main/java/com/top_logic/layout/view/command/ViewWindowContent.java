/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.Map;

import com.top_logic.basic.Logger;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.controlprovider.ReactControlProvider;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.view.channel.ChannelRef;

/**
 * The content of a browser window showing a {@code .view.xml}, with values its opener writes into
 * channels of the view.
 *
 * <p>
 * The values are written when the window builds its view, and again whenever the opener
 * {@link #show(Map) shows} new ones - into the view displayed then, or into the one the window is
 * about to build. A value the address of the window names - a channel bound to a route parameter
 * of the view - is taken up from the address after the view is built, so that a reloaded window
 * shows what it showed before.
 * </p>
 *
 * @see OpenViewWindowAction
 */
public class ViewWindowContent implements ReactControlProvider {

	private final String _viewPath;

	private Map<String, ?> _values;

	/**
	 * The context the view of the window was built in, {@code null} before it is built.
	 */
	private ViewContext _viewContext;

	/**
	 * Creates a {@link ViewWindowContent}.
	 *
	 * @param viewPath
	 *        The full path of the view file to display (e.g. {@code /WEB-INF/views/help.view.xml}).
	 * @param values
	 *        The values to write into the channels of the view by channel name, empty for none.
	 */
	public ViewWindowContent(String viewPath, Map<String, ?> values) {
		_viewPath = viewPath;
		_values = values;
	}

	@Override
	public ReactControl createControl(ReactContext windowContext, Object model) {
		ViewContext viewContext = new DefaultViewContext(windowContext, _viewPath);
		// A view that cannot be loaded or built is shown as a placeholder in the window.
		ReactControl result = ViewUnitControl.create(viewContext, _viewPath,
			ctx -> (ReactControl) ctx.createControl(ViewLoader.getOrLoadView(_viewPath)));
		_viewContext = viewContext;
		write(_values);
		return result;
	}

	/**
	 * Writes the given values into the channels of the view, the one displayed or the one to be
	 * built.
	 *
	 * <p>
	 * Called in the window, so that what the values change is displayed there, see
	 * {@link com.top_logic.layout.react.scripting.ReactWindowReplay#inWindow(com.top_logic.layout.react.window.ReactWindowRegistry, String, Runnable)}.
	 * </p>
	 *
	 * @param values
	 *        The values by channel name.
	 */
	public void show(Map<String, ?> values) {
		_values = values;
		if (_viewContext != null) {
			write(values);
		}
	}

	private void write(Map<String, ?> values) {
		for (Map.Entry<String, ?> entry : values.entrySet()) {
			String name = entry.getKey();
			ChannelRef channel = ChannelRef.parse(name);
			if (!_viewContext.hasChannel(channel)) {
				Logger.warn("The view '" + _viewPath + "' declares no channel '" + name
					+ "' to show a value of its opener in.", ViewWindowContent.class);
				continue;
			}
			_viewContext.resolveChannel(channel).set(entry.getValue());
		}
	}

}
