/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewFunctions;
import com.top_logic.layout.view.element.FieldElement;
import com.top_logic.layout.view.element.FieldsElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.model.TLClass;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests the fields generated for the type of an object.
 *
 * <p>
 * The test model {@value #TYPE_FIELDS_MODULE} declares a type <code>Base</code> with the attributes
 * <code>name</code> and <code>internalNote</code> (hidden by its display annotation), and its
 * subtype <code>Sub</code> with the attribute <code>extra</code>.
 * </p>
 */
public class TestTypeFields extends AbstractModelAccessTest {

	private static final String TYPE_FIELDS_MODULE = "TestViewTypeFields";

	private static final String SUB = "Sub";

	/**
	 * {@link ViewFunctions#fields(TLClass)} writes a field for each attribute of the type, the
	 * inherited ones included, and none for an attribute the model hides.
	 */
	public void testViewFieldsIncludesInheritedAttributes() {
		ViewElement.Config view = ViewFunctions.fields(typeFieldsType(SUB));

		FieldsElement.Config grid = (FieldsElement.Config) view.getContent();
		List<String> attributes = grid.getChildren().stream()
			.map(FieldElement.Config.class::cast)
			.map(FieldElement.Config::getAttribute)
			.toList();
		assertTrue("Inherited attribute missing: " + attributes, attributes.contains("name"));
		assertTrue("Own attribute missing: " + attributes, attributes.contains("extra"));
		assertFalse("Hidden attribute shown: " + attributes, attributes.contains("internalNote"));
		assertEquals("Each attribute once: " + attributes, attributes.size(),
			attributes.stream().distinct().count());
	}

	private static TLClass typeFieldsType(String name) {
		return (TLClass) TLModelUtil.findType(model(),
			TYPE_FIELDS_MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + name);
	}

	/**
	 * The test suite, starting the services building the fields.
	 */
	public static Test suite() {
		return suiteWith(TestTypeFields.class, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE);
	}

}
