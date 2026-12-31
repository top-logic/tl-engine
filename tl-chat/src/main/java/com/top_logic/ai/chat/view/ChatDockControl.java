/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.ConversationFrames;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.model.TLObject;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.TLContextManager;
import com.top_logic.ai.chat.view.ChatDockElement.Config;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.responsive.DisplayClassModel.DisplayClassListener;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ReactParam;
import com.top_logic.layout.react.control.overlay.ResizeArguments;
import com.top_logic.layout.react.personalization.PersonalValueStore;
import com.top_logic.layout.react.personalization.SizePersonalization;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.react.control.common.BadgeDisplay;
import com.top_logic.layout.view.channel.ChannelNotificationScope;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.BadgeBinding;
import com.top_logic.layout.view.element.ContentControls;
import com.top_logic.util.Resources;

/**
 * React control for {@code <chat-dock/>}.
 *
 * <p>
 * Builds one child control for the configured content and puts it into its own state, which is how
 * a control reaches the client. The child is built once and stays built: the browser hides the
 * panel while it is closed rather than dropping it, because the conversation's event stream, its
 * transcript and its run all live in the elements inside, and a closed dock that forgot them would
 * be a new chat every time it is opened.
 * </p>
 *
 * <p>
 * Whether the panel is open is this control's state ({@link #CMD_SET_OPEN}), and it is handed to the
 * elements inside through their {@link ChatDockScope}: <b>a conversation in a closed dock offers the
 * agent nothing</b> - no channel to present on, no page command, no subject, no facts - although it
 * stays displayed, so that the store keeps following the conversation.
 * </p>
 *
 * <p>
 * The user resizes the open panel at its top edge and its free side edge ({@link #CMD_RESIZE}). The size is
 * remembered per account under the dock's personalization key ({@link SizePersonalization}), so the
 * dock opens at it again after a reload and in a later session, until the user returns to the
 * configured size ({@link #CMD_RESET_SIZE}).
 * </p>
 *
 * <p>
 * The user also moves the launcher along the lower edge of the window ({@link #CMD_MOVE}). Its
 * position is remembered per account like the size, but independently of it: a dock built later, also
 * one in another window, shows the launcher where it was moved last, a dock already displayed in
 * another window keeps it where it is.
 * </p>
 *
 * <p>
 * Where the browser window is too small for a card, the open panel fills it. The browser decides that and
 * reports it ({@link #CMD_SET_FILLING}): the elements inside then have the display class
 * {@link DisplayClass#COMPACT}, whatever the one of the window is - one after the other on a phone held
 * sideways, too -, and the one of the window while the panel is a card.
 * </p>
 *
 * <p>
 * The conversation the launcher reports on is the one on the dock's {@code input} channel. While a
 * {@code <chat-conversation>} outside the dock shows that conversation in the same window, the dock
 * stands down ({@link #STATE_SHOWN_OUTSIDE}): it is told so by the runtime of the conversation
 * whenever a chat control starts or stops observing it.
 * </p>
 *
 * <p>
 * The state this control owns is the frame: which conversation the launcher reports on, its glyph,
 * its name, its position, whether the panel is open and its size. Everything inside the panel belongs to the
 * elements configured there.
 * </p>
 */
public class ChatDockControl extends ChatControl {

	/**
	 * Command: opens or closes the panel. The browser sends it when the user opens or closes the
	 * dock, and when the page starts showing the dock's conversation itself.
	 */
	public static final String CMD_SET_OPEN = "setOpen";

	/** Argument of {@link #CMD_SET_OPEN}: whether the panel is open. */
	public static final String ARG_OPEN = "open";

	/**
	 * State key: whether the panel is open.
	 *
	 * <p>
	 * Not {@code "open"}: the whole bootstrap of the chat is read out of one state map, in which
	 * {@code "open"} is too general a name to stay unambiguous.
	 * </p>
	 */
	public static final String STATE_OPEN = "dockOpen";

	/**
	 * State key: whether a {@code <chat-conversation>} outside the dock shows the dock's conversation
	 * in the same window, which makes the dock stand down.
	 */
	public static final String STATE_SHOWN_OUTSIDE = "shownOutside";

	/** State key of the content control. */
	public static final String STATE_CONTENT = "content";

	/**
	 * State key: the badge of the launcher, from the {@link Config#getBadge() badge} channel; absent
	 * for none.
	 */
	public static final String STATE_BADGE = "badge";

	/**
	 * Command: remembers the size the user dragged the panel to, with the {@link ResizeArguments}.
	 */
	public static final String CMD_RESIZE = "resize";

	/**
	 * Command: forgets the size the user gave the panel, which takes its configured size again.
	 */
	public static final String CMD_RESET_SIZE = "resetSize";

	/**
	 * State key: the configured width of the panel ({@link Config#getWidth()}), e.g. {@code 800px}
	 * or {@code 60%}; absent for the width of the stylesheet.
	 */
	public static final String STATE_WIDTH = "dockWidth";

	/**
	 * State key: the configured height of the panel ({@link Config#getHeight()}); absent for the
	 * height of the stylesheet.
	 */
	public static final String STATE_HEIGHT = "dockHeight";

	/**
	 * State key: the width in pixels the user gave the panel, absent for none.
	 *
	 * <p>
	 * Sent beside the configured width rather than in place of it: the browser limits it to the
	 * browser window, and returns to the configured width when the user resets the size.
	 * </p>
	 */
	public static final String STATE_SAVED_WIDTH = "dockSavedWidth";

	/**
	 * State key: the height in pixels the user gave the panel, absent for none.
	 *
	 * @see #STATE_SAVED_WIDTH
	 */
	public static final String STATE_SAVED_HEIGHT = "dockSavedHeight";

	/** Suffix of the personalization key the size of the panel is remembered under. */
	public static final String SIZE_KEY_SUFFIX = ".size";

	/** Command: remembers where the user moved the launcher, with {@link #ARG_POSITION}. */
	public static final String CMD_MOVE = "move";

	/**
	 * Argument of {@link #CMD_MOVE}: the distance of the launcher from the inline end edge of the
	 * browser window (the right one, from right to left the left one) in pixels, a whole number that is
	 * not negative.
	 */
	public static final String ARG_POSITION = "position";

	/**
	 * State key: the {@link #ARG_POSITION position} the user moved the launcher to, absent for the one
	 * of the stylesheet.
	 *
	 * <p>
	 * The browser limits it to the browser window: the remembered position stays when a window is too
	 * narrow for it.
	 * </p>
	 */
	public static final String STATE_SAVED_POSITION = "dockSavedPosition";

	/**
	 * Command: reports whether the panel fills the browser window when it is open, with
	 * {@link #ARG_FILLING}. The browser sends it when that changes, also while the panel is closed.
	 */
	public static final String CMD_SET_FILLING = "setFilling";

	/** Argument of {@link #CMD_SET_FILLING}: whether the open panel fills the browser window. */
	public static final String ARG_FILLING = "filling";

	/** State key: what the browser reported last with {@link #CMD_SET_FILLING}. */
	public static final String STATE_FILLING = "dockFilling";

	/** Suffix of the personalization key the position of the launcher is remembered under. */
	public static final String POSITION_KEY_SUFFIX = ".position";

	/** The size the user gave the panel. */
	private final SizePersonalization _size;

	/** The personalization key of the position of the launcher. */
	private final String _positionKey;

	/** Whether the panel is open; read by the elements inside. */
	private final ChatDockScope _scope;

	/** The channel following whether the panel is open, {@code null} for none. */
	private final ViewChannel _openChannel;

	/**
	 * What the panel shows, {@code null} for a dock that opens onto nothing. It is part of the state
	 * except while the dock stands down.
	 */
	private final ReactControl _content;

	/** The display class of the browser window. */
	private final DisplayClassModel _windowDisplay;

	/** The display class of the content, see {@link #updateContentDisplay()}. */
	private final DisplayClassModel _contentDisplay = new DisplayClassModel();

	private final DisplayClassListener _windowDisplayListener =
		(sender, oldValue, newValue) -> updateContentDisplay();

	/** The browser window of the dock, in which a conversation outside it makes it stand down. */
	private final Object _window;

	/** The frames that tell whether the agent works, see {@link #observedFrames()}. */
	private static final Set<String> BUSY_FRAMES =
		Set.of(ConversationFrames.RUN_STARTED, ConversationFrames.RUN_COMPLETED);

	/**
	 * Creates a {@link ChatDockControl}.
	 *
	 * @param context
	 *        The view context of the dock element.
	 * @param contentContext
	 *        The view context the content is created in, see
	 *        {@link ChatDockElement#CONTENT_KEY}.
	 * @param config
	 *        The dock's configuration.
	 * @param content
	 *        The elements the panel shows; empty for a dock that opens onto nothing.
	 */
	public ChatDockControl(ViewContext context, ViewContext contentContext, Config config,
			List<UIElement> content) {
		super(context, blankToDefault(config.getReactElement(), "TLChatDock"), input(context, config));
		setCssClass(config.getCssClass());
		putState("icon", ChatIcons.encode(context, config.getIcon()));
		putState("label", label(config.getLabel()));
		_scope = new ChatDockScope(config.getOpen());
		putState(STATE_OPEN, Boolean.valueOf(_scope.isOpen()));
		putDimension(STATE_WIDTH, config.getWidth());
		putDimension(STATE_HEIGHT, config.getHeight());
		_size = new SizePersonalization(context.getPersonalizationKey() + SIZE_KEY_SUFFIX);
		SizePersonalization.Size saved = _size.load();
		if (saved != null) {
			putState(STATE_SAVED_WIDTH, Integer.valueOf(saved.width()));
			putState(STATE_SAVED_HEIGHT, Integer.valueOf(saved.height()));
		}
		_positionKey = context.getPersonalizationKey() + POSITION_KEY_SUFFIX;
		Integer position = position(PersonalValueStore.PERSONAL_CONFIGURATION.load(_positionKey));
		if (position != null) {
			putState(STATE_SAVED_POSITION, position);
		}

		ChannelRef openRef = config.getOpenChannel();
		_openChannel = openRef == null ? null : context.resolveChannel(openRef);
		if (_openChannel != null) {
			_openChannel.set(Boolean.valueOf(_scope.isOpen()));
			ViewChannel.ChannelListener listener = (sender, oldValue, newValue) -> {
				if (newValue instanceof Boolean open) {
					ChannelNotificationScope.current().afterNotification(() -> setPanelOpen(open.booleanValue()));
				}
			};
			addCleanupAction(_openChannel.addListener(listener)::dispose);
		}

		putState(STATE_FILLING, Boolean.FALSE);
		_windowDisplay = context.getDisplayClassModel();
		updateContentDisplay();
		// The content attached after the dock finds the display class of the window as it is then.
		addFirstAttachListener(() -> {
			_windowDisplay.addListener(DisplayClassModel.DISPLAY_CLASS, _windowDisplayListener);
			updateContentDisplay();
		});
		addDetachListener(this::unobserveWindowDisplay);
		addCleanupAction(this::unobserveWindowDisplay);

		_window = ReactWindowRegistry.windowSubSession(TLContextManager.getSubSession());
		putState(STATE_SHOWN_OUTSIDE, Boolean.FALSE);

		BadgeBinding badge = BadgeBinding.create(context, config);
		if (badge != null) {
			writeBadge(badge.current());
			badge.bind(this, this::writeBadge);
		}

		if (content.isEmpty()) {
			_content = null;
		} else {
			// Scoped, so a <chat-conversation/> in here knows it is the dock's own: it does not make the
			// dock stand down for itself, and it offers the agent something only while the dock is open.
			_content = ContentControls.toControl(content, contentContext
				.withScope(ChatDockScope.class, _scope)
				.withScope(DisplayClassModel.class, _contentDisplay));
			putState(STATE_CONTENT, _content);
		}
	}

	private void unobserveWindowDisplay() {
		_windowDisplay.removeListener(DisplayClassModel.DISPLAY_CLASS, _windowDisplayListener);
	}

	/**
	 * Gives the content its display class: {@link DisplayClass#COMPACT} where the panel fills the
	 * browser window, else the one of the window.
	 */
	private void updateContentDisplay() {
		boolean filling = Boolean.TRUE.equals(getState(STATE_FILLING));
		_contentDisplay.setDisplayClass(filling ? DisplayClass.COMPACT : _windowDisplay.getDisplayClass());
	}

	@Override
	protected void cleanupChildren() {
		super.cleanupChildren();
		if (_content != null) {
			// Not in the state while the dock stands down.
			_content.cleanupTree();
		}
	}

	private static ViewChannel input(ViewContext context, Config config) {
		ChannelRef ref = config.getInput();
		return ref == null ? null : context.resolveChannel(ref);
	}

	@Override
	protected void configure(ConversationFrames frames) {
		frames.setObserversListener(this::updateShownOutside);
	}

	@Override
	protected void observed(ConversationFrames frames) {
		updateShownOutside();
	}

	@Override
	protected void conversationShown(TLObject session) {
		updateShownOutside();
	}

	/**
	 * Writes {@link #STATE_SHOWN_OUTSIDE}.
	 *
	 * <p>
	 * Only a chat control of the dock's own window changes the answer, and such a control starts and
	 * stops observing on the thread of the window; a change in another window leaves it as it is.
	 * </p>
	 */
	private void updateShownOutside() {
		ConversationRuntime runtime = shownRuntime();
		boolean outside = false;
		if (runtime != null) {
			for (ChatEventHandler handler : runtime.handlers()) {
				if (handler instanceof ConversationFrames frames && frames.isShownOutsideDockIn(_window)) {
					outside = true;
					break;
				}
			}
		}
		if (!Boolean.valueOf(outside).equals(getState(STATE_SHOWN_OUTSIDE)) && !isDisposed()) {
			standDown(outside);
		}
	}

	/**
	 * Takes the content of the panel out of the display, or shows it again.
	 *
	 * <p>
	 * A dock that stands down displays nothing. Its content, displayed again, tells the browser the
	 * conversation as it is then: what the browser was told when it was displayed before misses
	 * whatever happened on the page meanwhile.
	 * </p>
	 */
	private void standDown(boolean outside) {
		Object update = beginUpdate();
		putState(STATE_SHOWN_OUTSIDE, Boolean.valueOf(outside));
		if (_content != null) {
			putState(STATE_CONTENT, outside ? null : _content);
		}
		commitUpdate(update);
		if (_content == null) {
			return;
		}
		// The conversation inside starts or stops observing with it, which asks this dock again.
		if (outside) {
			_content.detach();
		} else if (isAttached()) {
			_content.attach();
		}
	}

	/**
	 * The launcher shows only whether the agent works: the start and the end of a run.
	 */
	@Override
	protected Set<String> observedFrames() {
		return BUSY_FRAMES;
	}

	/**
	 * The launcher shows no transcript; the conversation in the panel has a control of its own.
	 */
	@Override
	protected boolean showsTranscript() {
		return false;
	}

	/**
	 * Whether the panel is open, see {@link #STATE_OPEN}.
	 */
	public boolean isOpen() {
		return _scope.isOpen();
	}

	/**
	 * Opens or closes the panel, see {@link #CMD_SET_OPEN}.
	 */
	@ReactCommandHandler(value = CMD_SET_OPEN, params = {
		@ReactParam(name = ARG_OPEN, type = "boolean", description = "Whether the panel is open.")
	})
	public void setOpen(Map<String, Object> args) {
		boolean open = Boolean.TRUE.equals(args == null ? null : args.get(ARG_OPEN));
		// The conversations inside withdraw or offer their registrations; never from inside a channel
		// notification, whose pending listeners may still read them.
		ChannelNotificationScope.current().afterNotification(() -> setPanelOpen(open));
	}

	/**
	 * Opens or closes the panel, and with it what the conversations inside offer the agent.
	 */
	public void setPanelOpen(boolean open) {
		if (open == _scope.isOpen() || isDisposed()) {
			return;
		}
		if (_openChannel != null) {
			try {
				_openChannel.set(Boolean.valueOf(open));
			} catch (RuntimeException ex) {
				// The browser shows the panel the way the user clicked already.
				putState(STATE_OPEN, Boolean.valueOf(_scope.isOpen()));
				if (ex instanceof ChannelVetoException veto) {
					throw veto.withContinuation(() -> setPanelOpen(open));
				}
				throw ex;
			}
			if (open == _scope.isOpen()) {
				// The listener of the channel opened or closed the panel.
				return;
			}
			if (!Boolean.valueOf(open).equals(_openChannel.get())) {
				// Another listener of the channel decided differently.
				putState(STATE_OPEN, Boolean.valueOf(_scope.isOpen()));
				return;
			}
		}
		putState(STATE_OPEN, Boolean.valueOf(open));
		_scope.setOpen(open);
	}

	/**
	 * Takes over whether the open panel fills the browser window, see {@link #CMD_SET_FILLING}.
	 *
	 * <p>
	 * It follows from the size of the window, so it is neither recorded in a script nor offered to an
	 * agent.
	 * </p>
	 */
	@ReactCommandHandler(value = CMD_SET_FILLING, technical = true, params = {
		@ReactParam(name = ARG_FILLING, type = "boolean", required = true,
			description = "Whether the open panel fills the browser window.")
	})
	public void setFilling(Map<String, Object> args) {
		boolean filling = Boolean.TRUE.equals(args == null ? null : args.get(ARG_FILLING));
		// The browser knows it already; it needs no echo.
		updateStateSilently(() -> putState(STATE_FILLING, Boolean.valueOf(filling)));
		updateContentDisplay();
	}

	/**
	 * Remembers the size the user dragged the panel to, see {@link #CMD_RESIZE}.
	 *
	 * <p>
	 * An adjustment of the display, so it is neither recorded in a script nor offered to an agent.
	 * </p>
	 */
	@ReactCommandHandler(value = CMD_RESIZE, technical = true)
	public void resize(ResizeArguments args) {
		Integer width = args.getWidth();
		Integer height = args.getHeight();
		// The browser shows the size already; it needs no echo.
		updateStateSilently(() -> {
			if (width != null) {
				putState(STATE_SAVED_WIDTH, width);
			}
			if (height != null) {
				putState(STATE_SAVED_HEIGHT, height);
			}
		});
		_size.save(width, height);
	}

	/**
	 * Forgets the size the user gave the panel, in this dock and for the account, see
	 * {@link #CMD_RESET_SIZE}. An adjustment of the display like {@link #resize(ResizeArguments)}.
	 */
	@ReactCommandHandler(value = CMD_RESET_SIZE, technical = true)
	public void resetSize() {
		putState(STATE_SAVED_WIDTH, null);
		putState(STATE_SAVED_HEIGHT, null);
		_size.forget();
	}

	/**
	 * Remembers where the user moved the launcher, see {@link #CMD_MOVE}.
	 *
	 * <p>
	 * An adjustment of the display like {@link #resize(ResizeArguments)}.
	 * </p>
	 */
	@ReactCommandHandler(value = CMD_MOVE, technical = true, params = {
		@ReactParam(name = ARG_POSITION, type = "int", required = true,
			description = "The distance of the launcher from the inline end edge of the browser window in pixels.")
	})
	public void move(Map<String, Object> args) {
		Object value = args == null ? null : args.get(ARG_POSITION);
		Integer position = position(value);
		if (position == null) {
			throw new IllegalArgumentException("Not a position of the launcher: " + value);
		}
		// The browser shows the position already; it needs no echo.
		updateStateSilently(() -> putState(STATE_SAVED_POSITION, position));
		PersonalValueStore.PERSONAL_CONFIGURATION.save(_positionKey, position);
	}

	/**
	 * The given value as {@link #ARG_POSITION position}, {@code null} for one that is none.
	 */
	private static Integer position(Object value) {
		if (!(value instanceof Number number)) {
			return null;
		}
		int position = number.intValue();
		return position >= 0 && position == number.doubleValue() ? Integer.valueOf(position) : null;
	}

	private void putDimension(String key, DisplayDimension dimension) {
		if (dimension != null) {
			putState(key, dimension.toString());
		}
	}

	private void writeBadge(BadgeDisplay badge) {
		putState(STATE_BADGE, badge == null ? null : badge.toState());
	}

	private static String label(ResKey key) {
		if (key == null) {
			return "";
		}
		String label = Resources.getInstance().getString(key, null);
		return label == null ? "" : label;
	}
}
