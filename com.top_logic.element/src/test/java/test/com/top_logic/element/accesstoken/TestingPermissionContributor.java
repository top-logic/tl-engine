/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.accesstoken;

import java.util.Collection;
import java.util.List;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.accesstoken.AccessTokenPermissions.PermissionConfig;
import com.top_logic.element.accesstoken.AccessTokenPermissions.PermissionContributor;
import com.top_logic.element.accesstoken.SessionBinding;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * {@link PermissionContributor} for {@link TestAccessTokens}: one permission every account may
 * grant, one nobody may grant, one with the name of a configured permission, and one that binds to
 * the session.
 */
public class TestingPermissionContributor implements PermissionContributor {

	/** A contributed permission every account may grant, chosen in advance. */
	public static final String GRANTED = "test-contributed-granted";

	/** A contributed permission no account may grant. */
	public static final String WITHHELD = "test-contributed-withheld";

	/** A contributed permission that binds to the session. */
	public static final String SESSION = "test-contributed-session";

	/** The name of a configured permission, which wins over this contribution. */
	public static final String CONFIGURED = "test-a";

	/** The heading of the contributed permissions. */
	public static final ResKey CATEGORY = ResKey.text("Contributed");

	private final List<PermissionConfig> _permissions = List.of(
		permission(GRANTED, true, null),
		permission(WITHHELD, false, null),
		permission(CONFIGURED, false, null),
		permission(SESSION, false, sessionBinding()));

	@Override
	public Collection<PermissionConfig> getPermissions() {
		return _permissions;
	}

	@Override
	public boolean isAvailable(PermissionConfig permission, Person account) {
		return !WITHHELD.equals(permission.getName());
	}

	private static PolymorphicConfiguration<TestingSessionBinding> sessionBinding() {
		try {
			return TypedConfiguration.createConfigItemForImplementationClass(TestingSessionBinding.class);
		} catch (ConfigurationException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static PermissionConfig permission(String name, boolean preselected,
			PolymorphicConfiguration<? extends SessionBinding> binding) {
		PermissionConfig result = TypedConfiguration.newConfigItem(PermissionConfig.class);
		result.setName(name);
		result.setLabel(ResKey.text(name));
		result.setDescription(ResKey.text("Description of " + name));
		result.setCategory(CATEGORY);
		result.setPreselected(preselected);
		if (binding != null) {
			result.setSessionBinding(binding);
		}
		return result;
	}
}
