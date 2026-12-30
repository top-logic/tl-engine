/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form.constraint;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map.Entry;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.Utils;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.ex.UnknownTypeException;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.element.layout.meta.ContextTypePartNames;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.kbbased.storage.ColumnStorage;
import com.top_logic.element.meta.kbbased.storage.ForeignKeyStorage;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.SimpleQuery;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.table.provider.ColumnOptionLabelProvider;
import com.top_logic.layout.table.provider.ColumnOptionMapping;
import com.top_logic.model.StorageDetail;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLConstraints;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.annotate.util.ToConstraintMessage;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.util.Pointer;
import com.top_logic.model.util.TLModelUtil;

/**
 * {@link ConstraintCheck} ensuring that the value of the annotated attribute is unique among all
 * instances of the type declaring the constraint (including instances of subtypes).
 *
 * <p>
 * Additional attributes may participate in the constraint. In that case, the value of the
 * annotated attribute must be unique only among those objects that share the values of all
 * additional attributes. This expresses uniqueness within a scope: A name that must be unique
 * within its container declares the container reference as additional attribute.
 * </p>
 *
 * <p>
 * A subtype overriding the constrained attribute inherits the constraint and stays part of the
 * same uniqueness domain. Declaring the constraint on an override instead of on the attribute
 * definition narrows the domain to the instances of the overriding type: Those are then checked
 * against each other only. Declarations on sibling types accordingly constrain independent
 * uniqueness domains.
 * </p>
 *
 * <p>
 * An unset value participates in the constraint like any other value: At most one object may have
 * the empty (combination of) value(s).
 * </p>
 *
 * <p>
 * Uniqueness is checked among the objects alive in the current branch. Historic states are not
 * affected: A value freed by a deletion may be used again.
 * </p>
 *
 * <p>
 * In a form, the values are compared as saving the form leaves them: with the values entered for all
 * objects the form edits, new objects included, and with the stored values of all other objects. An
 * object the form deletes is ignored, and one the form moves belongs to its new container. Two objects may therefore swap their values, and a value
 * given up in one row can be used in another one. Of two objects of the form with the same value,
 * both violate the constraint.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@InApp
public class UniqueConstraint extends AbstractConfiguredInstance<UniqueConstraint.Config<?>>
		implements ConstraintCheck {

	/**
	 * Configuration options for {@link UniqueConstraint}.
	 *
	 * <p>
	 * A form reports a value that is used twice before it is saved, also among its new and changed
	 * objects: the values are compared as saving the form leaves them.
	 * </p>
	 */
	@TagName("unique")
	public interface Config<I extends UniqueConstraint> extends PolymorphicConfiguration<I> {

		/** @see #getAdditionalAttributes() */
		String ADDITIONAL_ATTRIBUTES = "additional-attributes";

		/**
		 * Names of additional attributes of the annotated type that participate in the uniqueness
		 * constraint.
		 *
		 * <p>
		 * If given, the value of the annotated attribute must be unique only among those objects
		 * that share the values of all these attributes. Each additional attribute must be a
		 * property or a to-one reference.
		 * </p>
		 */
		@Name(ADDITIONAL_ATTRIBUTES)
		@Format(CommaSeparatedStrings.class)
		@Options(fun = ContextTypePartNames.SingleValued.class, mapping = ColumnOptionMapping.class)
		@OptionLabels(value = ColumnOptionLabelProvider.class)
		List<String> getAdditionalAttributes();

		/**
		 * Whether a violation is reported as an error that prevents saving, or only as a warning
		 * displayed in the form.
		 */
		ConstraintType getType();

	}

	private final ConstraintType _type;

	/**
	 * Creates a {@link UniqueConstraint} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public UniqueConstraint(InstantiationContext context, Config<?> config) {
		super(context, config);

		_type = config.getType();
	}

	@Override
	public ConstraintType type() {
		return _type;
	}

	@Override
	public ResKey check(TLObject object, TLStructuredTypePart attribute) {
		TLObject conflict = findConflict(object, attribute);
		if (conflict == null) {
			return null;
		}
		return ToConstraintMessage.maskUndiscoverable(I18NConstants.ERROR_VALUE_NOT_UNIQUE__CONFLICT.fill(conflict));
	}

	@Override
	public void traceDependencies(TLObject object, TLStructuredTypePart attribute, Sink<Pointer> trace,
			OverlayLookup overlays) {
		TLStructuredType objectType = object.tType();
		for (String name : getConfig().getAdditionalAttributes()) {
			trace.add(Pointer.create(object, resolvePart(objectType, name)));
		}
		if (overlays == null) {
			return;
		}

		// Only an object of the edit can resolve the conflict by a change of its values.
		TLObject conflict;
		try (TracingScope scope = TracingScope.open(null, overlays)) {
			conflict = findEditedConflict(object, attribute, overlays);
		}
		if (conflict != null) {
			TLStructuredType conflictType = conflict.tType();
			trace.add(Pointer.create(conflict, resolvePart(conflictType, attribute.getName())));
			for (String name : getConfig().getAdditionalAttributes()) {
				trace.add(Pointer.create(conflict, resolvePart(conflictType, name)));
			}
		}
	}

	/**
	 * Searches for an object that collides with the given object on the constrained value
	 * combination.
	 *
	 * <p>
	 * The given object may be a transient form overlay providing the values currently entered. The
	 * persistent object being edited (if any) is excluded from the search. Objects created or
	 * modified in the current transaction are found with their pending values.
	 * </p>
	 *
	 * <p>
	 * Within a {@link TracingScope} with {@link TracingScope#getOverlays() overlays}, the objects of
	 * the edit are searched first, with the values entered for them.
	 * </p>
	 *
	 * @param object
	 *        The object being checked.
	 * @param attribute
	 *        The attribute carrying this constraint.
	 * @return A conflicting object, or <code>null</code> if the constrained value combination is
	 *         unique.
	 */
	public TLObject findConflict(TLObject object, TLStructuredTypePart attribute) {
		TracingScope scope = TracingScope.current();
		OverlayLookup overlays = scope == null ? null : scope.getOverlays();
		if (overlays != null) {
			TLObject conflict = findEditedConflict(object, attribute, overlays);
			if (conflict != null) {
				return conflict;
			}
		}
		return findStoredConflict(object, attribute, overlays);
	}

	/**
	 * Searches the objects of the given edit for one colliding with the given object.
	 *
	 * <p>
	 * No database access is required.
	 * </p>
	 */
	private TLObject findEditedConflict(TLObject object, TLStructuredTypePart attribute, OverlayLookup overlays) {
		String attributeName = attribute.getName();
		List<String> additionalNames = getConfig().getAdditionalAttributes();
		Object anchorValue = value(object, attributeName, overlays);
		List<Object> additionalValues = values(object, additionalNames, overlays);
		TLObject self = TLFormObjectBase.editedObject(object);

		Collection<Set<TLClass>> types =
			AttributeOperations.typesByTableName(declaringType(attribute)).values();
		for (TLObject candidate : overlays.getOverlays()) {
			if (candidate == object || !candidate.tValid()) {
				continue;
			}
			TLStructuredType candidateType = candidate.tType();
			if (types.stream().noneMatch(concreteTypes -> concreteTypes.contains(candidateType))) {
				continue;
			}
			if (TLFormObjectBase.editedObject(candidate).equals(self)) {
				continue;
			}
			if (matches(candidate, attributeName, anchorValue, additionalNames, additionalValues, overlays)
				&& !overlays.isDeleted(candidate)) {
				return candidate;
			}
		}
		return null;
	}

	/**
	 * Searches the stored objects for one colliding with the given object.
	 *
	 * @param overlays
	 *        The edit the check runs in, <code>null</code> for none.
	 */
	private TLObject findStoredConflict(TLObject object, TLStructuredTypePart attribute, OverlayLookup overlays) {
		TLClass declaringType = declaringType(attribute);
		String attributeName = attribute.getName();
		List<String> additionalNames = getConfig().getAdditionalAttributes();

		// Resolve all participating parts and read the anchor values against the concrete type of
		// the checked object. This is robust against attribute overrides: The constraint may be
		// declared (and therefore reached) through the base attribute, while the object is an
		// instance of a subtype that specializes the attribute.
		Object anchorValue = value(object, attributeName, overlays);
		List<Object> additionalValues = values(object, additionalNames, overlays);
		if (isNewObject(anchorValue) || additionalValues.stream().anyMatch(UniqueConstraint::isNewObject)) {
			// No stored object refers to an object that is not stored yet.
			return null;
		}

		TLObject self = TLFormObjectBase.editedObject(object);

		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		MORepository repository = kb.getMORepository();
		for (Entry<String, Set<TLClass>> tableEntry : AttributeOperations.typesByTableName(declaringType).entrySet()) {
			MOClass table;
			try {
				table = (MOClass) repository.getType(tableEntry.getKey());
			} catch (UnknownTypeException ex) {
				throw new ConfigurationError(
					"Undefined table '" + tableEntry.getKey() + "' for type '" + declaringType + "'.", ex);
			}

			SimpleQuery<TLObject> query =
				SimpleQuery.queryResolved(TLObject.class, table, candidateFilter(table, attribute, anchorValue));
			for (TLObject candidate : kb.compileSimpleQuery(query).search()) {
				if (!tableEntry.getValue().contains(candidate.tType())) {
					continue;
				}
				// The edited object must not be reported as conflict of itself. A transient overlay
				// is never returned by the query, so excluding its edited base object is enough.
				if (candidate.equals(self)) {
					continue;
				}
				// Saving an edit that deletes the candidate frees its value.
				if (matches(candidate, attributeName, anchorValue, additionalNames, additionalValues, overlays)
					&& !(overlays != null && overlays.isDeleted(candidate))) {
					return candidate;
				}
			}
		}
		return null;
	}

	/**
	 * Filter expression pre-selecting potentially conflicting rows of the given table.
	 *
	 * <p>
	 * If the constrained attribute is stored in a column of the table, the equality test is
	 * performed by the database. This covers both a primitive column and a foreign-key column of a
	 * to-one reference. Otherwise, all rows are retrieved and compared in memory by
	 * {@link #matches(TLObject, String, Object, List, List, OverlayLookup)}.
	 * </p>
	 */
	private Expression candidateFilter(MOClass table, TLStructuredTypePart attribute, Object anchorValue) {
		if (anchorValue == null) {
			return literal(Boolean.TRUE);
		}
		String storageAttribute = storageAttribute(table, attribute.getStorageImplementation());
		if (storageAttribute == null) {
			return literal(Boolean.TRUE);
		}
		MOAttribute column = table.getAttributeOrNull(storageAttribute);
		if (column == null) {
			return literal(Boolean.TRUE);
		}
		if (column instanceof MOReference) {
			if (anchorValue instanceof TLObject) {
				return eqBinary(reference((MOReference) column), literal(((TLObject) anchorValue).tHandle()));
			}
			return literal(Boolean.TRUE);
		}
		if (attribute.getType() instanceof TLPrimitive) {
			Object storageValue =
				((TLPrimitive) attribute.getType()).getStorageMapping().getStorageObject(anchorValue);
			if (storageValue != null) {
				return eqBinary(attribute(column), literal(storageValue));
			}
		}
		return literal(Boolean.TRUE);
	}

	/**
	 * The name of the storage column of the given storage implementation in the given table, or
	 * <code>null</code> if the value is not stored in a single column of its owner's table.
	 */
	private static String storageAttribute(MOClass table, StorageDetail storage) {
		if (storage instanceof ColumnStorage) {
			return ((ColumnStorage) storage).getStorageAttribute(table);
		}
		if (storage instanceof ForeignKeyStorage<?>) {
			return ((ForeignKeyStorage<?>) storage).getStorageAttribute();
		}
		return null;
	}

	private static boolean matches(TLObject candidate, String attributeName, Object anchorValue,
			List<String> additionalNames, List<Object> additionalValues, OverlayLookup overlays) {
		if (!Utils.equals(value(candidate, attributeName, overlays), anchorValue)) {
			return false;
		}
		for (int n = 0, cnt = additionalNames.size(); n < cnt; n++) {
			if (!Utils.equals(value(candidate, additionalNames.get(n), overlays), additionalValues.get(n))) {
				return false;
			}
		}
		return true;
	}

	private static boolean isNewObject(Object value) {
		return value instanceof TLObject object && object.tTransient();
	}

	private static List<Object> values(TLObject object, List<String> names, OverlayLookup overlays) {
		List<Object> result = new ArrayList<>(names.size());
		for (String name : names) {
			result.add(value(object, name, overlays));
		}
		return result;
	}

	/**
	 * The value of the given attribute as it is compared: a referenced object is represented by the
	 * object itself, not by the overlay it is edited through.
	 */
	private static Object value(TLObject object, String name, OverlayLookup overlays) {
		TLStructuredTypePart part = resolvePart(object.tType(), name);
		if (overlays != null && part instanceof TLReference reference && isContainerReference(reference)) {
			Pointer place = overlays.getPlaces().apply(object);
			if (place != null) {
				// The part itself does not find its new container before both are saved.
				return place.attribute().getDefinition() == reference.getOpposite().getDefinition() ? place.object() : null;
			}
			TLObject container = newContainer(object, reference, overlays);
			if (container != null) {
				return container;
			}
		}
		Object value = object.tValue(part);
		return value instanceof TLObject target ? TLFormObjectBase.editedObject(target) : value;
	}

	/**
	 * Whether the given reference points from a part to its container.
	 */
	private static boolean isContainerReference(TLReference reference) {
		if (!reference.isBackwards()) {
			return false;
		}
		TLReference composition = reference.getOpposite();
		return composition != null && composition.isComposite();
	}

	/**
	 * The container of a new object of the given edit, if the given
	 * {@link #isContainerReference(TLReference) container reference} is the one of the composition
	 * that receives the object.
	 *
	 * <p>
	 * The container refers to a new part only in its overlay, so that the part itself does not find
	 * its container through the reference before both are saved.
	 * </p>
	 */
	private static TLObject newContainer(TLObject object, TLReference reference, OverlayLookup overlays) {
		TLReference composition = reference.getOpposite();
		TLObject part = TLFormObjectBase.editedObject(object);
		if (!part.tTransient()) {
			return null;
		}
		TLObject container = part.tContainer();
		if (container == null) {
			return null;
		}
		container = TLFormObjectBase.editedObject(container);
		TLObject overlay = overlays.getExistingOverlay(container);
		TLObject current = overlay == null ? container : overlay;

		boolean declared = false;
		boolean otherComposition = false;
		for (TLStructuredTypePart candidate : container.tType().getAllParts()) {
			if (!(candidate instanceof TLReference other) || other.isDerived() || !other.isComposite()) {
				continue;
			}
			boolean holds = holds(current.tValue(other), part);
			if (other.getDefinition() == composition.getDefinition()) {
				if (holds) {
					return container;
				}
				declared = true;
			} else if (holds) {
				return null;
			} else if (TLModelUtil.isCompatibleType(other.getType(), part.tType())) {
				otherComposition = true;
			}
		}
		// A part that is not yet written to its container can only become a member of the
		// composition, unless there is another one accepting it.
		return declared && !otherComposition ? container : null;
	}

	private static boolean holds(Object value, TLObject part) {
		if (value instanceof Collection<?> collection) {
			for (Object element : collection) {
				if (holds(element, part)) {
					return true;
				}
			}
			return false;
		}
		return value instanceof TLObject object && TLFormObjectBase.editedObject(object) == part;
	}

	/**
	 * The type whose instance set the uniqueness spans: the type declaring the constraint.
	 *
	 * <p>
	 * The given attribute is the most specific definition of the constrained attribute visible in
	 * the checked object's type. That is not necessarily the attribute carrying the constraint,
	 * because an override inherits the constraints of the attribute it overrides. The search
	 * therefore starts at the attribute that declares the constraint, so that an override made for
	 * an unrelated reason does not silently shrink the uniqueness domain.
	 * </p>
	 */
	private static TLClass declaringType(TLStructuredTypePart attribute) {
		TLStructuredTypePart declaration = attribute;
		while (declaration.getAnnotationLocal(TLConstraints.class) == null) {
			TLStructuredTypePart overridden = overridden(declaration);
			if (overridden == null || overridden == declaration) {
				break;
			}
			declaration = overridden;
		}
		return (TLClass) declaration.getOwner();
	}

	/**
	 * The attribute that the given attribute overrides, or <code>null</code> if the given attribute
	 * is a definition.
	 */
	private static TLStructuredTypePart overridden(TLStructuredTypePart attribute) {
		if (!attribute.isOverride()) {
			return null;
		}
		TLStructuredType owner = attribute.getOwner();
		if (!(owner instanceof TLClass)) {
			return null;
		}
		String name = attribute.getName();
		for (TLClass generalization : ((TLClass) owner).getGeneralizations()) {
			TLStructuredTypePart result = generalization.getPart(name);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private static TLStructuredTypePart resolvePart(TLStructuredType type, String name) {
		TLStructuredTypePart part = type.getPart(name);
		if (part == null) {
			throw new ConfigurationError("Type '" + type + "' has no attribute '" + name
				+ "' referenced by a unique constraint.");
		}
		if (part.isMultiple()) {
			throw new ConfigurationError("To-many attribute '" + name + "' of type '" + type
				+ "' cannot participate in a unique constraint.");
		}
		return part;
	}

}
