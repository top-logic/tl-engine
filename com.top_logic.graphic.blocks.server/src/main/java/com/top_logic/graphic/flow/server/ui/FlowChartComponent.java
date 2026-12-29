/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.server.ui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.Log;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.util.Utils;
import com.top_logic.graphic.flow.data.Diagram;
import com.top_logic.graphic.flow.data.InitialZoom;
import com.top_logic.graphic.flow.data.SelectableBox;
import com.top_logic.graphic.flow.data.Widget;
import com.top_logic.graphic.flow.server.control.DiagramControl;
import com.top_logic.layout.Control;
import com.top_logic.layout.DialogWindowScope;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.ModelSpec;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.basic.DirtyHandling;
import com.top_logic.layout.basic.check.ChangeHandler;
import com.top_logic.layout.basic.check.MasterSlaveCheckProvider;
import com.top_logic.layout.basic.contextmenu.component.ContextMenuFactory;
import com.top_logic.layout.basic.contextmenu.component.factory.SelectableContextMenuFactory;
import com.top_logic.layout.channel.ChannelSPI;
import com.top_logic.layout.channel.ComponentChannel;
import com.top_logic.layout.channel.ComponentChannel.ChannelListener;
import com.top_logic.layout.channel.linking.impl.ChannelLinking;
import com.top_logic.layout.component.Selectable;
import com.top_logic.layout.component.SelectableWithSelectionModel;
import com.top_logic.layout.component.model.SelectionEvent;
import com.top_logic.layout.component.model.SelectionListener;
import com.top_logic.layout.scripting.action.SelectAction.SelectionChangeKind;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder;
import com.top_logic.layout.structure.ControlRepresentable;
import com.top_logic.layout.structure.DialogWindowControl;
import com.top_logic.layout.table.component.BuilderComponent;
import com.top_logic.mig.html.SelectionModel;
import com.top_logic.mig.html.SelectionModelConfig;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.tool.boundsec.HandlerResult;

import de.haumacher.msgbuf.observer.Listener;
import de.haumacher.msgbuf.observer.Observable;

/**
 * {@link LayoutComponent} displaying a flow chart.
 */
public class FlowChartComponent extends BuilderComponent
		implements SelectableWithSelectionModel, ControlRepresentable {

	/**
	 * Channels provided by {@link FlowChartComponent}.
	 */
	public static final Map<String, ChannelSPI> FLOWCHART_CHANNELS =
		LayoutComponent.channels(
			Selectable.MODEL_AND_SELECTION_CHANNEL,
			DiagramChannel.INSTANCE);

	private DiagramControl _control = new DiagramControl(this);

	/**
	 * User object of {@link SelectableBox} nodes mapped the box for updating the UI selection, if
	 * the selection channel changes.
	 */
	private Map<Object, List<SelectableBox>> _selectableIndex = Collections.emptyMap();

	private Map<Object, List<Widget>> _observedIndex = Collections.emptyMap();

	private final SelectionModel _selectionModel;

	private final InitialZoom _initialZoom;

	/**
	 * The model for which the {@link #_control diagram} was last built.
	 *
	 * <p>
	 * Used to tell a model switch (display the {@link #_initialZoom}) from an internal update of the
	 * same model (keep the current zoom).
	 * </p>
	 */
	private Object _lastModel;

	boolean _uiSelectionProcessed = false;

	private final SelectionListener _updateUISelection = new SelectionListener() {
		@Override
		public void notifySelectionChanged(SelectionModel model, SelectionEvent event) {
			// Forward selection to UI.
			updateUISelection(event.getNewSelection());
		}
	};

	/**
	 * Listener on the {@link #_selectionModel} forwarding selected values to the component's
	 * selection channel.
	 */
	private final SelectionListener<Object> _updateChannelSelection = new SelectionListener<>() {
		@Override
		public void notifySelectionChanged(SelectionModel<Object> model, SelectionEvent<Object> event) {
			forwardToChannel(event.getNewSelection());
		}
	};

	/**
	 * Observer of the diagram's selection property updating the {@link #_selectionModel}.
	 */
	private final Listener _processUISelection = new Listener() {

		private final List<Consumer<SelectionModel>> _deferredUpdates = new ArrayList<>();

		@Override
		public void beforeSet(Observable obj, String property, Object value) {
			if (Diagram.SELECTION__PROP.equals(property)) {
				update(selectionModel -> selectionModel.setSelection(new HashSet<>((Collection<?>) value)));
			} else if (Diagram.INCREMENTAL_SELECTION__PROP.equals(property) && !((Boolean) value)
				&& !undisplayedSelection().isEmpty()) {
				// A plain click in the diagram replaces the selection, also its part not displayed
				// in the diagram. The displayed part is adjusted by the following selection changes.
				update(selectionModel -> dropUndisplayedSelection());
			}
		}

		@Override
		public void afterRemove(Observable obj, String property, int index, Object element) {
			if (Diagram.SELECTION__PROP.equals(property)) {
				update(selectionModel -> selectionModel.setSelected(element, false));
			}
		}

		@Override
		public void beforeAdd(Observable obj, String property, int index, Object element) {
			if (Diagram.SELECTION__PROP.equals(property)) {
				update(selectionModel -> selectionModel.setSelected(element, true));
			}
		}

		private void update(Consumer<SelectionModel> update) {
			Collection<? extends ChangeHandler> handlers =
				MasterSlaveCheckProvider.INSTANCE.getCheckScope(FlowChartComponent.this).getAffectedFormHandlers();

			DirtyHandling dirtyHandling = DirtyHandling.getInstance();
			if (!dirtyHandling.checkDirty(handlers)) {
				updateDirectly(update);
			} else {
				boolean firstUpdate = _deferredUpdates.isEmpty();
				_deferredUpdates.add(update);
				if (!firstUpdate) {
					// Dialog has been opened before.
					return;
				}
				DialogWindowControl dialog =
					dirtyHandling.createConfirmDialog(this::applyDeferredUpdates, this::cancelUpdates, handlers);

				DialogWindowScope.of(DefaultDisplayContext.getDisplayContext().getWindowScope()).openDialog(dialog);
			}
		}

		/**
		 * @param continuationContext
		 *        {@link DisplayContext} when applying updates.
		 */
		private HandlerResult applyDeferredUpdates(DisplayContext continuationContext) {
			boolean removed = pause();
			try {
				try {
					_deferredUpdates.forEach(deferred -> deferred.accept(_selectionModel));
					if (ScriptingRecorder.isRecordingActive()) {
						_uiSelectionProcessed = true;
					}
				} finally {
					_deferredUpdates.clear();
				}
			} finally {
				resume(removed);
			}
			return HandlerResult.DEFAULT_RESULT;
		}

		/**
		 * @param cancelContext
		 *        {@link DisplayContext} when the user cancels selection change.
		 */
		private HandlerResult cancelUpdates(DisplayContext cancelContext) {
			// Re-install old selection.
			updateUISelection(_selectionModel.getSelection());
			_deferredUpdates.clear();
			return HandlerResult.DEFAULT_RESULT;
		}

		private void updateDirectly(Consumer<SelectionModel> update) {
			boolean removed = pause();
			try {
				update.accept(_selectionModel);
				if (ScriptingRecorder.isRecordingActive()) {
					_uiSelectionProcessed = true;
				}
			} finally {
				resume(removed);
			}
		}

		private boolean pause() {
			return _selectionModel.removeSelectionListener(_updateUISelection);
		}

		private void resume(boolean removed) {
			if (removed) {
				_selectionModel.addSelectionListener(_updateUISelection);
			}
		}
	};

	/**
	 * Listener on the component's selection channel updating the {@link #_selectionModel}.
	 */
	private ChannelListener _processChannelSelection = new ChannelListener() {
		@Override
		public void handleNewValue(ComponentChannel sender, Object oldValue, Object newValue) {
			boolean removed = _selectionModel.removeSelectionListener(_updateChannelSelection);
			try {
				Set<SelectableBox> selectedBoxes = SearchExpression.asCollection(newValue)
					.stream()
					.flatMap(s -> _selectableIndex.getOrDefault(s, Collections.emptyList()).stream())
					.collect(Collectors.toSet());

				_selectionModel.setSelection(selectedBoxes);
			} finally {
				if (removed) {
					_selectionModel.addSelectionListener(_updateChannelSelection);
				}
			}
		}
	};

	/**
	 * Configuration options for {@link FlowChartComponent}.
	 */
	@TagName("flowChart")
	public interface Config extends BuilderComponent.Config, Selectable.SelectableConfig, SelectionModelConfig {

		/** Configuration name for the diagram channel. */
		String DIAGRAM = "diagram";

		@Override
		PolymorphicConfiguration<? extends FlowChartBuilder> getModelBuilder();

		/**
		 * The provider for the diagram elemnt's context menu.
		 */
		@ItemDefault(SelectableContextMenuFactory.class)
		@ImplementationClassDefault(SelectableContextMenuFactory.class)
		PolymorphicConfiguration<? extends ContextMenuFactory> getContextMenuFactory();

		/**
		 * Channel containing the {@link Diagram} description.
		 */
		@Name(DIAGRAM)
		ModelSpec getDiagram();

		/**
		 * The zoom level applied when a model is first displayed in the diagram. The user can still
		 * adjust the zoom interactively afterwards; an interactively chosen zoom is kept when the
		 * diagram is redrawn for the same model and is only reset when switching to another model.
		 */
		@Name("initialZoom")
		InitialZoom getInitialZoom();

		@Override
		@ClassDefault(FlowChartComponent.class)
		Class<? extends LayoutComponent> getImplementationClass();
	}

	/**
	 * Creates a {@link FlowChartComponent}.
	 */
	public FlowChartComponent(InstantiationContext context, Config config) throws ConfigurationException {
		super(context, config);

		_selectionModel = createSelectionModel(config);
		_initialZoom = config.getInitialZoom();

		ContextMenuFactory contextMenuFactory = context.getInstance(config.getContextMenuFactory());
		_control.setContextMenuProvider(contextMenuFactory.createContextMenuProvider(this));
	}

	private SelectionModel createSelectionModel(Config config) {
		SelectionModel selectionModel = config.getSelectionModelFactory().newSelectionModel(this);
		selectionModel.addSelectionListener(_updateChannelSelection);
		selectionModel.addSelectionListener(_updateUISelection);
		return selectionModel;
	}

	@Override
	public SelectionModel getSelectionModel() {
		return _selectionModel;
	}

	@Override
	protected boolean doValidateModel(DisplayContext context) {
		if (_uiSelectionProcessed) {
			/* ScriptingRecorder is paused during model validation. */
			boolean wasPaused = ScriptingRecorder.resume();
			try {
				/* Scripting is active, because the value is only set in this case. */
				ScriptingRecorder.recordSelection(this, getSelected(), true, SelectionChangeKind.ABSOLUTE);
			} finally {
				if (wasPaused) {
					ScriptingRecorder.pause();
				}
			}
			_uiSelectionProcessed = false;
		}
		return super.doValidateModel(context);
	}

	@Override
	protected void handleNewModel(Object newModel) {
		super.handleNewModel(newModel);

		Diagram before = _control.getModel();
		if (before != null) {
			before.unregisterListener(_processUISelection);
		}

		boolean sameModel = before != null && Utils.equals(newModel, _lastModel);
		_lastModel = newModel;

		Diagram diagram = (Diagram) getBuilder().getModel(getModel(), this);
		if (diagram != null) {
			diagram.setMultiSelect(_selectionModel.isMultiSelectionSupported());
			diagram.setInitialZoom(_initialZoom);

			if (sameModel) {
				// The diagram is rebuilt for the same model (an internal update). Transfer the
				// current view box so that the client keeps the user's zoom and pan instead of
				// resetting to the initial zoom.
				diagram.setViewBoxX(before.getViewBoxX());
				diagram.setViewBoxY(before.getViewBoxY());
				diagram.setViewBoxWidth(before.getViewBoxWidth());
				diagram.setViewBoxHeight(before.getViewBoxHeight());
				diagram.setKeepViewBox(true);
			}
		}

		if (diagram != null) {
			Map<Object, List<SelectableBox>> indexBefore = _selectableIndex;
			_selectableIndex = diagram.getRoot().visit(new SelectableIndexCreator(), null).getIndex();
			_observedIndex = diagram.getRoot()
				.visit(new ObservedIndexCreator(node -> builder().getObserved(node, this)), null).getIndex();

			// Only the part of the selection displayed in the diagram before is adjusted to the new
			// diagram. Objects never displayed in the diagram (e.g. selected by a selection partner)
			// are left alone, unless deleted.
			Collection<?> oldSelection = SearchExpression.asCollection(getSelected());
			Collection<?> newSelection = oldSelection.stream()
				.filter(x -> !isDeleted(x))
				.filter(x -> !indexBefore.containsKey(x) || _selectableIndex.containsKey(x))
				.toList();
			if (newSelection.size() != oldSelection.size()) {
				setChannelSelection(newSelection);
			}

			boolean removed = _selectionModel.removeSelectionListener(_updateChannelSelection);
			try {
				_selectionModel.clear();

				// Update the visible selection.
				Set<SelectableBox> selectedBoxes = newSelection.stream()
					.<SelectableBox> flatMap(x -> CollectionUtil.toCollection(_selectableIndex.get(x)).stream())
					.collect(Collectors.toSet());
				diagram.setSelection(new ArrayList<>(selectedBoxes));
				for (SelectableBox box : selectedBoxes) {
					box.setSelected(true);
				}
				_selectionModel.setSelection(selectedBoxes);
			} finally {
				if (removed) {
					_selectionModel.addSelectionListener(_updateChannelSelection);
				}
			}

			diagram.registerListener(_processUISelection);
		} else {
			_selectableIndex = Collections.emptyMap();
			_observedIndex = Collections.emptyMap();

			_selectionModel.clear();
		}

		_control.setModel(diagram);

		// Update the diagram channel
		diagramChannel().set(diagram);
	}

	@Override
	public Control getRenderingControl() {
		return _control;
	}

	/**
	 * The {@link ComponentChannel} that contains the {@link Diagram} description.
	 */
	public ComponentChannel diagramChannel() {
		return getChannel(DiagramChannel.NAME);
	}

	@Override
	protected Map<String, ChannelSPI> programmaticChannels() {
		return FLOWCHART_CHANNELS;
	}

	@Override
	public void linkChannels(Log log) {
		super.linkChannels(log);

		linkSelectionChannel(log);
		linkDiagramChannel(log);

		selectionChannel().addListener(_processChannelSelection);
	}

	/**
	 * Links the {@link #diagramChannel()} to configured sources.
	 */
	protected void linkDiagramChannel(Log log) {
		Config config = (Config) getConfig();
		ModelSpec diagram = config.getDiagram();
		if (diagram != null) {
			ChannelLinking channelLinking = getChannelLinking(diagram);
			diagramChannel().linkChannel(log, this, channelLinking);
		}
	}

	@Override
	protected boolean observeAllTypes() {
		return true;
	}

	@Override
	protected boolean receiveModelChangedEvent(Object changed, Object changedBy) {
		boolean result = super.receiveModelChangedEvent(changed, changedBy);

		if (!_observedIndex.getOrDefault(changed, Collections.emptyList()).isEmpty()) {
			// A part has been deleted, redraw.
			// TODO: Optimize update.
			invalidate();
			return true;
		}

		return result;
	}

	@Override
	protected boolean receiveModelDeletedEvent(Set<TLObject> deletedObjects, Object changedBy) {
		boolean result = super.receiveModelDeletedEvent(deletedObjects, changedBy);

		// Remove deleted nodes from selection.
		Collection<?> oldSelection = null;
		Set<?> newSelection = null;

		boolean touched = false;
		for (Object deleted : deletedObjects) {
			List<Widget> touchedElements = _observedIndex.getOrDefault(deleted, Collections.emptyList());
			if (!touchedElements.isEmpty()) {
				// A part has been deleted, redraw.
				if (!touched) {
					touched = true;

					// Lazy initialize only if it might be relevant.
					oldSelection = _selectionModel.getSelection();
					newSelection = new HashSet<>(oldSelection);
				}

				assert newSelection != null;
				newSelection.removeAll(touchedElements);
			}
		}

		if (touched) {
			assert newSelection != null;
			assert oldSelection != null;
			if (newSelection.size() != oldSelection.size()) {
				_selectionModel.setSelection(newSelection);
			}

			// TODO: Optimize update.
			invalidate();
		}

		// Deleted objects are removed from the selection, also if not displayed in the diagram.
		Collection<?> selected = SearchExpression.asCollection(getSelected());
		if (selected.stream().anyMatch(deletedObjects::contains)) {
			setChannelSelection(selected.stream().filter(x -> !deletedObjects.contains(x)).toList());
		}

		return result;
	}

	private FlowChartBuilder builder() {
		return (FlowChartBuilder) getBuilder();
	}

	/**
	 * Forwards the selected boxes of the diagram to the selection channel.
	 *
	 * <p>
	 * Objects in the channel selection that are not displayed in the diagram are kept.
	 * </p>
	 *
	 * @param selectedBoxes
	 *        The selected diagram elements.
	 */
	void forwardToChannel(Set<?> selectedBoxes) {
		Set<Object> selectedUserObjects = selectedBoxes.stream()
			.map(s -> s instanceof Widget w ? w.getUserObject() : null)
			.filter(Objects::nonNull)
			.collect(Collectors.toCollection(LinkedHashSet::new));

		Set<Object> newSelection = undisplayedSelection();
		if (!_selectionModel.isMultiSelectionSupported() && !selectedUserObjects.isEmpty()) {
			// A displayed object replaces an undisplayed one.
			newSelection.clear();
		}
		newSelection.addAll(selectedUserObjects);
		setChannelSelection(newSelection);
	}

	/**
	 * Removes the objects from the channel selection that are not displayed in the diagram.
	 */
	void dropUndisplayedSelection() {
		Collection<?> selected = SearchExpression.asCollection(getSelected());
		Set<Object> undisplayed = undisplayedSelection();
		if (!undisplayed.isEmpty()) {
			setChannelSelection(selected.stream().filter(x -> !undisplayed.contains(x)).toList());
		}
	}

	/**
	 * The objects in the channel selection that are not displayed in the diagram.
	 */
	private Set<Object> undisplayedSelection() {
		return SearchExpression.asCollection(getSelected()).stream()
			.filter(x -> !_selectableIndex.containsKey(x))
			.collect(Collectors.toCollection(LinkedHashSet::new));
	}

	/**
	 * Sets the given objects as selection channel value, considering whether multiple selection is
	 * supported.
	 */
	private void setChannelSelection(Collection<?> selection) {
		if (_selectionModel.isMultiSelectionSupported()) {
			setSelected(new LinkedHashSet<>(selection));
		} else {
			setSelected(CollectionUtil.getFirst(selection));
		}
	}

	private static boolean isDeleted(Object obj) {
		return obj instanceof TLObject tlObj && !tlObj.tValid();
	}

	void updateUISelection(Set<?> newSelection) {
		HashSet<Object> newlySelected = new HashSet<>(newSelection);
		List<SelectableBox> uiSelection = _control.getModel().getSelection();
		for (int n = uiSelection.size() - 1; n >= 0; n--) {
			SelectableBox uiSelected = uiSelection.get(n);
			if (!newSelection.contains(uiSelected)) {
				uiSelection.remove(n);
				uiSelected.setSelected(false);
			}
			newlySelected.remove(uiSelected);
		}
		for (Object x : newlySelected) {
			uiSelection.add((SelectableBox) x);
			((SelectableBox) x).setSelected(true);
		}
	}
}
