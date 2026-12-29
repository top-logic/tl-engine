/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.provider;

import static com.top_logic.layout.form.values.Fields.*;
import static com.top_logic.layout.form.values.Values.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationListener;
import com.top_logic.basic.listener.EventType.Bubble;
import com.top_logic.element.layout.meta.TLStructuredTypePartModel;
import com.top_logic.knowledge.wrap.list.FastListElementComparator;
import com.top_logic.layout.form.FormContainer;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.model.SelectField;
import com.top_logic.layout.form.template.SelectionControlProvider;
import com.top_logic.layout.form.values.ConfigurationValue;
import com.top_logic.layout.form.values.ListenerBinding;
import com.top_logic.layout.form.values.edit.EditorFactory;
import com.top_logic.layout.form.values.edit.ValueModel;
import com.top_logic.layout.form.values.edit.editor.Editor;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.AnnotatedConfig;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLCollator;

/**
 * {@link Editor} for the {@link EnumDefaultProvider.Config#getValue()} field that reacts on
 * the multiplicity of the context part configuration.
 */
public class ClassifierSelectionEditor implements Editor {

	@Override
	public FormMember createUI(EditorFactory editorFactory, FormContainer container, ValueModel model) {
		EnumDefaultProvider.Config providerConfig = (EnumDefaultProvider.Config) model.getModel();
		TLAnnotation annotation = providerConfig.getAnnotation();
		TLStructuredTypePartModel partModel = getPartModel(annotation);

		SelectField input = createInput(container, model, partModel);

		ConfigurationListener update = change -> {
			container.removeMember(container.getMember(inputName(model)));
			createInput(container, model, partModel);
		};

		if (partModel != null) {
			partModel.addConfigurationListener(
				partModel.descriptor().getProperty(TLStructuredTypePartModel.MULTIPLE_PROPERTY), update);
			partModel.addConfigurationListener(
				partModel.descriptor().getProperty(TLStructuredTypePartModel.ORDERED_PROPERTY), update);
		}
		return input;
	}

	private SelectField createInput(FormContainer container, ValueModel model, TLStructuredTypePartModel partModel) {
		TLEnumeration type = partModel == null ? null : (TLEnumeration) partModel.getResolvedType();
		boolean multiple = partModel == null ? false : partModel.isMultiple();
		boolean ordered = partModel != null && partModel.isOrdered();
		SelectField input = selectField(container, inputName(model), multiple, false);

		if (multiple) {
			input.setControlProvider(SelectionControlProvider.SELECTION_INSTANCE);

			if (ordered) {
				input.setCustomOrder(true);
			}
		}

		options(input, optionList(partModel), new FastListElementComparator(new TLCollator()));
		ConfigurationValue<Object> storage = configurationValue(model);
		ListenerBinding binding1 = bindValue(input, storage, storageValue -> {
			if (storageValue == null || type == null) {
				return Collections.emptyList();
			}

			@SuppressWarnings("unchecked")
			Collection<String> names = (Collection<String>) storageValue;

			try {
				return EnumDefaultProvider.resolveClassifiers(type, multiple, names);
			} catch (ConfigurationException ex) {
				String attributeName = partModel == null ? "<unknown>" : partModel.getName();
				EnumDefaultProvider.errorInvalidDefault(
					TLModelUtil.qualifiedName(type) + TLModelUtil.QUALIFIED_NAME_PART_SEPARATOR
						+ attributeName,
					ex);
				return Collections.emptyList();
			}
		});
		ListenerBinding binding2 = linkStorage(fieldValue(input), storage, inputValue -> {
			if (inputValue == null) {
				return Collections.emptyList();
			}

			if (multiple) {
				@SuppressWarnings("unchecked")
				Collection<TLClassifier> classifiers = (Collection<TLClassifier>) inputValue;

				List<String> result = new ArrayList<>();
				for (TLClassifier c : classifiers) {
					result.add(toName(c));
				}
				return result;
			} else {
				TLClassifier classifier = (TLClassifier) inputValue;
				return Collections.singletonList(toName(classifier));
			}
		});

		input.addListener(FormMember.REMOVED_FROM_PARENT, (member, parent) -> {
			binding1.close();
			binding2.close();
			return Bubble.BUBBLE;
		});

		return input;
	}

	private String inputName(ValueModel model) {
		return normalizeFieldName(model.getProperty().getPropertyName());
	}

	private static String toName(TLClassifier c) {
		return c.getName();
	}

	static List<?> optionList(TLStructuredTypePartModel partModel) {
		TLEnumeration enumeration = getEnumerationType(partModel);
		if (enumeration == null) {
			return Collections.emptyList();
		}
		return enumeration.getClassifiers();
	}

	static TLEnumeration getEnumerationType(TLStructuredTypePartModel partModel) {
		if (partModel == null) {
			return null;
		}
		TLType type = partModel.getResolvedType();
		TLEnumeration enumeration = (TLEnumeration) type;
		return enumeration;
	}

	static TLStructuredTypePartModel getPartModel(TLAnnotation annotation) {
		if (annotation == null) {
			// May happen when reselecting EnumDefaultProider.
			return null;
		}
		AnnotatedConfig<?> annotated = annotation.getAnnotated();
		if (!(annotated instanceof TLStructuredTypePartModel)) {
			// Should actually not happen.
			return null;
		}
		return (TLStructuredTypePartModel) annotated;
	}
}
