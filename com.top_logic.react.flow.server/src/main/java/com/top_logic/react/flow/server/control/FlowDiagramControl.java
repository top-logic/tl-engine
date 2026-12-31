/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.server.control;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import jakarta.servlet.http.Part;

import com.top_logic.basic.Logger;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.dnd.DropArguments;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.react.control.dnd.DropMarker;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.react.control.dnd.DropPlace;
import com.top_logic.layout.react.control.dnd.DropProbeArguments;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropTarget;
import com.top_logic.layout.react.control.dnd.DropUploadArguments;
import com.top_logic.layout.react.control.dnd.DropZone;
import com.top_logic.layout.react.control.dnd.FileDropProbeArguments;
import com.top_logic.layout.react.control.ScriptingModelKey;
import com.top_logic.layout.react.control.identity.ObjectIdentities;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.react.control.overlay.ContextMenuSupport;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.upload.UploadArguments;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.react.flow.callback.ClickHandler;
import com.top_logic.react.flow.control.DiagramScope;
import com.top_logic.react.flow.control.FlowControlCommon;
import com.top_logic.react.flow.data.ClickTarget;
import com.top_logic.react.flow.data.Diagram;
import com.top_logic.react.flow.data.DropRegion;
import com.top_logic.react.flow.data.MouseButton;
import com.top_logic.react.flow.data.Widget;
import com.top_logic.react.flow.operations.SelectionUtil;
import com.top_logic.react.flow.operations.WidgetTraversal;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

import de.haumacher.msgbuf.data.DataObject;
import de.haumacher.msgbuf.graph.SharedGraphNode;
import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonWriter;
import de.haumacher.msgbuf.observer.Listener;

/**
 * {@link ReactControl} for displaying flow diagrams.
 *
 * <p>
 * This control serializes a {@link Diagram} model as initial React state and uses SSE to push
 * incremental msgbuf patches to the client. Client commands (click, update, context menu, drop) are
 * received via {@link ReactCommandHandler @ReactCommandHandler}-annotated methods.
 * </p>
 *
 * <p>
 * A {@link #setDropTarget(DropTarget) drop target} makes the diagram accept drops of the view
 * layer's drag and drop. The client picks the innermost element under the pointer that is a
 * {@link DropRegion} or has a {@link Widget#getUserObject() user
 * object} (told by {@link Widget#isDropTarget()}). An element with a user object it names by its
 * ID: its user object is the target of a {@link DropMode#ONTO} drop. A drop beside such elements,
 * or on a drop region without a user object, is a {@link DropMode#CONTROL} drop on the diagram as a
 * whole. The {@link DropRegion#getArguments() arguments} of the drop region under the pointer are part
 * of the {@link DropLocation#arguments() location} in both cases. The client reports the point of the drop in the coordinate system of the target: relative
 * to the upper left corner of the element dropped onto, or to the origin of the diagram, in diagram
 * units. Files dragged from outside the browser are dropped on the same places, by an
 * {@link #handleUpload(DisplayContext, Collection) upload} to the control.
 * </p>
 *
 * <p>
 * The diagram has no context menu of its own: a diagram inside a <code>&lt;context-menu&gt;</code>
 * of the view layer shows the commands of that element. Before the menu opens, the client reports
 * the element the menu is opened on ({@link FlowControlCommon#CMD_CONTEXT_MENU}), and the control
 * tells the menu what it acts on, see {@link #setContextMenuTargets(Function, Supplier)}. Opening a
 * menu never changes the selection.
 * </p>
 */
public class FlowDiagramControl extends ReactControl implements FlowControlCommon, UploadHandler {

	/** The React module identifier for the flow diagram component. */
	public static final String REACT_MODULE = "TLFlowDiagram";

	/** State key holding the serialized {@link Diagram} the client mounts on. */
	private static final String DIAGRAM_STATE = "diagram";

	/** State key holding a msgbuf patch of the server-side changes to the displayed diagram. */
	private static final String DIAGRAM_PATCH_STATE = "diagramPatch";

	/** @see DropSupport#CMD_DROP */
	public static final String CMD_DROP = DropSupport.CMD_DROP;

	/** @see DropSupport#CMD_DROP_PROBE */
	public static final String CMD_DROP_PROBE = DropSupport.CMD_DROP_PROBE;

	/** @see DropSupport#DROP_VERDICTS */
	public static final String DROP_VERDICTS = DropSupport.DROP_VERDICTS;

	/** @see DropSupport#CMD_FILE_DROP_PROBE */
	public static final String CMD_FILE_DROP_PROBE = DropSupport.CMD_FILE_DROP_PROBE;

	/** @see DropSupport#FILE_DROP_VERDICTS */
	public static final String FILE_DROP_VERDICTS = DropSupport.FILE_DROP_VERDICTS;

	/**
	 * State key holding whether the client shows the diagram of the {@link #DIAGRAM_STATE} in the
	 * section (position and scale) it has shown so far, see {@link #setModel(Diagram, boolean)}.
	 */
	protected static final String KEEP_VIEW_STATE = "keepView";

	/**
	 * Notified when the user objects of the selected diagram elements change.
	 */
	public interface SelectionListener {

		/**
		 * Called after the selection changed, with the user objects of the elements now selected.
		 *
		 * <p>
		 * A listener refuses the change with an exception, a {@link ChannelVetoException} if the
		 * unsaved changes of a form the selection would replace block it. The refusal unwinds through
		 * whoever changed the selection. A selection the user made in the diagram is restored to the
		 * one displayed before, both in the control and in the client, without telling the
		 * listeners again, and the exception is rethrown; clicking the same element again asks again.
		 * A listener notified before the refusing one keeps what it was told.
		 * </p>
		 *
		 * @param userObjects
		 *        The user objects of the elements now selected.
		 * @param replacing
		 *        Whether the user replaced the whole selection by a plain click in the diagram (see
		 *        {@link Diagram#isIncrementalSelection()}), so that also selected objects the diagram
		 *        does not display are given up. <code>false</code> for a click with a modifier key
		 *        and for an update not touching the selection.
		 */
		void selectionChanged(Set<Object> userObjects, boolean replacing);
	}

	/**
	 * Notified when the displayed {@link Diagram} was replaced.
	 */
	public interface ModelListener {

		/**
		 * Called after {@link FlowDiagramControl#setModel(Diagram, boolean)} carried the selection over to
		 * the new diagram, and before that diagram is serialized for the client.
		 *
		 * <p>
		 * The new diagram is the control's {@link FlowDiagramControl#getModel() model}, and what is
		 * left of the selection is its {@link FlowDiagramControl#getSelectedUserObjects() selected
		 * user objects}. A listener may select further elements; the selection it leaves behind is
		 * the one the client is served.
		 * </p>
		 */
		void modelReplaced();
	}

	private Diagram _diagram;

	/**
	 * Whether the client shows the current {@link #_diagram} in the section shown before it was
	 * set, see {@link #setModel(Diagram, boolean)}.
	 */
	private boolean _keepView;

	private GraphScope _graphScope;

	/**
	 * The next ID a {@link GraphScope} of this control assigns, an ID of the server (odd) never
	 * assigned before.
	 */
	private int _nextGraphId = 1;

	/**
	 * Whether the diagram changed since it was last serialized to the {@link #DIAGRAM_STATE}.
	 */
	private boolean _serializationStale;

	private final List<SelectionListener> _selectionListeners = new CopyOnWriteArrayList<>();

	private final List<ModelListener> _modelListeners = new CopyOnWriteArrayList<>();

	private final DropSupport _dropSupport = new DropSupport(this);

	/**
	 * Whether the client was told to take back the last selection it made. Until it makes the next one,
	 * it is unknown whether it has received that.
	 */
	private boolean _selectionTakenBack;

	private final DropPlace.Resolver _dropPlaces = new DropPlaces();

	private final ContextMenuSupport _contextMenuSupport;

	/**
	 * The object the empty area of the diagram stands for, {@code null} for an area that never stands
	 * for one.
	 */
	private Supplier<?> _emptyAreaTarget;

	/**
	 * Creates a {@link FlowDiagramControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param diagram
	 *        The diagram model to display, may be {@code null}.
	 */
	public FlowDiagramControl(ReactContext context, Diagram diagram) {
		super(context, diagram, REACT_MODULE);

		_diagram = diagram;
		_contextMenuSupport = new ContextMenuSupport(context);
		putState(ContextMenuSupport.REPORTS_CONTEXT_MENU, Boolean.valueOf(_contextMenuSupport.isEnclosed()));
		refreshDropTarget();
	}

	/**
	 * Makes the diagram accept a drop of the objects and files the given target accepts, and applies
	 * such a drop through it.
	 *
	 * @param dropTarget
	 *        What dropped objects and files are done with, or {@code null} to accept no drop again.
	 */
	public void setDropTarget(DropTarget dropTarget) {
		_dropSupport.setTarget(dropTarget);
		refreshDropTarget();
	}

	/**
	 * Announces the {@link DropTarget#acceptedKinds() accepted kinds}, the
	 * {@link DropTarget#dropModes() modes} of the drop operations and the
	 * {@link DropTarget#fileDrops() file drops} to the client again, after the
	 * {@link #setDropTarget(DropTarget) drop target's} answers changed.
	 */
	public void refreshDropTarget() {
		Object update = beginUpdate();
		try {
			_dropSupport.targetState().forEach(this::putState);
		} finally {
			commitUpdate(update);
		}
	}

	@Override
	public Diagram getModel() {
		return _diagram;
	}

	/**
	 * A diagram is addressed by its role alone: its {@link #getModel() model} is the whole displayed
	 * content, which neither names the diagram nor stays the same while it is displayed.
	 */
	@Override
	public String scriptingName() {
		return "";
	}

	/**
	 * Displays the given {@link Diagram} instead of the one displayed so far.
	 *
	 * <p>
	 * The selection is carried over: the elements of the new diagram that carry a user object
	 * selected in the old one are selected, and a user object the new diagram has no element for is
	 * simply not displayed as selected any more. What that means for a selection published
	 * elsewhere is the {@link ModelListener}'s to decide - it is told after the carry-over and
	 * before the new diagram is serialized, so that the elements it selects reach the client with
	 * that diagram rather than as a patch racing the remount it triggers.
	 * </p>
	 *
	 * <p>
	 * The client fits the new diagram into the control, as when it is shown the first time. Use
	 * {@link #setModel(Diagram, boolean)} to keep the section the user has panned and zoomed to.
	 * </p>
	 *
	 * @param diagram
	 *        The diagram to display, may be <code>null</code> to display nothing.
	 */
	public void setModel(Diagram diagram) {
		setModel(diagram, false);
	}

	/**
	 * Displays the given {@link Diagram} instead of the one displayed so far, optionally in the
	 * section the user has panned and zoomed to.
	 *
	 * <p>
	 * The selection is carried over as described for {@link #setModel(Diagram)}.
	 * </p>
	 *
	 * @param diagram
	 *        The diagram to display, may be <code>null</code> to display nothing.
	 * @param keepView
	 *        Whether the client shows the new diagram in the section (position and scale) it has
	 *        shown so far, e.g. when the diagram is rebuilt for a change of the displayed objects.
	 *        The section is not adapted to the new content: an element outside of it stays
	 *        outside, also when it is selected. A diagram the user has neither panned nor zoomed is
	 *        fitted again with the next change of its size or its area. <code>false</code> fits the new diagram into the
	 *        control, e.g. when it displays another object. A diagram with a
	 *        {@link Diagram#isFixedView() fixed view} ignores the flag.
	 */
	public void setModel(Diagram diagram, boolean keepView) {
		Set<Object> selectedUserObjects = getSelectedUserObjects();

		_diagram = diagram;
		_keepView = keepView;
		// The scope belongs to the diagram it serialized, which nothing displays any more: the
		// markings below are part of the new diagram's serialization, not of a patch to the old
		// one.
		releaseScope(_graphScope);
		_graphScope = null;

		markSelection(selectedUserObjects);
		notifyModelReplaced();

		initDiagramState();
	}

	/**
	 * The user objects of the currently selected diagram elements, in selection order.
	 */
	public Set<Object> getSelectedUserObjects() {
		if (_diagram == null) {
			return Set.of();
		}
		Set<Object> result = new LinkedHashSet<>();
		for (Widget widget : _diagram.getSelection()) {
			if (!SelectionUtil.isSelected(widget)) {
				continue;
			}
			Object userObject = widget.getUserObject();
			if (userObject != null) {
				result.add(userObject);
			}
		}
		return result;
	}

	/**
	 * Selects exactly the diagram elements carrying one of the given user objects, deselects every
	 * other one, and shows the result.
	 *
	 * <p>
	 * A user object no element carries selects nothing - it is not part of this diagram, and
	 * nothing can be marked for it. The {@link SelectionListener}s are told what the diagram
	 * displays afterwards.
	 * </p>
	 *
	 * @param userObjects
	 *        The user objects to select the elements of, empty to select nothing.
	 */
	public void selectUserObjects(Set<?> userObjects) {
		if (_diagram == null) {
			return;
		}
		markSelection(userObjects);
		pushDiagramChanges();

		notifySelectionChanged(true);
	}

	/**
	 * Whether a selectable element of the diagram carries the given user object.
	 */
	public boolean hasElementFor(Object userObject) {
		if (_diagram == null || userObject == null) {
			return false;
		}
		boolean[] found = { false };
		WidgetTraversal.visitAll(_diagram, widget -> {
			if (!found[0] && SelectionUtil.isSelectable(widget) && userObject.equals(widget.getUserObject())) {
				found[0] = true;
			}
		});
		return found[0];
	}

	/**
	 * Whether the diagram lets the user select more than one element at a time.
	 */
	public boolean isMultiSelect() {
		return _diagram != null && _diagram.isMultiSelect();
	}

	/**
	 * Registers a listener notified on selection changes.
	 *
	 * @param listener
	 *        The listener to notify.
	 *
	 * @see #removeSelectionListener(SelectionListener)
	 */
	public void addSelectionListener(SelectionListener listener) {
		_selectionListeners.add(listener);
	}

	/**
	 * Unregisters a listener added through {@link #addSelectionListener(SelectionListener)}.
	 *
	 * @param listener
	 *        The listener to stop notifying.
	 */
	public void removeSelectionListener(SelectionListener listener) {
		_selectionListeners.remove(listener);
	}

	/**
	 * Registers a listener notified when the displayed {@link Diagram} is replaced.
	 *
	 * @param listener
	 *        The listener to notify.
	 *
	 * @see #removeModelListener(ModelListener)
	 */
	public void addModelListener(ModelListener listener) {
		_modelListeners.add(listener);
	}

	/**
	 * Unregisters a listener added through {@link #addModelListener(ModelListener)}.
	 *
	 * @param listener
	 *        The listener to stop notifying.
	 */
	public void removeModelListener(ModelListener listener) {
		_modelListeners.remove(listener);
	}

	/**
	 * Marks the diagram elements carrying one of the given user objects as selected and every other
	 * one as unselected, without telling anybody about it.
	 */
	private void markSelection(Set<?> userObjects) {
		if (_diagram == null) {
			return;
		}
		List<Widget> selected = mark(widget -> {
			Object userObject = widget.getUserObject();
			return userObject != null && SelectionUtil.isSelectable(widget) && userObjects.contains(userObject);
		});
		if (!selected.equals(_diagram.getSelection())) {
			_diagram.setSelection(selected);
		}
	}

	/**
	 * Makes the given elements the selection of the diagram, in the given order, and marks exactly
	 * them as selected, without telling anybody about it.
	 */
	private void selectExactly(List<Widget> selection) {
		mark(selection::contains);
		if (!selection.equals(_diagram.getSelection())) {
			_diagram.setSelection(new ArrayList<>(selection));
		}
	}

	/**
	 * Marks the diagram elements the given criterion accepts as selected and every other one as
	 * unselected.
	 *
	 * @return The marked elements, in the order of the diagram.
	 */
	private List<Widget> mark(Predicate<Widget> select) {
		List<Widget> selected = new ArrayList<>();
		WidgetTraversal.visitAll(_diagram, widget -> {
			boolean selectWidget = select.test(widget);
			if (selectWidget) {
				selected.add(widget);
			}
			if (SelectionUtil.isSelected(widget) != selectWidget) {
				// Only a widget whose marking actually changes is written, so that the patch
				// carries the elements that change their appearance and no others.
				SelectionUtil.setSelected(widget, selectWidget);
			}
		});
		return selected;
	}

	/**
	 * Tells the {@link SelectionListener}s what the diagram displays as selected.
	 */
	private void notifySelectionChanged(boolean replacing) {
		Set<Object> userObjects = getSelectedUserObjects();
		for (SelectionListener listener : _selectionListeners) {
			listener.selectionChanged(userObjects, replacing);
		}
	}

	/**
	 * Tells the {@link ModelListener}s that the displayed diagram was replaced.
	 */
	private void notifyModelReplaced() {
		for (ModelListener listener : _modelListeners) {
			listener.modelReplaced();
		}
	}

	@Override
	protected void onBeforeWrite() {
		super.onBeforeWrite();

		initDiagramState();
	}

	@Override
	protected void onCleanup() {
		releaseScope(_graphScope);
		_graphScope = null;

		super.onCleanup();
	}

	/**
	 * Serializes the current diagram model and stores it as initial React state, together with the
	 * {@link #KEEP_VIEW_STATE}, so that the client receives both in the same update.
	 */
	private void initDiagramState() {
		Object token = beginUpdate();
		try {
			putState(KEEP_VIEW_STATE, Boolean.valueOf(_keepView));
			putDiagramState();
		} finally {
			commitUpdate(token);
		}
	}

	private void putDiagramState() {
		_serializationStale = false;
		if (_diagram == null) {
			putState(DIAGRAM_STATE, "");
			return;
		}

		syncDerivedState();

		// Serializing the displayed diagram again keeps the IDs its elements have: the client holds
		// them already, and an update it sent before receiving this serialization names the same
		// elements. The scope of a replaced diagram is gone by now, so its elements get new IDs.
		GraphScope before = _graphScope;
		GraphScope scope = new GraphScope(before);
		StringW out = new StringW();
		try {
			_diagram.writeTo(scope, new JsonWriter(out));
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		} finally {
			scope.serialized();
		}
		releaseScope(before);
		_graphScope = scope;
		putState(DIAGRAM_STATE, out.toString());
	}

	/**
	 * Pushes pending diagram changes to the client via SSE.
	 *
	 * <p>
	 * Call this method after making server-side changes to the diagram model. The msgbuf patch is
	 * serialized and sent as the {@link #DIAGRAM_PATCH_STATE} state update. Nothing is sent while
	 * the diagram has not been serialized yet, or after the control was disposed.
	 * </p>
	 *
	 * <p>
	 * The patch is {@link #sendTransientState(String, Object) no part of the state}: it changes the
	 * diagram the client holds at the moment it receives it. Kept in the state, the full state the
	 * client receives when it connects again would apply it once more to the diagram already
	 * containing it. The changed diagram is serialized again instead, see
	 * {@link #refreshDiagramState()}.
	 * </p>
	 *
	 * <p>
	 * The {@link Widget#isDropTarget() drop target} flags of the elements and the
	 * {@link ClickTarget#isActive() activity} of the click targets are brought up to date first, so
	 * that a user object set or cleared since, or a command that is no longer executable, is part of
	 * the patch.
	 * </p>
	 */
	public void pushDiagramChanges() {
		if (_graphScope == null) {
			return;
		}
		syncDerivedState();
		if (_graphScope.hasChanges()) {
			StringW out = new StringW();
			try {
				_graphScope.createPatch(new JsonWriter(out));
			} catch (IOException ex) {
				throw new UncheckedIOException(ex);
			}
			sendTransientState(DIAGRAM_PATCH_STATE, out.toString());

			_serializationStale = true;
			refreshDiagramState();
		}
	}

	/**
	 * Serializes the diagram again after it changed, recording the serialization in the
	 * {@link #DIAGRAM_STATE} without sending it.
	 *
	 * <p>
	 * The client receives the changes as patches. The serialization is for the full state the
	 * client receives whenever it needs one: when it connects again, or when it polls after missing
	 * events, the full state replaces the patches it missed. Such a full state is read outside of
	 * the control's processing, so the serialization has to be current at all times. It keeps the
	 * IDs of the elements, so that it describes the diagram the client holds, and updates the
	 * client sends before receiving it remain valid.
	 * </p>
	 */
	private void refreshDiagramState() {
		if (!_serializationStale || _graphScope == null) {
			// Unchanged, or not serialized yet: the rendering serializes the diagram anyway.
			return;
		}
		updateStateSilently(this::initDiagramState);
	}

	/**
	 * Handles msgbuf patch updates sent from the client.
	 */
	@ReactCommandHandler(CMD_UPDATE)
	public void handleUpdate(ReactContext context, Map<String, Object> args) {
		String patch = (String) args.get(ARG_PATCH);
		try {
			processUpdate(patch);
		} catch (IOException ex) {
			Logger.error("Failed to update diagram.", ex, FlowDiagramControl.class);
		}
	}

	/**
	 * Handles click events sent from the client.
	 *
	 * <p>
	 * The changes the client made before the click, among them the selection of the clicked element,
	 * come with it and are {@link #processUpdate(String) applied} first, so that the handler sees
	 * them. If the selection is refused, the handler does not run. If the selection asks about unsaved
	 * changes, it is made and the handler runs once they are saved or discarded.
	 * </p>
	 */
	@ReactCommandHandler(CMD_DISPATCH_CLICK)
	public void handleClick(ReactContext context, Map<String, Object> args) {
		@SuppressWarnings("unchecked")
		List<String> buttonNames = (List<String>) args.get(ARG_MOUSE_BUTTONS);
		Set<MouseButton> buttons =
			buttonNames.stream().map(n -> MouseButton.valueOf(n)).collect(Collectors.toSet());
		int nodeId = ((Number) args.get(ARG_NODE_ID)).intValue();

		// The new selection may replace the diagram, the click was still made on the displayed one.
		ClickTarget target = clickTarget(nodeId);
		String patch = (String) args.get(ARG_PATCH);
		if (patch == null) {
			processClick(target, buttons);
			return;
		}
		try {
			processUpdate(patch, new FollowUp() {
				@Override
				public boolean hasDeleted() {
					return target != null
						&& (containsDeleted(target.getUserObject()) || target.getArguments() instanceof Map<?, ?> values
							&& values.values().stream().anyMatch(FlowDiagramControl::containsDeleted));
				}

				@Override
				public void run() {
					processClick(target, buttons);
				}
			});
		} catch (IOException ex) {
			Logger.error("Failed to update diagram before a click.", ex, FlowDiagramControl.class);
		}
	}

	private static boolean containsDeleted(Object value) {
		return DeletedObjects.withoutDeleted(value) != value;
	}

	/**
	 * What a gesture of the user does after it changed the selection.
	 */
	private interface FollowUp {

		/** The {@link FollowUp} of a gesture that only changes the selection. */
		FollowUp NONE = new FollowUp() {
			@Override
			public boolean hasDeleted() {
				return false;
			}

			@Override
			public void run() {
				// Nothing to do.
			}
		};

		/** Whether an object the gesture is about is deleted. */
		boolean hasDeleted();

		/** Completes the gesture. */
		void run();
	}

	/**
	 * Applies a drop the client made on the diagram.
	 *
	 * <p>
	 * The element the drop names is resolved into the place the drop was made at (see
	 * {@link DropPlaces}), everything else is
	 * {@link DropSupport#drop(DropArguments, DropPlace.Resolver) shared} with every control accepting
	 * drops.
	 * </p>
	 */
	@ReactCommandHandler(CMD_DROP)
	void handleDrop(DropArguments args) {
		_dropSupport.drop(args, _dropPlaces);
	}

	/**
	 * Answers whether a drop right where a drag hovers would be accepted, without applying it.
	 *
	 * <p>
	 * The verdict is added to {@link #DROP_VERDICTS} under the {@link DropProbeArguments#getProbe()
	 * probe's identifier}, see {@link DropSupport#probe(DropProbeArguments, DropPlace.Resolver)}. The
	 * probe is technical: it is neither recorded nor offered as an action.
	 * </p>
	 */
	@ReactCommandHandler(value = CMD_DROP_PROBE, technical = true)
	void handleDropProbe(DropProbeArguments args) {
		putState(DROP_VERDICTS, _dropSupport.probe(args, _dropPlaces));
	}

	/**
	 * Answers whether files hovering this diagram from outside the browser would be accepted, see
	 * {@link DropSupport#probeFiles(FileDropProbeArguments, DropPlace.Resolver)}.
	 */
	@ReactCommandHandler(value = CMD_FILE_DROP_PROBE, technical = true)
	void handleFileDropProbe(FileDropProbeArguments args) {
		putState(FILE_DROP_VERDICTS, _dropSupport.probeFiles(args, _dropPlaces));
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The upload is a drop of files on this diagram, see
	 * {@link DropSupport#upload(Collection, DropPlace.Resolver)}.
	 * </p>
	 */
	@Override
	public DataObject handleUpload(DisplayContext context, Collection<Part> parts) {
		_dropSupport.upload(parts, _dropPlaces);
		return null;
	}

	@Override
	public Class<? extends UploadArguments> uploadArgumentsType() {
		return DropUploadArguments.class;
	}

	/**
	 * The {@link Widget#isDropTarget() drop target} of the displayed diagram with the given
	 * client-side ID, {@code null} if there is none.
	 */
	private Widget dropTargetElement(String key) {
		return elementWithKey(key) instanceof Widget element && element.isDropTargetByDefinition() ? element : null;
	}

	/**
	 * The element of the displayed diagram with the given client-side ID, {@code null} if there is
	 * none.
	 */
	private SharedGraphNode elementWithKey(String key) {
		int id;
		try {
			id = Integer.parseInt(key);
		} catch (NumberFormatException ex) {
			return null;
		}
		return resolve(id);
	}

	/**
	 * The further values for a drop made on the given element, empty for an element carrying none.
	 *
	 * @see DropRegion#getArguments()
	 */
	@SuppressWarnings("unchecked")
	private static Map<String, ?> dropArguments(SharedGraphNode element) {
		return element instanceof DropRegion region && region.getArguments() instanceof Map<?, ?> arguments
			? (Map<String, ?>) arguments
			: Map.of();
	}

	/**
	 * Sets the {@link Widget#isDropTarget() drop target} flag of every element of the diagram, the
	 * {@link ClickTarget#isActive() activity} of every click target and the
	 * {@link DropRegion#isWithArguments() flag} of every drop region with arguments to what the
	 * definition of the element says, see {@link Widget#isDropTargetByDefinition()} and
	 * {@link ClickTarget#isActiveByDefinition()}.
	 *
	 * <p>
	 * The flags tell the client the elements a drop is made onto and those that can be clicked. They
	 * are derived from the user object, the type and the click handler of an element, and brought up
	 * to date before the diagram is serialized and before the changes to it are sent as a patch - the
	 * two ways the diagram reaches the client.
	 * </p>
	 */
	private void syncDerivedState() {
		if (_diagram == null) {
			return;
		}
		WidgetTraversal.visitAll(_diagram, widget -> {
			boolean dropTarget = widget.isDropTargetByDefinition();
			if (widget.isDropTarget() != dropTarget) {
				widget.setDropTarget(dropTarget);
			}
			if (widget instanceof ClickTarget clickTarget) {
				boolean active = clickTarget.isActiveByDefinition();
				if (clickTarget.isActive() != active) {
					clickTarget.setActive(active);
				}
			}
			if (widget instanceof DropRegion region) {
				boolean withArguments = !dropArguments(region).isEmpty();
				if (region.isWithArguments() != withArguments) {
					region.setWithArguments(withArguments);
				}
			}
		});
	}

	/**
	 * Sets what a context menu opened on the diagram acts on.
	 *
	 * @param elementTargets
	 *        Computes the {@link ContextMenuTarget} from the user object of an element, typically by
	 *        the binding of the selection. {@code null} lets the menu act on that object alone.
	 * @param emptyAreaTarget
	 *        The object the empty area of the diagram stands for, asked for each opening; it may
	 *        answer {@code null} for no object. {@code null} for an area that never stands for one.
	 *
	 * @see ContextMenuSupport#setTargets(Function)
	 */
	public void setContextMenuTargets(Function<Object, ContextMenuTarget> elementTargets,
			Supplier<?> emptyAreaTarget) {
		_contextMenuSupport.setTargets(elementTargets);
		_emptyAreaTarget = emptyAreaTarget;
	}

	/**
	 * Tells the enclosing context menu the element it is about to be opened on.
	 *
	 * <p>
	 * The argument {@link #ARG_NODE_ID} names the selectable element, its user object is the clicked
	 * one. Without the argument, the menu is opened on the empty area of the diagram and acts on the
	 * object that area stands for. The selection of the diagram stays as it is.
	 * </p>
	 *
	 * @see #setContextMenuTargets(Function, Supplier)
	 */
	@ReactCommandHandler(CMD_CONTEXT_MENU)
	public void handleContextMenu(ReactContext context, Map<String, Object> args) {
		if (_diagram == null) {
			return;
		}
		Number nodeId = (Number) args.get(ARG_NODE_ID);
		if (nodeId == null) {
			_contextMenuSupport.reportArea(_emptyAreaTarget == null ? null : _emptyAreaTarget.get());
			return;
		}
		if (!(resolve(nodeId.intValue()) instanceof Widget node) || !SelectionUtil.isSelectable(node)) {
			// The menu was opened in a diagram the control no longer displays.
			return;
		}
		Object userObject = node.getUserObject();
		if (userObject != null) {
			_contextMenuSupport.report(userObject, userObject);
		}
	}

	/**
	 * A context menu is requested on the diagram only where an element around it offers one.
	 */
	@Override
	public ExecutableState scriptingCommandState(String command) {
		if (UploadArguments.COMMAND_NAME.equals(command)) {
			return _dropSupport.uploadState();
		}
		if (CMD_CONTEXT_MENU.equals(command) && !_contextMenuSupport.isEnclosed()) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		return super.scriptingCommandState(command);
	}

	/**
	 * Applies the changes the client made to the diagram, among them the selection it displays.
	 *
	 * <p>
	 * A selection change the {@link SelectionListener}s refuse with an exception is taken back: the
	 * diagram selects what it selected before the update, sends that to the client, which still marks
	 * the refused selection, and rethrows the exception. After a question about unsaved changes, the
	 * {@link ChannelVetoException#getContinuation() continuation} selects the same elements again.
	 * </p>
	 */
	void processUpdate(String patch) throws IOException {
		processUpdate(patch, FollowUp.NONE);
	}

	/**
	 * Applies the changes the client made to the diagram, and completes the gesture that made them, see
	 * {@link #processUpdate(String)}.
	 *
	 * @param followUp
	 *        Runs once the selection is accepted, also if the user had to be asked before.
	 */
	private void processUpdate(String patch, FollowUp followUp) throws IOException {
		if (_graphScope == null) {
			// The diagram the patch was made against is not displayed any more.
			followUp.run();
			return;
		}
		JsonReader json = new JsonReader(new StringR(patch));

		// Whether the patch reports a plain click replacing the selection.
		Diagram diagram = _diagram;
		List<Widget> selectionBefore = new ArrayList<>(diagram.getSelection());
		boolean[] replacing = { false };
		Listener clickKind = (obj, property, value) -> {
			if (obj == diagram && Diagram.INCREMENTAL_SELECTION__PROP.equals(property)) {
				replacing[0] = !((Boolean) value).booleanValue();
			}
		};
		diagram.registerListener(clickKind);
		try {
			_graphScope.applyChanges(json);
		} catch (IllegalArgumentException ex) {
			// The patch names elements this scope does not know: it was made for a diagram the
			// control replaced while the patch was on its way.
			Logger.info("Dropped a client update for a replaced diagram: " + ex.getMessage(),
				FlowDiagramControl.class);
			followUp.run();
			return;
		} finally {
			diagram.unregisterListener(clickKind);
		}
		_serializationStale = true;

		boolean resend = _selectionTakenBack;
		if (resend) {
			// The client may have made this change before it learned that its former selection was taken
			// back. It marks only the elements whose mark it changes, and what it is sent then concerns
			// its former selection.
			List<Widget> selection = new ArrayList<>(diagram.getSelection());
			mark(selection::contains);
			selection.forEach(widget -> SelectionUtil.setSelected(widget, true));
			diagram.setSelection(selection);
			_selectionTakenBack = false;
		}
		reportSelection(selectionBefore, replacing[0], resend, followUp);
	}

	/**
	 * Tells the {@link SelectionListener}s about the selection a gesture of the user made, and
	 * completes the gesture.
	 *
	 * @param before
	 *        The selected elements before the gesture, which are selected again if the selection is
	 *        refused.
	 * @param replacing
	 *        See {@link SelectionListener#selectionChanged(Set, boolean)}.
	 * @param send
	 *        Whether the client does not know the selection yet.
	 */
	private void reportSelection(List<Widget> before, boolean replacing, boolean send, FollowUp followUp) {
		Diagram diagram = _diagram;
		List<Widget> selection = new ArrayList<>(diagram.getSelection());
		try {
			notifySelectionChanged(replacing);
			if (send) {
				pushDiagramChanges();
			}
		} catch (RuntimeException ex) {
			selectExactly(before);
			_selectionTakenBack = true;
			pushDiagramChanges();
			if (ex instanceof ChannelVetoException veto) {
				throw veto.withContinuation(() -> repeatSelection(diagram, before, selection, replacing, followUp));
			}
			throw ex;
		} finally {
			refreshDiagramState();
		}
		followUp.run();
	}

	/**
	 * Repeats a gesture after the user was asked about unsaved changes.
	 *
	 * <p>
	 * The very same elements are selected as long as their diagram is displayed. In a diagram drawn
	 * anew since then, these are the elements of the same user objects. If it has none for what the
	 * gesture selected, the gesture is given up.
	 * </p>
	 *
	 * @param diagram
	 *        The diagram the gesture was made in.
	 * @param before
	 *        The selected elements before the gesture.
	 * @param selection
	 *        The selected elements after the gesture.
	 */
	private void repeatSelection(Diagram diagram, List<Widget> before, List<Widget> selection, boolean replacing,
			FollowUp followUp) {
		if (isDisposed() || _diagram == null) {
			return;
		}
		List<Widget> added = new ArrayList<>(selection);
		added.removeAll(before);
		if (followUp.hasDeleted() || added.stream().map(Widget::getUserObject).anyMatch(DeletedObjects::isDeleted)) {
			throw TopLogicException.warning(I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE);
		}

		List<Widget> selectionBefore = new ArrayList<>(_diagram.getSelection());
		if (_diagram == diagram) {
			selectExactly(selection);
		} else {
			if (!added.isEmpty() && added.stream().map(Widget::getUserObject).noneMatch(this::hasElementFor)) {
				return;
			}
			markSelection(selection.stream().map(Widget::getUserObject).filter(Objects::nonNull)
				.collect(Collectors.toSet()));
		}
		reportSelection(selectionBefore, replacing, true, followUp);
	}

	/**
	 * Processing click events sent from the client-side.
	 *
	 * <p>
	 * Changes the {@link ClickHandler} makes to the diagram are displayed.
	 * </p>
	 */
	public void processClick(int nodeId, Set<MouseButton> buttons) {
		processClick(clickTarget(nodeId), buttons);
	}

	/**
	 * The click target of the displayed diagram with the given ID, {@code null} for a click into a
	 * diagram the control no longer displays.
	 */
	private ClickTarget clickTarget(int nodeId) {
		return resolve(nodeId) instanceof ClickTarget target ? target : null;
	}

	private void processClick(ClickTarget target, Set<MouseButton> buttons) {
		ClickHandler clickHandler = target == null ? null : target.getClickHandler();
		if (clickHandler == null) {
			return;
		}
		try {
			clickHandler.onClick(target, buttons);
		} finally {
			// Also after a refused click, the client learns which elements can be clicked.
			pushDiagramChanges();
		}
	}

	/**
	 * The user objects of the {@link Widget#isDropTarget() drop targets} of the diagram, by the
	 * client-side IDs a drop names them with.
	 */
	@Override
	public ObjectIdentities objectIdentities() {
		return new DropTargetIdentities();
	}

	/**
	 * The answer to a drop probe names an element by its client-side ID and is only of use to the
	 * client rendering the drag, and whether the diagram reports to a context menu only wires the
	 * client, so both are left out of the headless projection.
	 */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), DROP_VERDICTS, FILE_DROP_VERDICTS,
			ContextMenuSupport.REPORTS_CONTEXT_MENU);
	}

	/**
	 * Stops the given scope from observing the diagram it serialized.
	 */
	private static void releaseScope(GraphScope scope) {
		if (scope != null) {
			scope.release();
		}
	}

	/**
	 * The element of the displayed diagram with the given ID, <code>null</code> if there is none -
	 * the client refers to a diagram the control no longer displays.
	 */
	private SharedGraphNode resolve(int id) {
		return _graphScope == null ? null : _graphScope.resolve(id);
	}

	/**
	 * Resolves the elements of the displayed diagram a drop names into the place of the drop.
	 */
	private final class DropPlaces implements DropPlace.Resolver {

		/**
		 * The place of a drop made onto the {@link Widget#isDropTarget() drop target} with the given
		 * client-side ID, or on the diagram as a whole.
		 */
		@Override
		public DropPlace place(String key, DropZone zone) {
			if (key == null) {
				return new DiagramDropPlace(null, null, Map.of());
			}
			Widget element = dropTargetElement(key);
			if (element == null) {
				return null;
			}
			return new DiagramDropPlace(element.getUserObject(), key, dropArguments(element));
		}

		/**
		 * The diagram as a whole, with the {@link DropRegion#getArguments() arguments} of the
		 * {@link DropRegion} with the given client-side ID.
		 */
		@Override
		public DropPlace region(String key) {
			return elementWithKey(key) instanceof DropRegion region
				? new DiagramDropPlace(null, null, dropArguments(region))
				: null;
		}

	}

	/**
	 * The place of a drop on the diagram: onto the user object of a drop target, or on the diagram
	 * as a whole.
	 *
	 * @param target
	 *        The user object dropped onto, {@code null} for a drop on the diagram as a whole.
	 * @param key
	 *        The client-side ID of the element dropped onto, {@code null} for a drop on the diagram
	 *        as a whole.
	 * @param arguments
	 *        The further values of the {@link DropRegion} the drop is made on.
	 */
	private record DiagramDropPlace(Object target, String key, Map<String, ?> arguments) implements DropPlace {

		@Override
		public DropLocation location(DropMode mode) {
			switch (mode) {
				case CONTROL:
					return target == null ? new DropLocation.Control(null, arguments) : null;
				case ONTO:
					return target == null ? null : new DropLocation.Onto(target, null, arguments);
				case ORDERED:
					return null;
			}
			throw new IllegalArgumentException("Unknown drop mode: " + mode);
		}

		@Override
		public DropMarker marker(DropLocation location) {
			return location instanceof DropLocation.Onto ? DropMarker.INTO : DropMarker.CONTROL;
		}

		@Override
		public String markerKey(DropMarker marker) {
			return marker == DropMarker.CONTROL ? null : key;
		}

	}

	/**
	 * {@link ObjectIdentities} of the {@link Widget#isDropTarget() drop targets} and drop regions of
	 * the displayed diagram, identified by their IDs in the {@link GraphScope}.
	 *
	 * <p>
	 * An element is named by the key of its user object. A {@link DropRegion} with
	 * {@link DropRegion#getArguments() arguments} is one of several of the same user object, or has
	 * none at all: it is named by the key of the list of its user object and its arguments.
	 * </p>
	 */
	private final class DropTargetIdentities implements ObjectIdentities {

		@Override
		public Object objectOf(String id) {
			Widget element = dropTargetElement(id);
			return element == null ? null : element.getUserObject();
		}

		/**
		 * The ID of the first drop target of the diagram carrying the given user object, preferably
		 * one without {@link DropRegion#getArguments() arguments}.
		 */
		@Override
		public String idOf(Object object) {
			if (object == null) {
				return null;
			}
			Predicate<Widget> carriesObject =
				widget -> widget.isDropTargetByDefinition() && object.equals(widget.getUserObject());
			String id = firstId(carriesObject.and(widget -> dropArguments(widget).isEmpty()));
			return id != null ? id : firstId(carriesObject);
		}

		@Override
		public ModelName keyOf(String id) {
			if (elementWithKey(id) instanceof DropRegion region && !dropArguments(region).isEmpty()) {
				ModelName key = ScriptingModelKey.name(keyContext(), regionPath(region));
				// Another region with the same values must not be hit by the replay.
				return key != null && id.equals(idOfKey(key)) ? key : null;
			}
			return ObjectIdentities.super.keyOf(id);
		}

		@Override
		public String idOfKey(ModelName key) {
			Object located = ScriptingModelKey.locate(keyContext(), key);
			if (located == null) {
				return null;
			}
			String id = idOf(located);
			if (id == null && located instanceof List<?> path) {
				return firstId(widget -> widget instanceof DropRegion region && !dropArguments(region).isEmpty()
					&& path.equals(regionPath(region)));
			}
			return id;
		}

		/**
		 * The user object of the given region, if any, followed by the values of its arguments in the
		 * order of their names.
		 */
		private List<Object> regionPath(DropRegion region) {
			List<Object> result = new ArrayList<>();
			if (region.getUserObject() != null) {
				result.add(region.getUserObject());
			}
			for (Object value : new TreeMap<>(dropArguments(region)).values()) {
				if (value != null) {
					result.add(value);
				}
			}
			return result;
		}

		/** The ID of the first element of the diagram the given criterion accepts. */
		private String firstId(Predicate<Widget> accept) {
			if (_diagram == null || _graphScope == null) {
				return null;
			}
			String[] result = { null };
			WidgetTraversal.visitAll(_diagram, widget -> {
				if (result[0] == null && accept.test(widget)) {
					int id = _graphScope.id(widget);
					if (id != 0) {
						result[0] = Integer.toString(id);
					}
				}
			});
			return result[0];
		}

	}

	/**
	 * The {@link DiagramScope} a serialization of the displayed {@link Diagram} is shared with the
	 * client through.
	 *
	 * <p>
	 * Each serialization of a diagram starts a new scope. The scopes of a control draw their IDs from
	 * one sequence, so that no ID a scope assigns names an element of another diagram: a patch or
	 * command the client made for a diagram the control no longer displays names nothing in the
	 * displayed one, instead of the element that happens to have the same position in it. A scope
	 * serializing the same diagram again takes over the IDs the previous scope assigned, so that
	 * the same diagram is serialized the same way as long as it does not change.
	 * </p>
	 */
	private final class GraphScope extends DiagramScope {

		private final Map<SharedGraphNode, Integer> _objectIds = new HashMap<>();

		/**
		 * The scope whose IDs this one takes over while serializing, <code>null</code> afterwards.
		 */
		private GraphScope _previous;

		/**
		 * Creates a {@link GraphScope} for the server, the participant 0 of the two sharing the
		 * diagram.
		 *
		 * @param previous
		 *        The scope of an earlier serialization of the same diagram, whose IDs are taken
		 *        over, or <code>null</code> to assign new IDs.
		 */
		GraphScope(GraphScope previous) {
			super(2, 0);
			_previous = previous;
		}

		@Override
		public void writeRefOrData(JsonWriter out, SharedGraphNode node) throws IOException {
			if (_previous != null && id(node) == 0) {
				int id = _previous.id(node);
				if (id != 0) {
					enter(node, id);
					node.writeData(this, out, id);
					return;
				}
			}
			super.writeRefOrData(out, node);
		}

		/**
		 * Called when the serialization is complete: the IDs of the previous scope are not needed
		 * any more.
		 */
		void serialized() {
			_previous = null;
		}

		/**
		 * Stops observing the elements this scope serialized.
		 */
		void release() {
			for (SharedGraphNode node : index().values()) {
				node.unregisterListener(this);
			}
		}

		@Override
		public int id(SharedGraphNode node) {
			Integer id = _objectIds.get(node);
			return id == null ? 0 : id.intValue();
		}

		@Override
		public void initId(SharedGraphNode node, int id) {
			_objectIds.put(node, Integer.valueOf(id));
		}

		@Override
		public int newId() {
			int result = _nextGraphId;
			// Skip the IDs of the client, the other participant.
			_nextGraphId += 2;
			return result;
		}

		/**
		 * The element with the given ID, <code>null</code> if this scope has none, e.g. because the
		 * ID belongs to a diagram the control no longer displays.
		 */
		SharedGraphNode resolve(int id) {
			return index().get(Integer.valueOf(id));
		}

	}

}
