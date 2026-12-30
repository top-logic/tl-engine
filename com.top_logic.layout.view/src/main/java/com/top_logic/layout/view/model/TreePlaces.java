/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.table.Row;

/**
 * The {@link Row#key() keys} of the rows of a table displaying a tree: each node of the tree has a
 * key of its own, also where several nodes stand for the same business object.
 *
 * <p>
 * The key of a node is its business object, as long as no other node has that key. A further node
 * of the object is keyed by a token standing for its place in the tree. {@link #object(Object)}
 * answers the business object of either.
 * </p>
 *
 * <p>
 * A key outlives the node it was given to, since a change of the tree replaces nodes: a tree built
 * anew has other nodes, and an object that moves gets a node below its new parent. A node without
 * key takes over the key of a node of its object that is gone: the one that was at the same place,
 * below the same parent, otherwise any. So the key of an object that is displayed once stays the
 * same wherever the object goes, and with it all that is remembered by the key: the expansion of
 * the row, its selection and its inputs.
 * </p>
 */
public final class TreePlaces {

	/**
	 * A place in the tree a business object is displayed at, the key of a node whose object is not
	 * its key.
	 */
	private static final class Place {

		/** The place of the node above, {@code null} for the root. */
		private Place _parent;

		private Object _object;

		/** Whether the {@link #_object} is the key of the node at this place. */
		private boolean _keyedByObject;

		/** The node given this place last, {@code null} if it is known to be gone. */
		private DefaultTreeUINode _node;

		Place(Object object, boolean keyedByObject) {
			_object = object;
			_keyedByObject = keyedByObject;
		}

		Object object() {
			return _object;
		}

		Object key() {
			return _keyedByObject ? _object : this;
		}

		@Override
		public String toString() {
			return "Place(" + _object + ")";
		}
	}

	private final Supplier<DefaultTreeUINodeModel> _model;

	private final Place _root = new Place(null, false);

	private final Map<Object, List<Place>> _byObject = new HashMap<>();

	private Map<DefaultTreeUINode, Place> _byNode = new IdentityHashMap<>();

	/**
	 * Creates {@link TreePlaces}.
	 *
	 * @param model
	 *        The tree displayed now, which is another one after the tree was built anew.
	 */
	public TreePlaces(Supplier<DefaultTreeUINodeModel> model) {
		_model = model;
	}

	/**
	 * The business object of the node with the given key.
	 *
	 * @param key
	 *        A {@link #key(DefaultTreeUINode) key}. Any other object is returned as it is, so the
	 *        method can be applied to the keys of a table that displays no tree.
	 */
	public static Object object(Object key) {
		return key instanceof Place place ? place.object() : key;
	}

	/**
	 * The {@link #object(Object) business objects} of the nodes with the given keys.
	 */
	public static Set<Object> objects(Collection<?> keys) {
		Set<Object> result = new LinkedHashSet<>();
		for (Object key : keys) {
			result.add(object(key));
		}
		return result;
	}

	/**
	 * The key of the given node of the tree displayed now.
	 */
	public Object key(DefaultTreeUINode node) {
		if (!isDisplayed(node) || node.getParent() == null) {
			return node.getBusinessObject();
		}
		return place(node).key();
	}

	/**
	 * The keys of the given nodes.
	 */
	public List<Object> keys(Collection<DefaultTreeUINode> nodes) {
		List<Object> result = new ArrayList<>(nodes.size());
		for (DefaultTreeUINode node : nodes) {
			result.add(key(node));
		}
		return result;
	}

	/**
	 * The keys of the nodes above the given one from the top-level node down, without the root of the
	 * tree.
	 */
	public List<Object> ancestorKeys(DefaultTreeUINode node) {
		List<Object> result = new ArrayList<>();
		for (DefaultTreeUINode parent = node.getParent(); parent != null && parent.getParent() != null;
				parent = parent.getParent()) {
			result.add(0, key(parent));
		}
		return result;
	}

	/**
	 * The keys of all nodes standing for the given business object that were asked for their key.
	 */
	public List<Object> keysOf(Object businessObject) {
		List<Object> result = new ArrayList<>();
		for (Place place : places(businessObject)) {
			if (!isVacant(place)) {
				result.add(place.key());
			}
		}
		return result;
	}

	/**
	 * The node with the given key in the tree displayed now, {@code null} if there is none among the
	 * nodes whose child list was computed.
	 */
	public DefaultTreeUINode node(Object key) {
		if (key instanceof Place place) {
			return isVacant(place) ? null : place._node;
		}
		List<Place> places = places(key);
		for (Place place : places) {
			if (place._keyedByObject && !isVacant(place)) {
				return place._node;
			}
		}
		DefaultTreeUINodeModel model = _model.get();
		return places.isEmpty() && model != null ? TreeNodes.findComputedNode(model.getRoot(), key) : null;
	}

	/**
	 * Hands the keys of the nodes that are gone to the nodes that replace them, after the tree
	 * changed.
	 */
	public void update() {
		update(Function.identity());
	}

	/**
	 * Hands the keys of the nodes that are gone to the nodes that replace them, after the tree
	 * changed and objects were replaced by others.
	 *
	 * @param currentObject
	 *        Computes the object that took the place of a business object: the stored object of a
	 *        new one that was saved. An object that was not replaced is returned as it is.
	 */
	public void update(Function<Object, Object> currentObject) {
		replaceObjects(currentObject);

		List<DefaultTreeUINode> nodes = new ArrayList<>();
		DefaultTreeUINodeModel model = _model.get();
		if (model != null) {
			collectBelow(model.getRoot(), nodes);
		}

		Map<DefaultTreeUINode, Place> before = _byNode;
		_byNode = new IdentityHashMap<>();
		for (DefaultTreeUINode node : nodes) {
			Place place = before.remove(node);
			if (place != null) {
				_byNode.put(node, place);
			}
		}
		before.forEach((node, place) -> {
			if (place._node == node) {
				place._node = null;
			}
		});

		// First the nodes that are where a node of their object was before, so that no node that
		// moved takes the key of one that stayed.
		List<DefaultTreeUINode> moved = new ArrayList<>();
		for (DefaultTreeUINode node : nodes) {
			if (_byNode.containsKey(node)) {
				continue;
			}
			DefaultTreeUINode parentNode = node.getParent();
			Place parent = parentNode.getParent() == null ? _root : _byNode.get(parentNode);
			Place same = parent == null ? null : vacantPlace(node.getBusinessObject(), parent);
			if (same == null) {
				moved.add(node);
			} else {
				occupy(same, node, parent);
			}
		}
		for (DefaultTreeUINode node : moved) {
			place(node);
		}

		dropVanished();
	}

	/**
	 * Collects the nodes below the given one whose child list was computed, and their children, each
	 * node before the nodes below it.
	 */
	private static void collectBelow(DefaultTreeUINode node, List<DefaultTreeUINode> result) {
		if (!node.isInitialized()) {
			return;
		}
		for (DefaultTreeUINode child : node.getChildren()) {
			result.add(child);
			collectBelow(child, result);
		}
	}

	private void replaceObjects(Function<Object, Object> currentObject) {
		for (Object object : new ArrayList<>(_byObject.keySet())) {
			Object current = currentObject.apply(object);
			if (current == object) {
				continue;
			}
			List<Place> replaced = _byObject.remove(object);
			List<Place> places = _byObject.computeIfAbsent(current, x -> new ArrayList<>());
			for (Place place : replaced) {
				place._object = current;
				place._keyedByObject &= !isKey(places);
				places.add(place);
			}
		}
	}

	/**
	 * Forgets the places nothing is displayed at any more: the child list of the node above was
	 * computed and does not hold the object. A place below a node whose children were not computed
	 * yet is kept, since its object may still be there.
	 */
	private void dropVanished() {
		_byObject.values().removeIf(places -> {
			// The key of an object that comes back is the object again. Where the last one was
			// keyed otherwise, that place is kept for it.
			places.removeIf(place -> isVanished(place)
				&& (place._keyedByObject || places.size() > 1 || DeletedObjects.isDeleted(place.object())));
			return places.isEmpty();
		});
	}

	private boolean isVanished(Place place) {
		if (place == _root || place._node != null) {
			return false;
		}
		Place parent = place._parent;
		if (parent == _root) {
			DefaultTreeUINodeModel model = _model.get();
			return model == null || model.getRoot().isInitialized();
		}
		return parent._node != null ? parent._node.isInitialized() : isVanished(parent);
	}

	private Place place(DefaultTreeUINode node) {
		if (node.getParent() == null) {
			return _root;
		}
		Place known = _byNode.get(node);
		if (known != null) {
			return known;
		}
		Place parent = place(node.getParent());
		Object object = node.getBusinessObject();
		Place place = vacantPlace(object, parent);
		if (place == null) {
			place = vacantPlace(object, null);
		}
		if (place == null) {
			List<Place> places = _byObject.computeIfAbsent(object, x -> new ArrayList<>());
			place = new Place(object, !isKey(places));
			places.add(place);
		}
		occupy(place, node, parent);
		return place;
	}

	private void occupy(Place place, DefaultTreeUINode node, Place parent) {
		place._node = node;
		place._parent = parent;
		_byNode.put(node, place);
	}

	/**
	 * A place of the given object without node.
	 *
	 * @param parent
	 *        The place above, {@code null} for any.
	 */
	private Place vacantPlace(Object object, Place parent) {
		for (Place place : places(object)) {
			if ((parent == null || place._parent == parent) && isVacant(place)) {
				return place;
			}
		}
		return null;
	}

	private List<Place> places(Object object) {
		return _byObject.getOrDefault(object, List.of());
	}

	/** Whether the object of the given places is the key of one of them. */
	private static boolean isKey(List<Place> places) {
		return places.stream().anyMatch(place -> place._keyedByObject);
	}

	private boolean isVacant(Place place) {
		return place._node == null || !isDisplayed(place._node);
	}

	private boolean isDisplayed(DefaultTreeUINode node) {
		DefaultTreeUINodeModel model = _model.get();
		return model != null && TreeNodes.isBelow(node, model.getRoot());
	}

}
