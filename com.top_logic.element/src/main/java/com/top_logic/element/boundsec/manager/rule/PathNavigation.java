/*
 * SPDX-FileCopyrightText: 2007 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec.manager.rule;

import java.io.IOException;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.element.boundsec.manager.I18NConstants;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.dob.meta.MOReference.HistoryType;
import com.top_logic.element.boundsec.manager.rule.config.PathElementConfig;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.cache.TLModelCacheService;
import com.top_logic.model.cache.TLModelOperations;
import com.top_logic.model.util.TLModelUtil;

/**
 * One node in a role rule path that navigates a {@link TLReference}.
 * 
 * @author <a href="mailto:tsa@top-logic.com">tsa</a>
 */
public class PathNavigation extends AbstractConfiguredInstance<PathElementConfig> implements PathElement {

    /** the meta attribute defining the content */
	private final TLReference _reference;

	private Set<TLStructuredTypePart> _relevantParts;

	/**
	 * The parts the value of {@link #getReference()} is computed from by its storage.
	 *
	 * @see #sourceParts(TLStructuredTypePart)
	 */
	private Set<TLStructuredTypePart> _sourceParts;
    
	/**
	 * Create a {@link PathNavigation}.
	 * 
	 * @param context
	 *        the {@link InstantiationContext} to create the new object in
	 * @param config
	 *        the configuration object to be used for instantiation
	 */
	public PathNavigation(InstantiationContext context, PathElementConfig config) {
		super(context, config);

		TLModelPart part = config.getAttribute().resolve();
		if (!(part instanceof TLReference reference)) {
			throw new ConfigurationError(I18NConstants.NOT_A_REFERENCE__PART.fill(part));
		}
		List<TLStructuredTypePart> untrackable = untrackableParts(reference);
		if (!untrackable.isEmpty()) {
			context.error("Path-navigation references attribute '"
					+ TLModelUtil.qualifiedName(part)
					+ "' that is derived (computed) in "
					+ untrackable.stream().map(TLModelUtil::qualifiedName).collect(Collectors.joining(", "))
					+ ". Derived attributes do not fire change notifications and cannot be tracked"
					+ " for role-rule invalidation.");
		}

		_sourceParts = concreteParts(reference)
			.filter(Predicate.not(TLStructuredTypePart::isDerived))
			.flatMap(PathNavigation::sourceParts)
			.collect(Collectors.toSet());
		_relevantParts = concreteParts(reference)
			.filter(Predicate.not(TLStructuredTypePart::isDerived))
			.collect(Collectors.toSet());
		_relevantParts.addAll(_sourceParts);
		_relevantParts.add(reference);
		_reference = reference;
	}

	/**
	 * The parts the value of the given part is computed from by its storage, transitively.
	 *
	 * <p>
	 * The value of a part with {@link AttributeWithFallbackStorage} is the value of its
	 * {@link AttributeWithFallbackStorage#getStorageAttr() storage attribute} or, if it
	 * {@link AttributeWithFallbackStorage#canInherit() can inherit}, of its
	 * {@link AttributeWithFallbackStorage#getFallbackAttr() fallback attribute}. A change of one of
	 * these parts changes the value of the given part without a change notification for it.
	 * </p>
	 */
	private static Stream<TLStructuredTypePart> sourceParts(TLStructuredTypePart part) {
		if (!(AttributeOperations.getStorageImplementation(part) instanceof AttributeWithFallbackStorage storage)) {
			return Stream.empty();
		}
		Stream<TLStructuredTypePart> direct = storage.canInherit()
			? Stream.of(storage.getStorageAttr(), storage.getFallbackAttr())
			: Stream.of(storage.getStorageAttr());
		return direct.flatMap(source -> Stream.concat(Stream.of(source), sourceParts(source)));
	}

	/**
	 * Whether a {@link PathNavigation} can navigate the given part.
	 *
	 * <p>
	 * A role rule navigating a part must be invalidated when the value of the part changes. This is
	 * not possible for a derived (computed) part, because it does not fire change notifications.
	 * An abstract part is derived, too (see {@link TLStructuredTypePart#isDerived()}), but has no
	 * values of its own: Its values are those of its concrete overrides. Therefore, the part is
	 * navigable, if neither the part itself nor any of its overrides is a concrete derived part.
	 * </p>
	 *
	 * @see #untrackableParts(TLStructuredTypePart)
	 */
	public static boolean isNavigable(TLStructuredTypePart part) {
		return untrackableParts(part).isEmpty();
	}

	/**
	 * The parts holding values of the given part that do not fire change notifications.
	 *
	 * @return The given part and its overrides that are derived (computed) but not abstract.
	 */
	public static List<TLStructuredTypePart> untrackableParts(TLStructuredTypePart part) {
		return concreteParts(part)
			.flatMap(concrete -> Stream.concat(Stream.of(concrete), sourceParts(concrete)))
			.filter(TLStructuredTypePart::isDerived)
			.distinct()
			.collect(Collectors.toList());
	}

	/**
	 * The given part and all its overrides that are not abstract, i.e. that hold values.
	 */
	private static Stream<TLStructuredTypePart> concreteParts(TLStructuredTypePart part) {
		TLModelOperations operations = TLModelCacheService.getOperations();
		return Stream.concat(Stream.of(part), operations.getOverrides(part).stream())
			.filter(Predicate.not(TLStructuredTypePart::isAbstract));
	}

	@Override
	public Collection<TLStructuredTypePart> getRelevantParts() {
		return _relevantParts;
	}
    
	/**
	 * The {@link TLReference} this step navigates.
	 *
	 * @see #isInverse()
	 */
	public TLReference getReference() {
		return _reference;
	}

	/**
	 * Whether {@link #getReference()} is navigated backwards.
	 *
	 * <p>
	 * A forward step reaches the values of the reference, a backwards step the objects referring to
	 * the base object through it. The type reached by a step is therefore the reference's target
	 * type in forward direction and its owner type in backwards direction.
	 * </p>
	 *
	 * @see PathElementConfig#isInverse()
	 */
	public boolean isInverse() {
		return getConfig().isInverse();
    }
    
	/**
	 * Whether this step is an anchor step: a backwards navigation of a reference holding historic
	 * versions only.
	 *
	 * <p>
	 * From a historic version, an anchor step leads to the current objects that refer to exactly
	 * this version. From a current object, an anchor step leads nowhere.
	 * </p>
	 */
	public boolean isAnchorStep() {
		return isInverse() && _reference.getHistoryType() == HistoryType.HISTORIC;
	}

	/**
	 * Whether the objects referring to an object through {@link #getReference()} can be found.
	 *
	 * @see #isBackwardsNavigable(TLReference)
	 */
	public boolean isBackwardsNavigable() {
		return isBackwardsNavigable(_reference);
	}

	/**
	 * Whether the objects referring to an object through the given reference can be found.
	 *
	 * <p>
	 * This is the case, if the reference and all its concrete overrides
	 * {@link TLReference#supportsReferers() support backwards navigation}.
	 * </p>
	 */
	public static boolean isBackwardsNavigable(TLReference reference) {
		return concreteParts(reference)
			.allMatch(part -> part instanceof TLReference concrete && concrete.supportsReferers());
	}

	@Override
	public Collection<? extends TLObject> getValues(TLObject base) {
		return getValues(base, true);
    }

	private Collection<? extends TLObject> getValues(TLObject base, boolean isForward) {
		Collection<? extends TLObject> result;
        
		if (isInverse() == isForward) {
			if (isForward && isAnchorStep()) {
				if (!RuleHistory.isHistoric(base) || !isBackwardsNavigable()) {
					// An anchor step is only defined from a historic version: from a current object,
					// the search would find the anchors referring to any version since the last
					// change of the object.
					return Collections.emptySet();
				}
			}
			result = base.tReferers(_reference);
		} else {
			Object value = base.tValue(_reference);
			if (value instanceof Collection) {
				@SuppressWarnings("unchecked")
				Collection<? extends TLObject> cast = (Collection<? extends TLObject>) value;
				result = cast;
			} else if (value != null) {
				result = Collections.singleton((TLObject) value);
			} else {
				result = Collections.emptySet();
			}
        }
		return result != null ? result : Collections.emptySet();
    }
    
	@Override
	public BaseObjects<? extends Collection<? extends TLObject>> getSources(TLObject destination) {
		return BaseObjects.of(getValues(destination, false));
    }

	@Override
	public BaseObjects<? extends Collection<? extends TLObject>> getPathBase(TLObject element,
			TLStructuredTypePart part, Supplier<?> partValue) {
		if (_sourceParts.contains(part)) {
			return BaseObjects.of(sourcePathBase(element, partValue));
		}
		Collection<? extends TLObject> baseElements;
		if (isInverse()) {
			@SuppressWarnings("unchecked")
			Collection<? extends TLObject> refValue =
				(Collection<? extends TLObject>) CollectionUtil.asCollection(partValue.get());
			baseElements = refValue;
		} else {
			baseElements = Collections.singleton(element);
		}
		return BaseObjects.of(baseElements);
	}

	/**
	 * The base objects of this step, when a {@link #sourceParts(TLStructuredTypePart) source part}
	 * of the given element changes.
	 *
	 * <p>
	 * In forward direction, this is the element itself, if it has the reference. In backwards
	 * direction, these are all objects the element may have referenced or may now reference through
	 * {@link #getReference()}: the changed values and the current values of all source parts. A
	 * change of the storage attribute can hide or uncover the fallback value, which is not part of
	 * the change.
	 * </p>
	 */
	private Collection<? extends TLObject> sourcePathBase(TLObject element, Supplier<?> partValue) {
		if (!TLModelUtil.isCompatibleInstance(_reference.getOwner(), element)) {
			return Collections.emptySet();
		}
		if (!isInverse()) {
			return Collections.singleton(element);
		}
		Set<TLObject> result = new HashSet<>();
		addObjects(result, partValue.get());
		for (TLStructuredTypePart source : _sourceParts) {
			if (TLModelUtil.isCompatibleInstance(source.getOwner(), element)) {
				addObjects(result, element.tValue(source));
			}
		}
		return result;
	}

	private static void addObjects(Set<TLObject> result, Object value) {
		for (Object entry : CollectionUtil.asCollection(value)) {
			if (entry instanceof TLObject obj) {
				result.add(obj);
			}
		}
	}

	@Override
	public void appendForTooltip(Appendable out) throws IOException {
		out.append("MA: ");
		out.append(TagUtil.encodeXML(TLModelUtil.qualifiedName(_reference)));
		out.append("; Inverse: ");
		out.append(String.valueOf(isInverse()));
	}
}
