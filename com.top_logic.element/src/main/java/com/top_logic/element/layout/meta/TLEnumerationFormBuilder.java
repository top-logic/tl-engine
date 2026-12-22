/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;

import java.util.List;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.html.i18n.DefaultHtmlResKey;
import com.top_logic.layout.form.declarative.DeclarativeFormBuilder;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.annotate.TLClassifierAnnotation;
import com.top_logic.model.config.TLTypeAnnotation;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelUtil;

/**
 * {@link DeclarativeFormBuilder} for properties of a {@link TLEnumeration}.
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public class TLEnumerationFormBuilder
		extends DeclarativeFormBuilder<TLEnumeration, TLEnumerationEditModel> {

	/**
	 * Creates a {@link TLEnumerationFormBuilder} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public TLEnumerationFormBuilder(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected Class<? extends TLEnumeration> getModelType() {
		return TLEnumeration.class;
	}

	@Override
	protected Class<? extends TLEnumerationEditModel> getFormType(Object contextModel) {
		return TLEnumerationEditModel.class;
	}

	@Override
	protected void fillFormModel(TLEnumerationEditModel formModel, TLEnumeration enumeration) {
		formModel.setName(enumeration.getName());
		formModel.setFullQualifiedName(TLModelUtil.qualifiedName(enumeration));
		formModel.setModule(enumeration.getModule());

		fillClassifiers(formModel, enumeration);
		fillI18N(formModel, enumeration);
		fillAnnotations(formModel, enumeration);
	}

	@Override
	protected void initFormModel(TLEnumerationEditModel formModel, Object contextModel) {
		super.initFormModel(formModel, contextModel);

		boolean creating = getConfig().isCreate();
		formModel.setCreate(creating);

		if (contextModel instanceof TLModule) {
			formModel.setModule((TLModule) contextModel);
		} else if (contextModel instanceof TLType) {
			TLType editedType = (TLType) contextModel;

			formModel.setModule(editedType.getModule());
		}
	}

	private void fillAnnotations(TLEnumerationEditModel formModel, TLEnumeration enumeration) {
		for (TLAnnotation annotation : enumeration.getAnnotations()) {
			TLTypeAnnotation typeAnnotation = (TLTypeAnnotation) annotation;
			TLTypeAnnotation copy = TypedConfiguration.copy(typeAnnotation);
			formModel.getAnnotations().add(copy);
		}
	}

	private void fillI18N(TLEnumerationEditModel formModel, TLEnumeration enumeration) {
		ResKey key = TLModelNamingConvention.enumKey(enumeration);

		formModel.setLabel(key);
		formModel.setDescription(new DefaultHtmlResKey(key.tooltip()));
	}

	private void fillClassifiers(TLEnumerationEditModel formModel, TLEnumeration enumeration) {
		List<TLClassifierModel> classifiers = formModel.getI18NClassifiersConfig();

		for(TLClassifier classifier : enumeration.getClassifiers()) {
			TLClassifierModel classifierModel = TypedConfiguration.newConfigItem(TLClassifierModel.class);

			classifierModel.setName(classifier.getName());
			classifierModel.setFullQualifiedName(TLModelUtil.qualifiedName(classifier));
			classifierModel.setDefault(classifier.isDefault());
			classifierModel.setCreate(false);

			ResKey key = TLModelNamingConvention.classifierKey(classifier);
			classifierModel.setLabel(key);
			classifierModel.setDescription(new DefaultHtmlResKey(key.tooltip()));

			for (TLAnnotation annotation : classifier.getAnnotations()) {
				TLClassifierAnnotation classifierAnnotation = (TLClassifierAnnotation) annotation;
				TLClassifierAnnotation copy = TypedConfiguration.copy(classifierAnnotation);
				classifierModel.getAnnotations().add(copy);
			}

			classifiers.add(classifierModel);
		}
	}

}
