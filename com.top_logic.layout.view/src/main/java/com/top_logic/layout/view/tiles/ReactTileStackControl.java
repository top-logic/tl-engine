/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.tiles;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ScriptingControl;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.reveal.ChildRevealer;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.ViewBuildObserver;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.layout.view.ViewRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.channel.ObservingChannels;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.channel.ViewChannel.VetoListener;
import com.top_logic.layout.view.command.DialogScope;
import com.top_logic.layout.view.command.SelectionCommands;
import com.top_logic.layout.view.element.ContentControls;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.layout.view.navigation.RevealPath;
import com.top_logic.layout.view.navigation.RevealRegistry;

/**
 * Server-side control of {@link TileStackElement}.
 *
 * <p>
 * Subscribes to the path channel and holds one frame per position: the {@code initial} view at
 * index 0, followed by the frames of the path, each rendering the view its {@link TileFrame}
 * references with the frame's {@link TileFrame#getParams() params} pre-registered as channels in
 * its child context - and, where the stack names one, the path channel itself. The frame at the end
 * of the path is the active one; the client displays it and keeps the frames below it, so that
 * returning to one - by a {@link TileBreadcrumbElement breadcrumb} click or a
 * {@link NavigatePopCommand pop} - shows it as the user left it rather than building it anew.
 * </p>
 *
 * <p>
 * A path change keeps the frames of the longest common prefix and disposes the ones the new path
 * drops, so a path that a URL reconstructs keeps the frames it names. A frame is kept where the new
 * path holds one that {@link TileFrame#showsSame(TileFrame) shows the same}, however it is named:
 * renaming a frame - after an object its label is computed from changed, see
 * {@link TileStackScope} - leaves what it displays as it is.
 * </p>
 *
 * <p>
 * Every frame is a dirty-tracked scope of its own: its forms report their unsaved changes to a
 * {@link DirtyChannel} of the frame, which forwards them to the channel of the scope enclosing the
 * stack (a tab or sidebar item, say). A path change that would drop a frame holding unsaved changes
 * is vetoed with a {@link com.top_logic.layout.view.channel.ChannelVetoException} naming the forms
 * of the frames it drops - whether it comes from a breadcrumb click, a
 * {@link NavigatePopCommand pop}, the URL, or any other write to the path. The frames the new path
 * keeps are not asked about, and pushing a frame drops none. Once the user has saved or discarded,
 * the continuation of the veto writes the path again.
 * </p>
 *
 * <p>
 * Each frame is wrapped in a {@link ViewUnitControl} so that view-file edits in the designer
 * propagate to it, and a frame failing while it is built replaces only itself. Where the stack declares {@link TileStackElement.Config#getFrames() frame
 * routes}, the stack carries a {@link TileFrameRouteParticipant} which writes the path into the URL
 * and restores it from one. Only the active frame is {@link #visibleChildren() visible}: a covered
 * frame is rendered, but what it contains neither names anything in the URL nor takes up a route.
 * </p>
 */
public class ReactTileStackControl extends ReactControl implements ChildRevealer {

	private static final String REACT_MODULE = "TLTileStack";

	private static final String FRAMES = "frames";

	private static final String ACTIVE_INDEX = "activeIndex";

	/**
	 * For each of the {@link #FRAMES}, whether a selection made in it opens the next frame over it:
	 * its selectors then leave choosing an entry to Enter, Space and a click, and their arrow keys
	 * only move the cursor.
	 */
	public static final String REPLACED = "replaced";

	/** Addresses a frame by its position on the stack, the initial view being position 0. */
	private static final String FRAME_SLOT = "frame";

	/**
	 * Prefix of the key addressing a pushed frame, followed by the frame's position in the path.
	 *
	 * @see #frameKey(int)
	 */
	public static final String FRAME_KEY_PREFIX = "frame";

	private final ViewContext _parentContext;

	/** The element this control displays, the container a frame is addressed through. */
	private final TileStackElement _element;

	/** The position of this stack in the display, which every frame extends by its own key. */
	private final RevealPath _here;

	private final ViewChannel _pathChannel;

	private final TileStackScope _scope;

	private final String _initialViewPath;

	/**
	 * The channels every frame sees, by the name it sees them under.
	 */
	private final Map<String, ViewChannel> _sharedChannels;

	private final VetoListener _pathVeto;

	/**
	 * The path the {@link #_frameControls} beyond the initial view were built for.
	 */
	private final List<TileFrame> _frames = new ArrayList<>();

	/**
	 * The frame controls: index 0 renders the initial view, index {@code i + 1} the
	 * {@link #_frames} entry {@code i}.
	 */
	private final List<ReactControl> _frameControls = new ArrayList<>();

	/**
	 * The dirty-tracked scope of each of the {@link #_frameControls}, at the same index.
	 */
	private final List<DirtyChannel> _frameDirty = new ArrayList<>();

	/**
	 * Creates a new {@link ReactTileStackControl}.
	 *
	 * @param parent
	 *        The {@link ViewContext} in which the {@code <tile-stack>} is embedded. Used to
	 *        inherit ambient services into each frame's child context: the error sink, and the dirty
	 *        channel that the dirty channel of each frame forwards to.
	 * @param element
	 *        The element this control displays, the container a frame is addressed through.
	 * @param pathChannel
	 *        The channel holding the {@code List<TileFrame>} path.
	 * @param scope
	 *        The {@link TileStackScope} installed into each frame so that nested commands can push.
	 * @param initialView
	 *        The view of the frame shown when the path is empty.
	 * @param sharedChannels
	 *        Channels of the enclosing view that every frame sees, by the name it sees them under -
	 *        e.g. {@code pathChannel} under the name given by
	 *        {@link TileStackElement.Config#getBindPathTo()}. Each frame gets the channel itself, not
	 *        a copy.
	 */
	public ReactTileStackControl(ViewContext parent, TileStackElement element, ViewChannel pathChannel,
			TileStackScope scope, ViewRef initialView, Map<String, ViewChannel> sharedChannels) {
		super(parent, null, REACT_MODULE);
		_parentContext = parent;
		_element = element;
		_here = RevealPath.of(parent);
		_pathChannel = pathChannel;
		_scope = scope;
		_initialViewPath = initialView.fullPath();
		_sharedChannels = sharedChannels;

		Registration pathRegistration = _pathChannel.addListener((sender, oldValue, newValue) -> exchangeFrames());
		addCleanupAction(pathRegistration::dispose);
		addCleanupAction(_scope::dispose);

		_pathVeto = new VetoListener() {
			@Override
			public List<StateHandler> checkVeto(ViewChannel sender, Object oldValue,
					Object newValue) {
				return dirtyHandlersDroppedBy(newValue);
			}

			@Override
			public List<StateHandler> checkDirty(ViewChannel sender) {
				// Any write may replace the whole path, so every pushed frame is at stake.
				return dirtyHandlersFrom(1);
			}
		};
		_pathChannel.addVetoListener(_pathVeto);
		addCleanupAction(() -> _pathChannel.removeVetoListener(_pathVeto));

		// A followed channel writes the path: its write is refused by the frames that path drops.
		_scope.setDropCheck(this::dirtyHandlersDroppedBy);

		RevealRegistry registry = parent.getRevealRegistry();
		if (registry != null) {
			addCleanupAction(registry.registerContainer(element, _here, this));
		}

		installRouteParticipant();

		DirtyChannel initialDirty = frameDirtyChannel();
		_frameControls.add(buildFrame(_scope.root(), _initialViewPath, Map.of(), TileStackElement.Config.INITIAL,
			initialDirty));
		_frameDirty.add(initialDirty);
		publishFrames();
		updateFrames();
	}

	/**
	 * The key addressing the frame at the given position of the path.
	 *
	 * @param index
	 *        Position of the frame in the path, counted from the frame pushed first.
	 * @return The key, as {@link #revealChild(String)} takes it.
	 */
	public static String frameKey(int index) {
		return FRAME_KEY_PREFIX + index;
	}

	/**
	 * Returns to the initial view or to a frame the path already holds, by dropping everything
	 * drilled down beyond it.
	 *
	 * @param key
	 *        {@link TileStackElement.Config#INITIAL} for the view the stack starts with, otherwise
	 *        a {@link #frameKey(int) frame key}.
	 */
	@Override
	public void revealChild(String key) {
		_scope.popTo(framePosition(key) + 1);
	}

	/**
	 * The unsaved changes of the frames beyond the one the key addresses.
	 */
	@Override
	public List<StateHandler> dirtyHandlers(String key) {
		return _scope.dirtyHandlers(framePosition(key) + 1, List.of());
	}

	/**
	 * The position the given key addresses in the path, {@code -1} for the initial view.
	 */
	private static int framePosition(String key) {
		if (TileStackElement.Config.INITIAL.equals(key)) {
			return -1;
		}
		if (key.startsWith(FRAME_KEY_PREFIX)) {
			try {
				return Integer.parseInt(key.substring(FRAME_KEY_PREFIX.length()));
			} catch (NumberFormatException ex) {
				throw new IllegalArgumentException("A stack of drilled-down views has no frame '" + key + "'.", ex);
			}
		}
		throw new IllegalArgumentException("A stack of drilled-down views has no child '" + key + "'.");
	}

	/**
	 * Brings the frames in line with a path that has changed.
	 *
	 * <p>
	 * Applied as a navigation where the URL follows the display: drilling down and coming back out
	 * are steps the user takes and returns from with the back button, and they are one step each
	 * however many participants the frames built and dropped bring and take with them.
	 * </p>
	 */
	private void exchangeFrames() {
		RouteManager routeManager = getReactContext().getRouteManager();
		if (routeManager != null) {
			routeManager.navigate(this::updateFrames);
		} else {
			updateFrames();
		}
	}

	/**
	 * Brings the frames in line with the current path and publishes them.
	 */
	private void updateFrames() {
		List<TileFrame> path = _scope.getPath();
		int keep = commonPrefixSize(path);
		for (int i = 0; i < keep; i++) {
			// The frame kept may be named anew.
			_frames.set(i, path.get(i));
		}
		if (keep == _frames.size() && keep == path.size()) {
			// The path already describes the frames held; nothing to build, drop or publish.
			return;
		}

		List<ReactControl> dropped = new ArrayList<>(_frames.size() - keep);
		while (_frames.size() > keep) {
			_frames.remove(_frames.size() - 1);
			dropped.add(_frameControls.remove(_frameControls.size() - 1));
			_frameDirty.remove(_frameDirty.size() - 1);
		}
		for (int i = keep; i < path.size(); i++) {
			TileFrame frame = path.get(i);
			DirtyChannel dirty = frameDirtyChannel();
			ReactControl control;
			try {
				control = buildFrame(_scope.declaration(frame.getFrameId()),
					ViewLoader.VIEW_BASE_PATH + frame.getViewRef(), frame.getParams(), frameKey(i), dirty);
			} catch (RuntimeException ex) {
				ResKey title = I18NConstants.ERROR_DISPLAYING_VIEW__PATH.fill(frame.getViewRef());
				String description = "Building the tile frame '" + frame.getViewRef() + "'";
				if (ex instanceof I18NFailure) {
					CommandErrors.report(getReactContext().getErrorSink(), title, ex, description,
						ReactTileStackControl.class);
				} else {
					// An internal problem: its technical message is for the log only.
					CommandErrors.log(ex, description, ReactTileStackControl.class);
					ViewMessages.error(getReactContext(), title);
				}
				break;
			}
			_frames.add(frame);
			_frameControls.add(control);
			_frameDirty.add(dirty);

			// Attached now rather than when it is rendered, because a URL being taken up is resolved by
			// the participants the display registers, and the display it registers them from is built
			// now: the frame a route restores must be able to take up the next route itself.
			if (isAttached()) {
				control.attach();
			}
		}

		publishFrames();

		TeardownScope.run(() -> {
			dropped.forEach(ContentControls::retire);

			if (_frames.size() < path.size()) {
				// A frame could not be built. The path is shortened to the frames displayed, otherwise
				// every later navigation would try to build the failing frame again before its own.
				_scope.popTo(_frames.size());
			}
		});
	}

	/**
	 * Sends the frames held and the position of the displayed one to the client.
	 */
	private void publishFrames() {
		Object tx = beginUpdate();
		putState(FRAMES, new ArrayList<>(_frameControls));
		putState(ACTIVE_INDEX, Integer.valueOf(_frames.size()));
		putState(REPLACED, replacedFrames());
		commitUpdate(tx);
	}

	/**
	 * The {@link #REPLACED} state: a frame is replaced by a selection if one of the declarations that
	 * may come next {@link FrameRoute#follow() follows} a channel.
	 */
	private List<Boolean> replacedFrames() {
		List<Boolean> result = new ArrayList<>(_frameControls.size());
		result.add(opensBySelection(_scope.root()));
		for (TileFrame frame : _frames) {
			result.add(opensBySelection(_scope.declaration(frame.getFrameId())));
		}
		return result;
	}

	private static Boolean opensBySelection(FrameRoute declaration) {
		return Boolean.valueOf(
			declaration != null && declaration.successors().stream().anyMatch(next -> next.follow() != null));
	}

	/**
	 * The number of leading frames the given path shares with the frames currently held, and whose
	 * controls therefore stay: frames that {@link TileFrame#showsSame(TileFrame) show the same},
	 * however they are named.
	 */
	private int commonPrefixSize(List<TileFrame> path) {
		int max = Math.min(_frames.size(), path.size());
		int common = 0;
		while (common < max && _frames.get(common).showsSame(path.get(common))) {
			common++;
		}
		return common;
	}

	/**
	 * The handlers holding unsaved changes in the frames that writing the given value to the path
	 * would drop.
	 *
	 * <p>
	 * These are the frames beyond the longest common prefix of the new path and the frames held. The
	 * initial view is never dropped.
	 * </p>
	 *
	 * @param newPath
	 *        The value about to be written to the path channel. Anything but a list stands for the
	 *        empty path.
	 */
	@SuppressWarnings("unchecked")
	private List<StateHandler> dirtyHandlersDroppedBy(Object newPath) {
		List<TileFrame> path = newPath instanceof List<?> list ? (List<TileFrame>) list : List.of();
		return dirtyHandlersFrom(commonPrefixSize(path) + 1);
	}

	/**
	 * The handlers holding unsaved changes in the frames from the given position of
	 * {@link #_frameControls} on, each reported once and in frame order.
	 */
	private List<StateHandler> dirtyHandlersFrom(int firstFrame) {
		List<StateHandler> result = new ArrayList<>();
		Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
		for (int i = firstFrame; i < _frameDirty.size(); i++) {
			for (com.top_logic.layout.react.dirty.StateHandler handler : _frameDirty.get(i).getDirtyHandlers()) {
				if (seen.add(handler)) {
					// Only handlers of the view layer (forms, configuration forms) report to the dirty
					// channel of a view.
					result.add((StateHandler) handler);
				}
			}
		}
		return result;
	}

	/**
	 * A dirty-tracked scope for a frame, lying within the scope enclosing the stack.
	 */
	private DirtyChannel frameDirtyChannel() {
		return new DirtyChannel(_parentContext.getDirtyChannel());
	}

	/**
	 * Creates the control of one frame: the view at the given path, in a child context carrying the
	 * given params as channels and reporting unsaved changes to the given dirty channel.
	 *
	 * <p>
	 * The context carries the declaration the frame is built for as its {@link FrameRoute} scope, so
	 * that a {@link NavigatePushCommand push} displayed in the frame is checked against the
	 * declarations that may follow it while the frame is built.
	 * </p>
	 */
	private ReactControl buildFrame(FrameRoute declaration, String viewPath, Map<String, Object> params, String key,
			DirtyChannel dirty) {
		ViewElement frameView;
		try {
			frameView = ViewBuildObserver.loadView(_parentContext, viewPath);
		} catch (ConfigurationException ex) {
			throw new RuntimeException("Failed to load tile frame view: " + viewPath, ex);
		}

		ViewContext frameContext = new DefaultViewContext(getReactContext());
		ErrorSink parentErrorSink = _parentContext.getErrorSink();
		if (parentErrorSink != null) {
			frameContext = frameContext.withErrorSink(parentErrorSink);
		}
		frameContext.setDirtyChannel(dirty);
		frameContext = frameContext.withScope(TileStackScope.class, _scope)
			.withScope(FrameRoute.class, declaration)
			.withScope(RevealPath.class, _here.append(_element, key))
			// A stack within a dialog displays its frames in that dialog.
			.withScope(DialogScope.class, _parentContext.getScope(DialogScope.class))
			// A frame is displayed in the place of the stack, so it is part of the list around it.
			.withScope(SelectionCommands.class, _parentContext.getScope(SelectionCommands.class));

		for (Map.Entry<String, ViewChannel> shared : _sharedChannels.entrySet()) {
			// The enclosing view's own channel, so the frame sees it change - e.g. the path it sits on.
			frameContext.registerChannel(shared.getKey(), shared.getValue());
		}
		List<ViewChannel> paramChannels = new ArrayList<>();
		for (Map.Entry<String, Object> entry : params.entrySet()) {
			DefaultViewChannel paramChannel = new DefaultViewChannel(entry.getKey());
			paramChannel.set(entry.getValue());
			frameContext.registerChannel(entry.getKey(), paramChannel);
			paramChannels.add(paramChannel);
		}

		ViewUnitControl frame = ViewUnitControl.forView(frameContext, viewPath, frameView);
		// The stack shows one frame at a time.
		frame.setShownAlone(true);

		// The params are the frame's own channels and outlive a reload of its view; the path channel
		// is the stack's.
		ObservingChannels.observeWhileDisplayed(frame, paramChannels, frameContext);
		return frame;
	}

	/**
	 * Anchors the {@link TileFrameRouteParticipant} of this stack at its control.
	 *
	 * <p>
	 * The participant describes the path of the stack, not a frame view: it enters the URL where the
	 * stack sits in the display, before whatever the active frame contributes. Registration follows
	 * the stack's attach and detach, so that a stack inside a tab contributes to the address exactly
	 * while its tab is shown.
	 * </p>
	 */
	private void installRouteParticipant() {
		if (!_scope.hasAddresses()) {
			// The stack declares no addressable frame: its path is display state only.
			return;
		}
		RouteManager routeManager = getReactContext().getRouteManager();
		if (routeManager == null) {
			return;
		}

		TileFrameRouteParticipant participant = new TileFrameRouteParticipant(_scope, routeManager);
		addRouteParticipant(participant);
		addAttachListener(() -> routeManager.register(participant));
		addDetachListener(() -> routeManager.unregister(participant));
		addCleanupAction(participant::dispose);
	}

	/**
	 * The active frame alone: a covered frame is rendered so that it keeps its state, but the user
	 * does not see it, so nothing in it names a segment of the URL or takes up one.
	 */
	@Override
	public List<ReactControl> visibleChildren() {
		if (_frameControls.isEmpty()) {
			return List.of();
		}
		return List.of(_frameControls.get(_frameControls.size() - 1));
	}

	/**
	 * Addresses a frame by its position on the stack (e.g. {@code frame[0]} for the initial view),
	 * so that content addresses encode the frame they belong to.
	 */
	@Override
	public String scriptingChildSlot(ReactControl child) {
		int position = _frameControls.indexOf(child);
		if (position < 0) {
			return null;
		}
		return ScriptingControl.slotSegment(FRAME_SLOT, Integer.toString(position));
	}

}
