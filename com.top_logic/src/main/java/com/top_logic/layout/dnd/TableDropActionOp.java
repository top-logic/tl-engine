/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.dnd;

import java.util.Collection;
import java.util.Optional;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.NullDefault;
import com.top_logic.basic.shared.collection.CollectionUtilShared;
import com.top_logic.layout.scripting.action.ApplicationAction;
import com.top_logic.layout.scripting.runtime.ActionContext;
import com.top_logic.layout.scripting.runtime.action.AbstractApplicationActionOp;
import com.top_logic.layout.scripting.runtime.action.ApplicationActionOp;
import com.top_logic.layout.table.TableData;
import com.top_logic.layout.table.dnd.BusinessObjectTableDrop;
import com.top_logic.layout.table.dnd.TableDropTarget;
import com.top_logic.layout.table.dnd.TableDropTarget.DropType;
import com.top_logic.layout.tree.model.TLTreeModelUtil;

/**
 * The {@link ApplicationActionOp} for dropping an object in a {@link TableData table}.
 * <p>
 * The drop handler has to be a {@link BusinessObjectTableDrop}.
 * </p>
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
public class TableDropActionOp extends DropActionOp<TableDropActionOp.TableDropAction> {

	/** {@link ApplicationAction} for the {@link TableDropActionOp}. */
	public interface TableDropAction extends DropActionOp.DropAction {

		/** Property name of {@link #getDropType()}. */
		String DROP_TYPE = "drop-type";

		@Override
		@ClassDefault(TableDropActionOp.class)
		Class<? extends AbstractApplicationActionOp<?>> getImplementationClass();

		/**
		 * The kind of the drop, i.e. whether the objects are dropped before a row or onto it.
		 * 
		 * <p>
		 * The drop is performed by the first {@link TableDropTarget} of this
		 * {@link TableDropTarget#getDropType() type} that accepts the dropped objects. If not given,
		 * it is performed by the first target of any type that accepts them.
		 * </p>
		 */
		@Name(DROP_TYPE)
		@Nullable
		@NullDefault
		DropType getDropType();

		/** @see #getDropType() */
		void setDropType(DropType dropType);

		/**
		 * Builds a {@link TableDropAction}.
		 * <p>
		 * See
		 * {@link DropActionOp.DropAction#fill(DropActionOp.DropAction, Object, DndData, Object)}
		 * for the other parameters.
		 * </p>
		 * 
		 * @param dropType
		 *        See: {@link #getDropType()}
		 */
		static TableDropAction create(TableData dropView, DndData dragData, Object dropPosition,
				DropType dropType) {
			TableDropAction action = TypedConfiguration.newConfigItem(TableDropAction.class);
			DropActionOp.DropAction.fill(action, dropView, dragData, dropPosition);
			action.setDropType(dropType);
			return action;
		}

	}

	/** {@link TypedConfiguration} constructor for {@link TableDropActionOp}. */
	public TableDropActionOp(InstantiationContext context, TableDropAction config) {
		super(context, config);
	}

	@Override
	protected void processDrop(ActionContext context, Object dropView, Object dropPosition, Object droppedObject) {
		TableData dropTable = (TableData) dropView;
		Collection<?> droppedObjects =
			TLTreeModelUtil.getInnerBusinessObjects(CollectionUtilShared.asList(droppedObject));

		DropType dropType = getConfig().getDropType();
		Optional<TableDropTarget> dropTarget = TableDropTarget.select(dropTable.getDropTargets(),
			type -> dropType == null || type == dropType,
			target -> target instanceof BusinessObjectTableDrop drop && drop.dropEnabled(dropTable)
				&& drop.canDrop(droppedObjects, dropPosition));
		if (dropTarget.isEmpty()) {
			fail(noDropTarget(dropTable.getDropTargets(), TableDropTarget::getDropType, dropType, droppedObjects,
				dropPosition));
		}
		((BusinessObjectTableDrop) dropTarget.get()).handleDrop(droppedObjects, dropPosition);
	}

}
