/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.navigation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.overlay.CoveringDialogs;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.reveal.ChildRevealer;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.Continuation;
import com.top_logic.layout.view.command.DialogScope;
import com.top_logic.layout.view.command.OpenDialogAction;
import com.top_logic.layout.view.tiles.FrameRoute;
import com.top_logic.layout.view.tiles.TileFrame;
import com.top_logic.layout.view.tiles.TileStackScope;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLType;
import com.top_logic.util.error.TopLogicException;

/**
 * Displays a business object where the application shows objects of its type, or a named list of
 * views with the values a request carries.
 *
 * <p>
 * The {@link DisplayTarget} of the object's type decides which views display it. Each of them is
 * brought into view in turn - by opening the containers on the way to the place it is mounted at, by
 * drilling down into a stack of frames to the {@link ShowStep#frame() frame} it names, or by opening
 * a dialog - and then receives the values its {@link ShowStep#bindings() bindings} compute from the
 * object. The frames of consecutive steps follow the frame graph of the stack, from its initial
 * view on. A request that names the views
 * itself is carried out the same way, with whatever value the bindings are applied to.
 * </p>
 *
 * <p>
 * A view is looked for within the view displayed before it, and only then within the window as a
 * whole. A tab of a frame that the preceding view pushed onto a stack is thereby revealed like any
 * other place, although the frame itself is part of no statically scanned {@link MountPath}.
 * </p>
 *
 * <p>
 * Among the targets declared for the type, the one displayed nearest to where the request comes from
 * wins, and a view mounted at several places is opened at the one nearest to it - among equally
 * near places at one that shows on top of the page instead of replacing it, see
 * {@link MountStep#overlay()}. What is displayed on the way may hold unsaved changes and veto: the
 * user is then asked how to proceed, and the display continues once they answered - which is why
 * the caller hands over a {@link Continuation} rather than being returned to.
 * </p>
 *
 * <p>
 * A place in the page is seen only without the dialogs covering it, and a place in a dialog only
 * without the ones stacked above that dialog: they are closed before the place is revealed, see
 * {@link CoveringDialogs}. Their unsaved changes and the ones the way to the place gives up are asked
 * about in one question before anything changes, so that a user who cancels it, and a request that
 * finds no place, leave everything as it is. A dialog that is not closable, because a command of it
 * is still running, keeps the request from being carried out. A target that opens as a dialog itself
 * lies on top of whatever is displayed and closes nothing.
 * </p>
 *
 * <p>
 * However many containers open and channels change on the way, the display is one
 * {@link RouteManager#beginNavigation() navigation}: the browser history gains one entry, for the
 * place the display ends at, and none for the places it passes through.
 * </p>
 */
public final class ObjectNavigation {

	private ObjectNavigation() {
		// Static utility.
	}

	/**
	 * Displays the given object at the place the application declares for its type.
	 *
	 * @param context
	 *        Where the request comes from; decides which of several places is the nearest one.
	 * @param object
	 *        The object to display.
	 * @param continuation
	 *        Resumed with the displayed object once it is displayed, aborted when the user declined
	 *        to give up unsaved changes on the way.
	 * @throws TopLogicException
	 *         If the application displays no objects of the given object's type, or the declared
	 *         place cannot be reached.
	 *
	 * @see DisplayTargetService
	 */
	public static void show(ReactContext context, Object object, Continuation continuation) {
		show(context, DisplayTargetService.getInstance().getTargets(), object, continuation);
	}

	/**
	 * Displays the given object at the place the given targets declare for its type.
	 *
	 * @param targets
	 *        The catalog of places objects are displayed at.
	 *
	 * @see #show(ReactContext, Object, Continuation)
	 */
	public static void show(ReactContext context, DisplayTargets targets, Object object,
			Continuation continuation) {
		ViewContext origin = viewContext(context);
		if (!(object instanceof TLObject shown)) {
			throw new TopLogicException(I18NConstants.ERROR_NOT_A_MODEL_OBJECT__VALUE.fill(object));
		}
		MountPath hint = hint(origin);
		TLType type = shown.tType();
		DisplayTarget target = targets.resolveBest(type, hint);
		if (target == null) {
			throw new TopLogicException(I18NConstants.ERROR_NO_DISPLAY_TARGET__TYPE.fill(type));
		}
		new Display(origin, hint, targets::getMounts, target.shows(),
			ActionArguments.of(DisplayTargetService.OBJECT, shown), continuation).start();
	}

	/**
	 * Displays the given views in turn, each with the values its bindings compute from the given
	 * arguments.
	 *
	 * <p>
	 * The views are brought into view the same way a target's views are, so a view is looked for
	 * within the view the show before it displayed first, and only then within the window as a
	 * whole. The arguments take the place the object takes when a target is displayed: they are
	 * what the bindings and the label expressions are evaluated over, a binding without expression
	 * receives the default argument, and the continuation is resumed with it. Any value does, a
	 * business object as well as a text a filter is set to.
	 * </p>
	 *
	 * @param context
	 *        Where the request comes from; decides which of several places is the nearest one.
	 * @param shows
	 *        The views to display, outermost first.
	 * @param arguments
	 *        What the bindings compute their values from.
	 * @param continuation
	 *        Resumed with the default argument once the views are displayed, aborted when the user
	 *        declined to give up unsaved changes on the way.
	 * @throws TopLogicException
	 *         If one of the views cannot be reached.
	 */
	public static void show(ReactContext context, List<ShowStep> shows, ActionArguments arguments,
			Continuation continuation) {
		ViewContext origin = viewContext(context);
		new Display(origin, hint(origin), windowMounts(origin), shows, arguments, continuation).start();
	}

	/**
	 * The view context the request is carried out in.
	 */
	private static ViewContext viewContext(ReactContext context) {
		if (!(context instanceof ViewContext result)) {
			throw new TopLogicException(I18NConstants.ERROR_CANNOT_DISPLAY_HERE);
		}
		return result;
	}

	/**
	 * The place the request comes from, deciding which of several declared or mounted places is the
	 * nearest one.
	 */
	private static MountPath hint(ViewContext origin) {
		RevealRegistry registry = origin.getRevealRegistry();
		RevealPath here = RevealPath.of(origin);
		String viewRef = registry == null ? null : registry.viewAt(here);
		return here.toMountPath(viewRef == null ? "" : viewRef);
	}

	/**
	 * The places the views are displayed at, as seen from the root of the window the request comes
	 * from.
	 */
	private static Supplier<ViewMounts> windowMounts(ViewContext origin) {
		RevealRegistry registry = origin.getRevealRegistry();
		String rootView = registry == null ? null : registry.getRootView();
		return () -> rootView == null ? null : ViewMounts.forRootView(rootView);
	}

	/**
	 * One request to display an object, carried out step by step so that it can be suspended while
	 * the user is asked about unsaved changes.
	 */
	private static final class Display {

		private final ViewContext _origin;

		/**
		 * The places the views are declared to be displayed at, asked once and only when a view is
		 * not found within the view displayed before it.
		 */
		private final Supplier<ViewMounts> _declaredMounts;

		private final ActionArguments _arguments;

		private final Continuation _continuation;

		private final RevealRegistry _registry;

		/**
		 * The place the request comes from, deciding which of several declared or mounted places is
		 * the nearest one.
		 */
		private final MountPath _hint;

		/**
		 * The context of the view displayed last, where the stack a drilled-down frame is pushed
		 * onto is looked up. The requesting context until a view was displayed.
		 */
		private ViewContext _current;

		/**
		 * Path of the view file {@link #_current} displays, within which the view of the next
		 * {@link ShowStep} is looked for. {@code null} until a view was displayed.
		 */
		private String _currentView;

		private final List<ShowStep> _shows;

		/**
		 * The frames the drill-down is to end up with, in the order they were computed.
		 */
		private final List<TileFrame> _frames = new ArrayList<>();

		private ViewMounts _mounts;

		private boolean _mountsResolved;

		/**
		 * The navigation this display is carried out as, open from {@link #start()} until the display
		 * completes, fails or is given up. {@code null} where the window has no routing.
		 */
		private RouteManager.Navigation _navigation;

		/**
		 * The handlers of unsaved changes found so far, while this display is a {@link #preview(int)
		 * preview} that changes nothing; {@code null} for a display that is carried out.
		 */
		private Set<StateHandler> _preview;

		/**
		 * Whether a {@link #_preview preview} passed a step that changes what is displayed, so that
		 * what the display lacks from there on may come into being by that step.
		 */
		private boolean _previewChanges;

		Display(ViewContext origin, MountPath hint, Supplier<ViewMounts> declaredMounts, List<ShowStep> shows,
				ActionArguments arguments, Continuation continuation) {
			_origin = origin;
			_hint = hint;
			_declaredMounts = declaredMounts;
			_shows = shows;
			_arguments = arguments;
			_continuation = continuation;
			_current = origin;
			_registry = origin.getRevealRegistry();
		}

		/**
		 * The handlers of the unsaved changes that displaying the views from the given position on
		 * would ask about, as far as what is displayed now tells.
		 *
		 * <p>
		 * Walks the way of the display without revealing or writing anything, up to the first place
		 * that is not displayed yet.
		 * </p>
		 *
		 * @throws TopLogicException
		 *         If the views cannot be displayed.
		 */
		private Set<StateHandler> preview(int index) {
			Display preview = new Display(_origin, _hint, this::mounts, _shows, _arguments, _continuation);
			preview._current = _current;
			preview._currentView = _currentView;
			preview._frames.addAll(_frames);
			preview._preview = new LinkedHashSet<>();
			preview.step(index);
			return preview._preview;
		}

		void start() {
			RouteManager routes = _origin.getRouteManager();
			_navigation = routes == null ? null : routes.beginNavigation();
			proceed(() -> step(0));
		}

		/**
		 * Carries out the given part of the display, ending its navigation where the part fails.
		 *
		 * <p>
		 * A part that suspends the display at a question about unsaved changes returns normally and
		 * leaves the navigation open: the display continues, or is given up, once the user answered.
		 * </p>
		 */
		private void proceed(Runnable part) {
			try {
				part.run();
			} catch (Throwable ex) {
				// What the display changed before it failed is displayed and reported.
				endNavigation();
				throw ex;
			}
		}

		/**
		 * Ends the navigation this display is carried out as, reporting the place it arrived at.
		 */
		private void endNavigation() {
			if (_navigation != null) {
				_navigation.end();
			}
		}

		/**
		 * Displays the view of the given position, and everything after it.
		 */
		private void step(int index) {
			if (index >= _shows.size()) {
				if (_preview != null) {
					return;
				}
				// The display is complete before whatever the caller continues with: that is no part of
				// the place the object is displayed at.
				endNavigation();
				_continuation.resume(_arguments.value());
				return;
			}

			ShowStep show = _shows.get(index);
			if (show.frame() != null) {
				uncover(dialogOf(_current), index, () -> drillDown(show, index));
				return;
			}
			if (show.dialog()) {
				if (index != _shows.size() - 1) {
					throw new TopLogicException(I18NConstants.ERROR_DIALOG_IS_NOT_LAST__VIEW.fill(show.viewRef()));
				}
				if (_preview == null) {
					openDialog(show);
				}
				step(index + 1);
				return;
			}

			List<Place> places = places(show);
			if (places.isEmpty()) {
				throw new TopLogicException(I18NConstants.ERROR_VIEW_NOT_DISPLAYED__VIEW.fill(show.viewRef()));
			}
			Place place = nearest(places);
			// A view located in the window as a whole is displayed in the page.
			DialogHandle dialog = place.start().isRoot() ? null : dialogOf(_current);
			uncover(dialog, index,
				() -> reveal(show, place.steps(), 0, place.start(), () -> display(show, place, index)));
		}

		/**
		 * The dialog the given view is displayed in, {@code null} for a view of the page.
		 */
		private static DialogHandle dialogOf(ViewContext view) {
			DialogScope dialog = view.getScope(DialogScope.class);
			return dialog == null ? null : dialog.handle();
		}

		/**
		 * Closes the dialogs covering the place the view of the given position is displayed at, then
		 * continues.
		 *
		 * <p>
		 * What the closed dialogs and the way to the place hold in unsaved changes is asked about
		 * before, all at once.
		 * </p>
		 *
		 * @param dialog
		 *        The dialog the place belongs to, {@code null} for the page.
		 */
		private void uncover(DialogHandle dialog, int index, Runnable onDone) {
			DialogManager manager = _origin.getDialogManager();
			CoveringDialogs covering = manager == null ? null : CoveringDialogs.of(manager, dialog);
			if (_preview != null || covering == null || covering.isEmpty()) {
				onDone.run();
				return;
			}
			checkClosable(covering);
			Set<StateHandler> dirtyHandlers = covering.dirtyHandlersWith(preview(index));
			if (dirtyHandlers.isEmpty()) {
				covering.close();
				onDone.run();
				return;
			}
			ask(manager, dirtyHandlers, () -> {
				checkClosable(covering);
				covering.close();
				onDone.run();
			}, null);
		}

		/**
		 * Refuses a display covered by a dialog that must stay open.
		 */
		private static void checkClosable(CoveringDialogs covering) {
			if (!covering.isClosable()) {
				throw new TopLogicException(
					com.top_logic.layout.view.command.I18NConstants.ERROR_DIALOG_COMMAND_RUNNING);
			}
		}

		/**
		 * Asks the user about unsaved changes, and continues the display once they are saved or
		 * discarded.
		 *
		 * <p>
		 * The object to display may be gone when the user answers - deleted by somebody else, or by
		 * what was saved. The display then ends where it is.
		 * </p>
		 *
		 * @param dialogs
		 *        Opens the question.
		 * @param dirtyHandlers
		 *        The handlers of the unsaved changes given up.
		 * @param onDecided
		 *        How the display continues.
		 * @param rollback
		 *        Run when the user cancels, {@code null} for nothing.
		 */
		private void ask(DialogManager dialogs, Collection<? extends StateHandler> dirtyHandlers,
				Runnable onDecided, Runnable rollback) {
			boolean existed = !DeletedObjects.isDeleted(_arguments.value());
			DirtyConfirmDialogControl.openDialog(_origin, dialogs, List.copyOf(dirtyHandlers),
				() -> _continuation.proceed(() -> proceed(() -> {
					if (existed && DeletedObjects.isDeleted(_arguments.value())) {
						throw new TopLogicException(I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE);
					}
					onDecided.run();
				})),
				() -> {
					try {
						if (rollback != null) {
							rollback.run();
						}
					} finally {
						// The display stops where the user declined to go on, and what earlier
						// steps displayed is where the user is now.
						endNavigation();
					}
					_continuation.abort();
				});
		}

		/**
		 * The places the given view is displayed at: those within the view displayed before it, or
		 * else those within the window as a whole.
		 *
		 * @return The candidates to pick the nearest one from, empty for a view that is displayed
		 *         neither within the one before it nor anywhere in the window.
		 */
		private List<Place> places(ShowStep show) {
			if (_currentView != null && !_currentView.equals(show.viewRef())) {
				// A view's own scan reports the view itself, so a show repeating the view displayed
				// last is located in the window instead of staying where it is.
				RevealPath start = RevealPath.of(_current);
				List<MountPath> within = ViewMounts.forRootView(_currentView).getMounts(show.viewRef());
				if (!within.isEmpty()) {
					return within.stream().map(mount -> new Place(start, mount.steps())).toList();
				}
			}
			ViewMounts mounts = mounts();
			if (mounts == null) {
				return List.of();
			}
			return mounts.getMounts(show.viewRef()).stream()
				.map(mount -> new Place(RevealPath.ROOT, mount.steps()))
				.toList();
		}

		/**
		 * Asks the container of the given position to display the child leading further down, then
		 * continues with the next one.
		 */
		private void reveal(ShowStep show, List<MountStep> steps, int index, RevealPath here, Runnable onDone) {
			if (index >= steps.size()) {
				onDone.run();
				return;
			}
			MountStep step = steps.get(index);
			ChildRevealer container = _registry == null ? null : _registry.getContainer(step.container(), here);
			if (container == null) {
				if (_previewChanges) {
					return;
				}
				throw new TopLogicException(I18NConstants.ERROR_CONTAINER_NOT_DISPLAYED__CONTAINER_VIEW
					.fill(step.toString(), show.viewRef()));
			}
			guarded(() -> container.revealChild(step.key()), () -> container.dirtyHandlers(step.key()),
				() -> reveal(show, steps, index + 1, here.append(step.container(), step.key()), onDone));
		}

		/**
		 * Writes the value into the channels of the view instance displayed at the given place, then
		 * continues with the view after it.
		 */
		private void display(ShowStep show, Place place, int index) {
			ViewContext instance = _registry == null ? null : _registry.getView(show.viewRef(), place.path());
			if (instance == null) {
				if (_previewChanges) {
					return;
				}
				throw new TopLogicException(I18NConstants.ERROR_VIEW_NOT_DISPLAYED__VIEW.fill(show.viewRef()));
			}
			bind(show, instance, 0, () -> {
				displayed(show.viewRef(), instance);
				step(index + 1);
			});
		}

		/**
		 * Remembers the view a {@link ShowStep} brought into view, within which the show after it is
		 * looked for.
		 */
		private void displayed(String viewRef, ViewContext instance) {
			_current = instance;
			_currentView = viewRef;
		}

		/**
		 * Writes the binding of the given position, then the ones after it.
		 */
		private void bind(ShowStep show, ViewContext instance, int index, Runnable onDone) {
			List<Binding> bindings = show.bindings();
			if (index >= bindings.size()) {
				onDone.run();
				return;
			}
			Binding binding = bindings.get(index);
			ChannelRef ref = ChannelRef.parse(binding.channel());
			if (!instance.hasChannel(ref)) {
				throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_CHANNEL__CHANNEL_VIEW
					.fill(binding.channel(), show.viewRef()));
			}
			ViewChannel channel = instance.resolveChannel(ref);
			Object value = binding.evaluate(_arguments);
			guarded(() -> channel.set(value),
				() -> Objects.equals(channel.get(), value) ? List.of() : channel.dirtyHandlers(),
				() -> bind(show, instance, index + 1, onDone));
		}

		/**
		 * Drills the surrounding stack down to the frame the given step names, then continues with
		 * the step after it.
		 *
		 * <p>
		 * The frame must follow the frame of the drill-down step before - for the first one, the
		 * initial view of the stack - in the frame graph of the stack, and the bindings name every
		 * one of its parameters. They become the parameters of the frame, so that it is the frame a
		 * push of the user puts on the path. A binding naming another channel of the frame view is
		 * written into the displayed frame afterwards, as for a view revealed where it is displayed
		 * - the row a list frame selects, for instance.
		 * </p>
		 *
		 * <p>
		 * The frames already showing what is wanted stay as they are, so that a display request
		 * arriving where the user already is leaves their drill-down untouched. A frame shows what
		 * is wanted when it {@link TileFrame#showsSame(TileFrame) displays the same view with the
		 * same values}, however it is named. Everything above them is replaced by the frames
		 * wanted in a single write of the path, so that the user is asked at most once about the
		 * unsaved changes of the frames dropped.
		 * </p>
		 */
		private void drillDown(ShowStep show, int index) {
			TileStackScope stack = _current.getScope(TileStackScope.class);
			if (stack == null) {
				throw new TopLogicException(I18NConstants.ERROR_NO_TILE_STACK__VIEW.fill(show.describe()));
			}
			FrameRoute declaration = stack.declaration(show.frame());
			if (declaration == null) {
				throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_FRAME__FRAME.fill(show.frame()));
			}
			FrameRoute below = _frames.isEmpty() ? stack.root()
				: stack.declaration(_frames.get(_frames.size() - 1).getFrameId());
			if (below == null || !below.successors().contains(declaration)) {
				throw new TopLogicException(I18NConstants.ERROR_FRAME_NOT_SUCCESSOR__FRAME_BELOW.fill(show.frame(),
					below == null ? "?" : below.describe()));
			}

			Set<String> expected = declaration.paramNames();
			Map<String, Object> params = new LinkedHashMap<>();
			List<Binding> channelBindings = new ArrayList<>();
			for (Binding binding : show.bindings()) {
				if (expected.contains(binding.channel())) {
					params.put(binding.channel(), binding.evaluate(_arguments));
				} else {
					channelBindings.add(binding);
				}
			}
			if (!params.keySet().equals(expected)) {
				throw new TopLogicException(I18NConstants.ERROR_FRAME_PARAMETERS__FRAME_GIVEN_EXPECTED
					.fill(show.frame(), params.keySet(), expected));
			}
			ShowStep channels = new ShowStep(declaration.viewRef(), false, null, null, channelBindings);
			TileFrame wanted =
				new TileFrame(declaration.id(), declaration.viewRef(), show.labelFor(_arguments), params);

			List<TileFrame> current = stack.getPath();
			int position = _frames.size();
			if (position < current.size() && current.get(position).showsSame(wanted)) {
				// Keep the frame displayed, as it is named, so that writing the path leaves it as the
				// user left it.
				_frames.add(current.get(position));
			} else {
				_frames.add(wanted);
			}

			if (sharedFrames(current, _frames) == _frames.size()) {
				enterFrame(stack, channels, index);
				return;
			}
			if (_preview != null) {
				// The frame is not displayed yet, so nothing is known about what follows it.
				int common = sharedFrames(current, _frames);
				_preview.addAll(stack.dirtyHandlers(common, _frames.subList(common, _frames.size())));
				return;
			}
			guarded(() -> {
				int common = sharedFrames(stack.getPath(), _frames);
				stack.replaceFrom(common, _frames.subList(common, _frames.size()));
			}, List::of, () -> enterFrame(stack, channels, index));
		}

		/**
		 * Continues within the frame that was drilled down to, so that the show after it is looked
		 * for inside that frame: writes the given bindings into the channels of the frame view, then
		 * continues with the step after the given one.
		 *
		 * <p>
		 * The view displayed so far stays the one to continue from while the stack does not say
		 * where its frames sit, or while the frame has not announced itself.
		 * </p>
		 *
		 * @param channels
		 *        The frame view, with the bindings of the drill-down step that are no parameters of
		 *        the frame.
		 */
		private void enterFrame(TileStackScope stack, ShowStep channels, int index) {
			RevealPath place = stack.framePlace(_frames.size() - 1);
			ViewContext frame = place == null || _registry == null ? null : _registry.getView(channels.viewRef(), place);
			if (frame == null) {
				if (!channels.bindings().isEmpty()) {
					throw new TopLogicException(I18NConstants.ERROR_VIEW_NOT_DISPLAYED__VIEW.fill(channels.viewRef()));
				}
				step(index + 1);
				return;
			}
			displayed(channels.viewRef(), frame);
			bind(channels, frame, 0, () -> step(index + 1));
		}

		/**
		 * Opens the given view as a dialog, carrying the values its bindings compute.
		 */
		private void openDialog(ShowStep show) {
			Map<String, Object> channelValues = new LinkedHashMap<>();
			for (Binding binding : show.bindings()) {
				channelValues.put(binding.channel(), binding.evaluate(_arguments));
			}
			OpenDialogAction.openDialog(_current, ViewLoader.fullPath(show.viewRef()),
				OpenDialogAction.Config.CLOSE_ON_BACKDROP_DEFAULT, channelValues, List.of());
		}

		/**
		 * Carries out one step of the display, asking the user how to proceed when what is displayed
		 * holds unsaved changes.
		 *
		 * @param step
		 *        The step to carry out. Retried once the unsaved changes are saved or discarded, so
		 *        it must be able to run twice.
		 * @param dirtyHandlers
		 *        The unsaved changes the step would ask about, what a {@link #preview(int) preview}
		 *        collects instead of carrying out the step.
		 * @param onDone
		 *        What follows the step.
		 */
		private void guarded(Runnable step, Supplier<? extends Collection<? extends StateHandler>> dirtyHandlers,
				Runnable onDone) {
			if (_preview != null) {
				_preview.addAll(dirtyHandlers.get());
				_previewChanges = true;
				onDone.run();
				return;
			}
			try {
				step.run();
			} catch (ChannelVetoException veto) {
				DialogManager dialogs = _origin.getDialogManager();
				if (dialogs == null) {
					// Nothing can ask the user, and displaying the object would silently discard
					// what they entered. What earlier steps displayed is displayed nevertheless.
					endNavigation();
					_continuation.abort();
					return;
				}
				ask(dialogs, veto.getDirtyHandlers(), () -> guarded(step, dirtyHandlers, onDone), veto.getRollback());
				return;
			}
			onDone.run();
		}

		/**
		 * The place among the given ones that shares the longest way with where the request comes
		 * from.
		 *
		 * <p>
		 * Among places sharing equally long ways, one that is reached through
		 * {@link MountStep#overlay() overlays} alone beyond the shared way wins over one that needs
		 * a step replacing what is displayed: the page the user is on then stays as it is. Otherwise
		 * the place found first wins.
		 * </p>
		 */
		private Place nearest(List<Place> places) {
			Place result = places.get(0);
			int best = commonPrefixLength(result.path().mountSteps(), _hint.steps());
			boolean bestOverlay = result.overlayFrom(best);
			for (Place candidate : places.subList(1, places.size())) {
				int shared = commonPrefixLength(candidate.path().mountSteps(), _hint.steps());
				if (shared > best || (shared == best && !bestOverlay && candidate.overlayFrom(shared))) {
					best = shared;
					bestOverlay = candidate.overlayFrom(shared);
					result = candidate;
				}
			}
			return result;
		}

		/**
		 * The places the views are displayed at, as seen from the root of this window.
		 *
		 * @return The scan, or {@code null} while nothing says what this window displays; every view
		 *         is then reached by displaying it anew.
		 */
		private ViewMounts mounts() {
			if (!_mountsResolved) {
				_mountsResolved = true;
				_mounts = resolveMounts();
			}
			return _mounts;
		}

		private ViewMounts resolveMounts() {
			ViewMounts declared = _declaredMounts.get();
			String rootView = _registry == null ? null : _registry.getRootView();
			if (rootView == null || declared == null || rootView.equals(declared.getRootView())) {
				return declared;
			}
			// This window shows something else than the application's default display, so the
			// declared places do not describe it.
			return ViewMounts.forRootView(rootView);
		}

		/**
		 * The number of leading frames of the given paths that
		 * {@link TileFrame#showsSame(TileFrame) show the same}.
		 */
		private static int sharedFrames(List<TileFrame> left, List<TileFrame> right) {
			int limit = Math.min(left.size(), right.size());
			int result = 0;
			while (result < limit && left.get(result).showsSame(right.get(result))) {
				result++;
			}
			return result;
		}

		private static int commonPrefixLength(List<?> left, List<?> right) {
			int limit = Math.min(left.size(), right.size());
			int result = 0;
			while (result < limit && left.get(result).equals(right.get(result))) {
				result++;
			}
			return result;
		}

		/**
		 * Where the view of a {@link ShowStep} is displayed: the place it is reached from, and the
		 * containers to ask from there on.
		 *
		 * @param start
		 *        The place the first container is asked at, {@link RevealPath#ROOT} for a view
		 *        located within the window as a whole.
		 * @param steps
		 *        The containers to ask, outermost first.
		 */
		private record Place(RevealPath start, List<MountStep> steps) {

			/**
			 * The place the view itself is displayed at.
			 */
			RevealPath path() {
				RevealPath result = start;
				for (MountStep step : steps) {
					result = result.append(step.container(), step.key());
				}
				return result;
			}

			/**
			 * Whether every container to ask beyond the given number of leading steps of the
			 * {@link #path()} shows its content on top of what is displayed, so that revealing the
			 * place there replaces nothing.
			 *
			 * <p>
			 * The steps leading to {@link #start()} need no revealing: that place is displayed
			 * already.
			 * </p>
			 *
			 * @param shared
			 *        The number of leading steps of the {@link #path()} that are displayed already.
			 */
			boolean overlayFrom(int shared) {
				int offset = start.mountSteps().size();
				for (int index = Math.max(shared - offset, 0); index < steps.size(); index++) {
					if (!steps.get(index).overlay()) {
						return false;
					}
				}
				return true;
			}
		}
	}
}
