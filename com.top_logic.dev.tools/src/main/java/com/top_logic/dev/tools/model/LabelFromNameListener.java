/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.dev.tools.model;

import java.util.Locale;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.generate.CodeUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey.LiteralKey;
import com.top_logic.basic.util.ResKeyUtil;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.AttributeValueListener;
import com.top_logic.model.annotate.TLValueListeners;
import com.top_logic.model.util.TLModelUtil;

/**
 * {@link AttributeValueListener} for the name of a model part to create, filling the label of the
 * part with the {@link #derivedLabel(String) label derived from the name}.
 *
 * <p>
 * Annotated with {@link TLValueListeners} to the attribute holding the technical name, it writes
 * the internationalized label attribute named by {@link Config#getLabel()} each time the name
 * changes, as long as the label is empty or still holds the text derived from the previous name.
 * A label the user entered is kept.
 * </p>
 */
@Label("Label derived from the name")
public class LabelFromNameListener extends AbstractConfiguredInstance<LabelFromNameListener.Config>
		implements AttributeValueListener {

	/**
	 * Configuration of a {@link LabelFromNameListener}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<LabelFromNameListener> {

		/** Tag name of a {@link LabelFromNameListener} in a list of listeners. */
		String TAG_NAME = "label-from-name";

		/** Configuration name for {@link #getLabel()}. */
		String LABEL = "label";

		/**
		 * Name of the attribute of the edited object holding the internationalized label, an
		 * attribute of type {@code tl.model.i18n:I18NString}.
		 */
		@Name(LABEL)
		@Mandatory
		String getLabel();

	}

	private final String _labelAttribute;

	/**
	 * Creates a {@link LabelFromNameListener} from configuration.
	 */
	public LabelFromNameListener(InstantiationContext context, Config config) {
		super(context, config);
		_labelAttribute = config.getLabel();
	}

	@Override
	public void valueChanged(TLFormObjectBase object, TLStructuredTypePart attribute, Object oldValue,
			Object newValue) {
		Object label = object.tValueByName(_labelAttribute);
		if (label != null && !(label instanceof ResKey)) {
			return;
		}
		if (isDerived((ResKey) label, text(oldValue))) {
			object.tUpdateByName(_labelAttribute, derivedLabel(text(newValue)));
		}
	}

	/**
	 * The label derived from the given technical name of a model part: the English label
	 * {@link CodeUtil#englishLabel(String) built} from its local name, in each of the
	 * {@link ResourcesModule#getSupportedLocales() languages of the application}.
	 *
	 * @param name
	 *        The technical name, the qualified name of a module included.
	 * @return The derived label, {@code null} for an empty name.
	 */
	public static ResKey derivedLabel(String name) {
		String text = derivedText(name);
		if (text == null) {
			return null;
		}
		ResKey.Builder builder = ResKey.builder();
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			builder.add(locale, text);
		}
		return builder.build();
	}

	/**
	 * Whether the given label has a text in none of the {@link ResourcesModule#getSupportedLocales()
	 * languages of the application}.
	 */
	public static boolean isEmpty(ResKey label) {
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			if (!StringServices.isEmpty(translation(label, locale))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Whether the given label holds no text other than the one derived from the given name in any
	 * language.
	 */
	private static boolean isDerived(ResKey label, String name) {
		String derived = derivedText(name);
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			String translation = translation(label, locale);
			if (!StringServices.isEmpty(translation) && !translation.equals(derived)) {
				return false;
			}
		}
		return true;
	}

	private static String translation(ResKey label, Locale locale) {
		if (label == null) {
			return null;
		}
		return label.isLiteral() ? ((LiteralKey) label).getTranslationWithoutFallbacks(locale)
			: ResKeyUtil.translateWithoutFallback(locale, label);
	}

	private static String derivedText(String name) {
		return name == null ? null : CodeUtil.englishLabel(TLModelUtil.getLocalName(name));
	}

	private static String text(Object value) {
		String result = value == null ? null : value.toString().trim();
		return StringServices.isEmpty(result) ? null : result;
	}

}
