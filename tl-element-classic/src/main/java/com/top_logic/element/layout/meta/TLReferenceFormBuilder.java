/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLReference;
import com.top_logic.model.util.TLModelUtil;

/**
 * Editor for {@link TLReference}s.
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public class TLReferenceFormBuilder extends TLStructuredTypePartFormBuilder {

	/**
	 * Creates a {@link TLReferenceFormBuilder} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public TLReferenceFormBuilder(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected Class<? extends TLModelPart> getModelType() {
		return TLReference.class;
	}

	@Override
	protected Class<? extends TLReferenceEditModel> getFormType(Object contextModel) {
		return TLReferenceEditModel.class;
	}

	/**
	 * Initialisation of the {@link TLReferenceModel} with the help of the given {@link TLReference}.
	 */
	public static void initWithReference(TLStructuredTypePartEditModel formModel, TLReference reference) {
		TLReferenceModel referenceModel = TypedConfiguration.newConfigItem(TLReferenceModel.class);
		referenceModel.setAggregate(reference.getEnd().isAggregate());
		referenceModel.setComposite(reference.getEnd().isComposite());
		referenceModel.setNavigate(reference.getEnd().canNavigate());
		referenceModel.setKind(TLMetaModelUtil.getReferenceKind(reference));
		referenceModel.setHistoryType(reference.getHistoryType());
		referenceModel.setDeletionPolicy(reference.getDeletionPolicy());

		TLReference inverse = TLModelUtil.getOtherEnd(reference.getEnd()).getReference();
		if (inverse != null) {
			referenceModel.setInverseReference(inverse.getName());
		}
		initWithPart(formModel, referenceModel, reference);
	}

}
