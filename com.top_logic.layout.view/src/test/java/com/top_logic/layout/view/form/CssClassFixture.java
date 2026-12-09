/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Collections;

import test.com.top_logic.layout.view.form.IdentifiedObject;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.element.meta.kbbased.storage.mappings.DirectMapping;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.annotate.ui.CssClassProvider;
import com.top_logic.model.annotate.ui.TLCssClass;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.util.TLModelUtil;

/**
 * A type of orders whose attributes carry {@link TLCssClass} annotations, for the tests of the
 * displays evaluating that annotation.
 *
 * <p>
 * The algorithm {@link Threshold} marks an amount above {@link #LIMIT} with {@link #HIGH} and gives
 * every other amount no class.
 * </p>
 */
public class CssClassFixture {

	/** Name of the attribute with a static class only. */
	public static final String FIXED = "fixed";

	/** Name of the attribute with a computed class only. */
	public static final String DYNAMIC = "dynamic";

	/** Name of the attribute with a static and a computed class. */
	public static final String BOTH = "both";

	/** Name of the attribute whose value type is annotated. */
	public static final String TYPED = "typed";

	/** Name of the attribute without annotation. */
	public static final String PLAIN = "plain";

	/** Name of the attribute whose annotation states neither a static nor a computed class. */
	public static final String EMPTY = "empty";

	/** Name of the attribute replacing the default classes with a static and a computed one. */
	public static final String OVERRIDING = "overriding";

	/** The static class of the annotated attributes. */
	public static final String MARKED = "marked";

	/** The static class annotated to the value type of {@link #TYPED}. */
	public static final String RATED = "rated";

	/** The class {@link Threshold} computes for an amount above the {@link #LIMIT}. */
	public static final String HIGH = "high";

	/** The amount above which {@link Threshold} computes {@link #HIGH}. */
	public static final int LIMIT = 100;

	private static final String CSS_CLASS_TAG = "css-class";

	private final TLClass _orderType;

	/**
	 * Creates a {@link CssClassFixture} with a model of its own.
	 */
	public CssClassFixture() throws ConfigurationException {
		TLModelImpl model = new TLModelImpl();
		TLModule module = TLModelUtil.addModule(model, "test.CssClassFixture");
		TLPrimitive amount = TLModelUtil.addDatatype(module, module, "Amount", Kind.INT, directMapping());
		TLPrimitive rating = TLModelUtil.addDatatype(module, module, "Rating", Kind.INT, directMapping());
		rating.setAnnotation(cssClass("<css-class value='" + RATED + "'/>"));

		_orderType = TLModelUtil.addClass(module, "Order");
		TLModelUtil.addProperty(_orderType, FIXED, amount)
			.setAnnotation(cssClass("<css-class value='" + MARKED + "'/>"));
		TLModelUtil.addProperty(_orderType, DYNAMIC, amount)
			.setAnnotation(cssClass("<css-class>" + threshold() + "</css-class>"));
		TLModelUtil.addProperty(_orderType, BOTH, amount)
			.setAnnotation(cssClass("<css-class value='" + MARKED + "'>" + threshold() + "</css-class>"));
		TLModelUtil.addProperty(_orderType, TYPED, rating);
		TLModelUtil.addProperty(_orderType, PLAIN, amount);
		TLModelUtil.addProperty(_orderType, EMPTY, amount).setAnnotation(cssClass("<css-class/>"));
		TLModelUtil.addProperty(_orderType, OVERRIDING, amount).setAnnotation(
			cssClass("<css-class value='" + MARKED + "' override='true'>" + threshold() + "</css-class>"));
	}

	/**
	 * The type of the orders.
	 */
	public TLClass orderType() {
		return _orderType;
	}

	/**
	 * The attribute of the given name of an order.
	 */
	public TLStructuredTypePart part(String name) {
		return _orderType.getPartOrFail(name);
	}

	/**
	 * A new order holding the given amount in each of its attributes.
	 */
	public IdentifiedObject newOrder(int amount) {
		IdentifiedObject result = new IdentifiedObject(_orderType);
		for (TLStructuredTypePart part : _orderType.getAllParts()) {
			result.tUpdate(part, Integer.valueOf(amount));
		}
		return result;
	}

	/**
	 * Parses a {@link TLCssClass} annotation as a model declares it.
	 */
	public static TLCssClass cssClass(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(CssClassFixture.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(CSS_CLASS_TAG,
			TypedConfiguration.getConfigurationDescriptor(TLCssClass.class)));
		reader.setSource(CharacterContents.newContent(xml));
		TLCssClass result = (TLCssClass) reader.read();
		context.checkErrors();
		return result;
	}

	private static String threshold() {
		return "<dynamic-css-class class='" + Threshold.class.getName() + "'/>";
	}

	private static StorageMapping<?> directMapping() throws ConfigurationException {
		PolymorphicConfiguration<?> config =
			TypedConfiguration.createConfigItemForImplementationClass(DirectMapping.class);
		config.update(config.descriptor().getProperty(DirectMapping.Config.APPLICATION_TYPE), Integer.class);
		return (StorageMapping<?>) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/**
	 * {@link CssClassProvider} computing {@link CssClassFixture#HIGH} for an amount above the
	 * {@link CssClassFixture#LIMIT}, remembering what it was last asked for.
	 */
	public static class Threshold implements CssClassProvider {

		/** The object the class was last computed for. */
		public static TLObject lastModel;

		/** The attribute the class was last computed for. */
		public static TLStructuredTypePart lastAttribute;

		@Override
		public String getCssClass(TLObject model, TLStructuredTypePart attribute, Object value) {
			lastModel = model;
			lastAttribute = attribute;
			return value instanceof Number number && number.intValue() > LIMIT ? HIGH : null;
		}

	}

}
