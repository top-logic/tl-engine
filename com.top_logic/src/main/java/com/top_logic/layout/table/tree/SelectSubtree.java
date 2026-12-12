/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table.tree;

import java.util.Collection;
import java.util.Map;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.col.Filter;
import com.top_logic.basic.col.filter.FilterFactory;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.func.IFunction2;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.ScriptFunction2;
import com.top_logic.layout.basic.contextmenu.component.factory.ContextMenuUtil;
import com.top_logic.layout.table.TableDataOwner;
import com.top_logic.layout.tree.model.TLTreeNode;
import com.top_logic.mig.html.SelectionModel;
import com.top_logic.mig.html.TreeSelectionModel;
import com.top_logic.mig.html.TreeSelectionModelFactory;
import com.top_logic.mig.html.TreeSelectionModel.NodeSelectionState;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.tool.boundsec.AbstractCommandHandler;
import com.top_logic.tool.boundsec.CommandGroupReference;
import com.top_logic.tool.boundsec.CommandHandler;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.tool.boundsec.HandlerResult;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.execution.ExecutabilityRule;
import com.top_logic.tool.execution.ExecutableState;

/**
 * {@link CommandHandler} selecting all nodes in the subtree.
 */
@InApp(classifiers = "context-menu")
public class SelectSubtree extends AbstractCommandHandler {

	/**
	 * Configuration options for {@link SelectSubtree}.
	 */
	public interface Config extends AbstractCommandHandler.Config {

		/** Name of the {@link #getFilter()} property. */
		String FILTER = "filter";

		/** Name of the {@link #getSubtreeFilter()} property. */
		String SUBTREE_FILTER = "subtree-filter";

		/** Name of the {@link #getLevelFilter()} property. */
		String LEVEL_FILTER = "level-filter";

		/** Name of the {@link #getLevels()} property. */
		String LEVELS = "levels";

		/**
		 * Whether the subtree is selected or deselected.
		 */
		@BooleanDefault(true)
		boolean getSelect();

		/**
		 * The number of tree levels to process.
		 * 
		 * <p>
		 * A value of <code>0</code> means "all levels".
		 * </p>
		 */
		@Name(LEVELS)
		int getLevels();

		/**
		 * An optional filter function to apply before selecting elements.
		 * 
		 * <p>
		 * The selection of only those elements is changed that are accepted by the specified filter
		 * function. If not given, the subtree selection filter of the tree table is used.
		 * </p>
		 * 
		 * <p>
		 * The filter function receives the element to select as first argument and the component's
		 * model as second argument:
		 * </p>
		 * 
		 * <pre>
		 * <code>element -> model -> true</code>
		 * </pre>
		 * 
		 * @see TreeSelectionModelFactory.SubtreeSelectionOptions#getSubtreeSelectionFilter()
		 */
		@Name(FILTER)
		ScriptFunction2<Boolean, Object, Object> getFilter();

		/**
		 * An optional function deciding whether the command descends into the children of an
		 * element.
		 * 
		 * <p>
		 * If the function does not return <code>true</code> for an element, the children of the
		 * element and their descendants are not changed. The element itself is handled according
		 * to {@link #getFilter()}.
		 * </p>
		 * 
		 * <p>
		 * If given, the function takes the place of the subtree selection stop of the tree table
		 * with the opposite meaning: the stop function of the table returns <code>true</code> for
		 * elements whose children are skipped, this function returns <code>true</code> for
		 * elements whose children are processed.
		 * </p>
		 * 
		 * <p>
		 * The function receives the element as first argument and the component's model as second
		 * argument:
		 * </p>
		 * 
		 * <pre>
		 * <code>element -> model -> true</code>
		 * </pre>
		 * 
		 * @see TreeSelectionModelFactory.SubtreeSelectionOptions#getSubtreeSelectionStop()
		 */
		@Name(SUBTREE_FILTER)
		ScriptFunction2<Boolean, Object, Object> getSubtreeFilter();

		/**
		 * An optional filter function that decides whether a node is counted as level.
		 * 
		 * <p>
		 * An element not accepted by the level filter does not count as separate level. In the
		 * subtree of those elements one additional level of elements is selected. Only relevant, if
		 * a level limit is given.
		 * </p>
		 * 
		 * <p>
		 * The filter function receives the element as first argument and the component's model as
		 * second argument:
		 * </p>
		 * 
		 * <pre>
		 * <code>element -> model -> true</code>
		 * </pre>
		 */
		@Name(LEVEL_FILTER)
		ScriptFunction2<Boolean, Object, Object> getLevelFilter();

		@Override
		@FormattedDefault(SimpleBoundCommandGroup.SYSTEM_NAME)
		CommandGroupReference getGroup();

		@Override
		@StringDefault("select")
		String getClique();
	}

	private static final ExecutableState NO_EXEC_FULL = ExecutableState.createDisabledState(I18NConstants.NO_EXEC_FULL);

	private static final ExecutableState NO_EXEC_NONE = ExecutableState.createDisabledState(I18NConstants.NO_EXEC_NONE);

	/**
	 * Well-known ID for the sub-tree select command in the {@link CommandHandlerFactory}.
	 */
	public static final String SELECT_SUBTREE_ID = "treeTableSelectSubtree";

	/**
	 * Well-known ID for the sub-tree deselect command in the {@link CommandHandlerFactory}.
	 */
	public static final String DESELECT_SUBTREE_ID = "treeTableDeselectSubtree";

	private final IFunction2<Boolean, Object, Object> _filter;

	private final IFunction2<Boolean, Object, Object> _subtreeFilter;

	private final IFunction2<Boolean, Object, Object> _levelFilter;

	/**
	 * Creates a {@link SelectSubtree}.
	 */
	public SelectSubtree(InstantiationContext context, Config config) {
		super(context, config);

		_filter = context.getInstance(config.getFilter());
		_subtreeFilter = context.getInstance(config.getSubtreeFilter());
		_levelFilter = context.getInstance(config.getLevelFilter());
	}

	@Override
	public HandlerResult handleCommand(DisplayContext aContext, LayoutComponent component, Object model,
			Map<String, Object> someArguments) {

		Object directTarget = someArguments.get(ContextMenuUtil.DIRECT_TARGET);

		if (component instanceof TableDataOwner table) {
			SelectionModel<Object> selectionModel = table.getTableData().getSelectionModel();
			if (selectionModel instanceof TreeSelectionModel<Object> treeSelection) {
				updateSubtree(treeSelection, directTarget, select(), levels(), _filter, _subtreeFilter, _levelFilter,
					component.getModel());
			}
		}

		return HandlerResult.DEFAULT_RESULT;
	}

	/**
	 * Updates the selection of the subtree of the given node.
	 * 
	 * <p>
	 * Without own options, the subtree is updated with the subtree selection filter and stop of the
	 * given {@link TreeSelectionModel}. A given filter, subtree filter or level limit takes the
	 * place of the corresponding setting of the selection model.
	 * </p>
	 * 
	 * @param treeSelection
	 *        The selection to update.
	 * @param node
	 *        The root node of the subtree to update.
	 * @param select
	 *        Whether to select or deselect.
	 * @param levels
	 *        The number of levels to update, <code>0</code> for all.
	 * @param filter
	 *        See {@link Config#getFilter()}, <code>null</code> for the filter of the selection
	 *        model.
	 * @param subtreeFilter
	 *        See {@link Config#getSubtreeFilter()}, <code>null</code> for the stop of the selection
	 *        model.
	 * @param levelFilter
	 *        See {@link Config#getLevelFilter()}, <code>null</code> for counting all nodes as
	 *        level.
	 * @param model
	 *        The model of the component passed to the functions.
	 */
	static void updateSubtree(TreeSelectionModel<Object> treeSelection, Object node, boolean select, int levels,
			IFunction2<Boolean, Object, Object> filter, IFunction2<Boolean, Object, Object> subtreeFilter,
			IFunction2<Boolean, Object, Object> levelFilter, Object model) {
		if (levels == 0 && filter == null && subtreeFilter == null) {
			treeSelection.setSelectedSubtree(node, select);
			return;
		}

		Filter<? super Object> effectiveFilter = filter == null
			? treeSelection.getSubtreeSelectionFilter()
			: element -> isTrue(filter.apply(businessObject(element), model));

		Filter<? super Object> effectiveStop = subtreeFilter == null
			? treeSelection.getSubtreeSelectionStop()
			: element -> !isTrue(subtreeFilter.apply(businessObject(element), model));
		if (levels > 0) {
			effectiveStop = FilterFactory.or(effectiveStop, levelStop(treeSelection, node, levels, levelFilter, model));
		}

		treeSelection.setSelectedSubtree(node, select, effectiveFilter, effectiveStop);
	}

	/**
	 * Filter accepting the nodes at the level limit, counted from the given start node.
	 */
	private static Filter<Object> levelStop(TreeSelectionModel<Object> treeSelection, Object start, int levels,
			IFunction2<Boolean, Object, Object> levelFilter, Object model) {
		Filter<Object> countsLevel = levelFilter == null
			? FilterFactory.trueFilter()
			: element -> isTrue(levelFilter.apply(businessObject(element), model));

		return element -> {
			if (!countsLevel.accept(element)) {
				return false;
			}
			int depth = 0;
			for (Object ancestor = element; !ancestor.equals(start);) {
				ancestor = treeSelection.getTreeModel().getParent(ancestor);
				if (ancestor == null) {
					break;
				}
				if (countsLevel.accept(ancestor)) {
					depth++;
				}
			}
			return depth >= levels;
		};
	}

	private static Object businessObject(Object node) {
		return ((TLTreeNode<?>) node).getBusinessObject();
	}

	private static boolean isTrue(Boolean value) {
		return Boolean.TRUE.equals(value);
	}

	/**
	 * The selection state to establish.
	 */
	protected boolean select() {
		// Note: Must not be cached, since the label depends on this property and that is accessed
		// by the super-constructor.
		return config().getSelect();
	}

	/**
	 * The number of selection levels.
	 */
	protected int levels() {
		return config().getLevels();
	}

	private Config config() {
		return (Config) getConfig();
	}

	@Override
	protected ExecutabilityRule intrinsicExecutability() {
		return (component, model, args) -> executableState(component, args.get(ContextMenuUtil.DIRECT_TARGET));
	}

	private ExecutableState executableState(LayoutComponent component, Object directTarget) {
		if (directTarget == null || directTarget instanceof Collection<?>) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}

		if (component instanceof TableDataOwner table) {
			SelectionModel<Object> selectionModel = table.getTableData().getSelectionModel();
			if (selectionModel instanceof TreeSelectionModel<Object> treeSelection) {
				if (levels() == 0 && treeSelection.getNodeSelectionState(directTarget) == disabledState()) {
					return select() ? NO_EXEC_FULL : NO_EXEC_NONE;
				}

				return ExecutableState.EXECUTABLE;
			}
		}

		return ExecutableState.NOT_EXEC_HIDDEN;
	}

	private NodeSelectionState disabledState() {
		return select() ? NodeSelectionState.FULL : NodeSelectionState.NONE;
	}

	@Override
	protected ResKey getDefaultI18NKey() {
		return select() ? I18NConstants.SELECT_SUBTREE : I18NConstants.DESELECT_SUBTREE;
	}

}
