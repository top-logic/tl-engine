/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.boundsec;

import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.base.services.InitDeclaredRoleDescriptions;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKeyUtil;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.annotate.security.RoleConfig;
import com.top_logic.tool.boundsec.wrap.BoundedRole;

/**
 * Tests the description of a role declared in the configuration: the
 * {@link RoleConfig#getDescription() description of the declaration} is the
 * {@link BoundedRole#getDescriptionKey() description of the role} the {@link InitialRolesManager}
 * created, and {@link InitDeclaredRoleDescriptions} replaces the copy of it in a single language.
 */
@SuppressWarnings("javadoc")
public class TestDeclaredRoleDescriptions extends BasicTestCase {

	/** A role the configuration of the module declares with a description. */
	private static final String ROLE = "SecurityStructure.user";

	public void testCreatedRoleHasDeclaredDescription() {
		ResKey declared = declaration().getDescription();
		BoundedRole role = BoundedRole.getRoleByName(ROLE);

		assertNotNull("The role is declared with a description.", declared);
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			String text = ResKeyUtil.getTranslation(declared, locale);
			assertNotNull(locale.toString(), text);
			assertEquals(locale.toString(), text, ResKeyUtil.getTranslation(role.getDescriptionKey(), locale));
		}
		assertFalse(ResKeyUtil.getTranslation(declared, Locale.ENGLISH)
			.equals(ResKeyUtil.getTranslation(declared, Locale.GERMAN)));
	}

	public void testMissingDescriptionIsInitialized() {
		assertInitialized(null);
	}

	public void testCopyInOneLanguageIsReplaced() {
		String german = ResKeyUtil.getTranslation(declaration().getDescription(), Locale.GERMAN);

		assertInitialized(ResKey.builder().add(Locale.GERMAN, german).build());
		// The text of a role created in a German session, carried over as the text of the default
		// language.
		assertInitialized(ResKey.builder().add(Locale.ENGLISH, german).build());
	}

	public void testEnteredDescriptionIsKept() {
		assertKept(ResKey.builder().add(Locale.GERMAN, "Von einem Administrator eingegeben.").build());

		String english = ResKeyUtil.getTranslation(declaration().getDescription(), Locale.ENGLISH);
		assertKept(ResKey.builder().add(Locale.ENGLISH, english).add(Locale.GERMAN, "Eigener Text.").build());
	}

	private void assertInitialized(ResKey before) {
		ResKey declared = declaration().getDescription();
		BoundedRole role = BoundedRole.getRoleByName(ROLE);
		Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction();
		try {
			role.setDescription(before);
			new InitDeclaredRoleDescriptions().perform();
			for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
				assertEquals(locale.toString(), ResKeyUtil.getTranslation(declared, locale),
					ResKeyUtil.getTranslation(role.getDescriptionKey(), locale));
			}
		} finally {
			tx.rollback();
		}
	}

	private void assertKept(ResKey before) {
		BoundedRole role = BoundedRole.getRoleByName(ROLE);
		Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction();
		try {
			role.setDescription(before);
			new InitDeclaredRoleDescriptions().perform();
			for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
				assertEquals(locale.toString(), ResKeyUtil.getTranslation(before, locale),
					ResKeyUtil.getTranslation(role.getDescriptionKey(), locale));
			}
		} finally {
			tx.rollback();
		}
	}

	private static RoleConfig declaration() {
		for (RoleConfig declaration : InitialRolesManager.getInstance().getConfig().getRoles()) {
			if (ROLE.equals(declaration.getName())) {
				return declaration;
			}
		}
		throw new AssertionError("No declaration of the role '" + ROLE + "'.");
	}

	public static Test suite() {
		return ElementWebTestSetup.createElementWebTestSetup(new TestSuite(TestDeclaredRoleDescriptions.class));
	}

}
