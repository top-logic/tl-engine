/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form.validation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.col.Sink;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.form.constraint.ColumnSizeCheck;
import com.top_logic.element.meta.form.constraint.DynamicMandatoryConstraintCheck;
import com.top_logic.element.meta.form.constraint.MandatoryConstraintCheck;
import com.top_logic.element.meta.form.constraint.RangeConstraintCheck;
import com.top_logic.element.meta.form.constraint.SizeConstraintCheck;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DynamicVisibility;
import com.top_logic.model.annotate.ModeSelector;
import com.top_logic.model.annotate.TLConstraints;
import com.top_logic.model.annotate.TLRange;
import com.top_logic.model.annotate.TLSize;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.annotate.util.ConstraintCheck.ConstraintType;
import com.top_logic.model.annotate.util.ValueCountConstraintCheck;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.form.ConstraintValidationListener;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.form.ValidationResult;
import com.top_logic.model.util.Pointer;

/**
 * Central validation coordinator for a form.
 *
 * <p>
 * Manages all overlay objects and their constraints. Created by the view
 * component that renders the form.
 * </p>
 *
 * <p>
 * An overlay whose object was deleted - by another user, by a script - while it is registered has
 * nothing left to check: its values can neither be read nor stored. It stays registered until it is
 * {@link #removeOverlay(TLObject) removed}, but none of its constraints is evaluated, and it is
 * {@link #getValidation(TLObject, TLStructuredTypePart) free of errors}.
 * </p>
 */
public class FormValidationModel implements OverlayLookup {

	/** Map from persistent object to overlay (for edit overlays). */
	private final Map<TLObject, TLObject> _overlaysByEdited = new HashMap<>();

	/**
	 * All overlays including create overlays (which have no persistent base).
	 *
	 * @implNote An overlay shares the identity of the object it edits, so it compares
	 *           {@link Object#equals(Object) equal} to that object. Overlays must therefore be
	 *           looked up and removed by identity, not by equality - otherwise the edited object
	 *           would be mistaken for its own overlay.
	 */
	private final List<TLObject> _allOverlays = new ArrayList<>();

	/** All constraint entries, grouped by owning (object, attribute). */
	private final Map<PointerKey, List<ConstraintEntry>> _constraintsByOwner = new HashMap<>();

	/**
	 * Reverse dependency map: for each (object, attribute) that is read during
	 * a constraint check, which ConstraintEntries depend on it?
	 */
	private final Map<PointerKey, Set<ConstraintEntry>> _dependencyMap = new HashMap<>();

	/** Global listeners. */
	private final List<ConstraintValidationListener> _listeners = new ArrayList<>();

	/** Validation results per (object, attribute). */
	private final Map<PointerKey, ValidationResult> _validationResults = new HashMap<>();

	/**
	 * Registers an overlay and derives constraints from its type.
	 *
	 * @param overlay
	 *        The overlay object to add.
	 * @param editedBase
	 *        The persistent base object being edited, or {@code null} for create overlays.
	 */
	public void addOverlay(TLObject overlay, TLObject editedBase) {
		_allOverlays.add(overlay);
		if (editedBase != null) {
			_overlaysByEdited.put(editedBase, overlay);
		}
		if (!overlay.tValid()) {
			// The object is deleted, there is nothing to check.
			return;
		}
		deriveConstraints(overlay);
		validateAllFor(overlay);
	}

	/**
	 * Removes an overlay and cleans up constraints and dependencies.
	 */
	public void removeOverlay(TLObject overlay) {
		_allOverlays.removeIf(registered -> registered == overlay);
		_overlaysByEdited.values().removeIf(registered -> registered == overlay);

		// Remove all constraint entries owned by this overlay.
		List<ConstraintEntry> removed = new ArrayList<>();
		_constraintsByOwner.entrySet().removeIf(entry -> {
			if (entry.getValue().get(0).getObject() == overlay) {
				removed.addAll(entry.getValue());
				return true;
			}
			return false;
		});
		// Clean dependency map.
		for (ConstraintEntry entry : removed) {
			removeDependencies(entry);
		}

		// Clean validation results for this overlay.
		_validationResults.entrySet().removeIf(e -> e.getKey()._object == overlay);

		// Re-validate constraints that depended on this overlay.
		Set<ConstraintEntry> affected = findAffectedConstraints(overlay);
		revalidate(affected);
	}

	@Override
	public TLObject getExistingOverlay(TLObject object) {
		if (isRegistered(object)) {
			return object;
		}
		return _overlaysByEdited.get(object);
	}

	/**
	 * Whether the given object is one of the {@link #getOverlays() registered overlays}.
	 *
	 * @implNote Compares by identity, see {@link #_allOverlays}.
	 */
	private boolean isRegistered(TLObject object) {
		for (TLObject overlay : _allOverlays) {
			if (overlay == object) {
				return true;
			}
		}
		return false;
	}

	@Override
	public Iterable<? extends TLObject> getOverlays() {
		return _allOverlays;
	}

	/**
	 * Returns the validation result for the given overlay and attribute.
	 *
	 * @param attribute
	 *        The attribute of the type of the overlay, or one it overrides.
	 * @return {@link ValidationResult#VALID} for an overlay whose object was deleted.
	 */
	public ValidationResult getValidation(TLObject overlay, TLStructuredTypePart attribute) {
		if (!overlay.tValid()) {
			return ValidationResult.VALID;
		}
		ValidationResult result = _validationResults.get(new PointerKey(overlay, attribute));
		return result != null ? result : ValidationResult.VALID;
	}

	/**
	 * Whether all overlays are free of ERROR-type validation results.
	 */
	public boolean isValid() {
		for (TLObject overlay : _allOverlays) {
			if (!overlay.tValid()) {
				// The object is deleted, not even its type can be asked for.
				continue;
			}
			TLStructuredType type = (TLStructuredType) overlay.tType();
			if (type == null) continue;
			for (TLStructuredTypePart part : type.getAllParts()) {
				if (!getValidation(overlay, part).isValid()) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * Adds a global validation listener.
	 */
	public void addConstraintValidationListener(ConstraintValidationListener listener) {
		_listeners.add(listener);
	}

	/**
	 * Removes a previously added global validation listener.
	 */
	public void removeConstraintValidationListener(ConstraintValidationListener listener) {
		_listeners.remove(listener);
	}

	/**
	 * Called when a value changes on an overlay. Triggers re-validation of
	 * all constraints that depend on the changed attribute.
	 *
	 * @param overlay
	 *        The overlay whose value changed.
	 * @param attribute
	 *        The attribute whose value changed, as attribute of the type of the overlay or as one it
	 *        overrides.
	 */
	public void onValueChanged(TLObject overlay, TLStructuredTypePart attribute) {
		// Constraints that depend on this attribute (cross-field dependencies).
		Set<ConstraintEntry> toValidate = dependents(overlay, attribute);

		// Constraints owned by this attribute itself.
		PointerKey ownerKey = new PointerKey(overlay, attribute);
		List<ConstraintEntry> ownConstraints = _constraintsByOwner.get(ownerKey);
		if (ownConstraints != null) {
			toValidate.addAll(ownConstraints);
		}

		if (!toValidate.isEmpty()) {
			revalidate(toValidate);
		}
	}

	private void deriveConstraints(TLObject overlay) {
		TLStructuredType type = (TLStructuredType) overlay.tType();
		if (type == null) return;

		for (TLStructuredTypePart part : type.getAllParts()) {
			List<ConstraintEntry> entries = new ArrayList<>();

			// Mandatory check: as the mode of the attribute requires, where a mode selector
			// computes it.
			ModeSelector modeSelector = DynamicVisibility.modeSelector(part);
			if (modeSelector != null) {
				entries.add(new ConstraintEntry(new DynamicMandatoryConstraintCheck(modeSelector), overlay, part));
			} else if (part.isMandatory()) {
				entries.add(new ConstraintEntry(MandatoryConstraintCheck.INSTANCE, overlay, part));
			}

			// Size check from @TLSize.
			TLSize sizeAnnotation = part.getAnnotation(TLSize.class);
			if (sizeAnnotation != null) {
				int lower = AttributeOperations.getLowerBound(sizeAnnotation);
				int upper = AttributeOperations.getUpperBound(sizeAnnotation);
				if (lower > 0 || upper < Integer.MAX_VALUE) {
					entries.add(new ConstraintEntry(new SizeConstraintCheck(lower, upper), overlay, part));
				}
			}

			// Size of the database column requested by @WithDBColumns.
			if (ColumnSizeCheck.getMaxLength(type, part) < Integer.MAX_VALUE) {
				entries.add(new ConstraintEntry(ColumnSizeCheck.INSTANCE, overlay, part));
			}

			// Range check from @TLRange.
			TLRange rangeAnnotation = part.getAnnotation(TLRange.class);
			if (rangeAnnotation != null) {
				Double min = AttributeOperations.getMinimum(rangeAnnotation);
				Double max = AttributeOperations.getMaximum(rangeAnnotation);
				if (min != null || max != null) {
					entries.add(new ConstraintEntry(new RangeConstraintCheck(min, max), overlay, part));
				}
			}

			// Value count check from @TLValueCount.
			ValueCountConstraintCheck valueCountCheck = ValueCountConstraintCheck.forAttribute(part);
			if (valueCountCheck != null) {
				entries.add(new ConstraintEntry(valueCountCheck, overlay, part));
			}

			// Custom constraints from @TLConstraints.
			TLConstraints constraintsAnnotation = part.getAnnotation(TLConstraints.class);
			if (constraintsAnnotation != null) {
				for (var checkConfig : constraintsAnnotation.getConstraints()) {
					ConstraintCheck check = SimpleInstantiationContext
						.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(checkConfig);
					if (check != null) {
						entries.add(new ConstraintEntry(check, overlay, part));
					}
				}
			}

			if (!entries.isEmpty()) {
				_constraintsByOwner.put(new PointerKey(overlay, part), entries);
			}
		}
	}

	/**
	 * Re-runs all constraint checks of all overlays.
	 *
	 * <p>
	 * Stored results can be outdated when persistent data has changed after the value was entered,
	 * because checks are otherwise only re-run when a form value changes. Checks that consult
	 * persistent data (e.g. uniqueness) must therefore be re-evaluated before the form state is
	 * applied.
	 * </p>
	 */
	public void revalidateAll() {
		Set<ConstraintEntry> all = new HashSet<>();
		for (List<ConstraintEntry> entries : _constraintsByOwner.values()) {
			all.addAll(entries);
		}
		revalidate(all);
	}

	private void validateAllFor(TLObject overlay) {
		TLStructuredType type = (TLStructuredType) overlay.tType();
		if (type == null) return;

		Set<ConstraintEntry> all = new HashSet<>();
		for (TLStructuredTypePart part : type.getAllParts()) {
			List<ConstraintEntry> entries = _constraintsByOwner.get(new PointerKey(overlay, part));
			if (entries != null) {
				all.addAll(entries);
			}
		}
		revalidate(all);
	}

	/**
	 * Re-validates a set of constraint entries using a fixed-point loop.
	 *
	 * <p>
	 * An attribute of an object that was deleted becomes valid without being checked, so that an
	 * error reported before is withdrawn from the {@link ConstraintValidationListener}s.
	 * </p>
	 */
	private void revalidate(Set<ConstraintEntry> toCheck) {
		Set<ConstraintEntry> evaluated = new HashSet<>();
		Set<ConstraintEntry> current = toCheck;

		while (!current.isEmpty()) {
			Set<ConstraintEntry> next = new HashSet<>();

			// Group by (object, attribute) for aggregation.
			Map<PointerKey, List<ConstraintEntry>> grouped = new HashMap<>();
			for (ConstraintEntry entry : current) {
				if (evaluated.contains(entry)) continue;
				PointerKey key = new PointerKey(entry.getObject(), entry.getAttribute());
				grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(entry);
			}

			for (var groupEntry : grouped.entrySet()) {
				List<ConstraintEntry> entries = groupEntry.getValue();
				TLObject object = entries.get(0).getObject();
				TLStructuredTypePart attribute = entries.get(0).getAttribute();

				evaluated.addAll(entries);
				ValidationResult validationResult =
					object.tValid() ? check(entries) : ValidationResult.VALID;

				// Store result internally.
				PointerKey resultKey = new PointerKey(object, attribute);
				ValidationResult previous = _validationResults.put(resultKey, validationResult);
				if (previous == null) previous = ValidationResult.VALID;

				if (!validationResult.equals(previous)) {
					for (ConstraintValidationListener listener : _listeners) {
						listener.onValidationChanged(object, attribute, validationResult);
					}
					// Cascading: if result changed, check if any other constraints
					// depend on this (object, attribute) and haven't been evaluated yet.
					for (ConstraintEntry dep : dependents(object, attribute)) {
						if (!evaluated.contains(dep)) {
							next.add(dep);
						}
					}
				}
			}

			current = next;
		}
	}

	/**
	 * Runs the given checks of an attribute and records what they depend on.
	 *
	 * @param entries
	 *        The checks to run, all of them owned by the same attribute of the same object.
	 */
	private ValidationResult check(List<ConstraintEntry> entries) {
		List<ResKey> errors = new ArrayList<>();
		List<ResKey> warnings = new ArrayList<>();
		boolean mandatoryFailed = false;

		for (ConstraintEntry entry : entries) {
			// Mandatory short-circuit: skip further checks if mandatory failed.
			if (mandatoryFailed && !(entry.getCheck() instanceof MandatoryConstraintCheck)) {
				continue;
			}

			// Execute check.
			ResKey result = check(entry);

			// Trace dependencies.
			Set<Pointer> newDeps = traceDependencies(entry);
			updateDependencies(entry, newDeps);

			if (result != null) {
				if (entry.getType() == ConstraintType.ERROR) {
					errors.add(result);
					if (entry.getCheck() instanceof MandatoryConstraintCheck) {
						mandatoryFailed = true;
					}
				} else {
					warnings.add(result);
				}
			}
		}

		if (errors.isEmpty() && warnings.isEmpty()) {
			return ValidationResult.VALID;
		}
		return new ValidationResult(errors, warnings);
	}

	/**
	 * Executes the given check on the values entered in the form: an attribute of another edited
	 * object is read from the overlay of this object.
	 *
	 * @implNote The reads are not reported to a scope open outside: the result is announced to the
	 *           {@link ConstraintValidationListener}s, and what it depends on is recorded by
	 *           {@link #traceDependencies(ConstraintEntry)}.
	 */
	private ResKey check(ConstraintEntry entry) {
		try (TracingScope scope = TracingScope.open(null, this)) {
			return entry.getCheck().check(entry.getObject(), entry.getAttribute());
		}
	}

	/**
	 * The attribute values the given check depends on.
	 *
	 * <p>
	 * Besides the dependencies the check reports itself, a check of an attribute with a
	 * {@link StorageWithFallback} depends on the attributes the computation of its
	 * {@link StorageWithFallback#getFallbackValue(TLObject, TLStructuredTypePart) fallback value}
	 * reads: the checked value is the fallback value while no explicit value is set.
	 * </p>
	 *
	 * <p>
	 * A derived attribute is computed over an overlay by reading the overlay's base object (see
	 * {@link TracingScope#computeOnOverlay(TLObject, TLObject, TLStructuredTypePart)}),
	 * whereas a change is announced for the overlay. Each dependency is therefore recorded for the
	 * overlay of the object read.
	 * </p>
	 */
	private Set<Pointer> traceDependencies(ConstraintEntry entry) {
		Set<Pointer> deps = new HashSet<>();
		Sink<Pointer> trace = pointer -> deps.add(toOverlay(pointer));
		TLObject object = entry.getObject();
		TLStructuredTypePart attribute = entry.getAttribute();
		entry.getCheck().traceDependencies(object, attribute, trace, this);
		if (attribute.getStorageImplementation() instanceof StorageWithFallback fallback) {
			fallback.traceFallbackValue(object, attribute, trace, this);
		}
		return deps;
	}

	/**
	 * The given pointer, with its object replaced by its overlay, if there is one.
	 */
	private Pointer toOverlay(Pointer pointer) {
		TLObject overlay = getExistingOverlay(pointer.object());
		if (overlay == null || overlay == pointer.object()) {
			return pointer;
		}
		return Pointer.create(overlay, pointer.attribute());
	}

	private void updateDependencies(ConstraintEntry entry, Set<Pointer> newDeps) {
		// Remove old dependencies.
		removeDependencies(entry);

		// Add new dependencies.
		entry.setDependencies(newDeps);
		for (Pointer dep : newDeps) {
			PointerKey key = new PointerKey(dep.object(), dep.attribute());
			_dependencyMap.computeIfAbsent(key, k -> new HashSet<>()).add(entry);
		}
	}

	private void removeDependencies(ConstraintEntry entry) {
		for (Pointer dep : entry.getDependencies()) {
			PointerKey key = new PointerKey(dep.object(), dep.attribute());
			Set<ConstraintEntry> set = _dependencyMap.get(key);
			if (set != null) {
				set.remove(entry);
				if (set.isEmpty()) {
					_dependencyMap.remove(key);
				}
			}
		}
		entry.setDependencies(Collections.emptySet());
	}

	private Set<ConstraintEntry> findAffectedConstraints(TLObject overlay) {
		Set<ConstraintEntry> affected = new HashSet<>();
		if (!overlay.tValid()) {
			// The object is deleted: no value of it is read any more.
			return affected;
		}
		TLStructuredType type = (TLStructuredType) overlay.tType();
		if (type == null) return affected;

		for (TLStructuredTypePart part : type.getAllParts()) {
			affected.addAll(dependents(overlay, part));
		}
		return affected;
	}

	/**
	 * The constraints that depend on the value of the given attribute of the given overlay.
	 *
	 * <p>
	 * A constraint evaluated before the overlay was added depends on the edited object itself: its
	 * value is the one of the overlay since then.
	 * </p>
	 *
	 * @return A new modifiable set.
	 */
	private Set<ConstraintEntry> dependents(TLObject overlay, TLStructuredTypePart attribute) {
		Set<ConstraintEntry> result = new HashSet<>();
		addDependents(result, overlay, attribute);
		if (overlay instanceof TLFormObjectBase buffer && buffer.getEditedObject() != null) {
			addDependents(result, buffer.getEditedObject(), attribute);
		}
		return result;
	}

	private void addDependents(Set<ConstraintEntry> result, TLObject object, TLStructuredTypePart attribute) {
		Set<ConstraintEntry> entries = _dependencyMap.get(new PointerKey(object, attribute));
		if (entries != null) {
			result.addAll(entries);
		}
	}

	/**
	 * Hashable key for the value of an attribute of an object.
	 *
	 * <p>
	 * An attribute and its overrides share one value per object, so the key is the same for all of
	 * them.
	 * </p>
	 */
	private static class PointerKey {
		private final TLObject _object;

		/** The {@link TLStructuredTypePart#getDefinition() definition} of the attribute. */
		private final TLStructuredTypePart _definition;

		PointerKey(TLObject object, TLStructuredTypePart attribute) {
			_object = object;
			_definition = attribute.getDefinition();
		}

		@Override
		public boolean equals(Object obj) {
			if (!(obj instanceof PointerKey)) return false;
			PointerKey other = (PointerKey) obj;
			return _object == other._object && _definition.equals(other._definition);
		}

		@Override
		public int hashCode() {
			return System.identityHashCode(_object) * 31 + _definition.hashCode();
		}
	}
}
