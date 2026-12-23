/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;


import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;

/**
 * Editor for backwards {@link TLReference}s.
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public class TLBackReferenceFormBuilder extends TLReferenceFormBuilder {

	/**
	 * Creates a {@link TLBackReferenceFormBuilder} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public TLBackReferenceFormBuilder(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected Class<? extends TLModelPart> getModelType() {
		return TLReference.class;
	}

	@Override
	protected Class<? extends TLBackReferenceEditModel> getFormType(Object contextModel) {
		return TLBackReferenceEditModel.class;
	}

	@Override
	protected void initFormModel(TLStructuredTypePartEditModel formModel, Object contextModel) {
		formModel.setCreating(getConfig().isCreate());
		if (getConfig().isCreate()) {
			if (contextModel instanceof TLReference) {
				formModel.setContextType((TLStructuredType) ((TLStructuredTypePart) contextModel).getType());
				TLBackReferenceModel partModel = (TLBackReferenceModel) formModel.getPartModel();
				partModel.setOtherEnd((TLReference) contextModel);
				partModel.setOtherEndSelectable(false);
			} else {
				formModel.setContextType((TLStructuredType) contextModel);
			}
		} else {
			formModel.setContextType(((TLStructuredTypePart) contextModel).getOwner());
		}
	}

}
