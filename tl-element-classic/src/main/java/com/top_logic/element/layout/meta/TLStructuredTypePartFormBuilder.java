/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;

import java.util.Locale;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationChange;
import com.top_logic.basic.config.ConfigurationListener;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.html.i18n.DefaultHtmlResKey;
import com.top_logic.layout.form.declarative.DeclarativeFormBuilder;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLTypePart;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.annotate.TLAttributeAnnotation;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.model.util.TLModelUtil;

/**
 * Editor for {@link TLStructuredTypePart}s.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class TLStructuredTypePartFormBuilder extends
		DeclarativeFormBuilder<TLModelPart, TLStructuredTypePartEditModel> {

	/**
	 * Creates a {@link TLStructuredTypePartFormBuilder} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TLStructuredTypePartFormBuilder(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected Class<? extends TLModelPart> getModelType() {
		if (getConfig().isCreate()) {
			return TLStructuredType.class;
		}
		return TLTypePart.class;
	}

	@Override
	protected Class<? extends TLStructuredTypePartEditModel> getFormType(Object contextModel) {
		return TLStructuredTypePartEditModel.class;
	}

	@Override
	protected void initFormModel(TLStructuredTypePartEditModel formModel, Object contextModel) {
		formModel.setCreating(getConfig().isCreate());
		if (contextModel != null) {
			if (getConfig().isCreate()) {
				formModel.setContextType((TLStructuredType) contextModel);
			} else {
				formModel.setContextType(((TLStructuredTypePart) contextModel).getOwner());
			}
		}
	}

	@Override
	protected void fillFormModel(TLStructuredTypePartEditModel formModel, TLModelPart businessModel) {
		switch (businessModel.getModelKind()) {
			case REFERENCE:
				TLReference reference = (TLReference) businessModel;
				TLReferenceFormBuilder.initWithReference(formModel, reference);

				break;
			case PROPERTY:
				TLPropertyFormBuilder.initWithProperty(formModel, (TLProperty) businessModel);
				break;
			case CLASS:
			case ASSOCIATION:
				break;
			default:
				// Ignore.
		}
	}

	/**
	 * Initialisation of the {@link TLStructuredTypePartModel} with the help of the given
	 * {@link TLStructuredTypePart}.
	 */
	protected static void initWithPart(TLStructuredTypePartEditModel formModel, TLStructuredTypePartModel partModel, TLStructuredTypePart part) {
		formModel.setPartModel(partModel);

		partModel.setEditing(part);
		partModel.setOverride(part.isOverride());
		partModel.setName(part.getName());
		partModel.setFullQualifiedName(TLModelUtil.qualifiedName(part));
		partModel.setTypeSpec(TLModelUtil.qualifiedName(part.getType()));

		ResKey key = TLModelI18N.getI18NKey(part);
		partModel.setLabel(key);
		partModel.setDescription(new DefaultHtmlResKey(key.tooltip()));

		for (TLAnnotation annotation : part.getAnnotations()) {
			TLAttributeAnnotation attributeAnnotation = (TLAttributeAnnotation) annotation;
			TLAttributeAnnotation annotationCopy = TypedConfiguration.copy(attributeAnnotation);
			partModel.getAnnotations().add(annotationCopy);
		}
		partModel.setBag(part.isBag());
		partModel.setMandatory(part.isMandatory());
		partModel.setAbstract(part.isAbstract());
		partModel.setMultiple(part.isMultiple());
		partModel.setOrdered(part.isOrdered());

		PropertyDescriptor nameProperty = formModel.descriptor().getProperty(TLStructuredTypePartModel.NAME);
		ConfigurationListener listener = new ConfigurationListener() {
			@Override
			public void onChange(ConfigurationChange change) {
				TLStructuredTypePartModel model = (TLStructuredTypePartModel) change.getModel();

				ResKey label = model.getLabel();
				if (label == null) {
					model.setLabel(
						ResKey.literal(ResKey.langString(Locale.ENGLISH, change.getNewValue().toString())));
				}
			}
		};
		partModel.addConfigurationListener(nameProperty, listener);

	}

}
