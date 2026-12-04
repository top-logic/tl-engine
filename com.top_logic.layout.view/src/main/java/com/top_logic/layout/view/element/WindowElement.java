/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ToolbarControl;
import com.top_logic.layout.react.control.AnchoredValueVisibility;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.react.control.layout.ToolbarGroupDisplay;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.table.ConfigKey;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewBindings;
import com.top_logic.layout.view.ViewConfig;
import com.top_logic.layout.view.ViewConfig.DialogTitleView;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.view.command.DialogScope;
import com.top_logic.layout.view.command.SuspendedCommands;
import com.top_logic.util.Resources;

/**
 * A {@link UIElement} that provides dialog window chrome using {@link ReactWindowControl}.
 *
 * <p>
 * Renders a window with title bar (including close button and toolbar buttons), scrollable body, and
 * optional footer action buttons. Intended for use as the root element inside dialog view XML files.
 * </p>
 *
 * <p>
 * The close button (X) in the title bar cancels the dialog via {@link DialogManager}, as do Escape
 * and - for a dialog closing on a backdrop click - a click on the backdrop. While the dialog holds
 * unsaved input, the user is asked first whether to save or discard it. Footer
 * actions are declared as child elements inside the {@code <actions>} section. Toolbar commands from
 * child elements (e.g. form edit/save/cancel) are automatically rendered in the title bar.
 * </p>
 *
 * <p>
 * Example:
 * </p>
 *
 * <pre>
 * &lt;window title="Details" width="500px"&gt;
 *   &lt;form input="model"&gt;
 *     &lt;field attribute="name"/&gt;
 *   &lt;/form&gt;
 *   &lt;actions&gt;
 *     &lt;button&gt;
 *       &lt;action class="...CancelDialogCommand" label="Close"/&gt;
 *     &lt;/button&gt;
 *   &lt;/actions&gt;
 * &lt;/window&gt;
 * </pre>
 */
@InApp
public class WindowElement extends CommandScopeElement {

	/**
	 * Configuration for {@link WindowElement}.
	 */
	@TagName("window")
	@TypeIcon("css:bi bi-window-stack")
	public interface Config extends CommandScopeElement.Config {

		@Override
		@ClassDefault(WindowElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getTitle()}. */
		String TITLE = "title";

		/** Configuration name for {@link #getWidth()}. */
		String WIDTH = "width";

		/** Configuration name for {@link #getHeight()}. */
		String HEIGHT = "height";

		/** Configuration name for {@link #getActions()}. */
		String ACTIONS = "actions";

		/** Configuration name for {@link #getResizable()}. */
		String RESIZABLE = "resizable";

		/**
		 * The window title displayed in the title bar.
		 */
		@Name(TITLE)
		@Nullable
		ResKey getTitle();

		/**
		 * The width of the window, in pixels (e.g. "500px") or in percent of the width of the
		 * browser window (e.g. "80%").
		 *
		 * <p>
		 * A width the user gives the window by dragging its edges takes precedence. The window
		 * never grows wider than the browser window.
		 * </p>
		 */
		@Name(WIDTH)
		@FormattedDefault("500px")
		DisplayDimension getWidth();

		/**
		 * The height of the window, in pixels (e.g. "600px") or in percent of the height of the
		 * browser window (e.g. "75%").
		 *
		 * <p>
		 * Without a height, the window opens at the height of its content and grows with it, but
		 * does not shrink while it is open. A height the user gives the window by dragging its
		 * edges takes precedence. The window never grows higher than the
		 * browser window.
		 * </p>
		 */
		@Name(HEIGHT)
		@Nullable
		DisplayDimension getHeight();

		/**
		 * Whether the window can be resized by the user.
		 *
		 * <p>
		 * Defaults to {@code true}. When enabled, resize handles are shown at all edges and corners.
		 * </p>
		 */
		@Name(RESIZABLE)
		@BooleanDefault(true)
		boolean getResizable();

		/**
		 * Footer action elements (typically buttons).
		 *
		 * <p>
		 * These are rendered in the window's footer bar below the body content.
		 * </p>
		 *
		 * @implNote Keyed by {@link UIElement.Config#ID} so that a same-path overlay can address
		 *           an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(ACTIONS)
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getActions();
	}

	/**
	 * Segment appended to the {@link ViewContext#getPersonalizationKey() personalization key} of
	 * the context to form the key the window size is stored under.
	 */
	private static final String PERSONALIZATION_SEGMENT = "window";

	/**
	 * Clique name of the group of {@link ViewConfig#getDialogTitleViews() dialog title views} in the
	 * title bar of a dialog.
	 */
	private static final String DIALOG_TITLE_CLIQUE = "dialog-title";

	private final ResKey _title;

	private final DisplayDimension _width;

	private final DisplayDimension _height;

	private final boolean _resizable;

	private final List<UIElement> _actions;

	/**
	 * Creates a new {@link WindowElement} from configuration.
	 */
	@CalledByReflection
	public WindowElement(InstantiationContext context, Config config) {
		super(context, config);
		_title = config.getTitle();
		_width = config.getWidth();
		_height = config.getHeight();
		_resizable = config.getResizable();
		_actions = config.getActions().stream()
			.map(context::getInstance)
			.collect(Collectors.toList());
	}

	@Override
	public ResKey getContentTitle() {
		return _title;
	}

	@Override
	public List<ChildGroup> getChildGroups() {
		List<ChildGroup> result = new ArrayList<>(super.getChildGroups());
		result.add(ChildGroup.elements(_actions));
		return result;
	}

	@Override
	protected ToolbarControl createChromeControl(ViewContext context, ReactControl content,
			ReactToolbarControl toolbar, ReactToolbarControl buttonBar) {
		Runnable closeHandler = closeHandler(context);

		String title = _title != null ? Resources.getInstance().getString(_title) : "";

		// Qualified like the keys of the other stateful elements: a dialog's view context is rooted
		// in a path of its own, so each dialog remembers its own size.
		ConfigKey configKey = ConfigKey.named(context.getPersonalizationKey() + "." + PERSONALIZATION_SEGMENT);
		ReactWindowControl window = new ReactWindowControl(context, title, _width, closeHandler, configKey);
		window.setHeight(_height);
		window.setResizable(_resizable);
		window.setChild(content);
		window.setToolbar(toolbar);
		window.setButtonBar(buttonBar);

		SuspendedCommands suspended = context.getScope(SuspendedCommands.class);
		if (suspended != null) {
			// A window whose command is still running keeps the user from leaving the work behind
			// with nothing left to follow or stop it.
			window.setClosable(!suspended.hasSuspended());
			window.addCleanupAction(
				suspended.observe(() -> window.setClosable(!suspended.hasSuspended())));
		}

		if (!_actions.isEmpty()) {
			List<ReactControl> actionControls = _actions.stream()
				.map(a -> (ReactControl) a.createControl(context))
				.collect(Collectors.toList());
			window.setActions(actionControls);
		}

		DialogScope dialogScope = context.getScope(DialogScope.class);
		if (dialogScope != null) {
			// Escape and a click on the backdrop close the dialog the same way as the close button.
			dialogScope.setDismiss(closeHandler);
			addDialogTitleViews(context, window, toolbar);
		}

		return window;
	}

	/**
	 * The action closing the window: the close button, Escape, and a click on the backdrop of the
	 * dialog it is displayed in.
	 *
	 * <p>
	 * The dialog is cancelled. While input in the window is left unsaved - reported to the
	 * {@link ViewContext#getDirtyChannel() dirty channel} of the given context -, the action refuses
	 * with a {@link ChannelVetoException} instead, which asks the user whether to save or discard
	 * the input, and closes the dialog only after the user decided to.
	 * </p>
	 */
	private static Runnable closeHandler(ViewContext context) {
		DialogManager mgr = context.getDialogManager();
		DirtyChannel dirtyChannel = context.getDirtyChannel();
		Runnable close = () -> {
			if (mgr != null) {
				mgr.closeTopDialog(DialogResult.cancelled());
			}
		};
		return () -> {
			if (dirtyChannel != null && dirtyChannel.hasDirtyHandlers()) {
				throw new ChannelVetoException(dirtyChannel.getDirtyHandlers(), close);
			}
			close.run();
		};
	}

	/**
	 * Shows the {@link ViewConfig#getDialogTitleViews() views every dialog shows} in the title bar
	 * of a window displayed as a dialog, in front of its commands.
	 *
	 * <p>
	 * A view that {@link DialogTitleView#getRequires() requires} an anchored value is shown while
	 * the displayed content of the dialog anchors one - the view whose root this window is
	 * included -, following the display as the user moves through the dialog, see
	 * {@link AnchoredValueVisibility}.
	 * </p>
	 */
	private static void addDialogTitleViews(ViewContext context, ReactWindowControl window,
			ReactToolbarControl toolbar) {
		List<DialogTitleView> titleViews =
			ApplicationConfig.getInstance().getConfig(ViewConfig.class).getDialogTitleViews();
		if (titleViews.isEmpty()) {
			return;
		}
		List<ReactControl> controls = new ArrayList<>();
		for (DialogTitleView titleView : titleViews) {
			String path = titleView.getView().fullPath();
			ViewContext titleContext = ViewBindings.embeddedContext(context, List.of());
			ReactControl control = ViewUnitControl.create(titleContext, path,
				ctx -> (ReactControl) ViewLoader.getOrLoadView(path).createControl(ctx));
			String key = titleView.getRequires();
			if (StringServices.isEmpty(key)) {
				controls.add(control);
			} else {
				// A wrapper of its own, since the view may hide itself for reasons of its own - a
				// button whose command is not executable.
				ReactControl slot = new ReactStackControl(titleContext, List.of(control));
				AnchoredValueVisibility.bind(slot, key, window);
				controls.add(slot);
			}
		}
		toolbar.setPinnedGroup(DIALOG_TITLE_CLIQUE, ToolbarGroupDisplay.INLINE, controls);
	}
}
