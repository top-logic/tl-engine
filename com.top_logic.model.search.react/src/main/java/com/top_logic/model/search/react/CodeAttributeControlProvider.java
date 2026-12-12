/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.react;

import java.text.Format;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.element.meta.form.fieldprovider.format.ConfigurationFormatProvider;
import com.top_logic.element.meta.form.fieldprovider.format.FormatProvider;
import com.top_logic.layout.form.model.DescriptiveParsePosition;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.codeedit.CodeEditorControlProvider;
import com.top_logic.layout.react.codeedit.CodeEditorLanguage;
import com.top_logic.layout.react.codeedit.ReactCodeEditorControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.MappedFieldModel;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.model.annotate.AnnotationLookup;
import com.top_logic.model.annotate.TLTypeKind;
import com.top_logic.model.annotate.TargetType;
import com.top_logic.model.search.annotate.CodeEditorLanguage.LanguageOptions;
import com.top_logic.util.error.TopLogicException;

/**
 * Edits an attribute holding source code in the source-code editor, in the language its
 * {@link com.top_logic.model.search.annotate.CodeEditorLanguage code editor language annotation}
 * names.
 *
 * <p>
 * Registered for a model type whose attributes hold source code, it needs no configuration at the
 * view: each value of the annotation - one of the {@link LanguageOptions offered languages} - selects
 * the language of the same name of the {@link ReactCodeEditorControl}. An attribute without the
 * annotation, or with a value naming no such language, is edited in the configured
 * {@link Config#getLanguage() language of its type}.
 * </p>
 *
 * <p>
 * An attribute whose value is no text - a JSON structure, a compiled template, say - is edited as
 * the text its {@link Config#getFormat() format} writes. The entered text is read back by the same
 * format; a text that cannot be read is reported on the field as an input error, with the
 * description the format gives of the problem, and leaves the stored value untouched.
 * </p>
 *
 * <p>
 * The editor shows at least as many lines as the {@link FieldSpec#getMultilineRows() multi-line
 * annotation} of the attribute asks for.
 * </p>
 *
 * @implNote The editor is {@link #isLarge(FieldSpec) large}: where it has no room, the first line
 *           of the source that holds more than white space stands for it.
 */
@Label("Source code editor for the annotated language")
@InApp
@TargetType(value = TLTypeKind.CUSTOM, name = { CodeAttributeControlProvider.CODE_TYPE,
	CodeAttributeControlProvider.JSON_TYPE, CodeAttributeControlProvider.TEMPLATE_TYPE,
	EvaluatedHtmlControlProvider.REPORT_TYPE })
public class CodeAttributeControlProvider
		extends AbstractConfiguredInstance<CodeAttributeControlProvider.Config<?>>
		implements ReactFieldControlProvider {

	/** Qualified name of the model type of source code attributes. */
	public static final String CODE_TYPE = "tl.model.search:Code";

	/** Qualified name of the model type of JSON attributes. */
	public static final String JSON_TYPE = TypeSpec.JSON_TYPE;

	/** Qualified name of the model type of HTML template attributes. */
	public static final String TEMPLATE_TYPE = "tl.model.search:Template";

	/**
	 * The editor language for each value of the
	 * {@link com.top_logic.model.search.annotate.CodeEditorLanguage code editor language
	 * annotation}.
	 */
	private static final Map<String, CodeEditorLanguage> LANGUAGES = Map.of(
		com.top_logic.model.search.annotate.CodeEditorLanguage.MODE_TEXT, CodeEditorLanguage.PLAIN,
		com.top_logic.model.search.annotate.CodeEditorLanguage.MODE_CSS, CodeEditorLanguage.CSS,
		com.top_logic.model.search.annotate.CodeEditorLanguage.MODE_HTML, CodeEditorLanguage.HTML,
		com.top_logic.model.search.annotate.CodeEditorLanguage.MODE_XML, CodeEditorLanguage.XML,
		com.top_logic.model.search.annotate.CodeEditorLanguage.MODE_JAVASCRIPT, CodeEditorLanguage.JAVASCRIPT,
		com.top_logic.model.search.annotate.CodeEditorLanguage.MODE_JSON, CodeEditorLanguage.JSON,
		com.top_logic.model.search.annotate.CodeEditorLanguage.MODE_MARKDOWN, CodeEditorLanguage.MARKDOWN);

	private final FormatProvider _format;

	/**
	 * Configuration options for {@link CodeAttributeControlProvider}.
	 */
	public interface Config<I extends CodeAttributeControlProvider> extends PolymorphicConfiguration<I> {

		/** Configuration name for {@link #getLanguage()}. */
		String LANGUAGE = CodeEditorControlProvider.Config.LANGUAGE;

		/** Configuration name for {@link #getFormat()}. */
		String FORMAT = "format";

		/**
		 * The source language of an attribute that does not name one in its code editor language
		 * annotation.
		 */
		@Name(LANGUAGE)
		@FormattedDefault("PLAIN")
		CodeEditorLanguage getLanguage();

		/**
		 * The format writing the value of the attribute as the edited text and reading the entered
		 * text back.
		 *
		 * <p>
		 * Without a format, the value is the text itself. The storage mapping of a type is used as
		 * a format through a {@link ConfigurationFormatProvider}.
		 * </p>
		 */
		@Name(FORMAT)
		PolymorphicConfiguration<? extends FormatProvider> getFormat();

	}

	/**
	 * Creates a new {@link CodeAttributeControlProvider} from configuration.
	 */
	@CalledByReflection
	public CodeAttributeControlProvider(InstantiationContext context, Config<?> config) {
		super(context, config);
		_format = context.getInstance(config.getFormat());
	}

	@Override
	public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
		Format format = createFormat();
		FieldModel text = format == null ? model : new TextFieldModel(model, format);
		ReactCodeEditorControl editor = new ReactCodeEditorControl(context, text, language(field.getAnnotations()));
		editor.setRows(field.getMultilineRows());
		return editor;
	}

	/**
	 * The language the value described by the given annotations is edited in.
	 *
	 * @param annotations
	 *        The annotations of the edited value, {@code null} for none.
	 */
	public CodeEditorLanguage language(AnnotationLookup annotations) {
		com.top_logic.model.search.annotate.CodeEditorLanguage annotation = annotations == null ? null
			: annotations.getAnnotation(com.top_logic.model.search.annotate.CodeEditorLanguage.class);
		CodeEditorLanguage annotated = annotation == null ? null : LANGUAGES.get(annotation.getValue());
		return annotated != null ? annotated : getConfig().getLanguage();
	}

	@Override
	public boolean isLarge(FieldSpec field) {
		return true;
	}

	@Override
	public String previewText(FieldSpec field, Object value) {
		Format format = createFormat();
		if (format != null) {
			return ReactFieldControlProvider.firstNonBlankLine(text(format, value));
		}
		if (value instanceof String source) {
			return ReactFieldControlProvider.firstNonBlankLine(source);
		}
		return ReactFieldControlProvider.super.previewText(field, value);
	}

	/**
	 * A new instance of the configured format, {@code null} if the value is the text itself.
	 */
	private Format createFormat() {
		if (_format == null) {
			return null;
		}
		try {
			return _format.createFormat();
		} catch (ConfigurationException ex) {
			throw new TopLogicException(ex.getErrorKey(), ex);
		}
	}

	/**
	 * The text the given format writes for the given value, empty if there is no value.
	 */
	static String text(Format format, Object value) {
		return value == null ? "" : format.format(value);
	}

	/**
	 * Presents the value of an attribute as the text its format writes.
	 *
	 * <p>
	 * An entered text is read by the format before it is stored. A text that cannot be read is an
	 * input error of the field and is not stored; it is cleared when a readable text is entered or
	 * when the attribute receives another value.
	 * </p>
	 *
	 * <p>
	 * While the attribute holds the value read from the last entered text, that text is presented
	 * as it was entered rather than as the format writes it, so that the editor does not rewrite
	 * the text being typed.
	 * </p>
	 */
	private static final class TextFieldModel extends MappedFieldModel {

		private final TextConversion _conversion;

		TextFieldModel(FieldModel delegate, Format format) {
			this(delegate, new TextConversion(format));
		}

		private TextFieldModel(FieldModel delegate, TextConversion conversion) {
			super(delegate, conversion::text, Function.identity());
			_conversion = conversion;
		}

		@Override
		public void setValue(Object value) {
			String source = value == null ? "" : value.toString();
			ResKey error = _conversion.read(source);
			TLScriptFieldControlProvider.setInputError(getDelegate(), error);
			if (error == null) {
				super.setValue(_conversion.lastValue());
			}
		}

		@Override
		public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
			// The editor now shows the new value, so no input of the user is pending any more.
			TLScriptFieldControlProvider.setInputError(getDelegate(), null);
			super.onValueChanged(source, oldValue, newValue);
		}
	}

	/**
	 * Conversion between a value and its text by a {@link Format}, remembering the last text read.
	 */
	private static final class TextConversion {

		private final Format _format;

		private String _lastText;

		private Object _lastValue;

		TextConversion(Format format) {
			_format = format;
		}

		/**
		 * The text of the given value: the last text read if it describes this value, the text the
		 * format writes otherwise.
		 */
		Object text(Object value) {
			if (_lastText != null && Objects.equals(value, _lastValue)) {
				return _lastText;
			}
			return CodeAttributeControlProvider.text(_format, value);
		}

		/**
		 * Reads the given text into {@link #lastValue()}.
		 *
		 * @return The error that the text cannot be read, {@code null} if it is read.
		 */
		ResKey read(String source) {
			if (source.isBlank()) {
				remember(source, null);
				return null;
			}
			DescriptiveParsePosition position = new DescriptiveParsePosition(0);
			Object parsed = _format.parseObject(source, position);
			int errorIndex = position.getErrorIndex();
			if (errorIndex < 0 && !source.substring(position.getIndex()).isBlank()) {
				errorIndex = position.getIndex();
			}
			if (errorIndex >= 0) {
				String description = position.getErrorMessage();
				if (description != null) {
					return I18NConstants.ERROR_UNREADABLE_TEXT__MESSAGE.fill(description);
				}
				return I18NConstants.ERROR_UNREADABLE_TEXT__POSITION.fill(errorIndex + 1);
			}
			remember(source, parsed);
			return null;
		}

		/**
		 * The value of the text last {@link #read(String) read}.
		 */
		Object lastValue() {
			return _lastValue;
		}

		private void remember(String text, Object value) {
			_lastText = text;
			_lastValue = value;
		}
	}

}
