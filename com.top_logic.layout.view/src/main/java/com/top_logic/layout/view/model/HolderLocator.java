/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;

/**
 * {@link NodeLocator} walking from an object up to the root of the tree over the objects holding
 * it.
 *
 * @see NodeLocator#byParents(Function)
 */
final class HolderLocator implements NodeLocator {

	private final Function<Object, Object> _parentFunction;

	/**
	 * Creates a {@link HolderLocator}.
	 *
	 * @param parentFunction
	 *        See {@link NodeLocator#byParents(Function)}.
	 */
	HolderLocator(Function<Object, Object> parentFunction) {
		_parentFunction = parentFunction;
	}

	/**
	 * What holds the given object: the elements of the collection the given function yields, or the
	 * single object it yields.
	 *
	 * @param parentFunction
	 *        See {@link NodeLocator#byParents(Function)}.
	 * @return The holders in their order, without <code>null</code>.
	 */
	static List<Object> holders(Function<Object, Object> parentFunction, Object businessObject) {
		Object result = parentFunction.apply(businessObject);
		List<Object> holders = new ArrayList<>();
		for (Object holder : result instanceof Collection<?> several ? several : Collections.singletonList(result)) {
			if (holder != null) {
				holders.add(holder);
			}
		}
		return holders;
	}

	@Override
	public DefaultTreeUINode locate(DefaultTreeUINode root, Object businessObject) {
		Map<Object, List<Object>> holders = new HashMap<>();
		while (true) {
			List<Object> chain = chain(root.getBusinessObject(), businessObject, holders);
			if (chain == null) {
				return null;
			}
			DefaultTreeUINode node = descend(root, chain, holders);
			if (node != null) {
				return node;
			}
			// A holder was dropped, since its child list does not hold what is said to hang in it.
		}
	}

	/**
	 * The objects from the given one up to, but not including, the root object, each held by the next
	 * one.
	 *
	 * <p>
	 * The holders of an object are tried in their order. An object is visited once, so the search
	 * ends where objects hold each other, and does not follow the ways to the root through an
	 * object with many places one by one.
	 * </p>
	 *
	 * @param holders
	 *        The holders of the objects asked for so far, to which those of the objects visited are
	 *        added.
	 * @return The chain, empty for the root object itself, <code>null</code> if none reaches the root
	 *         object.
	 */
	private List<Object> chain(Object rootObject, Object businessObject, Map<Object, List<Object>> holders) {
		List<Object> chain = new ArrayList<>();
		if (Objects.equals(businessObject, rootObject)) {
			return chain;
		}
		if (businessObject == null) {
			return null;
		}

		Set<Object> visited = new HashSet<>();
		// The holders left to try for each object of the chain.
		List<Iterator<Object>> untried = new ArrayList<>();
		Object next = businessObject;
		while (true) {
			if (visited.add(next)) {
				chain.add(next);
				untried.add(holders.computeIfAbsent(next, x -> holders(_parentFunction, x)).iterator());
			}
			while (!untried.get(untried.size() - 1).hasNext()) {
				chain.remove(chain.size() - 1);
				untried.remove(untried.size() - 1);
				if (untried.isEmpty()) {
					return null;
				}
			}
			next = untried.get(untried.size() - 1).next();
			if (Objects.equals(next, rootObject)) {
				return chain;
			}
		}
	}

	/**
	 * The node at the end of the given chain, <code>null</code> if a child list does not hold what
	 * the chain says it holds. The refuted holder is dropped from the given ones.
	 */
	private static DefaultTreeUINode descend(DefaultTreeUINode root, List<Object> chain,
			Map<Object, List<Object>> holders) {
		DefaultTreeUINode node = root;
		for (int n = chain.size() - 1; n >= 0; n--) {
			Object object = chain.get(n);
			DefaultTreeUINode child = childFor(node, object);
			if (child == null) {
				Object refuted = node.getBusinessObject();
				holders.get(object).removeIf(holder -> Objects.equals(holder, refuted));
				return null;
			}
			node = child;
		}
		return node;
	}

	/**
	 * The child of the given node standing for the given business object, {@code null} where the
	 * child list computed for the node holds no such object.
	 */
	private static DefaultTreeUINode childFor(DefaultTreeUINode node, Object businessObject) {
		for (DefaultTreeUINode child : node.getChildren()) {
			if (Objects.equals(child.getBusinessObject(), businessObject)) {
				return child;
			}
		}
		return null;
	}

}
