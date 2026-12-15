/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.services;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;

import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKeyUtil;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.service.migration.StartupAction;
import com.top_logic.model.annotate.security.RoleConfig;
import com.top_logic.tool.boundsec.wrap.BoundedRole;

/**
 * {@link StartupAction} of the migration that makes the description of a role an internationalized
 * text: gives the roles declared in the configuration the
 * {@link RoleConfig#getDescription() description of their declaration}.
 *
 * <p>
 * The data migration carries the text a role had over as the text of the default language of the
 * application. For a declared role, that text is the copy of the description of the application in
 * the one language the role was created with. This action replaces it by the declared description
 * in all languages, for each declared role whose description
 * </p>
 *
 * <ul>
 * <li>is empty, or</li>
 * <li>is a text in a single language that is the declared description in one of the languages of
 * the application.</li>
 * </ul>
 *
 * <p>
 * Any other description was entered in the administration and is kept.
 * </p>
 *
 * @see InitialRolesManager#writeDeclaredDescription(BoundedRole, RoleConfig)
 */
public class InitDeclaredRoleDescriptions implements StartupAction {

	@Override
	public void perform() {
		InitialRolesManager manager = InitialRolesManager.getInstance();
		Collection<RoleConfig> declarations = manager.getConfig().getRoles();
		int updated = 0;
		for (RoleConfig declaration : declarations) {
			BoundedRole role = BoundedRole.getRoleByName(declaration.getName());
			if (role == null || declaration.getDescription() == null) {
				continue;
			}
			if (isCopyOfDeclaration(role.getDescriptionKey(), declaration.getDescription())) {
				InitialRolesManager.writeDeclaredDescription(role, declaration);
				updated++;
			}
		}
		Logger.info("Set the description of " + updated + " of " + declarations.size()
			+ " declared role(s) to the description of the declaration.", InitDeclaredRoleDescriptions.class);
	}

	/**
	 * Whether the given description of a role is nothing but a copy of the given declared
	 * description in one language, or no description at all.
	 */
	static boolean isCopyOfDeclaration(ResKey description, ResKey declared) {
		if (description == null) {
			return true;
		}
		Map<Locale, String> texts = ResKeyUtil.toMap(description);
		texts.values().removeIf(StringServices::isEmpty);
		if (texts.isEmpty()) {
			return true;
		}
		if (texts.size() > 1) {
			return false;
		}
		String text = texts.values().iterator().next().trim();
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			String declaredText = ResKeyUtil.getTranslation(declared, locale);
			if (declaredText != null && text.equals(declaredText.trim())) {
				return true;
			}
		}
		return false;
	}

}
