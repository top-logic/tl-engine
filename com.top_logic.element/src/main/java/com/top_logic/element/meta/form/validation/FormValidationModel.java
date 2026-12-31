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
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;

import com.top_logic.basic.col.Sink;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.shared.collection.CollectionUtilShared;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.form.constraint.ColumnSizeCheck;
import com.top_logic.element.meta.form.constraint.DynamicMandatoryConstraintCheck;
import com.top_logic.element.meta.form.constraint.MandatoryConstraintCheck;
import com.top_logic.element.meta.form.constraint.RangeConstraintCheck;
import com.top_logic.element.meta.form.constraint.SizeConstraintCheck;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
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
import com.top_logic.model.form.definition.FormVisibility;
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
 *
 * <p>
 * The checks read the values of the whole edit: besides the registered overlays, the ones of the
 * {@link #addEdits(OverlayLookup) further edits} saved together with them, e.g. the parts edited in
 * a dialog that was confirmed and closed. Only registered overlays are checked and
 * {@link #getExistingOverlay(TLObject) found} from outside.
 * </p>
 *
 * <p>
 * A value is demanded for a mandatory attribute only where the user can enter one: not if the user has
 * no right to do so, and not if all {@link #addInputs(AttributeInputs) displays} of the attribute are
 * read-only. The check at commit reports such a value, if nothing else sets it.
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

	/** The object each of {@link #_allOverlays} edits, <code>null</code> for a create overlay. */
	private final Map<TLObject, TLObject> _editedByOverlay = new IdentityHashMap<>();

	/** See {@link #addEdits(OverlayLookup)}. */
	private final List<OverlayLookup> _edits = new ArrayList<>();

	/** See {@link #FormValidationModel(BiPredicate)}. */
	private final BiPredicate<TLObject, TLStructuredTypePart> _permitted;

	/** See {@link #addInputs(AttributeInputs)}. */
	private final List<AttributeInputs> _inputs = new ArrayList<>();

	/** All constraint entries, grouped by owning (object, attribute). */
	private final Map<PointerKey, List<ConstraintEntry>> _constraintsByOwner = new HashMap<>();

	/**
	 * Reverse dependency map: for each (object, attribute) that is read during
	 * a constraint check, which ConstraintEntries depend on it?
	 */
	private final Map<PointerKey, Set<ConstraintEntry>> _dependencyMap = new HashMap<>();

	/** Global listeners. */
	private final List<ConstraintValidationListener> _listeners = new ArrayList<>();

	/** The stored objects the edit moves into a composition, by the composition of the overlay. */
	private final Map<PointerKey, Set<TLObject>> _moved = new HashMap<>();

	/** Validation results per (object, attribute). */
	private final Map<PointerKey, ValidationResult> _validationResults = new HashMap<>();

	/**
	 * Creates a {@link FormValidationModel} for a user who may enter every value.
	 */
	public FormValidationModel() {
		this((object, part) -> true);
	}

	/**
	 * Creates a {@link FormValidationModel}.
	 *
	 * @param permitted
	 *        Whether the user has the right to enter a value for the given attribute of the given
	 *        overlay. When the answers may have changed, {@link #inputsChanged()} must be called.
	 */
	public FormValidationModel(BiPredicate<TLObject, TLStructuredTypePart> permitted) {
		_permitted = permitted;
	}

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
		_editedByOverlay.put(overlay, editedBase);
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
		TLObject editedBase = _editedByOverlay.remove(overlay);
		if (editedBase != null && _overlaysByEdited.get(editedBase) == overlay) {
			_overlaysByEdited.remove(editedBase);
			// An overlay edited in a dialog on top of the removed one shares its identity.
			for (TLObject other : _allOverlays) {
				TLObject otherBase = _editedByOverlay.get(other);
				if (editedBase.equals(otherBase)) {
					_overlaysByEdited.put(otherBase, other);
				}
			}
		}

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
		_moved.keySet().removeIf(key -> key._object == overlay);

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
		return _editedByOverlay.containsKey(object);
	}

	@Override
	public Iterable<? extends TLObject> getOverlays() {
		return _allOverlays;
	}

	@Override
	public boolean isDeleted(TLObject object) {
		for (OverlayLookup edits : _edits) {
			if (edits.isDeleted(object)) {
				return true;
			}
		}
		return false;
	}

	@Override
	public Function<TLObject, Pointer> getPlaces() {
		List<Function<TLObject, Pointer>> places = _edits.stream().map(OverlayLookup::getPlaces).toList();
		return object -> {
			for (Function<TLObject, Pointer> edits : places) {
				Pointer result = edits.apply(object);
				if (result != null) {
					return result;
				}
			}
			return null;
		};
	}

	/**
	 * Lets the checks see further objects edited and deleted by the edit this model validates, which
	 * are not {@link #addOverlay(TLObject, TLObject) registered} and therefore not checked
	 * themselves.
	 *
	 * <p>
	 * Where several overlays edit the same object, the checks see the innermost one: the overlay of a
	 * dialog, not the one of the row the dialog was opened from.
	 * </p>
	 *
	 * @param edits
	 *        The overlays to consider, and the source of the {@link #isDeleted(TLObject) deleted
	 *        objects}. Its contents may change; {@link #revalidateErrors()} announces changes
	 *        that may resolve a conflict.
	 *
	 * @see #removeEdits(OverlayLookup)
	 */
	public void addEdits(OverlayLookup edits) {
		_edits.add(edits);
	}

	/**
	 * Removes a lookup added by {@link #addEdits(OverlayLookup)}.
	 */
	public void removeEdits(OverlayLookup edits) {
		_edits.remove(edits);
	}

	/**
	 * Adds something displaying attributes of the registered overlays.
	 *
	 * <p>
	 * No value is demanded for a mandatory attribute that is displayed, but nowhere
	 * {@link AttributeInputs.Display#EDITABLE editable}. An attribute without any display stays
	 * demanded.
	 * </p>
	 *
	 * @param inputs
	 *        The display to ask. When its answers change, {@link #inputsChanged()} must be called.
	 *
	 * @see #removeInputs(AttributeInputs)
	 */
	public void addInputs(AttributeInputs inputs) {
		_inputs.add(inputs);
	}

	/**
	 * Removes a display added by {@link #addInputs(AttributeInputs)}.
	 */
	public void removeInputs(AttributeInputs inputs) {
		_inputs.remove(inputs);
	}

	/**
	 * Decides again which of the missing values are demanded, after the rights of the user or the
	 * displays of attributes changed.
	 */
	public void inputsChanged() {
		Set<ConstraintEntry> changed = new HashSet<>();
		for (List<ConstraintEntry> entries : _constraintsByOwner.values()) {
			addDemandChanged(changed, entries);
		}
		revalidateChanged(changed);
	}

	/**
	 * Like {@link #inputsChanged()} for a single attribute.
	 *
	 * @param overlay
	 *        The overlay whose attribute is displayed in another way.
	 * @param attribute
	 *        The attribute of the type of the overlay, or one it overrides.
	 */
	public void inputsChanged(TLObject overlay, TLStructuredTypePart attribute) {
		Set<ConstraintEntry> changed = new HashSet<>();
		addDemandChanged(changed, _constraintsByOwner.getOrDefault(new PointerKey(overlay, attribute), List.of()));
		revalidateChanged(changed);
	}

	private void addDemandChanged(Set<ConstraintEntry> result, List<ConstraintEntry> entries) {
		for (ConstraintEntry entry : entries) {
			if (entry.isMissing() && entry.getObject().tValid() && isDemanded(entry) != entry.isDemanded()) {
				result.add(entry);
			}
		}
	}

	private void revalidateChanged(Set<ConstraintEntry> changed) {
		if (!changed.isEmpty()) {
			revalidate(changed);
		}
	}

	/**
	 * Whether the user can enter the value the given mandatory check misses.
	 *
	 * @implNote The rights are decided for the stored values, and what they are computed from is no
	 *           dependency of a computation asking for a validation result.
	 */
	private boolean isDemanded(ConstraintEntry entry) {
		TLObject object = entry.getObject();
		TLStructuredTypePart attribute = entry.getAttribute();
		if (AttributeInputs.display(_inputs, object, attribute) == AttributeInputs.Display.READ_ONLY) {
			return false;
		}
		try (TracingScope scope = TracingScope.open(null, null)) {
			return _permitted.test(object, attribute);
		}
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
		if (attribute instanceof TLReference reference && reference.isComposite() && updateMoved(overlay, reference)) {
			// Values unique within a container are compared with those of other objects now.
			revalidateAll();
			return;
		}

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

	/**
	 * Updates the stored objects the edit moves into the given composition of the given overlay.
	 *
	 * @return Whether other objects than before are moved there.
	 */
	private boolean updateMoved(TLObject overlay, TLReference composition) {
		Set<TLObject> moved = new HashSet<>();
		Function<TLObject, Pointer> places = null;
		for (Object part : CollectionUtilShared.asCollection(overlay.tValid() ? overlay.tValue(composition) : null)) {
			if (part instanceof TLObject object && !TLFormObjectBase.editedObject(object).tTransient()) {
				if (places == null) {
					places = getPlaces();
				}
				if (places.apply(object) != null) {
					moved.add(TLFormObjectBase.editedObject(object));
				}
			}
		}
		PointerKey key = new PointerKey(overlay, composition);
		Set<TLObject> before = moved.isEmpty() ? _moved.remove(key) : _moved.put(key, moved);
		return !moved.equals(before == null ? Set.of() : before);
	}

	private void deriveConstraints(TLObject overlay) {
		TLStructuredType type = (TLStructuredType) overlay.tType();
		if (type == null) return;

		for (TLStructuredTypePart part : type.getAllParts()) {
			List<ConstraintEntry> entries = new ArrayList<>();

			// Mandatory check: follows the same rule as the field of the attribute. An attribute
			// displayed read-only or hidden requires no value here, since the user cannot enter one;
			// the check at commit reports it, if nothing else sets it. A derived attribute is never
			// mandatory, its other checks apply.
			ModeSelector modeSelector = DynamicVisibility.modeSelector(part);
			if (modeSelector != null) {
				entries.add(new ConstraintEntry(new DynamicMandatoryConstraintCheck(modeSelector), overlay, part));
			} else if (DynamicVisibility.isMandatory(FormVisibility.DEFAULT, overlay, part)) {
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

	/**
	 * Re-runs the checks of all attributes that currently report an error or a warning.
	 *
	 * <p>
	 * To be called when an object that is not registered was changed or deleted: only a check that
	 * failed can become valid by a deletion.
	 * </p>
	 */
	public void revalidateErrors() {
		Set<ConstraintEntry> failed = new HashSet<>();
		for (Map.Entry<PointerKey, ValidationResult> result : _validationResults.entrySet()) {
			if (!ValidationResult.VALID.equals(result.getValue())) {
				failed.addAll(_constraintsByOwner.getOrDefault(result.getKey(), List.of()));
			}
		}
		if (!failed.isEmpty()) {
			revalidate(failed);
		}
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
	 *
	 * <p>
	 * The checks of an attribute always run together, since they have a common result. A failed check
	 * that depends on the same attribute of another registered overlay is a conflict of both objects:
	 * the checks of the other one run as well, so that both report it. Each check runs at most once
	 * per call.
	 * </p>
	 */
	private void revalidate(Set<ConstraintEntry> toCheck) {
		Set<ConstraintEntry> evaluated = new HashSet<>();
		Set<ConstraintEntry> current = toCheck;
		OverlayLookup edits = new AllEdits();

		while (!current.isEmpty()) {
			Set<ConstraintEntry> next = new HashSet<>();

			// Group by (object, attribute) for aggregation.
			Map<PointerKey, List<ConstraintEntry>> grouped = new HashMap<>();
			for (ConstraintEntry entry : current) {
				if (evaluated.contains(entry)) continue;
				PointerKey key = new PointerKey(entry.getObject(), entry.getAttribute());
				List<ConstraintEntry> entries = _constraintsByOwner.get(key);
				if (entries != null) {
					grouped.put(key, entries);
				}
			}

			for (var groupEntry : grouped.entrySet()) {
				List<ConstraintEntry> entries = groupEntry.getValue();
				TLObject object = entries.get(0).getObject();
				TLStructuredTypePart attribute = entries.get(0).getAttribute();

				evaluated.addAll(entries);
				ValidationResult validationResult =
					object.tValid() ? check(entries, edits, next) : ValidationResult.VALID;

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

			next.removeAll(evaluated);
			current = next;
		}
	}

	/**
	 * Runs the given checks of an attribute and records what they depend on.
	 *
	 * @param entries
	 *        The checks to run, all of them owned by the same attribute of the same object.
	 * @param edits
	 *        The values the checks see.
	 * @param conflicting
	 *        Receives the checks of the objects a failed check conflicts with.
	 */
	private ValidationResult check(List<ConstraintEntry> entries, OverlayLookup edits,
			Set<ConstraintEntry> conflicting) {
		List<ResKey> errors = new ArrayList<>();
		List<ResKey> warnings = new ArrayList<>();
		boolean mandatoryFailed = false;

		for (ConstraintEntry entry : entries) {
			// Mandatory short-circuit: skip further checks if mandatory failed.
			if (mandatoryFailed && !(entry.getCheck() instanceof MandatoryConstraintCheck)) {
				continue;
			}

			// Execute check.
			ResKey result = check(entry, edits);
			if (entry.getCheck() instanceof MandatoryConstraintCheck) {
				boolean missing = result != null;
				boolean demanded = !missing || isDemanded(entry);
				entry.setMissing(missing, demanded);
				if (!demanded) {
					// Nor do the further checks ask for a value, e.g. for a minimum length.
					mandatoryFailed = true;
					result = null;
				}
			}

			// Trace dependencies.
			Set<Pointer> newDeps = traceDependencies(entry, edits);
			updateDependencies(entry, newDeps);

			if (result != null) {
				addConflicting(conflicting, entry);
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
	 * Adds the checks of the attribute of the given check in all other registered overlays the given
	 * check depends on.
	 */
	private void addConflicting(Set<ConstraintEntry> result, ConstraintEntry entry) {
		TLStructuredTypePart definition = entry.getAttribute().getDefinition();
		for (Pointer dependency : entry.getDependencies()) {
			if (dependency.object() != entry.getObject()
				&& dependency.attribute().getDefinition().equals(definition)) {
				List<ConstraintEntry> entries =
					_constraintsByOwner.get(new PointerKey(dependency.object(), dependency.attribute()));
				if (entries != null) {
					result.addAll(entries);
				}
			}
		}
	}

	/**
	 * Executes the given check on the values entered in the form: an attribute of another edited
	 * object is read from the overlay of this object.
	 *
	 * @implNote The reads are not reported to a scope open outside: the result is announced to the
	 *           {@link ConstraintValidationListener}s, and what it depends on is recorded by
	 *           {@link #traceDependencies(ConstraintEntry, OverlayLookup)}.
	 */
	private ResKey check(ConstraintEntry entry, OverlayLookup edits) {
		try (TracingScope scope = TracingScope.open(null, edits)) {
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
	private Set<Pointer> traceDependencies(ConstraintEntry entry, OverlayLookup edits) {
		Set<Pointer> deps = new HashSet<>();
		Sink<Pointer> trace = pointer -> deps.add(toOverlay(pointer, edits));
		TLObject object = entry.getObject();
		TLStructuredTypePart attribute = entry.getAttribute();
		entry.getCheck().traceDependencies(object, attribute, trace, edits);
		if (attribute.getStorageImplementation() instanceof StorageWithFallback fallback) {
			fallback.traceFallbackValue(object, attribute, trace, edits);
		}
		return deps;
	}

	/**
	 * The given pointer, with its object replaced by its overlay, if there is one.
	 */
	private static Pointer toOverlay(Pointer pointer, OverlayLookup edits) {
		TLObject overlay = edits.getExistingOverlay(pointer.object());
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
	 * The edit as the checks see it: the registered overlays and the ones of the
	 * {@link FormValidationModel#addEdits(OverlayLookup) further edits}, each edited object being
	 * represented by its innermost overlay.
	 *
	 * <p>
	 * The overlays are collected when first asked for; an instance is used for a single validation.
	 * </p>
	 */
	private final class AllEdits implements OverlayLookup {

		/** The innermost overlay by the object it finally edits. */
		private Map<TLObject, TLObject> _innermost;

		/** All overlays, compared by identity. */
		private Set<TLObject> _overlays;

		/** See {@link #getPlaces()}. */
		private Function<TLObject, Pointer> _places;

		AllEdits() {
			super();
		}

		@Override
		public TLObject getExistingOverlay(TLObject object) {
			collect();
			TLObject innermost = _innermost.get(TLFormObjectBase.editedObject(object));
			if (_overlays.contains(object) && !TLFormObjectBase.isOverlayOf(innermost, object)) {
				return object;
			}
			return innermost;
		}

		@Override
		public Iterable<? extends TLObject> getOverlays() {
			collect();
			return _innermost.values();
		}

		@Override
		public boolean isDeleted(TLObject object) {
			return FormValidationModel.this.isDeleted(object);
		}

		@Override
		public Function<TLObject, Pointer> getPlaces() {
			if (_places == null) {
				_places = FormValidationModel.this.getPlaces();
			}
			return _places;
		}

		private void collect() {
			if (_innermost != null) {
				return;
			}
			_innermost = new LinkedHashMap<>();
			_overlays = Collections.newSetFromMap(new IdentityHashMap<>());
			for (TLObject overlay : _allOverlays) {
				TLObject editedBase = _editedByOverlay.get(overlay);
				add(overlay, editedBase == null ? overlay : editedBase, true);
			}
			for (OverlayLookup edits : _edits) {
				for (TLObject overlay : edits.getOverlays()) {
					add(overlay, overlay, false);
				}
			}
		}

		private void add(TLObject overlay, TLObject edited, boolean registered) {
			if (!_overlays.add(overlay)) {
				return;
			}
			TLObject original = TLFormObjectBase.editedObject(edited);
			TLObject other = _innermost.get(original);
			if (other != null) {
				int inner = depth(overlay) - depth(other);
				if (inner < 0 || (inner == 0 && !registered)) {
					return;
				}
			}
			_innermost.put(original, overlay);
		}

		/** The number of overlays between the given one and the object finally edited. */
		private static int depth(TLObject overlay) {
			int result = 0;
			TLObject current = overlay;
			while (current instanceof TLFormObjectBase form && !form.isCreate() && form.getEditedObject() != null) {
				current = form.getEditedObject();
				result++;
			}
			return result;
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
