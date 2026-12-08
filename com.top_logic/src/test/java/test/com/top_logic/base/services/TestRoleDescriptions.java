/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.base.services;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKeyUtil;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.model.annotate.security.RoleConfig;

/**
 * Checks that every role the application declares is described: each role in the
 * {@link InitialRolesManager.Config#getRoles() configuration} of the {@link InitialRolesManager}
 * declares a {@link RoleConfig#getDescription() description} with a text in German and in
 * English.
 *
 * <p>
 * The roles are those of the configuration the test runs with, so a module running this test
 * checks its own roles together with those of the modules it depends on. The description is what
 * the administration shows as the tooltip of the role.
 * </p>
 */
public class TestRoleDescriptions extends TestCase {

	/** The languages every declared role is described in. */
	public static final List<Locale> LANGUAGES = List.of(Locale.GERMAN, Locale.ENGLISH);

	/**
	 * Creates a {@link TestRoleDescriptions}.
	 */
	public TestRoleDescriptions(String name) {
		super(name);
	}

	/**
	 * Every declared role has a description in each of the {@link #LANGUAGES}.
	 */
	public void testEveryDeclaredRoleIsDescribed() throws Exception {
		InitialRolesManager.Config config = (InitialRolesManager.Config) ApplicationConfig.getInstance()
			.getServiceConfiguration(InitialRolesManager.class);
		List<String> missing = new ArrayList<>();
		for (RoleConfig role : config.getRoles()) {
			ResKey description = role.getDescription();
			for (Locale locale : LANGUAGES) {
				String text = description == null ? null : ResKeyUtil.getTranslation(description, locale);
				if (StringServices.isEmpty(text)) {
					missing.add("  " + role.getName() + " (" + locale + ")");
				}
			}
		}
		if (!missing.isEmpty()) {
			fail("Declared roles without a description in their declaration:\n" + String.join("\n", missing));
		}
	}

	/**
	 * The test checking the roles of this module.
	 */
	public static Test suite() {
		return suite(TestRoleDescriptions.class);
	}

	/**
	 * The test checking the roles declared in the configuration of the module the test runs in.
	 *
	 * @param owner
	 *        The test class in the module, naming the suite.
	 */
	public static Test suite(Class<?> owner) {
		TestSuite suite = new TestSuite(owner.getName());
		suite.addTestSuite(TestRoleDescriptions.class);
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(suite, ResourcesModule.Module.INSTANCE));
	}

}
