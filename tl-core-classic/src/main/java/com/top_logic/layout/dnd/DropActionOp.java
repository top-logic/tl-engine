/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.dnd;

import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.scripting.action.ApplicationAction;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.scripting.runtime.ActionContext;
import com.top_logic.layout.scripting.runtime.action.AbstractApplicationActionOp;
import com.top_logic.layout.scripting.runtime.action.ApplicationActionOp;
import com.top_logic.layout.table.TableData;
import com.top_logic.layout.tree.TreeData;
import com.top_logic.util.error.TopLogicException;

/**
 * The {@link ApplicationActionOp} for dropping an object with a TL-Script based drop handler.
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
public abstract class DropActionOp<C extends DropActionOp.DropAction> extends AbstractApplicationActionOp<C> {

	/** {@link ApplicationAction} for the {@link DropActionOp}. */
	public interface DropAction extends ApplicationAction {

		/** Property name of {@link #getDropView()}. */
		String DROP_VIEW = "drop-view";

		/** Property name of {@link #getDragView()}. */
		String DRAG_VIEW = "drag-view";

		/** Property name of {@link #getDragContext()}. */
		String DRAG_CONTEXT = "drag-context";

		/** Property name of {@link #getDropPosition()}. */
		String DROP_POSITION = "drop-position";

		/** Property name of {@link #getDroppedObject()}. */
		String DROPPED_OBJECT = "dropped-object";

		/**
		 * The view into which the object was dropped.
		 * <p>
		 * For example a {@link TableData} or {@link TreeData}.
		 * </p>
		 */
		@Name(DROP_VIEW)
		ModelName getDropView();

		/** @see #getDropView() */
		void setDropView(ModelName view);

		/**
		 * The model of the view from which the objects were dragged.
		 * <p>
		 * For example a {@link TableData} or {@link TreeData}. If no {@link #getDragContext()} is
		 * given, this is also the value context for resolving the {@link #getDroppedObject()}. It is
		 * not limited to {@link TableData} and {@link TreeData}, but may be any object. If there is
		 * no such model, or it cannot be referenced, this is <code>null</code>.
		 * </p>
		 *
		 * @implNote The model of the drag source is {@link DragSourceSPI#getDragSourceModel()}.
		 */
		@Name(DRAG_VIEW)
		ModelName getDragView();

		/** @see #getDragView() */
		void setDragView(ModelName dragView);

		/**
		 * The view displaying the dragged object.
		 * <p>
		 * The value context for resolving the {@link #getDroppedObject()}. Only required, if the
		 * dropped object cannot be referenced in the context of the {@link #getDragView()}, e.g. a
		 * tree node that is dragged from a tree whose drag source model is a business object.
		 * </p>
		 *
		 * @implNote The view of the drag source is {@link DragSourceSPI#getDragContext()}.
		 */
		@Name(DRAG_CONTEXT)
		ModelName getDragContext();

		/** @see #getDragContext() */
		void setDragContext(ModelName dragContext);

		/** The business object that marks the drop position. */
		@Name(DROP_POSITION)
		ModelName getDropPosition();

		/** @see #getDropPosition() */
		void setDropPosition(ModelName dropPosition);

		/** The dropped business object. */
		@Name(DROPPED_OBJECT)
		ModelName getDroppedObject();

		/** @see #getDroppedObject() */
		void setDroppedObject(ModelName droppedObject);

		/**
		 * Fills the {@link DropAction} with {@link ModelName}s for the given values.
		 * 
		 * @param view
		 *        See: {@link #getDropView()}
		 * @param dragData
		 *        The dragged objects and their source. See: {@link #getDragView()},
		 *        {@link #getDragContext()} and {@link #getDroppedObject()}
		 * @param dropPosition
		 *        See: {@link #getDropPosition()}
		 * @throws TopLogicException
		 *         If the dragged objects cannot be referenced.
		 */
		static void fill(DropAction action, Object view, DndData dragData, Object dropPosition)
				throws TopLogicException {
			action.setDropView(ModelResolver.buildModelName(view));
			fillDroppedObject(action, dragData);
			action.setDropPosition(ModelResolver.buildModelName(view, dropPosition));
		}

		private static void fillDroppedObject(DropAction action, DndData dragData) throws TopLogicException {
			Object dragView = dragData.getSource().getDragSourceModel();
			Maybe<? extends ModelName> dragViewName = ModelResolver.buildModelNameIfAvailable(dragView);
			if (dragViewName.hasValue()) {
				action.setDragView(dragViewName.get());

				// The name of an object in a collection can only be resolved, if it is an element.
				if (!(dragView instanceof Collection<?> elements)
					|| elements.containsAll(dragData.getDragData())) {
					if (setDroppedObject(action, dragData, dragView)) {
						return;
					}
				}
			}

			if (setDroppedObject(action, dragData, null)) {
				return;
			}

			Object dragContext = dragData.getSource().getDragContext();
			Maybe<? extends ModelName> dragContextName = ModelResolver.buildModelNameIfAvailable(dragContext);
			if (dragContextName.hasValue() && setDroppedObject(action, dragData, dragContext)) {
				action.setDragContext(dragContextName.get());
				return;
			}

			throw new TopLogicException(I18NConstants.ERROR_DRAGGED_OBJECTS_WITHOUT_NAME__OBJECTS
				.fill(MetaLabelProvider.INSTANCE.getLabel(dragData.getDragData())));
		}

		private static boolean setDroppedObject(DropAction action, DndData dragData, Object context) {
			Maybe<? extends ModelName> name = dragData.getDragDataName().apply(context);
			if (!name.hasValue()) {
				return false;
			}
			action.setDroppedObject(name.get());
			return true;
		}

	}

	/** {@link TypedConfiguration} constructor for {@link DropActionOp}. */
	public DropActionOp(InstantiationContext context, C config) {
		super(context, config);
	}

	@Override
	protected Object processInternal(ActionContext context, Object argument) {
		Object dropView = context.resolve(getConfig().getDropView());
		ModelName dragContextName = getConfig().getDragContext();
		Object dragContext =
			context.resolve(dragContextName != null ? dragContextName : getConfig().getDragView());
		Object dropPosition = context.resolve(getConfig().getDropPosition(), dropView);
		Object droppedObject = context.resolve(getConfig().getDroppedObject(), dragContext);
		processDrop(context, dropView, dropPosition, droppedObject);
		return argument;
	}

	/**
	 * Message for a drop that no target of the {@link DropAction#getDropView() drop view} performs.
	 * 
	 * @param targets
	 *        All drop targets of the view.
	 * @param typeOf
	 *        Access to the kind of drop a target handles.
	 * @param dropType
	 *        The kind of the drop, <code>null</code> if it is not known.
	 * @param droppedObjects
	 *        The dropped objects.
	 * @param dropPosition
	 *        The position of the drop.
	 */
	protected static <T> String noDropTarget(List<T> targets, Function<? super T, ?> typeOf, Object dropType,
			Collection<?> droppedObjects, Object dropPosition) {
		StringBuilder result = new StringBuilder();
		if (dropType != null && targets.stream().map(typeOf).noneMatch(dropType::equals)) {
			result.append("The view has no drop target for a drop of type ").append(dropType).append(".");
		} else {
			result.append("The object cannot be dropped here. No TL-Script based drop target accepts the drop");
			if (dropType != null) {
				result.append(" of type ").append(dropType);
			}
			result.append(".");
		}
		result.append(" Drop targets: ");
		result.append(targets.stream()
			.map(target -> target.getClass().getSimpleName() + " (" + typeOf.apply(target) + ")")
			.collect(Collectors.joining(", ", "[", "]")));
		result.append(". Dropped object: ").append(droppedObjects);
		result.append(". Drop position: ").append(dropPosition);
		return result.toString();
	}

	/** The parameters are the resolved values from the {@link DropAction}. */
	protected abstract void processDrop(ActionContext context, Object dropView, Object dropPosition, Object droppedObject);

}
