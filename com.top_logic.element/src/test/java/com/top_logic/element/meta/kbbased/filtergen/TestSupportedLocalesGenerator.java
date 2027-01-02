/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased.filtergen;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.SimpleEditContext;
import com.top_logic.layout.form.model.utility.ListOptionModel;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Tests that the languages offered for an account are those the application supports, see
 * {@link SupportedLocalesGenerator}.
 */
@SuppressWarnings("javadoc")
public class TestSupportedLocalesGenerator extends TestCase {

	public void testLanguageOfAccount() {
		List<?> options = ThreadContext.inSystemContext(TestSupportedLocalesGenerator.class, () -> {
			TLStructuredTypePart language =
				(TLStructuredTypePart) TLModelUtil.resolveQualifiedName("tl.accounts:Person#language");
			return ((ListOptionModel<?>) AttributeOperations.allOptions(SimpleEditContext.createContext(language)))
				.getBaseModel();
		});

		assertFalse(options.isEmpty());
		assertEquals(ResourcesModule.getInstance().getSupportedLocales(), options);
	}

	public static Test suite() {
		return ElementWebTestSetup.createElementWebTestSetup(
			ServiceTestSetup.createSetup(TestSupportedLocalesGenerator.class, ModelService.Module.INSTANCE));
	}

}
