/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.classic;

import java.io.IOException;
import java.io.StringWriter;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;

import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.Control;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.LayoutContext;
import com.top_logic.layout.basic.FragmentControl;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ForwardingReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.control.overlay.ReactMenuControl;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl;
import com.top_logic.layout.react.control.table.TableViewPreferences;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.resource.ClientResources;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.theme.UITheme;
import com.top_logic.layout.react.theme.UIThemeService;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.RegionalSettings;
import com.top_logic.layout.react.window.WindowEntry;
import com.top_logic.layout.structure.ControlRepresentable;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.RenderedView;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.ViewRef;
import com.top_logic.layout.view.ViewRefFormat;
import com.top_logic.layout.view.element.DetachedPanels;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.util.TLContextManager;

/**
 * A classic {@link LayoutComponent} that displays a React view, e.g. the agent chat, in its layout
 * cell.
 *
 * <p>
 * A React control is an {@link com.top_logic.base.services.simpleajax.HTMLFragment} like any classic
 * control: it writes its root tag, and the React bridge renders the rest on the client. This
 * component builds the control tree of the configured {@link Config#getView() view} once per
 * window and writes it whenever the classic layout renders the component.
 * </p>
 *
 * <p>
 * The tree is built when the visible component is {@link #doValidateModel(DisplayContext) validated},
 * in the command phase that precedes the rendering: building it connects the view with the classic
 * layout, which may change the {@link #getModel() model} of this component, and the state of the
 * layout must not change while it is rendered. A component that was never visible has no tree.
 * </p>
 *
 * <p>
 * <b>The React window is the classic window.</b> The tree is registered in the
 * {@link ReactWindowRegistry} under the name of the classic window's sub-session. That is what makes
 * the two update paths meet in one page: the React servlet resolves the window name of a React
 * command to the classic sub-session and its {@code MainLayout}, so the classic repaints and
 * {@code InfoService} messages a React command causes reach the page over the React event stream,
 * while classic commands keep using the AJAX servlet. The chat's commands are React commands of its
 * chat controls, so they reach the classic window the same way.
 * </p>
 *
 * <p>
 * Errors of React commands are shown in the window snackbar this component adds to the tree, as
 * in a React page.
 * </p>
 *
 * <p>
 * What the classic layout and the view share beyond the display is configured as
 * {@link Config#getViewBindings() view bindings}, which live as long as the tree.
 * </p>
 *
 * @see ReactCommandLockFilter
 */
public class ReactViewComponent extends LayoutComponent implements ControlRepresentable {

	/**
	 * Configuration options for {@link ReactViewComponent}.
	 */
	public interface Config extends LayoutComponent.Config {

		/**
		 * @see #getView()
		 */
		String VIEW = "view";

		/**
		 * @see #getViewBindings()
		 */
		String VIEW_BINDINGS = "view-bindings";

		/**
		 * The view to display, as a path below {@code /WEB-INF/views/}, e.g.
		 * {@code tl-chat-classic/chat.view.xml}.
		 */
		@Mandatory
		@Name(VIEW)
		@Format(ViewRefFormat.class)
		ViewRef getView();

		/**
		 * What connects channels of the {@link #getView() view} with state of the window outside of
		 * the view, e.g. {@code <model-channel>}.
		 *
		 * <p>
		 * A binding is in effect from the first display of the view on, also while the component is
		 * hidden.
		 * </p>
		 */
		@Name(VIEW_BINDINGS)
		List<PolymorphicConfiguration<? extends ViewBinding>> getViewBindings();
	}

	/** The CSS class of the element the React view is written into. */
	private static final String HOST_CSS_CLASS = "tlReactHost";

	/**
	 * Classic script that loads the React view layer into a classic page, see its header. Written
	 * with its content version ({@link ClientResources#getURL(String, String)}), so that a browser
	 * loads it anew after a deployment that changed it.
	 */
	private static final String HOST_SCRIPT = "/script/tl-react-host.js";

	private final List<ViewBinding> _viewBindings;

	private ReactWindowRegistry _registry;

	private String _windowName;

	private ReactControl _root;

	/**
	 * Creates a {@link ReactViewComponent} from configuration.
	 */
	public ReactViewComponent(InstantiationContext context, Config config) throws ConfigurationException {
		super(context, config);
		_viewBindings = TypedConfiguration.getInstanceList(context, config.getViewBindings());
	}

	@Override
	public Control getRenderingControl() {
		return new FragmentControl(this::writeHost);
	}

	/**
	 * Builds the tree of the window before the component is rendered, since a {@link ViewBinding} may
	 * set the model of the component while the tree is built.
	 *
	 * <p>
	 * A tree that takes the place of another one requires a repaint: the browser still shows the
	 * controls of the tree that was released.
	 * </p>
	 */
	@Override
	protected boolean doValidateModel(DisplayContext context) {
		ReactWindowRegistry registry = registry(context);
		try (Interaction interaction = registry.beginInteraction()) {
			ReactControl displayed = _root;
			ReactControl root = root(context.getContextPath(), registry);
			if (displayed != null && root != displayed) {
				invalidate();
			}
		}
		return super.doValidateModel(context);
	}

	/**
	 * Keeps the display: the controls of the view follow the channels of the view, which
	 * {@link Config#getViewBindings() view bindings} connect with the model. A repaint would mount the
	 * whole view anew in the browser.
	 */
	@Override
	protected boolean invalidateForModel() {
		return false;
	}

	@Override
	protected void becomingInvisible() {
		super.becomingInvisible();

		// Nothing is displayed until the component is rendered again, which attaches the tree
		// again: stop observing the model meanwhile, as a React page does when it is unloaded.
		if (_root != null) {
			try (Interaction interaction = _registry.beginInteraction()) {
				_root.detach();
			}
		}
	}

	@Override
	protected void notifyRemoveFromMainLayout() {
		if (_root != null) {
			try (Interaction interaction = _registry.beginInteraction()) {
				_registry.windowClosed(_windowName);
			}
			_root = null;
		}
		super.notifyRemoveFromMainLayout();
	}

	private void writeHost(DisplayContext context, TagWriter out) throws IOException {
		UIThemeService themes = UIThemeService.getInstance();
		String themeId = themes.getSelectedThemeId();
		if (themeId == null) {
			themeId = themes.getDefaultThemeId();
		}
		UITheme theme = themes.getTheme(themeId);

		out.beginBeginTag(HTMLConstants.DIV);
		out.writeAttribute(HTMLConstants.CLASS_ATTR, HOST_CSS_CLASS);
		// The theme the React page would name on <html>. The React stylesheets are scoped to this
		// element, and so are the design tokens selected by these attributes.
		out.writeAttribute(UIThemeService.THEME_ATTRIBUTE, themeId);
		themes.writeModeAttribute(out, theme);
		// The density the user has selected, which the tables follow.
		themes.writeDensityAttribute(out);
		// The table view the user has chosen: stripes and column lines.
		TableViewPreferences.writeAttributes(out);
		// Before the scoped stylesheets have arrived, the host already takes the cell's height.
		out.writeAttribute(HTMLConstants.STYLE_ATTR, "height:100%");
		out.endBeginTag();
		{
			// The tree is shared with the threads of the React servlet and of the agent refresher.
			ReactWindowRegistry registry = registry(context);
			try (Interaction interaction = registry.beginInteraction()) {
				root(context.getContextPath(), registry).write(out);
			}
		}
		out.endTag(HTMLConstants.DIV);

		writeBootScript(context, out);
	}

	/**
	 * Writes the script that loads the React view layer into the page, once per page, and mounts
	 * the controls written above.
	 *
	 * <p>
	 * Temporary workaround for the classic-UI bridge (E3): the engine writes the React client
	 * resources only into the {@code <head>} of a React page and offers no way to load them into a
	 * classic page. The markup it would write there is handed to {@code tl-react-host.js}, which
	 * installs it and scopes the stylesheets (E1). Remove when the engine can load React resources
	 * into a classic page itself.
	 * </p>
	 */
	private void writeBootScript(DisplayContext context, TagWriter out) throws IOException {
		String contextPath = context.getContextPath();
		StringWriter buffer = new StringWriter();
		TagWriter head = new TagWriter(buffer);
		ClientResources resources = ClientResources.getInstance();
		resources.writeLayerOrder(head);
		resources.writeScriptRefs(head, contextPath);
		UIThemeService.getInstance().writeThemeStyles(head);
		resources.writeStyleRefs(head, contextPath);
		head.flushBuffer();

		out.beginScript();
		out.append("(function(){var head=");
		out.writeJsString(buffer.toString());
		out.append(";if(window.TLReactHost){TLReactHost.boot(head);return;}");
		out.append("var s=document.createElement('script');s.src=");
		out.writeJsString(resources.getURL(contextPath, HOST_SCRIPT));
		out.append(";s.onload=function(){TLReactHost.boot(head);};document.head.appendChild(s);})();");
		out.endScript();
	}

	/** The registry of the session the given request belongs to. */
	private static ReactWindowRegistry registry(DisplayContext context) {
		return ReactWindowRegistry.forSession(context.asRequest().getSession());
	}

	/**
	 * The tree of the window, built when the window has none or has to build it anew.
	 *
	 * <p>
	 * Called within an {@link Interaction} of the given registry, by the
	 * {@link #doValidateModel(DisplayContext) validation} of the visible component and by its
	 * rendering. The rendering finds the validated tree, unless the registry has closed the window
	 * or asked for a rebuild since: it then builds the tree itself.
	 * </p>
	 *
	 * @param contextPath
	 *        The context path of the web application.
	 * @param registry
	 *        The registry of the session.
	 */
	ReactControl root(String contextPath, ReactWindowRegistry registry) {
		if (_root != null) {
			WindowEntry current = registry.getWindow(_windowName);
			if (current != null && current.getRootControl() == _root
				&& (!current.isRebuildRequested() || current.isRebuildHeld() || holdsUnsaved(current))) {
				return _root;
			}
			// The registry closed the window or asked for it to be rebuilt, e.g. because the personal
			// configuration the tree was built from was discarded: build it anew, as a React page does.
			ReactControl outdated = _root;
			_root = null;
			disposeReplaced(outdated);
		}

		// The classic window's name, which every React request of the tree carries: its sub-session
		// is registered in the session under that name.
		TLSubSessionContext subSession = TLContextManager.getSubSession();
		LayoutContext window = subSession == null ? null : subSession.getLayoutContext();
		String windowName = window == null ? null : window.getWindowId().getWindowName();
		if (windowName == null) {
			throw new IllegalStateException("Component '" + getName() + "' is displayed outside a classic window.");
		}
		String viewPath = ((Config) getConfig()).getView().fullPath();
		ViewElement view = loadView(viewPath);

		SSEUpdateQueue queue = registry.getOrCreateQueue(windowName);
		WindowEntry windowEntry = registry.getOrCreateWindow(windowName);
		windowEntry.markConnected();
		releaseReplacedTree(windowEntry);

		AtomicReference<ViewContext> contentContext = new AtomicReference<>();
		ReactControl root = windowRoot(
			new DefaultReactContext(contextPath, windowName, queue, registry),
			reactContext -> {
				// The tab has no app bar listing detached elements: a detachable element still opens
				// in a browser window of its own, and that window is the way back.
				ViewContext viewContext = new DefaultViewContext(reactContext, viewPath)
					.withScope(DetachedPanels.class, DetachedPanels.unlisted());
				contentContext.set(viewContext);
				return createContent(viewContext, viewPath, view);
			});
		queue.setRootControl(root);
		windowEntry.setRootControl(root);
		takeOverPage(registry, windowName, subSession, viewPath, view, contentContext.get().getDirtyChannel());

		_registry = registry;
		_windowName = windowName;
		_root = root;

		// The channels of the view exist now. Disposed with the tree, whoever disposes it.
		for (ViewBinding binding : _viewBindings) {
			root.addCleanupAction(binding.bind(this, contentContext.get())::dispose);
		}
		return root;
	}

	/**
	 * Whether the tree of the given window has to wait for its rebuild, since the user has not
	 * decided about the unsaved changes it holds.
	 *
	 * <p>
	 * The tree is built anew by the first validation after the changes are saved or discarded.
	 * </p>
	 *
	 * @see WindowEntry#isUnsavedDiscarded()
	 */
	private static boolean holdsUnsaved(WindowEntry window) {
		return !window.isUnsavedDiscarded()
			&& !RenderedView.unsavedChanges(TLContextManager.getSubSession(), window.getQueue().getDialogManager())
				.isEmpty();
	}

	/**
	 * Releases the tree the window displayed before this component took it over.
	 *
	 * <p>
	 * Temporary workaround for the classic-UI bridge (E2): the window name is the browser tab's, so a
	 * tab that showed a React page before it showed the classic UI hands this component the React
	 * page's window. {@code ViewServlet.displayWindow} releases the tree of a view it no longer shows,
	 * and so does this: otherwise that tree lives on unseen, keeps observing the model, and a run of
	 * this window still finds the channels its chat offered to the {@code present} tool (#649). A tree
	 * this component built itself was released before.
	 * </p>
	 */
	private static void releaseReplacedTree(WindowEntry windowEntry) {
		ReactControl replaced = windowEntry.getRootControl();
		if (replaced != null && !replaced.isDisposed()) {
			disposeReplaced(replaced);
		}
	}

	/**
	 * Disposes a tree the window no longer displays. A failure is logged and does not keep the tree
	 * replacing it from being displayed.
	 */
	private static void disposeReplaced(ReactControl replaced) {
		try {
			replaced.cleanupTree();
		} catch (RuntimeException | Error ex) {
			Logger.error("Failed to dispose the replaced content of a window.", ex, ReactViewComponent.class);
		}
	}

	/**
	 * Records that the window now displays this component's tree.
	 *
	 * <p>
	 * Temporary workaround for the classic-UI bridge (E2), the two other things
	 * {@code ViewServlet.displayWindow} does for a page it renders. A new page-load token: the React
	 * page this tab left reports its unload with its own token, and that report may arrive after this
	 * tree was built - it then names a page the window no longer displays and is ignored, instead of
	 * detaching this tree. And the view the tab renders: a {@code /view/} request in this tab then
	 * finds a different view and builds the React page anew, instead of rendering this tree as the
	 * view it showed before.
	 * </p>
	 */
	private static void takeOverPage(ReactWindowRegistry registry, String windowName, TLSubSessionContext subSession,
			String viewPath, ViewElement view, DirtyChannel dirtyChannel) {
		registry.issuePageLoad(windowName);
		RenderedView.store(subSession,
			new RenderedView(viewPath, view, RegionalSettings.of(subSession), subSession.getPerson(), dirtyChannel));
	}

	private ViewElement loadView(String viewPath) {
		try {
			return ViewLoader.getOrLoadView(viewPath);
		} catch (ConfigurationException ex) {
			throw new RuntimeException("Failed to load view '" + viewPath + "' for component '" + getName() + "'.",
				ex);
		}
	}

	private static ReactControl createContent(ViewContext viewContext, String viewPath, ViewElement view) {
		ReactControl content = (ReactControl) view.createControl(viewContext);
		content.setViewSource(viewPath);
		return content;
	}

	/**
	 * Builds the tree a React window displays: the content plus the window's snackbar, context
	 * menu and dialog manager.
	 *
	 * <p>
	 * Temporary workaround for the classic-UI bridge (E2): the engine builds this window chrome only
	 * in private methods of {@code ViewServlet.displayWindow}, so it is rebuilt here the same way.
	 * Remove when the engine offers a public factory for a window's root tree.
	 * </p>
	 *
	 * @param content
	 *        Creates the content in the context the chrome provides.
	 * @return The root of the window's tree.
	 */
	private static ReactControl windowRoot(ReactContext base, Function<ReactContext, ReactControl> content) {
		ReactSnackbarControl snackbar =
			new ReactSnackbarControl(base, "", ReactSnackbarControl.Variant.SUCCESS, () -> {
				// No dismiss handling needed.
			});
		ErrorSink errorSink = snackbar.asErrorSink();
		ReactContext reporting = new ForwardingReactContext(base) {
			@Override
			public ErrorSink getErrorSink() {
				return errorSink;
			}
		};
		ReactMenuControl menu = new ReactMenuControl(reporting, null, List.of(),
			// The select and close handlers are installed per open() by the ContextMenuOpener.
			itemId -> {},
			() -> {
				// See above.
			});
		ReactDialogManagerControl dialogs = new ReactDialogManagerControl(reporting);
		ContextMenuOpener opener = new ContextMenuOpener(new ContextMenuOpener.MenuRenderer() {
			@Override
			public void show(int x, int y, List<ReactMenuControl.MenuEntry> items,
					Consumer<String> selectHandler, Runnable closeHandler) {
				menu.updateItems(items);
				menu.setSelectHandler(selectHandler);
				menu.setCloseHandler(closeHandler);
				menu.open(x, y);
			}

			@Override
			public void hide() {
				menu.close();
			}

			@Override
			public void update(List<ReactMenuControl.MenuEntry> items) {
				menu.updateItems(items);
			}
		});
		ReactContext result = new ForwardingReactContext(reporting) {
			@Override
			public ContextMenuOpener getContextMenuOpener() {
				return opener;
			}
		};
		opener.bindReactContext(() -> result);

		return new ReactStackControl(result, List.of(content.apply(result), snackbar, menu, dialogs));
	}

}
