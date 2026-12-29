/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.element.meta.kbbased.storage.ReverseStorage;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.cache.TLModelCacheService;
import com.top_logic.model.cache.TLModelOperations;
import com.top_logic.model.export.ConcatenatedPreloadContribution;
import com.top_logic.model.export.PreloadContext;
import com.top_logic.model.export.PreloadContribution;
import com.top_logic.model.export.PreloadOperation;

/**
 * {@link PreloadOperation} for an attribute whose storage depends on the type of the object.
 *
 * <p>
 * A type can override an attribute with another storage. Each object is preloaded with the storage
 * its own type uses. Objects of different types that are preloaded in the same way are loaded
 * together.
 * </p>
 *
 * <p>
 * This is internal to the engine. An application preloads attributes with
 * {@link MetaElementUtil#preloadAttribute(PreloadContext, Collection, TLStructuredTypePart)} and
 * {@link MetaElementUtil#reversePreloadAttribute(PreloadContext, Collection, TLStructuredTypePart)}.
 * </p>
 */
@FrameworkInternal
public final class AttributePreload implements PreloadOperation {

	private final TLStructuredTypePart _attribute;

	private final boolean _reverse;

	private AttributePreload(TLStructuredTypePart attribute, boolean reverse) {
		_attribute = attribute;
		_reverse = reverse;
	}

	/**
	 * The preload of the values of the given attribute, for objects of all types that have it.
	 *
	 * <p>
	 * If no type overrides the attribute, this is the {@link StorageImplementation#getPreload()
	 * preload of its storage}.
	 * </p>
	 */
	public static PreloadContribution preload(TLStructuredTypePart attribute) {
		// An override is also used for objects of the other types that have the attribute.
		return create(attribute, attribute.getDefinition(), false);
	}

	/**
	 * The preload of the objects referring to given objects through the given attribute.
	 *
	 * @see StorageImplementation#getReversePreload()
	 * @see TLObject#tReferers(TLReference)
	 */
	public static PreloadContribution reversePreload(TLStructuredTypePart attribute) {
		return create(attribute, attribute, true);
	}

	private static PreloadContribution create(TLStructuredTypePart attribute, TLStructuredTypePart key,
			boolean reverse) {
		Collector collector = new Collector(null);
		collector.add(attribute, reverse);
		return collector.dependsOnType() ? new AttributePreload(key, reverse) : collector.toContribution();
	}

	@Override
	public void prepare(PreloadContext context, Collection<?> baseObjects) {
		Map<TLStructuredType, List<Object>> objectsByType = new LinkedHashMap<>();
		for (Object baseObject : baseObjects) {
			if (!(baseObject instanceof TLObject object) || !PreloadOperation.canFetch(object)) {
				continue;
			}
			TLStructuredType type = object.tType();
			if (type != null) {
				objectsByType.computeIfAbsent(type, x -> new ArrayList<>()).add(object);
			}
		}

		Map<PreloadOperation, Set<Object>> objectsByOperation = new LinkedHashMap<>();
		objectsByType.forEach((type, objects) -> {
			Collector collector = new Collector(type);
			collector.add(_attribute, _reverse);
			collector.toContribution().contribute(
				operation -> objectsByOperation.computeIfAbsent(operation, x -> new LinkedHashSet<>()).addAll(objects));
		});

		objectsByOperation.forEach((operation, objects) -> operation.prepare(context, objects));
	}

	@Override
	public int hashCode() {
		return Objects.hash(_attribute, _reverse);
	}

	@Override
	public boolean equals(Object obj) {
		return obj instanceof AttributePreload other && _reverse == other._reverse
			&& _attribute.equals(other._attribute);
	}

	/**
	 * Collects the preloads of the attributes that supply the value of an attribute.
	 *
	 * <p>
	 * An attribute with {@link AttributeWithFallbackStorage fallback} is resolved to its storage
	 * attribute and its fallback attribute, a {@link ReverseStorage reverse reference} to its forward
	 * reference in the other direction.
	 * </p>
	 */
	private static final class Collector {

		private final TLStructuredType _type;

		private final List<PreloadContribution> _contributions = new ArrayList<>();

		/**
		 * The attributes already visited in each direction. The attributes of a model can use each
		 * other as storage, fallback and inverse reference in a cycle.
		 */
		private final Set<Navigation> _seen = new HashSet<>();

		private boolean _dependsOnType;

		/**
		 * Creates a {@link Collector}.
		 *
		 * @param type
		 *        The type of the objects to preload, <code>null</code> to use the attributes as they
		 *        are given and to find out whether the result {@link #dependsOnType()}.
		 */
		Collector(TLStructuredType type) {
			_type = type;
		}

		/**
		 * Whether objects of different types may need different preloads.
		 */
		boolean dependsOnType() {
			return _dependsOnType;
		}

		PreloadContribution toContribution() {
			return ConcatenatedPreloadContribution.toPreloadContribution(_contributions);
		}

		/**
		 * Adds the preload of the given attribute.
		 *
		 * @param reverse
		 *        Whether the objects referring to the preloaded objects are requested instead of the
		 *        values of the preloaded objects.
		 */
		void add(TLStructuredTypePart attribute, boolean reverse) {
			TLModelOperations operations = TLModelCacheService.getOperations();
			if (reverse) {
				// Same resolution as in TLObject.tReferers(TLReference).
				if (attribute.isAbstract() && attribute instanceof TLReference reference) {
					for (TLReference override : operations.getDirectConcreteOverrides(reference)) {
						addResolved(override, true);
					}
				} else {
					addResolved(attribute, true);
				}
			} else if (_type == null) {
				_dependsOnType |= !operations.getOverrides(attribute.getDefinition()).isEmpty();
				addResolved(attribute, false);
			} else {
				TLStructuredTypePart part = operations.resolvePart(_type, attribute);
				if (part != null) {
					addResolved(part, false);
				}
			}
		}

		private void addResolved(TLStructuredTypePart part, boolean reverse) {
			if (!_seen.add(new Navigation(part, reverse))) {
				return;
			}
			StorageImplementation storage = AttributeOperations.getStorageImplementation(part);
			if (storage instanceof AttributeWithFallbackStorage withFallback) {
				add(withFallback.getStorageAttr(), reverse);
				// The types of the objects referring to the preloaded objects are not known.
				if (withFallback.canInherit(reverse ? null : _type)) {
					add(withFallback.getFallbackAttr(), reverse);
				}
			} else if (storage instanceof ReverseStorage<?> inverse) {
				add(inverse.getForwardReference(), !reverse);
			} else {
				_contributions.add(reverse ? storage.getReversePreload() : storage.getPreload());
			}
		}
	}

	/**
	 * The navigation of an attribute in one direction.
	 */
	private record Navigation(TLStructuredTypePart part, boolean reverse) {
		// Pure value.
	}

}
