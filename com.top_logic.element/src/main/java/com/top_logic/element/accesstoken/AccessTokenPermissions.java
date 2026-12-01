/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.accesstoken;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.RuntimeCategory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * The permissions an {@link AccessToken} can grant.
 *
 * <p>
 * A token carries the names of its permissions, and an endpoint that accepts tokens accepts only
 * those with its permission. This service knows no endpoint: the module that offers an endpoint
 * contributes the permission it requires through its configuration, as
 * </p>
 *
 * <pre>
 * &lt;config service-class="com.top_logic.element.accesstoken.AccessTokenPermissions"&gt;
 *   &lt;instance&gt;
 *     &lt;permissions&gt;
 *       &lt;permission name="ui-act" label="..." implies="ui-observe"/&gt;
 *     &lt;/permissions&gt;
 *   &lt;/instance&gt;
 * &lt;/config&gt;
 * </pre>
 *
 * <p>
 * A module whose permissions follow from its own configuration contributes them through a
 * {@link PermissionContributor} instead, listed under {@link Config#getContributors()}. A contributed
 * permission can be offered to some accounts only, see
 * {@link PermissionContributor#isAvailable(PermissionConfig, Person)}.
 * </p>
 *
 * <p>
 * A token can only be created with permissions listed here or contributed, and only with those
 * available to its owner.
 * </p>
 *
 * @see AccessTokens#create(com.top_logic.knowledge.wrap.person.Person, String, Integer, Collection,
 *      String)
 */
@Label("Access token permissions")
@ServiceCategory.Of(RuntimeCategory.class)
public class AccessTokenPermissions extends ConfiguredManagedClass<AccessTokenPermissions.Config> {

	/**
	 * Configuration of {@link AccessTokenPermissions}.
	 */
	public interface Config extends ConfiguredManagedClass.Config<AccessTokenPermissions> {

		/** @see #getPermissions() */
		String PERMISSIONS = "permissions";

		/** @see #getContributors() */
		String CONTRIBUTORS = "contributors";

		/**
		 * The permissions an access token can grant, by their names.
		 */
		@Name(PERMISSIONS)
		@Key(PermissionConfig.NAME_ATTRIBUTE)
		@EntryTag(PermissionConfig.TAG_NAME)
		Map<String, PermissionConfig> getPermissions();

		/**
		 * Modules that contribute further permissions, computed from their own configuration.
		 *
		 * <p>
		 * A permission listed under {@link #getPermissions()} wins over a contributed one of the same
		 * name.
		 * </p>
		 */
		@Name(CONTRIBUTORS)
		@EntryTag(CONTRIBUTOR_TAG)
		List<PolymorphicConfiguration<? extends PermissionContributor>> getContributors();

		/** Tag of a contributor in {@link #getContributors()}. */
		String CONTRIBUTOR_TAG = "contributor";
	}

	/**
	 * Contributes {@link PermissionConfig permissions} that follow from the configuration of another
	 * module.
	 *
	 * <p>
	 * Asked on every use, so that the contributed permissions follow a change of that configuration
	 * at runtime. An implementation returns the same {@link PermissionConfig} instances as long as
	 * its source does not change, because a permission chosen in a dialog is compared with the
	 * offered ones.
	 * </p>
	 */
	public interface PermissionContributor {

		/**
		 * The permissions contributed now.
		 *
		 * @return The permissions, never <code>null</code>. A name must not contain white space.
		 */
		Collection<PermissionConfig> getPermissions();

		/**
		 * Whether the given contributed permission may be granted by a token of the given account.
		 *
		 * @param permission
		 *        One of the {@link #getPermissions() contributed permissions}.
		 * @param account
		 *        The owner of the token.
		 */
		boolean isAvailable(PermissionConfig permission, Person account);
	}

	/**
	 * One permission an access token can grant.
	 *
	 * <p>
	 * The {@link #getName() name} is what a token stores; it contains no white space, because a
	 * token stores the names of its permissions separated by
	 * {@link AccessTokens#PERMISSION_SEPARATOR}.
	 * </p>
	 */
	public interface PermissionConfig extends NamedConfigMandatory {

		/** Tag of a permission in {@link Config#getPermissions()}. */
		String TAG_NAME = "permission";

		/** @see #getLabel() */
		String LABEL = "label";

		/** @see #getImplies() */
		String IMPLIES = "implies";

		/** @see #getSessionBinding() */
		String SESSION_BINDING = "session-binding";

		/** @see #getDescription() */
		String DESCRIPTION = "description";

		/** @see #getCategory() */
		String CATEGORY = "category";

		/** @see #isPreselected() */
		String PRESELECTED = "preselected";

		/**
		 * How the permission is shown to the person creating a token.
		 */
		@Name(LABEL)
		@Mandatory
		ResKey getLabel();

		/**
		 * @see #getLabel()
		 */
		void setLabel(ResKey value);

		/**
		 * What a client with this permission can do, shown to the person creating a token.
		 */
		@Name(DESCRIPTION)
		@Nullable
		ResKey getDescription();

		/**
		 * @see #getDescription()
		 */
		void setDescription(ResKey value);

		/**
		 * The heading under which the permission is offered, together with the other permissions of
		 * the same heading.
		 *
		 * <p>
		 * Empty for a permission offered without a heading.
		 * </p>
		 */
		@Name(CATEGORY)
		@Nullable
		ResKey getCategory();

		/**
		 * @see #getCategory()
		 */
		void setCategory(ResKey value);

		/**
		 * Whether the permission is chosen in advance when a person creates a token.
		 */
		@Name(PRESELECTED)
		boolean isPreselected();

		/**
		 * @see #isPreselected()
		 */
		void setPreselected(boolean value);

		/**
		 * Names of further permissions a token with this permission has as well.
		 */
		@Name(IMPLIES)
		@Format(CommaSeparatedStrings.class)
		List<String> getImplies();

		/**
		 * How the endpoint of the permission finds the session the token was issued from.
		 *
		 * <p>
		 * A permission with a session binding acts only in the session the token was issued from:
		 * a token with such a permission stores the key of that session, under which the binding
		 * registers it. Empty for a permission that does not bind to the session.
		 * </p>
		 *
		 * @see AccessToken#getSessionKey()
		 */
		@Name(SESSION_BINDING)
		PolymorphicConfiguration<? extends SessionBinding> getSessionBinding();

		/**
		 * @see #getSessionBinding()
		 */
		void setSessionBinding(PolymorphicConfiguration<? extends SessionBinding> value);
	}

	private final Map<String, SessionBinding> _sessionBindings = new HashMap<>();

	private final List<PermissionContributor> _contributors;

	/**
	 * The session bindings of contributed permissions, created on first use.
	 */
	private final Map<PermissionConfig, SessionBinding> _contributedBindings = new ConcurrentHashMap<>();

	/**
	 * Creates a {@link AccessTokenPermissions} from configuration.
	 */
	public AccessTokenPermissions(InstantiationContext context, Config config) {
		super(context, config);

		_contributors = TypedConfiguration.getInstanceList(context, config.getContributors());

		Map<String, PermissionConfig> permissions = config.getPermissions();
		for (PermissionConfig permission : permissions.values()) {
			String name = permission.getName();
			if (permission.getSessionBinding() != null) {
				_sessionBindings.put(name, context.getInstance(permission.getSessionBinding()));
			}
			if (!isValidName(name)) {
				context.error("An access token permission name must not contain white space: '" + name + "' at "
					+ permission.location());
			}
			for (String implied : permission.getImplies()) {
				if (!permissions.containsKey(implied)) {
					context.error("The access token permission '" + name + "' implies the unknown permission '"
						+ implied + "' at " + permission.location());
				}
			}
		}
	}

	private static boolean isValidName(String name) {
		return !name.isEmpty() && name.equals(name.strip()) && name.chars().noneMatch(Character::isWhitespace);
	}

	/**
	 * All permissions an access token can grant: the configured ones followed by the contributed
	 * ones.
	 */
	public Collection<PermissionConfig> getPermissions() {
		Map<String, PermissionConfig> result = new LinkedHashMap<>(getConfig().getPermissions());
		for (PermissionContributor contributor : _contributors) {
			for (PermissionConfig permission : contributor.getPermissions()) {
				String name = permission.getName();
				if (!isValidName(name)) {
					Logger.warn("Ignoring the contributed access token permission '" + name
						+ "': a name must not contain white space.", AccessTokenPermissions.class);
					continue;
				}
				result.putIfAbsent(name, permission);
			}
		}
		return result.values();
	}

	/**
	 * The permissions a token of the given account can grant.
	 *
	 * @param account
	 *        The owner of the token.
	 * @see #isAvailable(String, Person)
	 */
	public List<PermissionConfig> getPermissions(Person account) {
		List<PermissionConfig> result = new ArrayList<>();
		for (PermissionConfig permission : getPermissions()) {
			if (isAvailable(permission, account)) {
				result.add(permission);
			}
		}
		return result;
	}

	/**
	 * The permission with the given name, or <code>null</code> if no module offers it.
	 */
	public PermissionConfig getPermission(String name) {
		PermissionConfig configured = getConfig().getPermissions().get(name);
		if (configured != null) {
			return configured;
		}
		for (PermissionContributor contributor : _contributors) {
			for (PermissionConfig permission : contributor.getPermissions()) {
				if (permission.getName().equals(name)) {
					return permission;
				}
			}
		}
		return null;
	}

	/**
	 * Whether a token of the given account can grant the permission with the given name.
	 *
	 * <p>
	 * A configured permission is available to every account, a contributed one as its
	 * {@link PermissionContributor#isAvailable(PermissionConfig, Person) contributor} decides. A
	 * name no module offers is available to nobody.
	 * </p>
	 */
	public boolean isAvailable(String name, Person account) {
		PermissionConfig permission = getPermission(name);
		return permission != null && isAvailable(permission, account);
	}

	private boolean isAvailable(PermissionConfig permission, Person account) {
		if (getConfig().getPermissions().get(permission.getName()) == permission) {
			return true;
		}
		for (PermissionContributor contributor : _contributors) {
			if (contributor.getPermissions().contains(permission)) {
				return contributor.isAvailable(permission, account);
			}
		}
		return false;
	}

	/**
	 * The {@link PermissionConfig#getSessionBinding() session binding} of the permission with the
	 * given name, or <code>null</code> if it has none.
	 */
	public SessionBinding getSessionBinding(String name) {
		SessionBinding configured = _sessionBindings.get(name);
		if (configured != null) {
			return configured;
		}
		PermissionConfig permission = getPermission(name);
		if (permission == null || permission.getSessionBinding() == null) {
			return null;
		}
		return _contributedBindings.computeIfAbsent(permission,
			contributed -> TypedConfigUtil.createInstance(contributed.getSessionBinding()));
	}

	/**
	 * Whether any of the given permissions binds to the session, that is, has a
	 * {@link PermissionConfig#getSessionBinding() session binding}.
	 */
	public boolean isBindingSession(Collection<String> names) {
		for (String name : names) {
			if (getSessionBinding(name) != null) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The given permissions together with all they {@link PermissionConfig#getImplies() imply},
	 * transitively.
	 *
	 * <p>
	 * A name no module offers stands for itself and implies nothing.
	 * </p>
	 */
	public Set<String> withImplied(Collection<String> names) {
		Set<String> result = new LinkedHashSet<>();
		Deque<String> open = new ArrayDeque<>(names);
		while (!open.isEmpty()) {
			String name = open.pop();
			if (result.add(name)) {
				PermissionConfig permission = getPermission(name);
				if (permission != null) {
					open.addAll(permission.getImplies());
				}
			}
		}
		return result;
	}

	/**
	 * The {@link AccessTokenPermissions} of the application.
	 */
	public static AccessTokenPermissions getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Module of the {@link AccessTokenPermissions}.
	 */
	public static final class Module extends TypedRuntimeModule<AccessTokenPermissions> {

		/** Singleton {@link Module} instance. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<AccessTokenPermissions> getImplementation() {
			return AccessTokenPermissions.class;
		}
	}
}
