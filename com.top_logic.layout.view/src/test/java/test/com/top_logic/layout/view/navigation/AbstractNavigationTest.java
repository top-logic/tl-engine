/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.navigation;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.basic.DefaultFileManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.I18NConstants;
import com.top_logic.layout.react.control.button.MessageButtonType;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.ChildGroup;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.command.Continuation;
import com.top_logic.layout.view.command.OpenDialogAction;
import com.top_logic.layout.view.element.TabBarElement;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.layout.view.navigation.RevealPath;
import com.top_logic.layout.view.navigation.RevealRegistry;
import com.top_logic.layout.view.tiles.ReactTileStackControl;
import com.top_logic.layout.view.tiles.TileFrame;
import com.top_logic.layout.view.tiles.TileStackElement;
import com.top_logic.util.Resources;

/**
 * A window displaying the view files next to this class, as the scenario of a display request.
 *
 * <p>
 * The root view holds a tab bar whose second and third tab each embed the same view, so that the
 * view is displayed at two places and the nearer one has to be picked. The tabs create their
 * content only when they are activated, so a display request also proves that the containers on the
 * way were asked to reveal it.
 * </p>
 *
 * <p>
 * A further tab holds a stack of drilled-down views, whose frame view holds a tab bar of its own:
 * what such a frame contains is part of no place within the window, and is reached by looking for
 * it within the view the show before it displayed.
 * </p>
 *
 * @implNote Runs each test within an interaction, which the TL-Script of a binding is compiled in.
 */
public abstract class AbstractNavigationTest extends BasicTestCase {

	/** What precedes the description of unsaved input in the question about it. */
	private static final String ENTRY = "\u2022 ";

	/** The view file the window displays. */
	protected static final String ROOT_VIEW = "nav-root.view.xml";

	/** A view displayed on two tabs of the window and on a tab of the {@link #FRAME_VIEW}. */
	protected static final String ITEM_VIEW = "nav-item.view.xml";

	/** The view the stack of drilled-down views starts with. */
	protected static final String HOME_VIEW = "nav-home.view.xml";

	/** A view displayed nowhere in the window, holding a tab bar with the {@link #ITEM_VIEW}. */
	protected static final String FRAME_VIEW = "nav-frame.view.xml";

	/** A view displayed in the window but in no frame. */
	protected static final String OTHER_VIEW = "nav-other.view.xml";

	/** A view displayed on a tab of the {@link #FRAME_VIEW} and nowhere else. */
	protected static final String DETAIL_VIEW = "nav-detail.view.xml";

	/** The id of the declaration of the frame of the {@link #FRAME_VIEW} in the stack. */
	protected static final String FRAME = "frame";

	/**
	 * The id of the declaration of a frame of the {@link #ORPHAN_VIEW} that may follow the
	 * {@link #FRAME}, holding the parameter {@link #ITEM_CHANNEL}.
	 */
	protected static final String ORPHAN_FRAME = "orphan";

	/** A view file that exists but that no reference reaches. */
	protected static final String ORPHAN_VIEW = "nav-orphan.view.xml";

	/** The channel receiving what a view displays. */
	protected static final String ITEM_CHANNEL = "item";

	/** A second channel of the {@link #ITEM_VIEW}. */
	protected static final String RAW_CHANNEL = "raw";

	/** The channel of the root view holding the path of the stack of drilled-down views. */
	protected static final String PATH_CHANNEL = "navPath";

	/** The tab holding the {@link #OTHER_VIEW}. */
	protected static final String TAB_FIRST = "first";

	/** The first tab holding the {@link #ITEM_VIEW}. */
	protected static final String TAB_SECOND = "second";

	/** The second tab holding the {@link #ITEM_VIEW}. */
	protected static final String TAB_THIRD = "third";

	/** The tab holding the stack of drilled-down views. */
	protected static final String TAB_STACK = "stack";

	/** The tab of the {@link #FRAME_VIEW} embedding the {@link #ITEM_VIEW}. */
	protected static final String FRAME_TAB_DETAIL = "detail";

	/** The tab of the {@link #FRAME_VIEW} embedding the {@link #DETAIL_VIEW}. */
	protected static final String FRAME_TAB_INNER = "inner";

	/**
	 * A root view of its own: a sidebar whose second item {@link #SIDEBAR_GUARDED} embeds the
	 * {@link #ITEM_VIEW}.
	 */
	protected static final String SIDEBAR_VIEW = "nav-sidebar.view.xml";

	/** The item of the {@link #SIDEBAR_VIEW} that is always drawn, and open at the start. */
	protected static final String SIDEBAR_OPEN = "open";

	/** The item of the {@link #SIDEBAR_VIEW} embedding the {@link #ITEM_VIEW}. */
	protected static final String SIDEBAR_GUARDED = "guarded";

	/**
	 * A root view displaying the {@link #ITEM_VIEW} on the tab {@link #TAB_SECOND} of a tab bar, and
	 * in a popover after it. The tab {@link #TAB_FIRST} holds the {@link #OTHER_VIEW}.
	 */
	protected static final String OVERLAY_VIEW = "nav-overlay-root.view.xml";

	/**
	 * A view displayed as a dialog, holding a stack of drilled-down views of its own: its initial
	 * view is the {@link #HOME_VIEW}, which the frame {@link #ORPHAN_FRAME} may follow.
	 */
	protected static final String DIALOG_VIEW = "nav-dialog.view.xml";

	/** The view files of the scenario. */
	private static final String[] FIXTURES = {
		ROOT_VIEW, ITEM_VIEW, HOME_VIEW, FRAME_VIEW, DETAIL_VIEW, OTHER_VIEW, ORPHAN_VIEW, SIDEBAR_VIEW,
		OVERLAY_VIEW, DIALOG_VIEW };

	private File _webapp;

	private FileManager _fileManagerBefore;

	/** The window's root display, where a display request comes from. */
	protected ViewContext _root;

	/** The tab bar of the root view. */
	protected TabBarElement _tabBar;

	/** The stack of drilled-down views on the {@link #TAB_STACK} tab. */
	protected TileStackElement _stack;

	/** The tab bar the {@link #FRAME_VIEW} holds. */
	protected TabBarElement _frameTabBar;

	/**
	 * The dialogs of the window, {@code null} until {@link #withDialogs()}: a window without dialogs
	 * is one of the scenarios.
	 */
	protected ReactDialogManagerControl _dialogs;

	/** The views of the closed dialogs, in the order they were closed. */
	protected final List<String> _closed = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_webapp = Files.createTempDirectory("tl-object-navigation").toFile();
		File views = new File(_webapp, ViewLoader.VIEW_BASE_PATH.substring(1));
		views.mkdirs();
		for (String view : FIXTURES) {
			copyFixture(view, new File(views, view));
		}
		_fileManagerBefore = FileManager.getInstanceOrNull();
		FileManager.setInstance(new DefaultFileManager(_webapp));

		ViewElement rootView = ViewLoader.getOrLoadView(ViewLoader.fullPath(ROOT_VIEW));
		_root = new DefaultViewContext(new DefaultReactContext("", "test", new SSEUpdateQueue(),
			new ReactWindowRegistry("test")), ROOT_VIEW);
		rootView.createControl(_root);
		_tabBar = (TabBarElement) ((ChildGroup.Elements) rootView.getChildGroups().get(0)).children().get(0);
		_stack = (TileStackElement) tabContent(_tabBar, TAB_STACK);

		ViewElement frameView = ViewLoader.getOrLoadView(ViewLoader.fullPath(FRAME_VIEW));
		_frameTabBar = (TabBarElement) ((ChildGroup.Elements) frameView.getChildGroups().get(0)).children().get(0);
	}

	@Override
	protected void tearDown() throws Exception {
		FileManager.setInstance(_fileManagerBefore);
		FileUtilities.deleteR(_webapp);

		super.tearDown();
	}

	/**
	 * The id of the tab the window's tab bar currently displays.
	 */
	protected String activeTab() {
		return ((ReactTabBarControl) registry().getContainer(_tabBar, RevealPath.ROOT)).getActiveTabId();
	}

	/**
	 * The active tab of the tab bar the frame at the bottom of the stack holds.
	 */
	protected String frameActiveTab() {
		return ((ReactTabBarControl) registry().getContainer(_frameTabBar, framePlace())).getActiveTabId();
	}

	/**
	 * The instance of the given view file displayed on the given tab of the frame at the bottom of
	 * the stack, {@code null} while that tab was never opened.
	 */
	protected ViewContext frameInstance(String viewRef, String tabId) {
		return registry().getView(viewRef, framePlace().append(_frameTabBar, tabId));
	}

	/**
	 * The place of the frame at the bottom of the stack.
	 */
	protected RevealPath framePlace() {
		return RevealPath.ROOT.append(_tabBar, TAB_STACK).append(_stack, ReactTileStackControl.frameKey(0));
	}

	/**
	 * The views the stack was drilled down to, in the order they were pushed.
	 */
	protected List<String> pushedViews() {
		Object path = _root.resolveChannel(new ChannelRef(PATH_CHANNEL)).get();
		if (path == null) {
			return List.of();
		}
		return ((List<?>) path).stream().map(frame -> ((TileFrame) frame).getViewRef()).toList();
	}

	/**
	 * The value the view embedded in the given tab of the window holds in its
	 * {@link #ITEM_CHANNEL}.
	 */
	protected Object itemOf(String tabId) {
		return itemOf(instanceOf(ITEM_VIEW, tabId));
	}

	/**
	 * The value the given view instance holds in its {@link #ITEM_CHANNEL}.
	 */
	protected static Object itemOf(ViewContext instance) {
		return channelOf(instance, ITEM_CHANNEL);
	}

	/**
	 * The value the given view instance holds in the given channel.
	 */
	protected static Object channelOf(ViewContext instance, String channel) {
		assertNotNull("The view is not displayed.", instance);
		return instance.resolveChannel(new ChannelRef(channel)).get();
	}

	/**
	 * The instance of the given view file displayed in the given tab of the window's tab bar,
	 * {@code null} while the tab was never opened.
	 */
	protected ViewContext instanceOf(String viewRef, String tabId) {
		return registry().getView(viewRef, RevealPath.ROOT.append(_tabBar, tabId));
	}

	/**
	 * What the window displays, and where.
	 */
	protected RevealRegistry registry() {
		return _root.getRevealRegistry();
	}

	/**
	 * The single element the given tab of the given tab bar holds.
	 */
	protected static UIElement tabContent(TabBarElement tabBar, String tabId) {
		for (ChildGroup group : tabBar.getChildGroups()) {
			if (tabId.equals(group.key())) {
				return ((ChildGroup.Elements) group).children().get(0);
			}
		}
		throw new AssertionError("The tab bar holds no tab '" + tabId + "'.");
	}

	/**
	 * Gives the window dialogs.
	 */
	protected void withDialogs() {
		_dialogs = new ReactDialogManagerControl(_root);
	}

	/**
	 * Opens the given view as a dialog.
	 *
	 * @param opener
	 *        The place the dialog is opened from.
	 * @return The context of the view in the dialog, where a request of the dialog comes from.
	 */
	protected ViewContext openDialog(ViewContext opener, String viewRef) {
		OpenDialogAction.openDialog(opener, ViewLoader.fullPath(viewRef), true, Map.of(), List.of(),
			result -> _closed.add(viewRef));
		ViewContext result = registry().getView(viewRef, RevealPath.of(opener).append(null, viewRef));
		assertNotNull("The dialog displays the view.", result);
		return result;
	}

	/**
	 * Enters input into the given view.
	 *
	 * @return The unsaved input.
	 */
	protected static Input enter(ViewContext view, String description) {
		Input result = new Input(view.getDirtyChannel(), description);
		view.getDirtyChannel().updateState(result, true);
		return result;
	}

	/** The number of dialogs displayed, a question to the user included. */
	protected int openDialogs() {
		return _dialogs.displayedChildren().size();
	}

	/**
	 * The unsaved input the question displayed on top of everything names.
	 */
	protected List<String> asked() {
		List<String> result = new ArrayList<>();
		collectAsked(topDialog(), result);
		return result;
	}

	private static void collectAsked(ReactControl control, List<String> result) {
		if (control instanceof ReactTextControl text && text.getText().startsWith(ENTRY)) {
			result.add(text.getText().substring(ENTRY.length()));
		}
		for (ReactControl child : control.displayedChildren()) {
			collectAsked(child, result);
		}
	}

	/** Saves the unsaved input the user is asked about. */
	protected void answerSave() {
		answer(I18NConstants.BUTTON_SAVE);
	}

	/** Discards the unsaved input the user is asked about. */
	protected void answerDiscard() {
		answer(I18NConstants.BUTTON_DISCARD);
	}

	/** Cancels the question about unsaved input. */
	protected void answerCancel() {
		answer(MessageButtonType.CANCEL.getButtonLabelKey());
	}

	/** Confirms the question of a command. */
	protected void answerYes() {
		answer(MessageButtonType.YES.getButtonLabelKey());
	}

	private void answer(ResKey button) {
		String label = Resources.getInstance().getString(button);
		ReactButtonControl control = findButton(topDialog(), label);
		assertNotNull("The user is asked, and offered '" + label + "'.", control);
		control.executeCommand(ReactButtonControl.CMD_CLICK, Map.of());
	}

	private ReactControl topDialog() {
		List<ReactControl> dialogs = _dialogs.displayedChildren();
		return dialogs.get(dialogs.size() - 1);
	}

	private static ReactButtonControl findButton(ReactControl control, String label) {
		if (control instanceof ReactButtonControl button && button.scriptingScalarState().containsValue(label)) {
			return button;
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactButtonControl found = findButton(child, label);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	private static void copyFixture(String name, File target) throws IOException {
		try (InputStream in = AbstractNavigationTest.class.getResourceAsStream(name)) {
			assertNotNull("Missing test fixture: " + name, in);
			Files.copy(in, Path.of(target.toURI()), StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/**
	 * Input the user entered into a view and has not saved.
	 */
	protected static final class Input implements StateHandler {

		private final DirtyChannel _channel;

		private final String _description;

		/** Whether the input was saved. */
		boolean _saved;

		/** Whether the input was discarded. */
		boolean _discarded;

		/** What happens besides when the input is saved. */
		Runnable _onSave = () -> {
			// Nothing.
		};

		Input(DirtyChannel channel, String description) {
			_channel = channel;
			_description = description;
		}

		@Override
		public boolean isDirty() {
			return !_saved && !_discarded;
		}

		@Override
		public boolean hasErrors() {
			return false;
		}

		@Override
		public void executeSave() {
			_saved = true;
			_channel.updateState(this, false);
			_onSave.run();
		}

		@Override
		public void executeDiscard() {
			_discarded = true;
			_channel.updateState(this, false);
		}

		@Override
		public String getDescription() {
			return _description;
		}
	}

	/**
	 * The {@link Continuation} of a command chain, recording what the display request did with it.
	 */
	protected static final class Recorder implements Continuation {

		/** The values the chain was resumed with. */
		final List<Object> _resumed = new ArrayList<>();

		/** Whether the chain was cancelled. */
		boolean _aborted;

		@Override
		public void resume(Object value) {
			_resumed.add(value);
		}

		@Override
		public void abort() {
			_aborted = true;
		}

		@Override
		public void onAbort(Runnable compensation) {
			// Nothing to compensate in a test.
		}
	}
}
