/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;

import static com.top_logic.element.meta.MetaElementUtil.*;
import static com.top_logic.model.util.TLModelUtil.*;


import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.col.CloseableIterator;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.html.i18n.DefaultHtmlResKey;
import com.top_logic.layout.form.declarative.DeclarativeFormBuilder;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.config.TLTypeAnnotation;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelUtil;

/**
 * {@link DeclarativeFormBuilder} for properties of a {@link TLClass}.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class TLStructuredTypeFormBuilder
		extends DeclarativeFormBuilder<TLClass, TLStructuredTypeEditModel> {

	/**
	 * Creates a {@link TLStructuredTypeFormBuilder} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TLStructuredTypeFormBuilder(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected Class<? extends TLClass> getModelType() {
		return TLClass.class;
	}

	@Override
	protected Class<? extends TLStructuredTypeEditModel> getFormType(Object contextModel) {
		return TLStructuredTypeEditModel.class;
	}
	
	@Override
	protected void initFormModel(TLStructuredTypeEditModel formModel, Object contextModel) {
		super.initFormModel(formModel, contextModel);
		
		boolean creating = getConfig().isCreate();
		formModel.setCreate(creating);

		if (creating) {
			if (contextModel instanceof TLModule) {
				formModel.setModule((TLModule) contextModel);
			} else if (contextModel instanceof TLType) {
				TLType editedType = (TLType) contextModel;
				formModel.setModule(editedType.getModule());
			}

			if (contextModel instanceof TLClass) {
				formModel.getGeneralizationTypes().add((TLClass) contextModel);
			}

			formModel.setInstances(false);
		}
	}

	@Override
	protected void fillFormModel(TLStructuredTypeEditModel formModel, TLClass businessModel) {
		TLClass type = businessModel;
		formModel.setEditedType(type);
		formModel.setTypeSpec(TLModelUtil.qualifiedName(type));
		formModel.setInstances(hasInstances(businessModel));
		formModel.setModule(type.getModule());
		formModel.setAbstract(type.isAbstract());
		formModel.setFinal(type.isFinal());
		formModel.setName(type.getName());
		formModel.setFullQualifiedName(TLModelUtil.qualifiedName(businessModel));
		formModel.getGeneralizationTypes().addAll(type.getGeneralizations());
		formModel.getSpecializationTypes().addAll(type.getSpecializations());

		ResKey key = TLModelNamingConvention.getTypeLabelKey(type);
		formModel.setLabel(key);
		formModel.setDescription(new DefaultHtmlResKey(key.tooltip()));

		for (TLAnnotation annotation : type.getAnnotations()) {
			TLTypeAnnotation typeAnnotation = (TLTypeAnnotation) annotation;
			TLTypeAnnotation copy = TypedConfiguration.copy(typeAnnotation);
			formModel.getAnnotations().add(copy);
		}
	}

	private boolean hasInstances(TLClass businessModel) {
		for (TLClass type : getConcreteSpecializations(businessModel)) {
			try (CloseableIterator<?> instances = iterateDirectInstances(type, TLObject.class)) {
				if (instances.hasNext()) {
					return true;
				}
			}
		}
		return false;
	}

}
