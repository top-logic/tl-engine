/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.server.scripting;

import java.util.Collection;
import java.util.Collections;

import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.shared.collection.CollectionUtilShared;
import com.top_logic.graphic.flow.data.DropRegion;
import com.top_logic.graphic.flow.server.control.DiagramControl;
import com.top_logic.graphic.flow.server.ui.FlowChartComponent;
import com.top_logic.layout.dnd.DndData;
import com.top_logic.layout.dnd.DragSourceSPI;
import com.top_logic.layout.dnd.DropActionOp;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.scripting.action.ApplicationAction;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.scripting.recorder.ref.TransientTLObjectNaming;
import com.top_logic.layout.scripting.runtime.ActionContext;
import com.top_logic.layout.scripting.runtime.action.AbstractApplicationActionOp;
import com.top_logic.layout.scripting.runtime.action.ApplicationActionOp;
import com.top_logic.model.TLObject;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ApplicationActionOp} dropping objects on a {@link DropRegion} of the diagram displayed by a
 * {@link FlowChartComponent}.
 */
public class FlowChartDropActionOp extends DropActionOp<FlowChartDropActionOp.FlowChartDropAction> {

	/**
	 * {@link ApplicationAction} for the {@link FlowChartDropActionOp}.
	 */
	public interface FlowChartDropAction extends DropActionOp.DropAction {

		@Override
		@ClassDefault(FlowChartDropActionOp.class)
		Class<? extends AbstractApplicationActionOp<?>> getImplementationClass();

		/**
		 * The diagram element on which the objects are dropped.
		 * 
		 * @see DiagramElementNaming
		 */
		@Override
		ModelName getDropPosition();

		/**
		 * The model of the view from which the objects were dragged.
		 *
		 * <p>
		 * A transient object is described by its type and its attribute values. The handler receives
		 * an object with the same values.
		 * </p>
		 *
		 * @implNote The model of the drag source is {@link DragSourceSPI#getDragSourceModel()}.
		 *
		 * @see TransientTLObjectNaming#buildCompleteName(TLObject)
		 */
		@Override
		ModelName getDragView();

		/**
		 * Builds a {@link FlowChartDropAction}.
		 * 
		 * @param component
		 *        The component displaying the diagram.
		 * @param region
		 *        The diagram element on which the objects are dropped.
		 * @param data
		 *        The dropped objects.
		 * @throws TopLogicException
		 *         If the drop cannot be recorded in a way that can be replayed.
		 */
		static FlowChartDropAction create(FlowChartComponent component, DropRegion region, DndData data)
				throws TopLogicException {
			// Report the reason, if the element cannot be identified.
			DiagramElementNaming.createElementName(component, region);

			Object dragSource = data.getSource().getDragSourceModel();
			ModelName dragSourceName = createDragSourceName(dragSource);

			FlowChartDropAction action = TypedConfiguration.newConfigItem(FlowChartDropAction.class);
			DropActionOp.DropAction.fill(action, component, data, region);
			action.setDragView(dragSourceName);
			return action;
		}

		private static ModelName createDragSourceName(Object dragSource) throws TopLogicException {
			Maybe<? extends ModelName> regularName = ModelResolver.buildModelNameIfAvailable(dragSource);
			if (regularName.hasValue()) {
				return regularName.get();
			}
			String label = MetaLabelProvider.INSTANCE.getLabel(dragSource);
			if (dragSource instanceof TLObject object && object.tTransient()) {
				try {
					return TransientTLObjectNaming.buildCompleteName(object);
				} catch (TopLogicException ex) {
					throw new TopLogicException(
						I18NConstants.ERROR_DRAG_SOURCE_NOT_DESCRIBABLE__MODEL_REASON.fill(label, ex.getErrorKey()), ex);
				}
			}
			throw new TopLogicException(I18NConstants.ERROR_DRAG_SOURCE_WITHOUT_NAME__MODEL.fill(label));
		}

	}

	/** {@link TypedConfiguration} constructor for {@link FlowChartDropActionOp}. */
	public FlowChartDropActionOp(InstantiationContext context, FlowChartDropAction config) {
		super(context, config);
	}

	@Override
	protected void processDrop(ActionContext context, Object dropView, Object dropPosition, Object droppedObject) {
		Object dragSource = context.resolve(getConfig().getDragView());
		Collection<?> droppedObjects = CollectionUtilShared.asList(droppedObject);
		DndData data = new DndData(new ResolvedDragSource(dragSource), droppedObjects,
			valueContext -> ModelResolver.buildModelNameIfAvailable(valueContext, droppedObjects));

		DiagramControl.performDrop((DropRegion) dropPosition, data);
	}

	/**
	 * {@link DragSourceSPI} providing only the model of the drag source.
	 */
	private record ResolvedDragSource(Object getDragSourceModel) implements DragSourceSPI {

		@Override
		public Collection<?> getDragData(String dataId) {
			return Collections.emptyList();
		}

		@Override
		public Maybe<? extends ModelName> getDragDataName(Object dragSource, String dataId) {
			return Maybe.none();
		}
	}

}
