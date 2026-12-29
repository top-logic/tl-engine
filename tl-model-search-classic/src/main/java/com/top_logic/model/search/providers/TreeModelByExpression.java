/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import static com.top_logic.basic.util.Utils.*;

import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.col.factory.CollectionFactory;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.layout.tree.component.TreeModelBuilder;
import com.top_logic.layout.tree.component.TreeModelBuilderBase;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.export.NoPreload;
import com.top_logic.model.export.PreloadOperation;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.util.model.ModelService;

/**
 * {@link TreeModelBuilder} that can be completely configured using model queries.
 * 
 * @author <a href="mailto:sfo@top-logic.com">sfo</a>
 */
@InApp
public class TreeModelByExpression<C extends TreeModelByExpression.Config<?>> extends
		TreeModelBuilderBase<Object, TreeModelByExpression.Config<?>> {

	/**
	 * Configuration options for {@link TreeModelByExpression}.
	 */
	@DisplayOrder({
		Config.MODEL_PREDICATE,
		Config.ROOT_NODE,
		Config.CHILDREN,
		Config.LEAF_PREDICATE,
		Config.NODE_PREDICATE,
		Config.PARENTS,
		Config.MODEL_QUERY,
		Config.TYPES_TO_OBSERVE,
		Config.NODES_TO_UPDATE,
		Config.FINITE,
	})
	public interface Config<I extends TreeModelByExpression<?>> extends TreeModelBuilderBase.Config<I> {

		/** Property name of {@link #getParents()}. */
		String PARENTS = "parents";

		/** Property name of {@link #getModelQuery()}. */
		String MODEL_QUERY = "modelQuery";

		/** Property name of {@link #getModelPredicate()}. */
		String MODEL_PREDICATE = "modelPredicate";

		/** Property name of {@link #getRootNode()}. */
		String ROOT_NODE = "rootNode";

		/** Property name of {@link #getChildren()}. */
		String CHILDREN = "children";

		/** Property name of {@link #getLeafPredicate()}. */
		String LEAF_PREDICATE = "leafPredicate";

		/** Property name of {@link #getNodePredicate()}. */
		String NODE_PREDICATE = "nodePredicate";

		/** Property name of {@link #getNodesToUpdate()}. */
		String NODES_TO_UPDATE = "nodesToUpdate";

		/** Property name of {@link #getTypesToObserve()}. */
		String TYPES_TO_OBSERVE = "typesToObserve";

		/**
		 * Function checking whether a given object is part of this tree.
		 *
		 * <p>
		 * When e.g. an object creation is observed, the new object is inserted into this tree, if
		 * the following holds: The {@link #getNodePredicate()} returns <code>true</code> for the
		 * new object. The root node of this tree can be reached by recursively calling
		 * {@link #getParents()} on the newly created object.
		 * </p>
		 *
		 * <p>
		 * The function receives a potential tree node as the first argument and the component model
		 * as the second. It is expected to return a Boolean result.
		 * </p>
		 *
		 * <p>
		 * Example: Accept only instances of a specific type as tree nodes:<br/>
		 * <code>node -&gt; model -&gt; $node.instanceOf(`my.module:MyType`)</code>
		 * </p>
		 *
		 * @see TreeModelByExpression#supportsNode(LayoutComponent, Object)
		 */
		@Name(NODE_PREDICATE)
		@ItemDefault(Expr.False.class)
		@NonNullable
		Expr getNodePredicate();

		/**
		 * Function checking whether a given node is a leaf node.
		 *
		 * <p>
		 * A leaf node is not further queried for {@link #getChildren()}. Visually there is no
		 * difference between a leaf node and a non leaf node that has no {@link #getChildren()}.
		 * </p>
		 *
		 * <p>
		 * The function receives a tree node as the first argument and the component model as the
		 * second. It is expected to return a Boolean result indicating whether the given node is a
		 * leaf.
		 * </p>
		 *
		 * <p>
		 * Example: Treat nodes with special type as leaves:<br/>
		 * <code>node -&gt; model -&gt; $node.instanceOf(`my.module:MyLeafType`)</code>
		 * </p>
		 *
		 * @see TreeModelByExpression#isLeaf(LayoutComponent, Object)
		 */
		@Name(LEAF_PREDICATE)
		@ItemDefault(Expr.False.class)
		@NonNullable
		Expr getLeafPredicate();

		/**
		 * Function resolving the children of a given object in this tree.
		 *
		 * <p>
		 * The function receives a tree node as first argument and the component model as second
		 * argument. As result, a list of children nodes of the given tree node is expected. A
		 * result of <code>null</code> or the empty list means that the given node is a leaf node.
		 * </p>
		 *
		 * <p>
		 * Example: Return the value of the <code>children</code> reference:<br/>
		 * <code>node -&gt; model -&gt; $node.get(`my.module:MyType#children`)</code>
		 * </p>
		 *
		 * @see TreeModelByExpression#getChildIterator(LayoutComponent, Object)
		 */
		@Name(CHILDREN)
		@Mandatory
		@NonNullable
		Expr getChildren();

		/**
		 * Mapping function that receives the component model and returns the root node of this
		 * tree.
		 *
		 * <p>
		 * The input component model was accepted by {@link #getModelPredicate()} before.
		 * </p>
		 *
		 * <p>
		 * The function receives the component model as its sole argument. The default identity
		 * function <code>model -&gt; $model</code> uses the component model directly as the tree
		 * root.
		 * </p>
		 *
		 * @see TreeModelByExpression#getModel(Object, LayoutComponent)
		 */
		@Name(ROOT_NODE)
		@FormattedDefault("model -> $model")
		@NonNullable
		Expr getRootNode();

		/**
		 * Predicate that decides whether a given object is a valid component model for this tree.
		 *
		 * <p>
		 * The function receives the candidate component model as its sole argument and is expected
		 * to return a boolean result. Only objects for which this predicate returns
		 * <code>true</code> are passed to {@link #getRootNode()} to compute the tree root. The
		 * default value <code>true</code> accepts every object as a valid model.
		 * </p>
		 *
		 * <p>
		 * Example: Accept only instances of a specific root type as component model:<br/>
		 * <code>model -&gt; $model.instanceof(`my.module:MyRootType`)</code>
		 * </p>
		 *
		 * @see TreeModelByExpression#supportsModel(Object, LayoutComponent)
		 */
		@Name(MODEL_PREDICATE)
		@ItemDefault(Expr.True.class)
		@NonNullable
		Expr getModelPredicate();

		/**
		 * Function retrieving a valid component model from an object for which
		 * {@link #getNodePredicate()} returns <code>true</code>.
		 * 
		 * <p>
		 * A valid component model is an object, for which {@link #getModelPredicate()} returns
		 * <code>true</code>.
		 * </p>
		 * 
		 * <p>
		 * The function receives the potential tree node as first argument and the current component
		 * model as second argument. The function is expected to return an object for which
		 * {@link #getModelPredicate()} returns <code>true</code>.
		 * </p>
		 * 
		 * @see TreeModelByExpression#retrieveModelFromNode(LayoutComponent, Object)
		 */
		@Name(MODEL_QUERY)
		@FormattedDefault("node -> model -> $model")
		@NonNullable
		Expr getModelQuery();

		/**
		 * Function resolving the parent node(s) in this tree.
		 *
		 * <p>
		 * As first argument the function takes an object for which {@link #getNodePredicate()}
		 * yields <code>true</code>. The component model is passed as second argument. The function
		 * must return a list of those nodes in this tree for which the given object is in the
		 * collection computed by {@link #getChildren()}. A single result is not required to be
		 * wrapped into a list. A result of <code>null</code> is interpreted as empty list.
		 * </p>
		 *
		 * <p>
		 * Example: Return the referrers of the <code>children</code> reference:<br/>
		 * <code>node -&gt; model -&gt; $node.referers(`my.module:MyType#children`)</code>
		 * </p>
		 *
		 * @see TreeModelByExpression#getParents(LayoutComponent, Object)
		 */
		@Name(PARENTS)
		@ItemDefault(Expr.Null.class)
		@NonNullable
		Expr getParents();

		/**
		 * Function computing the additional nodes to update if a given object changes.
		 *
		 * <p>
		 * In a tree, the direct parents and children of the corresponding nodes are updated by
		 * default.
		 * </p>
		 *
		 * <p>
		 * The function receives the changed business object as first argument and the current
		 * component model as second argument.
		 * </p>
		 *
		 * <p>
		 * Example: Also refresh all dependents when a node changes:<br/>
		 * <code>obj -&gt; model -&gt; $obj.get(`my.module:MyType#dependents`)</code>
		 * </p>
		 *
		 * @see TreeModelByExpression#getNodesToUpdate(LayoutComponent, Object)
		 */
		@Name(NODES_TO_UPDATE)
		@ItemDefault(Expr.Null.class)
		Expr getNodesToUpdate();

		/**
		 * Types whose instances are observed for changes.
		 *
		 * <p>
		 * When an instance of one of these types is created, modified, or deleted, the tree
		 * evaluates {@link #getNodesToUpdate()} for the changed object to determine which tree
		 * nodes must be refreshed. If left empty, no additional change-triggered updates are
		 * performed beyond the default parent/child refresh.
		 * </p>
		 *
		 * @see TreeModelByExpression#getTypesToObserve()
		 */
		@Name(TYPES_TO_OBSERVE)
		@Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
		List<TLModelPartRef> getTypesToObserve();

	}

	/**
	 * Creates a {@link TreeModelByExpression} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TreeModelByExpression(InstantiationContext context, C config) {
		super(context, config);
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		TLModel model = ModelService.getApplicationModel();

		_supportsNode = QueryExecutor.compile(kb, model, config.getNodePredicate());
		_isLeaf = QueryExecutor.compile(kb, model, config.getLeafPredicate());
		_children = QueryExecutor.compile(kb, model, config.getChildren());
		_getModel = QueryExecutor.compile(kb, model, config.getRootNode());
		_supportsModel = QueryExecutor.compile(kb, model, config.getModelPredicate());
		_retrieveModelFromNode = QueryExecutor.compile(kb, model, config.getModelQuery());
		_getParents = QueryExecutor.compile(kb, model, config.getParents());
		_nodesToUpdate = QueryExecutor.compile(kb, model, config.getNodesToUpdate());
		_typesToObserve = Set.copyOf(resolveTypes(context, config.getTypesToObserve()));
	}

	private final QueryExecutor _supportsNode;

	private final QueryExecutor _isLeaf;

	private final QueryExecutor _children;

	private final QueryExecutor _getModel;

	private final QueryExecutor _supportsModel;

	private final QueryExecutor _retrieveModelFromNode;

	private final QueryExecutor _getParents;

	private final QueryExecutor _nodesToUpdate;

	private final Set<TLStructuredType> _typesToObserve;

	private Set<TLStructuredType> resolveTypes(InstantiationContext context, List<TLModelPartRef> typeRefs) {
		if (typeRefs == null) {
			return Set.of();
		}
		Set<TLStructuredType> types = CollectionFactory.set();
		for (TLModelPartRef ref : typeRefs) {
			types.add(resolve(context, ref));
		}
		return types;
	}

	private TLClass resolve(InstantiationContext context, TLModelPartRef typeReference) {
		try {
			return typeReference.resolveClass();
		} catch (ConfigurationException exception) {
			context.error("Failed to resolve " + debug(typeReference) + ".", exception);
			return null;
		}
	}

	/**
	 * Evaluates the configured node check.
	 *
	 * <p>
	 * If the check reads a value the user must not read ({@link ReadDenied}), the node is not
	 * supported.
	 * </p>
	 */
	@Override
	public boolean supportsNode(LayoutComponent contextComponent, Object node) {
		return asBoolean(_supportsNode.executeOr(node, contextComponent.getModel(), false));
	}

	/**
	 * Evaluates the configured leaf check.
	 *
	 * <p>
	 * If the check reads a value the user must not read ({@link ReadDenied}), the node is a leaf, so
	 * that no children are requested for it.
	 * </p>
	 */
	@Override
	public boolean isLeaf(LayoutComponent contextComponent, Object node) {
		return asBoolean(_isLeaf.executeOr(node, contextComponent.getModel(), true));
	}

	@Override
	public Iterator<? extends Object> getChildIterator(LayoutComponent contextComponent, Object node) {
		// Note: The child nodes contain only those the current user is allowed to read, the executor
		// secures them (see QueryExecutor#executeWith(EvalContext, Args)). A forbidden node thereby
		// drops out of the tree together with its subtree.
		return SearchExpression.asCollection(_children.execute(node, contextComponent.getModel())).iterator();
	}

	@Override
	public Object getModel(Object businessModel, LayoutComponent aComponent) {
		return _getModel.execute(businessModel);
	}

	/**
	 * Evaluates the configured model check.
	 *
	 * <p>
	 * If the check reads a value the user must not read ({@link ReadDenied}), the model is not
	 * supported.
	 * </p>
	 */
	@Override
	public boolean supportsModel(Object aModel, LayoutComponent aComponent) {
		return asBoolean(_supportsModel.executeOr(aModel, false));
	}

	@Override
	public Object retrieveModelFromNode(LayoutComponent contextComponent, Object node) {
		return _retrieveModelFromNode.execute(node, contextComponent.getModel());
	}

	@Override
	public Collection<? extends Object> getParents(LayoutComponent contextComponent, Object node) {
		return SearchExpression.asCollection(_getParents.execute(node, contextComponent.getModel()));
	}

	@Override
	public PreloadOperation loadForExpansion() {
		return NoPreload.INSTANCE;
	}

	@Override
	public Collection<? extends Object> getNodesToUpdate(LayoutComponent contextComponent, Object businessObject) {
		return SearchExpression.asCollection(_nodesToUpdate.execute(businessObject, contextComponent.getModel()));
	}

	@Override
	public Set<TLStructuredType> getTypesToObserve() {
		return _typesToObserve;
	}

	private static boolean asBoolean(Object result) {
		if (result instanceof Boolean) {
			return ((Boolean) result).booleanValue();
		} else {
			return false;
		}
	}

}
