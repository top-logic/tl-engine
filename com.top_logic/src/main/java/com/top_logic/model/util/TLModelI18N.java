/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.generate.CodeUtil;
import com.top_logic.basic.util.I18NBundle;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.model.TLClassPart;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.TLTypePart;
import com.top_logic.model.annotate.TLI18NKey;
import com.top_logic.util.Resources;

/**
 * Service class to get {@link ResKey} for {@link TLModel} parts.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class TLModelI18N {

	/** Separator of the labels in {@link #getCommonI18NKey(Collection)}. */
	public static final String LABEL_SEPARATOR = " / ";

	/**
	 * Get the internationalized name of the given {@link TLStructuredTypePart} using
	 * {@link Resources#getInstance()} as resources.
	 *
	 * @see #getI18NKey(TLStructuredType, String, TLStructuredTypePart)
	 */
	public static String getI18NName(TLStructuredType aME, String anAccessPath, TLStructuredTypePart part) {
		return resolveKey(Resources.getInstance(), getI18NKey(aME, anAccessPath, part));
	}

	/**
	 * Get the internationalized name of a {@link TLStructuredTypePart} using
	 * {@link Resources#getInstance()} as resources.
	 * 
	 * @see #getI18NName(I18NBundle, TLStructuredTypePart)
	 */
	public static String getI18NName(TLStructuredTypePart part) {
		return getI18NName(Resources.getInstance(), part);
	}

	/**
	 * Get the internationalized name of a {@link TLStructuredTypePart} using the given resources.
	 * Uses the name of the given {@link TLStructuredTypePart} as default.
	 * 
	 * @param part
	 *        The {@link TLStructuredTypePart} to get I18N name for.
	 * @param resources
	 *        The resources to use to get internationalized name.
	 * 
	 * @return the I18N attribute name
	 * 
	 * @see #getI18NName(I18NBundle, TLStructuredTypePart)
	 */
	public static String getI18NName(I18NBundle resources, TLStructuredTypePart part) {
		return resolveKey(resources, getI18NKey(part));
	}

	private static String resolveKey(I18NBundle resources, ResKey i18nKey) {
		return resources.getString(i18nKey);
	}

	/**
	 * Gets the {@link ResKey} for the given part of the given type, optionally qualified by an
	 * access path.
	 *
	 * @param type
	 *        The type the part belongs to.
	 * @param accessPath
	 *        Optional access path that qualifies the key. If empty, the key is the same as in
	 *        {@link #getI18NKey(TLStructuredType, TLStructuredTypePart)}.
	 * @param part
	 *        The part to get the key for.
	 * @return The key with a fallback to the part name.
	 */
	public static ResKey getI18NKey(TLStructuredType type, String accessPath, TLStructuredTypePart part) {
		ResKey result;
		if (StringServices.isEmpty(accessPath)) {
			result = partKey(type, part);
		} else {
			result = resPrefix(type).suffix(accessPath).suffix(part.getName());
		}
		return withNameFallback(part, result);
	}

	/**
	 * Gets the {@link ResKey} for the given part which is part of the given type.
	 */
	public static ResKey getI18NKey(TLStructuredType type, TLStructuredTypePart part) {
		return withNameFallback(part, partKey(type, part));
	}

	private static ResKey partKey(TLStructuredType type, TLStructuredTypePart part) {
		ResKey result;
		if (part.isOverride()) {
			result = getI18nKeyWithFallbacks(part);
		} else {
			result = getI18nKeyWithoutFallback(type, part);
		}
		return result;
	}

	private static ResKey withNameFallback(TLStructuredTypePart part, ResKey key) {
		return ResKey.fallback(key, ResKey.text(CodeUtil.englishLabel(part.getName())));
	}

	/**
	 * The {@link ResKey} to use for the table title for attribute-based tables by default.
	 * 
	 * @param part
	 *        The {@link TLStructuredTypePart} containing the row objects.
	 * @return The table title key.
	 */
	public static ResKey getTableTitleKey(TLStructuredTypePart part) {
		ResKey nameKey = partKey(part.getOwner(), part);
		ResKey titleKey = ResKey.fallback(nameKey.suffix(".title"), nameKey);
		return withNameFallback(part, titleKey);
	}

	/**
	 * The {@link ResKey} for the given {@link TLTypePart} <em>without fallbacks</em>.
	 * 
	 * @param part
	 *        Is not allowed to be null.
	 * @return Never null.
	 */
	public static ResKey getI18nKeyWithoutFallback(TLTypePart part) {
		return getI18nKeyWithoutFallback(part.getOwner(), part);
	}

	private static ResKey resPrefix(TLType type) {
		return TLModelNamingConvention.getTypeLabelKey(type);
	}

	static ResKey getI18nKeyWithoutFallback(TLType owner, TLTypePart part) {
		TLI18NKey annotation = part.getAnnotation(TLI18NKey.class);
		if (annotation != null) {
			return annotation.getValue();
		}
		return getI18NKey(owner, part.getName());
	}

	private static ResKey getI18NKey(TLType owner, String partName) {
		return resPrefix(owner).suffix(partName);
	}

	private static ResKey getI18nKeyWithFallbacks(TLStructuredTypePart overriddenPart) {
		ResKey originalPart = getI18nKeyWithoutFallback(overriddenPart);
		ResKey definitionPart = getI18nKeyWithoutFallback(overriddenPart.getDefinition());
		return ResKey.fallback(originalPart, definitionPart);
	}

	/**
	 * Get the {@link ResKey} for a {@link TLStructuredTypePart}.
	 *
	 * @param aMetaAttribute
	 *        the attribute. Must not be <code>null</code>.
	 * @return the I18N key
	 */
	public static ResKey getI18NKey(TLStructuredTypePart aMetaAttribute) {
		return getI18NKey(aMetaAttribute.getOwner(), aMetaAttribute);
	}

	/**
	 * The label for a place that displays the values of several attributes of the same name, e.g. a
	 * table column for rows of several types.
	 * 
	 * <p>
	 * The label is right for all given attributes and does not prefer one of them:
	 * </p>
	 * 
	 * <ul>
	 * <li>If all attributes have the same label, it is this label.</li>
	 * <li>If all attributes override a common attribute, it is the label of the most specific
	 * attribute they have in common.</li>
	 * <li>Otherwise, it consists of the different labels in the order of the given attributes,
	 * separated by {@value #LABEL_SEPARATOR}.</li>
	 * </ul>
	 * 
	 * @param parts
	 *        The displayed attributes, not empty.
	 */
	public static ResKey getCommonI18NKey(Collection<? extends TLStructuredTypePart> parts) {
		List<TLStructuredTypePart> distinctParts = new ArrayList<>(new LinkedHashSet<>(parts));
		ResKey firstKey = getI18NKey(distinctParts.get(0));
		if (distinctParts.size() == 1) {
			return firstKey;
		}

		Map<Locale, Set<String>> labels = new LinkedHashMap<>();
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			Resources resources = Resources.getInstance(locale);
			Set<String> localizedLabels = new LinkedHashSet<>();
			for (TLStructuredTypePart part : distinctParts) {
				localizedLabels.add(getI18NName(resources, part));
			}
			labels.put(locale, localizedLabels);
		}
		if (labels.values().stream().allMatch(localizedLabels -> localizedLabels.size() == 1)) {
			return firstKey;
		}

		TLStructuredTypePart commonPart = commonPart(distinctParts);
		if (commonPart != null) {
			return getI18NKey(commonPart);
		}

		ResKey.Builder result = ResKey.builder();
		labels.forEach((locale, localizedLabels) -> result.add(locale, String.join(LABEL_SEPARATOR, localizedLabels)));
		return result.build();
	}

	/**
	 * The most specific attribute that each of the given ones either is or overrides,
	 * <code>null</code> if there is none.
	 */
	private static TLStructuredTypePart commonPart(List<TLStructuredTypePart> parts) {
		Set<TLStructuredTypePart> common = selfAndOverridden(parts.get(0));
		for (TLStructuredTypePart part : parts.subList(1, parts.size())) {
			common.retainAll(selfAndOverridden(part));
		}
		return common.isEmpty() ? null : common.iterator().next();
	}

	/**
	 * The given attribute followed by all attributes it overrides, each of them after those
	 * overriding it.
	 */
	private static Set<TLStructuredTypePart> selfAndOverridden(TLStructuredTypePart part) {
		List<TLStructuredTypePart> overriddenFirst = new ArrayList<>();
		addOverriddenFirst(overriddenFirst, new HashSet<>(), part);
		Collections.reverse(overriddenFirst);
		return new LinkedHashSet<>(overriddenFirst);
	}

	private static void addOverriddenFirst(List<TLStructuredTypePart> result, Set<TLStructuredTypePart> seen,
			TLStructuredTypePart part) {
		if (!seen.add(part)) {
			return;
		}
		if (part instanceof TLClassPart classPart) {
			for (TLClassPart overridden : TLModelUtil.getOverriddenParts(classPart)) {
				addOverriddenFirst(result, seen, overridden);
			}
		}
		result.add(part);
	}

}
