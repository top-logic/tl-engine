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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.ViewRef;
import com.top_logic.layout.view.security.AccessControl;

/**
 * Checks that every view calling the Java methods of an administration page demands the operation
 * {@value #ADMINISTRATION} itself, by an {@link ViewElement.Config#getAccessControl() access
 * control} of its own checked on the security root.
 *
 * <p>
 * The methods do not check the rights of the current user, see for example
 * {@link com.top_logic.layout.view.admin.system.SqlConsolePage}, and a view can be embedded
 * anywhere. The views of the same directory such a view reaches - its frames and dialogs - belong to
 * the page and are checked likewise, whether they call a method or not.
 * </p>
 *
 * <p>
 * The views are those on the class path of the test, so the test of a module checks the views the
 * module contributes, see {@link #suite(Class, String...)}.
 * </p>
 */
public class TestProtectedViews extends TestCase {

	/** The operation the views demand. */
	private static final String ADMINISTRATION = "Administration";

	/** The package of the page classes of this module, with its sub-packages. */
	public static final String ADMIN_PACKAGE = "com.top_logic.layout.view.admin.";

	private static final String VIEW_SUFFIX = ".view.xml";

	/** A reference to a method of a class, the way the properties of a view give it. */
	private static final Pattern METHOD_REFERENCE = Pattern.compile("([a-z][\\w]*(?:\\.\\w+)*\\.)[A-Z]\\w*#\\w+");

	private final List<String> _packages;

	/**
	 * Creates a {@link TestProtectedViews}.
	 */
	public TestProtectedViews(String name, List<String> packages) {
		super(name);
		_packages = packages;
	}

	@Override
	protected void runTest() throws Throwable {
		ThreadContext.inSystemContext(TestProtectedViews.class, () -> {
			checkViews();
			return null;
		});
	}

	private void checkViews() throws Exception {
		List<String> all = new ArrayList<>();
		collectViews(ViewLoader.VIEW_BASE_PATH, all);

		Set<String> packagesFound = new HashSet<>();
		Set<String> pages = new HashSet<>();
		for (String path : all) {
			ViewElement.Config view = ViewLoader.loadConfig(path);
			Matcher matcher = METHOD_REFERENCE.matcher(TypedConfiguration.toString(view));
			while (matcher.find()) {
				for (String prefix : _packages) {
					if (matcher.group(1).startsWith(prefix)) {
						packagesFound.add(prefix);
						pages.add(path);
					}
				}
			}
		}
		assertEquals("Every package has a page.", new HashSet<>(_packages), packagesFound);

		Set<String> checked = new HashSet<>();
		List<String> unprotected = new ArrayList<>();
		for (String page : pages) {
			check(page, directory(page), checked, unprotected);
		}
		if (!unprotected.isEmpty()) {
			fail("Views of the administration without <access-control operation=\"" + ADMINISTRATION + "\"/>:\n"
				+ String.join("\n", unprotected));
		}
	}

	private static void check(String path, String directory, Set<String> checked, List<String> unprotected)
			throws Exception {
		if (!path.startsWith(directory) || !checked.add(path)) {
			return;
		}
		ViewElement.Config view = ViewLoader.loadConfig(path);
		if (!demandsAdministration(view.getAccessControl())) {
			unprotected.add("  " + path);
		}
		Set<String> references = new HashSet<>();
		collectReferences(view, references);
		for (String reference : references) {
			check(reference, directory, checked, unprotected);
		}
	}

	private static boolean demandsAdministration(AccessControl access) {
		return access != null && access.getObject() == null && ADMINISTRATION.equals(access.getOperation().id());
	}

	private static String directory(String path) {
		return path.substring(0, path.lastIndexOf('/') + 1);
	}

	private static void collectReferences(Object value, Set<String> references) {
		if (value instanceof ViewRef view) {
			references.add(view.fullPath());
		} else if (value instanceof Collection<?> entries) {
			entries.forEach(entry -> collectReferences(entry, references));
		} else if (value instanceof Map<?, ?> entries) {
			entries.values().forEach(entry -> collectReferences(entry, references));
		} else if (value instanceof ConfigurationItem item) {
			for (PropertyDescriptor property : item.descriptor().getProperties()) {
				if (!property.isDerived() && !property.hasContainerAnnotation()) {
					collectReferences(item.value(property), references);
				}
			}
		}
	}

	private static void collectViews(String directory, List<String> found) {
		FileManager files = FileManager.getInstance();
		for (String resource : files.getResourcePaths(directory)) {
			String path = resource.startsWith("/") ? resource : "/" + resource;
			if (files.isDirectory(path)) {
				collectViews(path.endsWith("/") ? path : path + "/", found);
			} else if (path.endsWith(VIEW_SUFFIX)) {
				found.add(path);
			}
		}
	}

	/**
	 * The test checking the pages of this module.
	 */
	public static Test suite() {
		return suite(TestProtectedViews.class, ADMIN_PACKAGE);
	}

	/**
	 * The test checking the views on the class path of the test that call a method of a page class.
	 *
	 * @param owner
	 *        The test class in the module, naming the suite.
	 * @param packages
	 *        The packages of the page classes, each with a dot at the end. Classes in their
	 *        sub-packages belong to them.
	 */
	public static Test suite(Class<?> owner, String... packages) {
		TestSuite suite = new TestSuite(owner.getName());
		suite.addTest(new TestProtectedViews("testPagesDemandAdministration", List.of(packages)));
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(suite, TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
