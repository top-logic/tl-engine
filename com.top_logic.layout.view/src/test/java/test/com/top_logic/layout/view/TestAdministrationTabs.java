/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.view.ReferenceElement;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.element.TabBarElement;
import com.top_logic.layout.view.element.TabBarElement.TabConfig;
import com.top_logic.layout.view.security.WithAccessControl;

/**
 * Checks that every tab of the administration declares the operation it requires: the tabs of the
 * sections and the tabs of the views in each section each carry an
 * {@link WithAccessControl#getAccessControl() access control} of their own.
 *
 * <p>
 * The administration is the view {@value #ADMINISTRATION_VIEW} as the {@link ViewLoader} merges it
 * from the modules on the class path of the test, so the tabs a module contributes with an overlay
 * are checked wherever the test runs with that module. A tab whose content is a view with a tab bar
 * as its content - a section a module defines in a view of its own - is followed into that view.
 * </p>
 *
 * <p>
 * An application opens a single view of the administration to a role by replacing the operation of
 * the tabs leading to it. A tab without a check of its own would be displayed to every user reaching
 * the tab bar it belongs to.
 * </p>
 */
public class TestAdministrationTabs extends TestCase {

	/** The view of the administration, relative to the directory of the views. */
	public static final String ADMINISTRATION_VIEW = "admin/admin.view.xml";

	/**
	 * Creates a {@link TestAdministrationTabs}.
	 */
	public TestAdministrationTabs(String name) {
		super(name);
	}

	/**
	 * Every tab of the administration has an access control.
	 */
	public void testEveryTabChecksAnOperation() throws Throwable {
		List<String> unguarded = new ArrayList<>();
		ThreadContext.inSystemContext(TestAdministrationTabs.class, () -> {
			checkView(ViewLoader.fullPath(ADMINISTRATION_VIEW), new HashSet<>(), unguarded);
			return null;
		});
		if (!unguarded.isEmpty()) {
			fail("Tabs of the administration without <access-control>:\n" + String.join("\n", unguarded));
		}
	}

	private static void checkView(String viewPath, Set<String> seen, List<String> unguarded)
			throws ConfigurationException {
		if (!seen.add(viewPath)) {
			return;
		}
		ViewElement.Config view = ViewLoader.loadConfig(viewPath);
		if (view.getContent() instanceof TabBarElement.Config tabBar) {
			checkTabs(tabBar, seen, unguarded);
		}
	}

	private static void checkTabs(ConfigurationItem item, Set<String> seen, List<String> unguarded)
			throws ConfigurationException {
		if (item instanceof TabConfig tab && tab.getAccessControl() == null) {
			unguarded.add("  tab '" + tab.getId() + "' at " + tab.location());
		}
		if (item instanceof ReferenceElement.Config reference) {
			checkView(reference.getView().fullPath(), seen, unguarded);
			return;
		}
		for (PropertyDescriptor property : item.descriptor().getProperties()) {
			if (property.isDerived() || property.hasContainerAnnotation()) {
				continue;
			}
			Object value = item.value(property);
			if (value instanceof Collection<?> entries) {
				for (Object entry : entries) {
					descend(entry, seen, unguarded);
				}
			} else if (value instanceof Map<?, ?> entries) {
				for (Object entry : entries.values()) {
					descend(entry, seen, unguarded);
				}
			} else {
				descend(value, seen, unguarded);
			}
		}
	}

	private static void descend(Object value, Set<String> seen, List<String> unguarded)
			throws ConfigurationException {
		if (value instanceof ConfigurationItem child) {
			checkTabs(child, seen, unguarded);
		}
	}

	/**
	 * The test checking the administration as this module defines it.
	 */
	public static Test suite() {
		return suite(TestAdministrationTabs.class);
	}

	/**
	 * The test checking the administration as the modules on the class path of the test define it.
	 *
	 * @param owner
	 *        The test class in the module, naming the suite.
	 */
	public static Test suite(Class<?> owner) {
		TestSuite suite = new TestSuite(owner.getName());
		suite.addTestSuite(TestAdministrationTabs.class);
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(suite, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
