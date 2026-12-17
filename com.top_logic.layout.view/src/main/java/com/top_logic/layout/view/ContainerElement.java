/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.layout.react.control.IReactControl;

/**
 * Base class for UIElements that hold a list of child elements.
 */
public abstract class ContainerElement implements UIElement {

	/**
	 * Configuration for {@link ContainerElement}.
	 */
	@TypeIcon("css:bi bi-bounding-box")
	public interface Config extends UIElement.Config {

		/** Configuration name for {@link #getChildren()}. */
		String CHILDREN = "children";

		/**
		 * The child elements.
		 *
		 * <p>
		 * Children are normally written directly using their own element tags (e.g.
		 * {@code <panel>}, {@code <table>}). The explicit {@code <child class="..."/>} entry tag
		 * additionally allows referencing an element implementation that has no own tag name.
		 * </p>
		 *
		 * @implNote Keyed by {@link UIElement.Config#ID} so that a same-path overlay can address
		 *           an element.
		 */
		@Key(UIElement.Config.ID)
		@Name(CHILDREN)
		@DefaultContainer
		@EntryTag("child")
		@TreeProperty
		@Options(fun = AllInAppImplementations.class)
		List<UIElement.Config> getChildren();
	}

	private final List<UIElement> _children;

	/**
	 * The {@link #childSegment(String, int) personalization segments} of the {@link #_children}, in
	 * the same order.
	 */
	private final List<String> _childSegments;

	/**
	 * Creates a new {@link ContainerElement} from configuration.
	 */
	@CalledByReflection
	protected ContainerElement(InstantiationContext context, Config config) {
		List<UIElement.Config> childConfigs = config.getChildren();
		_children = childConfigs.stream()
			.map(context::getInstance)
			.collect(Collectors.toList());
		_childSegments = new ArrayList<>(childConfigs.size());
		for (int i = 0; i < childConfigs.size(); i++) {
			_childSegments.add(childSegment(childConfigs.get(i).getId(), i));
		}
	}

	/**
	 * The segment by which a child extends the {@link ViewContext#getPersonalizationKey()
	 * personalization key} of its container.
	 *
	 * @param id
	 *        The {@link UIElement.Config#getId() id} of the child, {@code null} or empty for an
	 *        anonymous child.
	 * @param index
	 *        The position of the child in its container.
	 * @return The id of the child, or its index for an anonymous child.
	 */
	public static String childSegment(String id, int index) {
		return StringServices.isEmpty(id) ? Integer.toString(index) : id;
	}

	/**
	 * The child elements (shared, stateless).
	 */
	protected List<UIElement> getChildren() {
		return _children;
	}

	@Override
	public List<ChildGroup> getChildGroups() {
		return List.of(ChildGroup.elements(_children));
	}

	/**
	 * Creates controls for all children.
	 *
	 * <p>
	 * Each child is created with a {@link ViewContext} whose
	 * {@link ViewContext#getSlotPath() slot path} is extended by the child's index, so that
	 * sibling children have distinct positions in the slot routing tree, and whose
	 * {@link ViewContext#getPersonalizationKey() personalization key} is extended by the
	 * {@link #childSegment(String, int) segment} of the child, so that stateful elements in
	 * different children keep apart personalizations.
	 * </p>
	 */
	protected List<IReactControl> createChildControls(ViewContext context) {
		List<IReactControl> result = new ArrayList<>(_children.size());
		for (int i = 0; i < _children.size(); i++) {
			ViewContext childContext =
				context.childContext(_childSegments.get(i)).withChildSlotPath(Integer.toString(i));
			result.add(childContext.createControl(_children.get(i)));
		}
		return result;
	}
}
