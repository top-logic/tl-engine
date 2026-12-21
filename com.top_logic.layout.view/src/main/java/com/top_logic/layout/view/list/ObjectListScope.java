/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ItemFunction;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.ObservableRule;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

/**
 * Runtime scope of an {@link ObjectListElement}, reachable from within its templates via
 * {@link com.top_logic.layout.view.ViewContext#getScope(Class)}.
 *
 * <p>
 * Bundles the list's input channels with the configured link / remove functions, so that
 * {@link LinkElementAction} and {@link RemoveElementAction} placed anywhere in an item or
 * new-element template operate on the enclosing list without further configuration.
 * </p>
 */
public class ObjectListScope {

	private final List<ViewChannel> _inputs;

	/** The names of the {@link #_inputs}, as the link / remove functions see them. */
	private final List<String> _inputNames;

	private final ItemFunction _link;

	private final ItemFunction _remove;

	private Runnable _newElementReset;

	private ActionScope _accessScope = ActionScope.NONE;

	private ViewExecutabilityRule _linkAccess = ViewExecutabilityRule.ALWAYS_EXECUTABLE;

	private ViewExecutabilityRule _removeAccess = ViewExecutabilityRule.ALWAYS_EXECUTABLE;

	/**
	 * Creates an {@link ObjectListScope}.
	 *
	 * @param inputRefs
	 *        The inputs of the list, which name the values the link / remove functions see.
	 * @param inputs
	 *        The channels of the given inputs, in declaration order.
	 * @param link
	 *        The link function taking the values of the inputs and the element, or {@code null}
	 *        when the list has no link function configured.
	 * @param remove
	 *        The remove function taking the values of the inputs and the element, or {@code null}
	 *        when the list has no remove function configured.
	 */
	public ObjectListScope(List<InputRef> inputRefs, List<ViewChannel> inputs, ItemFunction link,
			ItemFunction remove) {
		_inputs = inputs;
		_inputNames = InputRef.names(inputRefs);
		_link = link;
		_remove = remove;
	}

	/**
	 * Installs the access checks of the list.
	 *
	 * @param scope
	 *        The names of the arguments the checks decide over: the inputs of the list followed by
	 *        the element, which is the default argument.
	 * @param linkAccess
	 *        The checks of linking an element, see {@link ObjectListElement.Config#getLinkAccess()}.
	 * @param removeAccess
	 *        The checks of removing an element, see
	 *        {@link ObjectListElement.Config#getRemoveAccess()}.
	 */
	public void initAccess(ActionScope scope, ViewExecutabilityRule linkAccess,
			ViewExecutabilityRule removeAccess) {
		_accessScope = scope;
		_linkAccess = linkAccess;
		_removeAccess = removeAccess;
	}

	/**
	 * The rule deciding whether the given element may be linked, see
	 * {@link ObjectListElement.Config#getLinkAccess()}.
	 *
	 * <p>
	 * The rule decides over the element given to {@link ViewExecutabilityRule#isExecutable(Object)}
	 * together with the current values of the inputs of the list, and reports a new value of an
	 * input as a change.
	 * </p>
	 */
	public ViewExecutabilityRule linkAccess() {
		return access(_linkAccess);
	}

	/**
	 * The rule deciding whether the given element may be removed, see
	 * {@link ObjectListElement.Config#getRemoveAccess()} and {@link #linkAccess()}.
	 */
	public ViewExecutabilityRule removeAccess() {
		return access(_removeAccess);
	}

	private ViewExecutabilityRule access(ViewExecutabilityRule checks) {
		if (checks == ViewExecutabilityRule.ALWAYS_EXECUTABLE) {
			return checks;
		}
		return new ElementAccess(checks);
	}

	/**
	 * Applies the access checks of the list to an element and the current values of the inputs.
	 */
	private final class ElementAccess implements ViewExecutabilityRule, ObservableRule {

		private final ViewExecutabilityRule _checks;

		ElementAccess(ViewExecutabilityRule checks) {
			_checks = checks;
		}

		@Override
		public ExecutableState isExecutable(Object element) {
			List<Object> values = new ArrayList<>(_inputs.size() + 1);
			for (ViewChannel input : _inputs) {
				values.add(DeletedObjects.withoutDeleted(input.get()));
			}
			values.add(element);
			return _checks.isExecutableFor(
				ActionArguments.of(_accessScope.names(), values, _accessScope.defaultName()));
		}

		@Override
		public Runnable observe(Runnable revalidate) {
			List<Registration> registrations = new ArrayList<>(_inputs.size());
			for (ViewChannel input : _inputs) {
				registrations.add(input.addListener((sender, oldValue, newValue) -> revalidate.run()));
			}
			Runnable checks = _checks instanceof ObservableRule observable ? observable.observe(revalidate) : null;
			return () -> {
				registrations.forEach(Registration::dispose);
				if (checks != null) {
					checks.run();
				}
			};
		}
	}

	/**
	 * Installs the callback that re-initializes the new-element channel with a fresh transient
	 * element.
	 *
	 * <p>
	 * Called by {@link ObjectListItems} once the new-element channel exists. Runs after a successful
	 * {@link #linkElement(Object)}, so the new-element template is ready for the next entry.
	 * </p>
	 *
	 * @param reset
	 *        The reset callback, or {@code null} when the list has no new-element template.
	 */
	void initNewElementReset(Runnable reset) {
		_newElementReset = reset;
	}

	/**
	 * Links the given element to the list's inputs by running the configured link function in a
	 * transaction.
	 *
	 * @param element
	 *        The element to link, typically the new-element template's transient object.
	 * @return The result of the link function.
	 *
	 * @throws TopLogicException
	 *         if an input of the list holds no value, so that there is no place the element could be
	 *         attached to.
	 *
	 * @see #resetNewElement()
	 */
	public Object linkElement(Object element) {
		if (_link == null) {
			throw new TopLogicException(I18NConstants.ERROR_NO_LINK_FUNCTION);
		}
		Object[] arguments = arguments(element);
		if (!AliveValues.complete(Arrays.asList(arguments).subList(0, _inputs.size()))) {
			throw new TopLogicException(I18NConstants.ERROR_MISSING_INPUT_VALUE);
		}
		return inTransaction(I18NConstants.ADDED_LIST_ELEMENT__ELEMENT.fill(label(element)),
			() -> _link.apply(inputValues(arguments), arguments[_inputs.size()]));
	}

	/**
	 * Re-initializes the new-element channel with a fresh transient element, so the new-element
	 * template is ready for the next entry.
	 */
	public void resetNewElement() {
		if (_newElementReset != null) {
			_newElementReset.run();
		}
	}

	/**
	 * Unlinks the given element from the list's inputs by running the configured remove function in
	 * a transaction.
	 *
	 * @param element
	 *        The element to remove.
	 * @return The result of the remove function.
	 */
	public Object removeElement(Object element) {
		if (_remove == null) {
			throw new TopLogicException(I18NConstants.ERROR_NO_REMOVE_FUNCTION);
		}
		Object[] arguments = arguments(element);
		return inTransaction(I18NConstants.REMOVED_LIST_ELEMENT__ELEMENT.fill(label(element)),
			() -> _remove.apply(inputValues(arguments), arguments[_inputs.size()]));
	}

	/**
	 * The arguments a function of the list is applied to: the current values of the inputs, in
	 * declaration order, and the element behind them.
	 */
	private Object[] arguments(Object element) {
		return AliveValues.alive(ChannelInputs.arguments(_inputs, element));
	}

	/**
	 * The values of the inputs among the given {@link #arguments(Object) arguments}.
	 */
	private InputValues inputValues(Object[] arguments) {
		return InputValues.of(_inputNames, Arrays.copyOf(arguments, _inputs.size()));
	}

	private static String label(Object element) {
		return MetaLabelProvider.INSTANCE.getLabel(element);
	}

	private static Object inTransaction(ResKey message, Supplier<Object> operation) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		Transaction tx = kb.beginTransaction(message);
		try {
			Object result = operation.get();
			tx.commit();
			return result;
		} finally {
			tx.rollback();
		}
	}

}
