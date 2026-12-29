/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.scripting.recorder.ref;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.top_logic.basic.config.equal.ConfigEquality;
import com.top_logic.layout.scripting.recorder.ref.TransientTLObjectNaming.Attribute;
import com.top_logic.layout.scripting.recorder.ref.TransientTLObjectNaming.Name;
import com.top_logic.layout.scripting.recorder.ref.value.ListNaming;
import com.top_logic.layout.scripting.recorder.ref.value.ListValue;
import com.top_logic.layout.scripting.recorder.ref.value.object.NamedModelRef;
import com.top_logic.layout.scripting.runtime.ActionContext;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.fallback.StorageWithFallback;

/**
 * Check whether an existing {@link TLObject#tTransient() transient} object is described by a
 * {@link TransientTLObjectNaming.Name}.
 * 
 * <p>
 * In contrast to {@link TransientTLObjectNaming#locateModel(ActionContext, Name)}, which creates a
 * new object from the description, this algorithm finds the described object among existing ones.
 * </p>
 * 
 * <p>
 * An object matches, if it has the same type and the same set of described attributes, and the
 * value of each attribute either has the recorded name, or is equal to the object the recorded name
 * resolves to. {@link Set} values are compared regardless of their order, nested transient objects
 * are compared by their description.
 * </p>
 */
public class TransientTLObjectMatcher {

	private final ActionContext _context;

	private final Name _name;

	private final Map<ModelName, Resolved> _resolved = new IdentityHashMap<>();

	private final List<Throwable> _problems = new ArrayList<>();

	/**
	 * Creates a {@link TransientTLObjectMatcher}.
	 *
	 * @param context
	 *        The context to resolve attribute values in.
	 * @param name
	 *        The description to compare objects with.
	 */
	public TransientTLObjectMatcher(ActionContext context, Name name) {
		_context = context;
		_name = name;
	}

	/**
	 * Whether the given object is described by the name.
	 * 
	 * <p>
	 * Must not be called within a {@link TransientTLObjectNaming#inNamingScope(java.util.function.Supplier)
	 * naming scope}.
	 * </p>
	 * 
	 * @param object
	 *        The object to test.
	 * @return Whether the description of the given object matches. If the only obstacle is a recorded
	 *         value that cannot be resolved, the result is <code>false</code> and the reason is added
	 *         to the {@link #getProblems()}.
	 */
	public boolean matches(Object object) {
		Name actualName = describe(object);
		if (actualName == null) {
			return false;
		}
		if (equalNames(_name, actualName)) {
			return true;
		}

		Goal goal = new ValueGoal(_name, object, null);
		if (new Search(false).solve(goal)) {
			return true;
		}
		Search lenient = new Search(true);
		if (lenient.solve(goal)) {
			_problems.addAll(lenient.getIgnored());
		}
		return false;
	}

	/**
	 * Reasons why recorded values could not be resolved, if this was the only obstacle for an object
	 * to {@link #matches(Object) match}.
	 */
	public List<Throwable> getProblems() {
		return _problems;
	}

	private static Name describe(Object object) {
		if (object instanceof TLObject tlObject && tlObject.tTransient()) {
			return TransientTLObjectNaming.forceBuildName(tlObject).getElse(null);
		}
		return null;
	}

	private static boolean equalNames(ModelName left, ModelName right) {
		return ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(left, right);
	}

	private Resolved resolve(ModelName name) {
		Resolved result = _resolved.get(name);
		if (result == null) {
			result = createResolved(name);
			_resolved.put(name, result);
		}
		return result;
	}

	private Resolved createResolved(ModelName name) {
		try {
			return new Resolved(_context.resolve(name), null);
		} catch (RuntimeException | AssertionError ex) {
			return new Resolved(null, ex);
		}
	}

	/** The model names of the entries, if the given name describes a collection. */
	@SuppressWarnings("deprecation")
	private static List<? extends ModelName> entries(ModelName name) {
		if (name instanceof ListNaming.Name list) {
			return list.getValues();
		}
		if (name instanceof ListValue list) {
			return list.getList();
		}
		return null;
	}

	@SuppressWarnings("deprecation")
	private static ModelName unwrap(ModelName name) {
		return name instanceof NamedModelRef ref ? ref.getModelName() : name;
	}

	private static boolean containsDescription(ModelName name) {
		ModelName inner = unwrap(name);
		if (inner instanceof Name) {
			return true;
		}
		List<? extends ModelName> entries = entries(inner);
		return entries != null && entries.stream().anyMatch(TransientTLObjectMatcher::containsDescription);
	}

	/**
	 * Result of resolving a recorded value.
	 */
	private record Resolved(Object value, Throwable problem) {
		// Pure data.
	}

	/**
	 * Element of a linked list of comparisons that must all succeed.
	 */
	private sealed interface Goal {
		// Marker interface.
	}

	/**
	 * Comparison of a single value.
	 * 
	 * @param recorded
	 *        The recorded name.
	 * @param actual
	 *        The value to compare with the recorded name.
	 * @param next
	 *        The comparisons to perform afterwards.
	 */
	private record ValueGoal(ModelName recorded, Object actual, Goal next) implements Goal {
		// Pure data.
	}

	/**
	 * Comparison of the entries of a {@link Set}.
	 * 
	 * @param recorded
	 *        The recorded names of the entries that have not been assigned yet.
	 * @param actual
	 *        The values that have not been assigned yet.
	 * @param next
	 *        The comparisons to perform afterwards.
	 */
	private record SetGoal(List<? extends ModelName> recorded, List<?> actual, Goal next) implements Goal {
		// Pure data.
	}

	/**
	 * Backtracking search for an assignment of the recorded descriptions to existing objects.
	 * 
	 * <p>
	 * Backtracking is required, because multiple transient objects in a {@link Set} may have equal
	 * descriptions, but are not exchangeable, if one of them is referenced from somewhere else.
	 * </p>
	 */
	private final class Search {

		private final boolean _ignoreUnresolvable;

		/** Objects by the {@link Name#getId() identifier} of their description. */
		private final Map<Integer, Object> _objectById = new HashMap<>();

		/** Objects that already have a description. */
		private final Set<Object> _described = Collections.newSetFromMap(new IdentityHashMap<>());

		private final List<Throwable> _ignored = new ArrayList<>();

		Search(boolean ignoreUnresolvable) {
			_ignoreUnresolvable = ignoreUnresolvable;
		}

		/** The problems that had to be ignored to find a solution. */
		List<Throwable> getIgnored() {
			return _ignored;
		}

		boolean solve(Goal goal) {
			if (goal == null) {
				return true;
			}
			if (goal instanceof SetGoal setGoal) {
				return solveSet(setGoal);
			}
			ValueGoal valueGoal = (ValueGoal) goal;
			ModelName recorded = unwrap(valueGoal.recorded());
			if (recorded instanceof Name description) {
				return solveObject(description, valueGoal.actual(), valueGoal.next());
			}
			if (containsDescription(recorded)) {
				return solveCollection(entries(recorded), valueGoal.actual(), valueGoal.next());
			}
			return matchesValue(recorded, null, valueGoal.actual()) && solve(valueGoal.next());
		}

		private boolean solveObject(Name description, Object actual, Goal next) {
			Integer reference = description.getRef();
			if (reference != null) {
				return actual != null && _objectById.get(reference) == actual && solve(next);
			}
			if (_described.contains(actual)) {
				// The object is described by another description.
				return false;
			}
			Name actualDescription = describe(actual);
			if (actualDescription == null
				|| !description.getType().qualifiedName().equals(actualDescription.getType().qualifiedName())) {
				return false;
			}
			Map<String, Attribute> recordedAttributes = description.getAttributes();
			Map<String, Attribute> actualAttributes = actualDescription.getAttributes();
			if (!recordedAttributes.keySet().equals(actualAttributes.keySet())) {
				return false;
			}

			List<ValueGoal> nested = new ArrayList<>();
			for (Attribute attribute : recordedAttributes.values()) {
				String attributeName = attribute.getName();
				TLObject actualObject = (TLObject) actual;
				TLStructuredTypePart part = actualObject.tType().getPartOrFail(attributeName);
				if (StorageWithFallback.isStorageDescribed(actualObject.tType(), part,
					recordedAttributes::containsKey)) {
					// The value is compared with the one of the storage attribute.
					continue;
				}
				ModelName recordedValue = unwrap(attribute.getValue());
				Object actualValue = StorageWithFallback.getStoredValue(actualObject, part);
				if (containsDescription(recordedValue)) {
					nested.add(new ValueGoal(recordedValue, actualValue, null));
				} else if (!matchesValue(recordedValue, actualAttributes.get(attributeName).getValue(), actualValue)) {
					return false;
				}
			}

			// Nested objects are processed in their recorded order before all pending comparisons:
			// The description of an object must be processed before all references to it.
			Goal goal = next;
			for (int n = nested.size() - 1; n >= 0; n--) {
				goal = new ValueGoal(nested.get(n).recorded(), nested.get(n).actual(), goal);
			}

			Integer id = description.getId();
			_described.add(actual);
			if (id != null) {
				_objectById.put(id, actual);
			}
			if (solve(goal)) {
				return true;
			}
			_described.remove(actual);
			if (id != null) {
				_objectById.remove(id);
			}
			return false;
		}

		private boolean solveCollection(List<? extends ModelName> recorded, Object value, Goal next) {
			if (!(value instanceof Collection<?> actual) || actual.size() != recorded.size()) {
				return false;
			}
			List<?> actualValues = new ArrayList<>(actual);
			if (actual instanceof Set<?>) {
				return solve(new SetGoal(recorded, actualValues, next));
			}
			Goal goal = next;
			for (int n = recorded.size() - 1; n >= 0; n--) {
				goal = new ValueGoal(recorded.get(n), actualValues.get(n), goal);
			}
			return solve(goal);
		}

		private boolean solveSet(SetGoal goal) {
			List<? extends ModelName> recorded = goal.recorded();
			if (recorded.isEmpty()) {
				return solve(goal.next());
			}
			List<? extends ModelName> remainingNames = recorded.subList(1, recorded.size());
			for (int n = 0; n < goal.actual().size(); n++) {
				List<Object> remaining = new ArrayList<>(goal.actual());
				Object candidate = remaining.remove(n);

				int ignoredBefore = _ignored.size();
				if (solve(new ValueGoal(recorded.get(0), candidate,
					new SetGoal(remainingNames, remaining, goal.next())))) {
					return true;
				}
				_ignored.subList(ignoredBefore, _ignored.size()).clear();
			}
			return false;
		}

		private boolean matchesValue(ModelName recorded, ModelName actualName, Object actual) {
			if (recorded == null) {
				return actual == null;
			}
			if (actualName != null && equalNames(recorded, unwrap(actualName))) {
				return true;
			}
			Resolved resolved = resolve(recorded);
			if (resolved.problem() != null) {
				if (_ignoreUnresolvable) {
					_ignored.add(resolved.problem());
				}
				return _ignoreUnresolvable;
			}
			return equalValues(resolved.value(), actual);
		}

		private boolean equalValues(Object resolved, Object actual) {
			if (resolved instanceof Collection<?> left && actual instanceof Collection<?> right) {
				if (actual instanceof Set<?>) {
					return left.size() == right.size() && new HashSet<>(left).equals(right);
				}
				return new ArrayList<>(left).equals(new ArrayList<>(right));
			}
			return Objects.equals(resolved, actual);
		}
	}

}
