/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.scripting.ReactWindowReplay;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.WindowEntry;
import com.top_logic.layout.react.window.WindowOptions;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.ViewRef;
import com.top_logic.layout.view.ViewRefFormat;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.ui.ScriptContextVariables;
import com.top_logic.util.Resources;

/**
 * {@link ViewAction} that pops out a new browser window whose content is a configured
 * {@code .view.xml}.
 *
 * <p>
 * The generic "open a window showing a view" behavior — any feature that needs a side-window (a
 * recorder panel, a help window, a detail pop-out) configures this action with the {@link
 * Config#getView() view} and window geometry instead of writing a bespoke open action. A {@link
 * Config#getSingletonKey() singleton key} makes repeated invocations focus the existing window rather
 * than open duplicates. The chain goes on with its value unchanged.
 * </p>
 *
 * <p>
 * The opener decides what the window shows first: the {@link Config#getChannelValues() channel
 * values} are computed from the arguments of the chain, in the window executing it, and written into
 * channels of the window's view. Executed again while its singleton window is open, the action
 * writes the values it computes then into the open window, as a navigation of that window the user
 * can go back from. Example - the help window of the shell, opened on the help page of what the user
 * sees:
 * </p>
 *
 * <pre>
 * &lt;generic-command name="help" image="css:bi bi-question-circle"&gt;
 *   &lt;label&gt;...&lt;/label&gt;
 *   &lt;open-window view="app-help.view.xml" singleton-key="app-help"&gt;
 *     &lt;channel-values&gt;
 *       &lt;channel-value channel="doc" value="docsGet(windowDisplayedValue('help'), docsHelpRoot())"/&gt;
 *     &lt;/channel-values&gt;
 *   &lt;/open-window&gt;
 * &lt;/generic-command&gt;
 * </pre>
 *
 * <p>
 * A browser opens a window only shortly after a click of the user. Run without one - e.g. by a page
 * command of an AI agent - the browser may block the window.
 * </p>
 */
@InApp
public class OpenViewWindowAction extends ArgumentsViewAction {

	/**
	 * Configuration for {@link OpenViewWindowAction}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<OpenViewWindowAction> {

		/** Configuration tag of an {@link OpenViewWindowAction}. */
		String TAG_NAME = "open-window";

		/** Configuration name for {@link #getView()}. */
		String VIEW = "view";

		/** Configuration name for {@link #getTitle()}. */
		String TITLE = "title";

		/** Configuration name for {@link #getWidth()}. */
		String WIDTH = "width";

		/** Configuration name for {@link #getHeight()}. */
		String HEIGHT = "height";

		/** Configuration name for {@link #getResizable()}. */
		String RESIZABLE = "resizable";

		/** Configuration name for {@link #getSingletonKey()}. */
		String SINGLETON_KEY = "singleton-key";

		@Override
		@ClassDefault(OpenViewWindowAction.class)
		Class<? extends OpenViewWindowAction> getImplementationClass();

		/**
		 * The window content view, as a path relative to {@link ViewLoader#VIEW_BASE_PATH} (e.g.
		 * {@code demo/script-recorder.view.xml}).
		 */
		@Name(VIEW)
		@Mandatory
		@Format(ViewRefFormat.class)
		ViewRef getView();

		/**
		 * The window title shown in the browser window chrome (resolved in the user's locale when the
		 * window opens).
		 */
		@Name(TITLE)
		ResKey getTitle();

		/**
		 * The initial window width in pixels.
		 */
		@Name(WIDTH)
		@IntDefault(600)
		int getWidth();

		/**
		 * The initial window height in pixels.
		 */
		@Name(HEIGHT)
		@IntDefault(400)
		int getHeight();

		/**
		 * Whether the window may be resized.
		 */
		@Name(RESIZABLE)
		@BooleanDefault(true)
		boolean getResizable();

		/**
		 * An optional key identifying this window as a singleton: opening it again focuses the existing
		 * window instead of creating a duplicate. Empty for a non-singleton window.
		 */
		@Name(SINGLETON_KEY)
		String getSingletonKey();

		/** Configuration name for {@link #getChannelValues()}. */
		String CHANNEL_VALUES = "channel-values";

		/**
		 * Values the window shows first, written into channels of its {@link #getView() view}.
		 *
		 * <p>
		 * Each value is computed when the action is executed, in the window executing it - a script
		 * asking what that window displays sees the display the user acted on. When a
		 * {@link #getSingletonKey() singleton} window is open already, the values are written into
		 * that window, as a navigation of it.
		 * </p>
		 *
		 * <p>
		 * A value overrides the one the view establishes itself, while a value the address of the
		 * window names - a channel the view binds to a route parameter - is taken up from the address:
		 * a window reloaded by the user shows what it showed before.
		 * </p>
		 */
		@Name(CHANNEL_VALUES)
		@Key(ChannelValue.CHANNEL)
		List<ChannelValue> getChannelValues();
	}

	/**
	 * A value an {@link OpenViewWindowAction} writes into a channel of the window's view.
	 */
	@TagName(ChannelValue.TAG_NAME)
	public interface ChannelValue extends ConfigPart {

		/** Configuration tag of a {@link ChannelValue}. */
		String TAG_NAME = "channel-value";

		/** Configuration name for {@link #getChannel()}. */
		String CHANNEL = "channel";

		/** Configuration name for {@link #getValue()}. */
		String VALUE = "value";

		/**
		 * The name of the channel of the window's view to write the value into.
		 */
		@Name(CHANNEL)
		@Mandatory
		String getChannel();

		/**
		 * TL-Script computing the value, in the window executing the action.
		 *
		 * <p>
		 * The script uses the arguments of the chain as variables named after them, without declaring
		 * them.
		 * </p>
		 */
		@Name(VALUE)
		@Mandatory
		@ScriptContextVariables(ActionScriptVariables.class)
		Expr getValue();
	}

	private final String _viewPath;

	private final ResKey _title;

	private final int _width;

	private final int _height;

	private final boolean _resizable;

	private final String _singletonKey;

	private final List<String> _channels = new ArrayList<>();

	private final List<ActionScript> _values = new ArrayList<>();

	/**
	 * Creates a new {@link OpenViewWindowAction}.
	 */
	@CalledByReflection
	public OpenViewWindowAction(InstantiationContext context, Config config) {
		_viewPath = config.getView().fullPath();
		_title = config.getTitle();
		_width = config.getWidth();
		_height = config.getHeight();
		_resizable = config.getResizable();
		_singletonKey = config.getSingletonKey();
		ActionScope scope = ActionScope.of(context);
		for (ChannelValue value : config.getChannelValues()) {
			_channels.add(value.getChannel());
			_values.add(ActionScript.compile(value.getValue(), scope, List.of()));
		}
	}

	@Override
	public void execute(ReactContext context, ActionArguments arguments, Continuation continuation) {
		open(context, arguments);
		continuation.resume(arguments.value());
	}

	/**
	 * Opens the window, or shows the computed values in its open singleton window.
	 */
	private void open(ReactContext context, ActionArguments arguments) {
		ReactWindowRegistry registry = context.getWindowRegistry();
		if (registry == null) {
			// A chain running without windows has none to open this one from.
			return;
		}
		Map<String, Object> values = channelValues(context, arguments);
		WindowOptions options = new WindowOptions()
			// Resolve the title in the acting user's locale, not at configuration load.
			.setTitle(_title == null ? null : Resources.getInstance().getString(_title))
			.setWidth(_width)
			.setHeight(_height)
			.setResizable(_resizable);
		if (_singletonKey != null && !_singletonKey.isEmpty()) {
			options.setSingletonKey(_singletonKey);
		}
		ViewWindowContent content = new ViewWindowContent(_viewPath, values);
		String windowId = registry.openWindow(context, content, null, options);

		WindowEntry window = registry.getWindow(windowId);
		if (values.isEmpty() || window == null || window.getControlProvider() == content) {
			return;
		}
		// The singleton window is open already and has been brought to the front: it shows the
		// values computed now instead of the ones it was opened with.
		if (window.getControlProvider() instanceof ViewWindowContent openContent) {
			showInWindow(registry, windowId, openContent, values);
		}
	}

	/**
	 * Computes the {@link Config#getChannelValues() channel values} in the window executing the
	 * action.
	 */
	private Map<String, Object> channelValues(ReactContext context, ActionArguments arguments) {
		Map<String, Object> result = new LinkedHashMap<>();
		for (int n = 0, cnt = _channels.size(); n < cnt; n++) {
			result.put(_channels.get(n), _values.get(n).execute(context, arguments));
		}
		return result;
	}

	/**
	 * Writes the given values into the open window, as a navigation of that window.
	 */
	private static void showInWindow(ReactWindowRegistry registry, String windowId, ViewWindowContent content,
			Map<String, Object> values) {
		boolean shown = ReactWindowReplay.inWindow(registry, windowId, () -> {
			SSEUpdateQueue queue = registry.getQueue(windowId);
			RouteManager routeManager = queue == null ? null : queue.getRouteManager();
			if (routeManager == null) {
				content.show(values);
			} else {
				routeManager.navigate(() -> content.show(values));
			}
		});
		if (!shown) {
			// The window has not displayed its page yet: it builds its view with these values.
			content.show(values);
		}
	}

	/**
	 * Opens a window in the client.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
