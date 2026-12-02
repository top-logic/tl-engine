/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;

import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.base.config.i18n.Internationalized;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.col.TupleFactory.Pair;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.generate.CodeUtil;
import com.top_logic.basic.translation.TranslationService;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey.LiteralKey;
import com.top_logic.basic.util.ResKeyUtil;
import com.top_logic.basic.util.ResourceTransaction;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.config.ReferenceConfig.ReferenceKind;
import com.top_logic.html.i18n.DefaultHtmlResKey;
import com.top_logic.html.i18n.HtmlResKey;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLNamedPart;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLType;
import com.top_logic.model.TLTypePart;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tools.resources.translate.Translator;
import com.top_logic.util.Resources;

/**
 * Utilities for the meta model.
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public class TLMetaModelUtil {

	/**
	 * Stores the I18N for an {@link TLNamedPart} into the dynamic application resource files.
	 * 
	 * @param part
	 *        The {@link TLNamedPart}.
	 * @param i18n
	 *        The localization entries.
	 */
	public static void saveI18NForPart(TLNamedPart part, Internationalized i18n, ResourceTransaction tx) {
		boolean autoTranslate = PersonalConfiguration.getPersonalConfiguration().getAutoTranslate();

		if (part instanceof TLModule) {
			storeInternationalized(i18n, getResKey(part), part.getName(), tx, name -> {
				return CodeUtil.englishLabel(TLModelUtil.getLocalName(name));
			}, autoTranslate);
		} else {
			storeInternationalized(i18n, getResKey(part), part.getName(), tx, CodeUtil::englishLabel, autoTranslate);
		}
	}

	/**
	 * The label and description of the given {@link TLNamedPart} as stored in the application
	 * resources, the counterpart of {@link #saveI18NForPart(TLNamedPart, Internationalized,
	 * ResourceTransaction)}.
	 *
	 * <p>
	 * Each language holds the translation stored for it, without a fallback to another language or
	 * to a label derived from the technical name, so that a language without a text of its own is
	 * empty.
	 * </p>
	 *
	 * @param part
	 *        The {@link TLNamedPart}.
	 * @return A new {@link Internationalized} with literal texts.
	 */
	public static Internationalized loadI18NForPart(TLNamedPart part) {
		ResKey key = getResKey(part);
		Internationalized result = TypedConfiguration.newConfigItem(Internationalized.class);
		result.setLabel(ResKeyUtil.fromMap(ResKeyUtil.toMap(key)));
		result.setDescription(new DefaultHtmlResKey(ResKeyUtil.fromMap(ResKeyUtil.toMap(key.tooltip()))));
		return result;
	}

	/**
	 * Stores the I18N for the given {@link ResKey}.
	 */
	public static void saveI18N(Internationalized i18n, ResKey key, String name, ResourceTransaction tx) {
		boolean autoTranslate = PersonalConfiguration.getPersonalConfiguration().getAutoTranslate();

		storeInternationalized(i18n, key, name, tx, CodeUtil::englishLabel, autoTranslate);
	}

	private static void storeInternationalized(Internationalized i18n, ResKey key, String technicalName,
			ResourceTransaction tx, Function<String, String> labelHeuristic, boolean autoTranslate) {
		ResKey labelKey = i18n.getLabel();
		HtmlResKey descriptionHtml = i18n.getDescription();
		ResKey descriptionKey = descriptionHtml == null ? null : ((DefaultHtmlResKey) descriptionHtml).content();

		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			// Both label and description are stored per language exactly as entered. A language left empty
			// is stored as null, which deletes its resource entry - so an all-empty key is cleared as if
			// it was never set, and a value entered in a single language is resolved through the resource
			// fall-back when displayed rather than being copied verbatim into the other languages (which
			// could not be told apart from an explicit translation).
			String label = StringServices.nonEmpty(translationWithoutFallback(labelKey, locale));
			String description = StringServices.nonEmpty(translationWithoutFallback(descriptionKey, locale));

			// Only when auto-translation is enabled are empty languages filled, by actually translating an
			// entered value rather than copying it.
			if (autoTranslate) {
				if (label == null) {
					label = autoTranslation(locale, labelKey, technicalName, labelHeuristic);
				}
				if (description == null) {
					description = autoTranslation(locale, descriptionKey, null, labelHeuristic);
				}
			}

			tx.saveI18N(locale, key, label);
			tx.saveI18N(locale, key.tooltip(), description);
		}
	}

	/**
	 * The translation of the given {@link ResKey} in the given {@link Locale} without any language
	 * fall-back, or <code>null</code> if none is defined for that language.
	 */
	private static String translationWithoutFallback(ResKey key, Locale locale) {
		if (key == null) {
			return null;
		}
		return key.isLiteral() ? ((LiteralKey) key).getTranslationWithoutFallbacks(locale)
			: ResKeyUtil.translateWithoutFallback(locale, key);
	}

	private static String autoTranslation(Locale locale, ResKey labelKey, String technicalName,
			Function<String, String> labelHeuristic) {
		Translator service = TranslationService.getInstance();
		if (service.isSupported(locale)) {
			if (labelKey instanceof LiteralKey) {
				for (Locale other : ResourcesModule.getInstance().getSupportedLocales()) {
					if (service.isSupported(other)) {
						if (((LiteralKey) labelKey).getTranslations().containsKey(other)) {
							String originLabel = Resources.getInstance(other).getString(labelKey);

							return service.translate(originLabel, other, locale);
						}
					}
				}
			}

			if (technicalName != null) {
				return service.translate(labelHeuristic.apply(technicalName), Locale.ENGLISH, locale);
			}
		}

		return null;
	}

	/**
	 * The resource key the label of the given part is stored under, without a fallback to a label
	 * derived from the name.
	 */
	private static ResKey getResKey(TLNamedPart part) {
		if (part instanceof TLType) {
			return TLModelNamingConvention.getCanonicalTypeLabelKey((TLType) part);
		} else if (part instanceof TLModule) {
			return TLModelNamingConvention.modelPartNameKey(part.getName());
		} else if (part instanceof TLTypePart) {
			return TLModelNamingConvention.resourceKey((TLTypePart) part);
		} else {
			return ResKey.NONE;
		}
	}

	/**
	 * Computes all {@link TLModelPart}s destroying the model consistency when deleting the given
	 * model part.
	 * 
	 * @see TLModelPartDeletionChecker
	 */
	public static Set<Pair<TLModelPart, ResKey>> getDeleteConflictingModelParts(TLModelPart modelPart) {
		TLModelPartDeletionChecker deletionChecker = new TLModelPartDeletionChecker(Collections.singleton(modelPart));

		modelPart.visit(deletionChecker, null);

		return deletionChecker.getDeleteConflictingModelParts();
	}

	/**
	 * {@link ReferenceKind#FORWARDS} if the {@link TLReference} is forward, otherwise
	 * {@link ReferenceKind#BACKWARDS}.
	 * 
	 * @see TLModelUtil#isForwardReference(TLReference)
	 */
	public static ReferenceKind getReferenceKind(TLReference reference) {
		return TLModelUtil.isForwardReference(reference) ? ReferenceKind.FORWARDS : ReferenceKind.BACKWARDS;
	}

}
