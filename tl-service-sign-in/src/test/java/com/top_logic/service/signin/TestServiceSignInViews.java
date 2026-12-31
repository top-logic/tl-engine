/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.element.FieldElement;
import com.top_logic.layout.view.element.FormElement;

/**
 * The dialog of the command "Sign in to service" loads with the overlays of every module, and takes
 * the token as a field of its form.
 *
 * <p>
 * That the overlays of this module merge onto the views of tl-layout-view (the command beside "New
 * token", the section of the sign-ins in the administration) is checked by loading every view of
 * the module ({@link TestServiceSignInViewScripts}): a merge onto an id the base no
 * longer has fails there.
 * </p>
 */
public class TestServiceSignInViews extends TestCase {

	/** The dialog of the command "Sign in to service". */
	private static final String SIGN_IN_DIALOG = "/WEB-INF/views/tl-service-sign-in/sign-in.view.xml";

	/**
	 * The dialog loads with the overlays of every module, and the token is a field of its form, so
	 * the token goes through the form object only.
	 */
	public void testDialogLoads() throws Exception {
		ConfigurationItem dialog = ViewLoader.loadConfig(SIGN_IN_DIALOG);
		FormElement.Config form = search(dialog, FormElement.Config.class, f -> true);
		assertNotNull("The dialog has a form.", form);
		assertNotNull("The token is a field of the form.",
			search(form, FieldElement.Config.class, f -> ServiceSignInWithCredentialsAction.TOKEN_ATTR.equals(f.getAttribute())));
	}

	/**
	 * The first configuration of the given type in the tree below the given one that the given
	 * test accepts, following only the properties that hold configurations.
	 */
	private static <T extends ConfigurationItem> T search(ConfigurationItem root, Class<T> type,
			Predicate<? super T> test) {
		if (type.isInstance(root) && test.test(type.cast(root))) {
			return type.cast(root);
		}
		for (PropertyDescriptor property : root.descriptor().getProperties()) {
			switch (property.kind()) {
				case ITEM:
				case LIST:
				case ARRAY:
				case MAP: {
					T found = searchIn(root.value(property), type, test);
					if (found != null) {
						return found;
					}
					break;
				}
				default:
					break;
			}
		}
		return null;
	}

	private static <T extends ConfigurationItem> T searchIn(Object value, Class<T> type, Predicate<? super T> test) {
		if (value instanceof ConfigurationItem item) {
			return search(item, type, test);
		}
		Collection<?> entries = value instanceof Map<?, ?> map ? map.values()
			: value instanceof Collection<?> collection ? collection : List.of();
		for (Object entry : entries) {
			T found = searchIn(entry, type, test);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/** Boots the module system so that the views of every module on the class path are read. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(TestServiceSignInViews.class);
	}
}
