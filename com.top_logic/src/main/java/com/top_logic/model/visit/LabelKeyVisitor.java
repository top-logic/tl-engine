/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.visit;

import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.gui.layout.list.FastListElementLabelProvider;
import com.top_logic.model.TLAssociation;
import com.top_logic.model.TLAssociationEnd;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLModelVisitor;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLReference;
import com.top_logic.model.resources.TLTypePartResourceProvider;
import com.top_logic.model.util.TLModelNamingConvention;

/**
 * {@link TLModelVisitor} computing the {@link ResKey} of the label of a model element.
 *
 * <p>
 * The key includes the fallback for an element without translation.
 * </p>
 *
 * @see #labelKey(TLModelPart)
 * @see LabelVisitor The label in the language of the session.
 */
public class LabelKeyVisitor implements TLModelVisitor<ResKey, Void> {

	/** Singleton {@link LabelKeyVisitor} instance. */
	public static final LabelKeyVisitor INSTANCE = new LabelKeyVisitor();

	/**
	 * Creates a {@link LabelKeyVisitor}.
	 */
	protected LabelKeyVisitor() {
		// singleton instance
	}

	/**
	 * The {@link ResKey} of the label of the given model element.
	 */
	public static ResKey labelKey(TLModelPart part) {
		return part.visit(INSTANCE, null);
	}

	@Override
	public ResKey visitModel(TLModel model, Void arg) {
		return I18NConstants.MODEL_NAME;
	}

	@Override
	public ResKey visitPrimitive(TLPrimitive model, Void arg) {
		return TLModelNamingConvention.getTypeLabelKey(model);
	}

	@Override
	public ResKey visitClass(TLClass model, Void arg) {
		return TLModelNamingConvention.getTypeLabelKey(model);
	}

	@Override
	public ResKey visitAssociation(TLAssociation model, Void arg) {
		return TLModelNamingConvention.getTypeLabelKey(model);
	}

	@Override
	public ResKey visitProperty(TLProperty model, Void arg) {
		return TLTypePartResourceProvider.labelKey(model);
	}

	@Override
	public ResKey visitReference(TLReference model, Void arg) {
		return TLTypePartResourceProvider.labelKey(model);
	}

	@Override
	public ResKey visitAssociationEnd(TLAssociationEnd model, Void arg) {
		return TLTypePartResourceProvider.labelKey(model);
	}

	@Override
	public ResKey visitClassifier(TLClassifier model, Void arg) {
		return FastListElementLabelProvider.labelKey(model);
	}

	@Override
	public ResKey visitEnumeration(TLEnumeration model, Void arg) {
		return FastListElementLabelProvider.labelKey(model);
	}

	@Override
	public ResKey visitModule(TLModule model, Void arg) {
		return ResKey.fallback(LabelVisitor.getModuleResourceKey(model), ResKey.text(model.getName()));
	}

}
