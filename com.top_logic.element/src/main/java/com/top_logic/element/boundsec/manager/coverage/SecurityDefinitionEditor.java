/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.element.boundsec.manager.coverage;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationOverlay;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ManagedClass.ServiceConfiguration;
import com.top_logic.basic.module.TypedRuntimeModule.ModuleConfiguration;
import com.top_logic.element.boundsec.manager.ElementAccessManager;
import com.top_logic.element.boundsec.manager.rule.config.NavigationRuleConfig;
import com.top_logic.element.boundsec.manager.rule.config.RoleRuleConfig;
import com.top_logic.element.boundsec.manager.rule.config.SecurityParentsConfig;
import com.top_logic.layout.admin.component.TLServiceUtils;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.security.AccessGrant;
import com.top_logic.model.annotate.security.AccessRevoke;
import com.top_logic.model.annotate.security.AccessRule;
import com.top_logic.model.annotate.security.RoleConfig;
import com.top_logic.model.security.AccessParentConfig;
import com.top_logic.model.security.AccessParentDefinition;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.security.SecurityConfigurationService.ModelAccessRights;
import com.top_logic.model.security.SecurityConfigurationService.TLClassAccessRights;
import com.top_logic.model.security.SecurityConfigurationService.TLModuleAccessRights;
import com.top_logic.model.security.SecurityConfigurationService.TLPartAccessRights;
import com.top_logic.model.security.SecurityConfigurationService.TypeBasedAccessRights;
import com.top_logic.model.security.SelfAccessParent;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.CommandGroupReference;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.autoconf.InAppServiceConfigStore;

/**
 * Edit access to the model based access definition of the running application.
 *
 * <p>
 * The definition consists of the role rules and role parent rules of the {@link AccessManager}
 * and of the grants of the {@link SecurityConfigurationService}. Each of the two services keeps its
 * stored configuration in a file of the autoconf folder of the application. Every operation of this
 * editor reads the configuration of the service from the base configuration - all configuration
 * layers but that file - and from the file read onto it, applies the change to the latter, and
 * stores its changes compared to the base configuration, in the same format as the service editor
 * does, see {@link InAppServiceConfigStore#store(File, Class, ServiceConfiguration)}. A rule is
 * stored by its id, an access rights entry by the name of the model element it applies to, and
 * whatever the stored file does not change keeps following the base configuration. The stored
 * rules and entries are those the base configuration lacks or defines differently.
 * </p>
 *
 * <p>
 * A change becomes effective in the running application with {@link #apply()}, which reloads the
 * application configuration and restarts the two services. Until then the files and the running
 * definition differ: {@link #storedRoleParentRules()} answers what the files hold,
 * {@link #editableRoleParentRule(String)} what is currently in effect.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class SecurityDefinitionEditor {

	private final File _accessManagerFile;

	private final File _grantsFile;

	/**
	 * Creates a {@link SecurityDefinitionEditor} working on the autoconf files of the running
	 * application.
	 *
	 * @see InAppServiceConfigStore#fileFor(com.top_logic.basic.module.BasicRuntimeModule)
	 */
	public SecurityDefinitionEditor() {
		this(InAppServiceConfigStore.fileFor(AccessManager.Module.INSTANCE),
			InAppServiceConfigStore.fileFor(SecurityConfigurationService.Module.INSTANCE));
	}

	/**
	 * Creates a {@link SecurityDefinitionEditor} working on the given files.
	 *
	 * @param accessManagerFile
	 *        The file holding the stored {@link AccessManager} configuration, existing or not.
	 * @param grantsFile
	 *        The file holding the stored {@link SecurityConfigurationService} configuration,
	 *        existing or not.
	 */
	public SecurityDefinitionEditor(File accessManagerFile, File grantsFile) {
		_accessManagerFile = accessManagerFile;
		_grantsFile = grantsFile;
	}

	/**
	 * The file holding the stored rules.
	 *
	 * @see #storedRoleParentRules()
	 * @see #storedRoleRules()
	 */
	public File getAccessManagerFile() {
		return _accessManagerFile;
	}

	/**
	 * The file holding the stored grants.
	 *
	 * @see #storedAccessRights()
	 */
	public File getGrantsFile() {
		return _grantsFile;
	}

	/**
	 * The role parent rules the stored configuration defines: the rules that the base
	 * configuration lacks or defines differently.
	 *
	 * @return A snapshot of the rules, each as it is in effect once the stored configuration is
	 *         applied, empty when {@link #getAccessManagerFile()} changes no rule.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 *
	 * @see #editableRoleParentRule(String) The rules that are in effect, which also include the
	 *      rules of the base configuration.
	 */
	public List<NavigationRuleConfig> storedRoleParentRules() throws ConfigurationException {
		AccessManagerDefinition definition = readAccessManager();
		return changedRules(definition.base().getSecurityParents().getRules(),
			definition.effective().getSecurityParents().getRules());
	}

	/**
	 * The role rules the stored configuration defines: the rules that the base configuration
	 * lacks or defines differently.
	 *
	 * @return A snapshot of the rules, each as it is in effect once the stored configuration is
	 *         applied, empty when {@link #getAccessManagerFile()} changes no rule.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 *
	 * @see #editableRoleRule(String) The rules that are in effect, which also include the rules of
	 *      the base configuration.
	 */
	public List<RoleRuleConfig> storedRoleRules() throws ConfigurationException {
		AccessManagerDefinition definition = readAccessManager();
		return changedRules(definition.base().getRoleRules().getRules(),
			definition.effective().getRoleRules().getRules());
	}

	/**
	 * The number of rules {@link #getAccessManagerFile()} defines.
	 *
	 * @return The number of stored role parent rules plus the number of stored role rules.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public int storedRuleCount() throws ConfigurationException {
		AccessManagerDefinition definition = readAccessManager();
		return changedRules(definition.base().getSecurityParents().getRules(),
			definition.effective().getSecurityParents().getRules()).size()
			+ changedRules(definition.base().getRoleRules().getRules(),
				definition.effective().getRoleRules().getRules()).size();
	}

	/**
	 * Whether the role parent rule with the given id is defined by the stored configuration.
	 *
	 * @param id
	 *        The {@link NavigationRuleConfig#getId()} to look for.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 *
	 * @see #storedRoleParentRules()
	 */
	public boolean isStoredRoleParentRule(String id) throws ConfigurationException {
		return indexOf(storedRoleParentRules(), id) >= 0;
	}

	/**
	 * Whether the role rule with the given id is defined by the stored configuration.
	 *
	 * @param id
	 *        The {@link NavigationRuleConfig#getId()} to look for.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 *
	 * @see #storedRoleRules()
	 */
	public boolean isStoredRoleRule(String id) throws ConfigurationException {
		return indexOf(storedRoleRules(), id) >= 0;
	}

	/**
	 * Stores the given role parent rule, replacing the rule of the same id.
	 *
	 * @param rule
	 *        The rule to store. A copy is taken, the given configuration is left untouched.
	 * @throws IOException
	 *         When the file cannot be written.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public void putRoleParentRule(NavigationRuleConfig rule) throws IOException, ConfigurationException {
		AccessManagerDefinition definition = readAccessManager();
		putRule(definition.base().getSecurityParents().getRules(),
			definition.effective().getSecurityParents().getRules(), rule);
		writeAccessManager(definition);
	}

	/**
	 * Stores the given role rule, replacing the rule of the same id.
	 *
	 * @param rule
	 *        The rule to store. A copy is taken, the given configuration is left untouched.
	 * @throws IOException
	 *         When the file cannot be written.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public void putRoleRule(RoleRuleConfig rule) throws IOException, ConfigurationException {
		AccessManagerDefinition definition = readAccessManager();
		putRule(definition.base().getRoleRules().getRules(), definition.effective().getRoleRules().getRules(),
			rule);
		writeAccessManager(definition);
	}

	/**
	 * Removes the role parent rule with the given id.
	 *
	 * <p>
	 * A rule of the base configuration stays removed, see {@link #removedRoleParentRules()}, a rule
	 * only the stored configuration defines is dropped from it.
	 * </p>
	 *
	 * @param id
	 *        The {@link NavigationRuleConfig#getId()} of the rule to remove.
	 * @return Whether the rule was removed, <code>false</code> when neither the stored
	 *         configuration nor the base configuration define it, or it is removed already.
	 * @throws IOException
	 *         When the file cannot be written.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public boolean removeRoleParentRule(String id) throws IOException, ConfigurationException {
		AccessManagerDefinition definition = readAccessManager();
		if (!removeRule(definition.effective().getSecurityParents().getRules(), id)) {
			return false;
		}
		writeAccessManager(definition);
		return true;
	}

	/**
	 * Removes the role rule with the given id.
	 *
	 * <p>
	 * A rule of the base configuration stays removed, see {@link #removedRoleRules()}, a rule only
	 * the stored configuration defines is dropped from it.
	 * </p>
	 *
	 * @param id
	 *        The {@link NavigationRuleConfig#getId()} of the rule to remove.
	 * @return Whether the rule was removed, <code>false</code> when neither the stored
	 *         configuration nor the base configuration define it, or it is removed already.
	 * @throws IOException
	 *         When the file cannot be written.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public boolean removeRoleRule(String id) throws IOException, ConfigurationException {
		AccessManagerDefinition definition = readAccessManager();
		if (!removeRule(definition.effective().getRoleRules().getRules(), id)) {
			return false;
		}
		writeAccessManager(definition);
		return true;
	}

	/**
	 * The ids of the role parent rules of the base configuration the stored configuration
	 * removes.
	 *
	 * @see #removeRoleParentRule(String)
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public Set<String> removedRoleParentRules() throws ConfigurationException {
		AccessManagerDefinition definition = readAccessManager();
		return removedIds(definition.base().getSecurityParents().getRules(),
			definition.effective().getSecurityParents().getRules());
	}

	/**
	 * The ids of the role rules of the base configuration the stored configuration removes.
	 *
	 * @see #removeRoleRule(String)
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public Set<String> removedRoleRules() throws ConfigurationException {
		AccessManagerDefinition definition = readAccessManager();
		return removedIds(definition.base().getRoleRules().getRules(),
			definition.effective().getRoleRules().getRules());
	}

	/**
	 * Copies of the rules of the given effective definition that the given base definition lacks
	 * or defines differently.
	 */
	private static <R extends NavigationRuleConfig> List<R> changedRules(List<R> base, List<R> effective) {
		List<R> result = new ArrayList<>();
		for (R rule : effective) {
			R baseRule = findRule(base, rule.getId());
			if (baseRule == null || differs(baseRule, rule)) {
				result.add(TypedConfiguration.copy(rule));
			}
		}
		return Collections.unmodifiableList(result);
	}

	/**
	 * The ids of the rules of the given base definition the given effective definition lacks.
	 */
	private static Set<String> removedIds(List<? extends NavigationRuleConfig> base,
			List<? extends NavigationRuleConfig> effective) {
		Set<String> result = new LinkedHashSet<>();
		for (NavigationRuleConfig rule : base) {
			if (indexOf(effective, rule.getId()) < 0) {
				result.add(rule.getId());
			}
		}
		return Collections.unmodifiableSet(result);
	}

	/**
	 * Whether the given edited configuration differs from the given base configuration.
	 */
	private static boolean differs(ConfigurationItem base, ConfigurationItem edited) {
		return !ConfigurationOverlay.isSameType(base, edited) || !ConfigurationOverlay.create(base, edited).isEmpty();
	}

	/**
	 * A copy of the role parent rule with the given id, as it is stored or, if it is not stored,
	 * as it is currently in effect.
	 *
	 * <p>
	 * The copy is meant to be edited and handed back to
	 * {@link #putRoleParentRule(NavigationRuleConfig)}, which stores it under its id. A rule of
	 * the underlying configuration layers is thereby replaced by the edited one. A stored rule is
	 * edited in its stored form, which differs from the one in effect until the stored definition
	 * is {@link #apply() applied}.
	 * </p>
	 *
	 * @param id
	 *        The {@link NavigationRuleConfig#getId()} of the rule to edit.
	 * @return The copy, or <code>null</code> when no such rule is stored or in effect.
	 */
	public NavigationRuleConfig editableRoleParentRule(String id) {
		NavigationRuleConfig stored = storedRule(this::storedRoleParentRules, id);
		return stored != null ? stored : copyRule(effectiveConfig().getSecurityParents().getRules(), id);
	}

	/**
	 * A copy of the role rule with the given id, as it is stored or, if it is not stored, as it
	 * is currently in effect.
	 *
	 * <p>
	 * The copy is meant to be edited and handed back to {@link #putRoleRule(RoleRuleConfig)}, which
	 * stores it under its id. A rule of the underlying configuration layers is thereby replaced by
	 * the edited one. A stored rule is edited in its stored form, which differs from the one in
	 * effect until the stored definition is {@link #apply() applied}.
	 * </p>
	 *
	 * @param id
	 *        The {@link NavigationRuleConfig#getId()} of the rule to edit.
	 * @return The copy, or <code>null</code> when no such rule is stored or in effect.
	 */
	public RoleRuleConfig editableRoleRule(String id) {
		RoleRuleConfig stored = storedRule(this::storedRoleRules, id);
		return stored != null ? stored : copyRule(effectiveConfig().getRoleRules().getRules(), id);
	}

	/**
	 * The role parent rule with the given id as it is currently in effect.
	 *
	 * @param id
	 *        The {@link NavigationRuleConfig#getId()} of the rule.
	 * @return The rule of the running definition, not to be modified, or <code>null</code> when no
	 *         such rule is in effect.
	 */
	public NavigationRuleConfig effectiveRoleParentRule(String id) {
		return findRule(effectiveConfig().getSecurityParents().getRules(), id);
	}

	/**
	 * The role rule with the given id as it is currently in effect.
	 *
	 * @param id
	 *        The {@link NavigationRuleConfig#getId()} of the rule.
	 * @return The rule of the running definition, not to be modified, or <code>null</code> when no
	 *         such rule is in effect.
	 */
	public RoleRuleConfig effectiveRoleRule(String id) {
		return findRule(effectiveConfig().getRoleRules().getRules(), id);
	}

	/**
	 * A copy of the stored rule with the given id, or <code>null</code> when no such rule is
	 * stored or the stored configuration cannot be read.
	 */
	private static <R extends NavigationRuleConfig> R storedRule(StoredQuery<R> stored, String id) {
		List<R> rules;
		try {
			rules = stored.run();
		} catch (ConfigurationException ex) {
			Logger.error("Cannot read the stored access definition.", ex, SecurityDefinitionEditor.class);
			return null;
		}
		return copyRule(rules, id);
	}

	/**
	 * A query for the stored rules of one kind.
	 */
	private interface StoredQuery<R extends NavigationRuleConfig> {

		/**
		 * Answers the query.
		 */
		List<R> run() throws ConfigurationException;
	}

	/**
	 * The access rights entries the stored configuration defines: the entries that the base
	 * configuration lacks or defines differently.
	 *
	 * @return A snapshot of the entries, each as it is in effect once the stored configuration is
	 *         applied, empty when {@link #getGrantsFile()} changes no entry.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public List<ModelAccessRights> storedAccessRights() throws ConfigurationException {
		GrantsDefinition definition = readGrants();
		Map<String, ModelAccessRights> base = definition.base().getSecurityConfig();
		List<ModelAccessRights> result = new ArrayList<>();
		for (ModelAccessRights entry : definition.effective().getSecurityConfig().values()) {
			ModelAccessRights baseEntry = base.get(entry.getName());
			if (baseEntry == null || differs(baseEntry, entry)) {
				result.add(entry);
			}
		}
		return Collections.unmodifiableList(result);
	}

	/**
	 * The number of access rights entries {@link #getGrantsFile()} defines.
	 *
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public int storedAccessRightsCount() throws ConfigurationException {
		return storedAccessRights().size();
	}

	/**
	 * A copy of the access rights the stored configuration defines for the given type.
	 *
	 * <p>
	 * The copy is meant to be edited and handed back to
	 * {@link #putAccessRights(ModelAccessRights)}, which stores it under the name of the type.
	 * The copy holds the {@link #storedRules(String) stored grants} only: the grants of the base
	 * configuration stay in effect without being repeated here. All other settings are those of
	 * the base configuration and the stored file, completed by the marks and the access parent in
	 * effect.
	 * </p>
	 *
	 * @param type
	 *        The type to edit the access rights of.
	 * @return The copy of the stored entry, or a fresh entry carrying only the name of the type.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public TLClassAccessRights editableAccessRights(TLClass type) throws ConfigurationException {
		return editableTypeBasedRights(TLModelUtil.qualifiedName(type), TLClassAccessRights.class);
	}

	/**
	 * A copy of the access rights the stored configuration defines for the given module.
	 *
	 * <p>
	 * The copy is meant to be edited and handed back to
	 * {@link #putAccessRights(ModelAccessRights)}, which stores it under the name of the module.
	 * The copy holds the {@link #storedRules(String) stored grants} only: the grants of the base
	 * configuration stay in effect without being repeated here. All other settings are those of
	 * the base configuration and the stored file, completed by the marks and the access parent in
	 * effect.
	 * </p>
	 *
	 * @param module
	 *        The module to edit the access rights of.
	 * @return The copy of the stored entry, or a fresh entry carrying only the name of the module.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public TLModuleAccessRights editableAccessRights(TLModule module) throws ConfigurationException {
		return editableTypeBasedRights(TLModelUtil.qualifiedName(module), TLModuleAccessRights.class);
	}

	/**
	 * Stores the given access rights entry, replacing the entry of the same name.
	 *
	 * <p>
	 * The grants of the given entry are its own rules, see
	 * {@link #editableAccessRights(TLClass)}: they are stored following the grants of the base
	 * configuration. An entry of a type without an access parent drops one the base configuration
	 * sets: an unset access parent is not written at all and would leave that one in effect, so the
	 * stored entry says that the type {@link SelfAccessParent decides for itself} instead.
	 * </p>
	 *
	 * @param entry
	 *        The entry to store. A copy is taken, the given configuration is left untouched.
	 * @throws IOException
	 *         When the file cannot be written.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public void putAccessRights(ModelAccessRights entry) throws IOException, ConfigurationException {
		GrantsDefinition definition = readGrants();
		String name = entry.getName();
		ModelAccessRights base = definition.base().getSecurityConfig().get(name);
		Map<String, ModelAccessRights> effective = definition.effective().getSecurityConfig();
		List<AccessRule> baseRules = List.copyOf(baseGrants(base, effective.get(name)));
		ModelAccessRights copy = TypedConfiguration.copy(entry);
		setGrants(copy, baseRules, List.copyOf(copy.getGrants()));
		if (copy instanceof TLClassAccessRights classCopy && classCopy.getAccessParent() == null
			&& base instanceof TLClassAccessRights classBase && classBase.getAccessParent() != null) {
			classCopy.setAccessParent(selfAccessParent());
		}
		effective.put(name, copy);
		if (base == null && isEmpty(copy, ModelAccessRights.NAME_ATTRIBUTE)) {
			// The entry adds nothing to the base configuration.
			effective.remove(name);
		}
		writeGrants(definition);
	}

	/**
	 * A new access parent setting saying that the type decides for itself.
	 */
	private static AccessParentConfig selfAccessParent() {
		AccessParentConfig result = TypedConfiguration.newConfigItem(AccessParentConfig.class);
		result.setDefinition(TypedConfiguration.newConfigItem(SelfAccessParent.Config.class));
		return result;
	}

	/**
	 * The name of the access rights entry of the given attribute for the given type.
	 *
	 * <p>
	 * The rights of an attribute are configured for a type and the attribute name, and apply to
	 * that type and its specializations, no matter whether the type defines, overrides or inherits
	 * the attribute.
	 * </p>
	 */
	public static String entryName(TLClass type, TLStructuredTypePart attribute) {
		return TLModelUtil.qualifiedTypePartName(TLModelUtil.qualifiedName(type), attribute.getName());
	}

	/**
	 * The grants and revocations the stored configuration defines for the model element with the
	 * given name, in the order they are applied.
	 *
	 * <p>
	 * The rules of all configuration layers form one sequence, and the stored file holds the
	 * complete sequence of an entry it changes. The stored rules are the part of this sequence
	 * that follows the rules of the base configuration (see {@link #baseRules()}), if the sequence
	 * starts with them. Otherwise the stored sequence replaces the one of the base configuration,
	 * and all its rules are stored rules. Either way the stored rules are applied after the rules
	 * {@link #baseRules()} answers for the entry, and decide what is in effect once the stored
	 * definition is applied.
	 * </p>
	 *
	 * @param name
	 *        The name of the access rights entry: the qualified name of a type, a module, an
	 *        attribute (see {@link #entryName(TLClass, TLStructuredTypePart)}) or a singleton.
	 * @return A snapshot of the stored rules, empty when there are none.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public List<AccessRule> storedRules(String name) throws ConfigurationException {
		GrantsDefinition definition = readGrants();
		return List.copyOf(ownGrants(definition.base().getSecurityConfig().get(name),
			definition.effective().getSecurityConfig().get(name)));
	}

	/**
	 * The grants and revocations of the base configuration that stay in effect, by the name of
	 * the access rights entry they belong to.
	 *
	 * <p>
	 * These are the rules the {@link #storedRules(String) stored rules} of an entry are applied
	 * after: the rules of the base configuration, or none for an entry whose stored rules replace
	 * them. An entry of the base configuration the stored configuration removes is left out.
	 * Reading them parses the configuration of the application, so a caller asking for several
	 * entries reads them once.
	 * </p>
	 *
	 * @return The rules of every entry of the base configuration, in the order they are applied.
	 * @throws ConfigurationException
	 *         When the configuration cannot be parsed.
	 */
	public Map<String, List<AccessRule>> baseRules() throws ConfigurationException {
		GrantsDefinition definition = readGrants();
		Map<String, ModelAccessRights> effective = definition.effective().getSecurityConfig();
		Map<String, List<AccessRule>> result = new HashMap<>();
		for (ModelAccessRights rights : definition.base().getSecurityConfig().values()) {
			ModelAccessRights effectiveRights = effective.get(rights.getName());
			if (effectiveRights != null) {
				result.put(rights.getName(), List.copyOf(baseGrants(rights, effectiveRights)));
			}
		}
		return result;
	}

	/**
	 * Drops the stored rules for the given role and operation on the given type, so that the
	 * underlying configuration layers decide about the grant again.
	 *
	 * <p>
	 * An entry left without any setting is dropped, and the file when nothing is left in it.
	 * </p>
	 *
	 * @throws IOException
	 *         When the file cannot be written.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public void dropStoredGrant(TLClass type, BoundCommandGroup operation, BoundedRole role)
			throws IOException, ConfigurationException {
		editStoredRules(TLModelUtil.qualifiedName(type), TLClassAccessRights.class,
			rules -> dropRole(rules, operation, role));
	}

	/**
	 * Drops the stored rules for the given role and operation on the given attribute of the given
	 * type.
	 *
	 * @see #dropStoredGrant(TLClass, BoundCommandGroup, BoundedRole)
	 * @see #entryName(TLClass, TLStructuredTypePart)
	 */
	public void dropStoredGrant(TLClass type, TLStructuredTypePart attribute, BoundCommandGroup operation,
			BoundedRole role) throws IOException, ConfigurationException {
		editStoredRules(entryName(type, attribute), TLPartAccessRights.class,
			rules -> dropRole(rules, operation, role));
	}

	/**
	 * Drops all stored rules of the given operation on the given attribute of the given type, so
	 * that the underlying configuration layers decide about it again.
	 *
	 * @see #dropStoredGrant(TLClass, BoundCommandGroup, BoundedRole)
	 * @see #entryName(TLClass, TLStructuredTypePart)
	 */
	public void dropStoredRules(TLClass type, TLStructuredTypePart attribute, BoundCommandGroup operation)
			throws IOException, ConfigurationException {
		editStoredRules(entryName(type, attribute), TLPartAccessRights.class,
			rules -> rules.removeIf(rule -> isFor(rule, operation)));
	}

	/**
	 * Stores the given roles as the grant of the given operation on the given attribute of the
	 * given type, replacing the stored rules of the operation.
	 *
	 * <p>
	 * A grant listing no roles denies the operation on the attribute to every role.
	 * </p>
	 *
	 * @see #entryName(TLClass, TLStructuredTypePart)
	 */
	public void setAttributeGrant(TLClass type, TLStructuredTypePart attribute, BoundCommandGroup operation,
			Collection<BoundedRole> roles) throws IOException, ConfigurationException {
		editStoredRules(entryName(type, attribute), TLPartAccessRights.class, rules -> {
			rules.removeIf(rule -> isFor(rule, operation));
			AccessRule grant = newRule(AccessGrant.class, operation, null);
			for (BoundedRole role : roles) {
				grant.getRoles().add(roleConfig(role));
			}
			rules.add(grant);
		});
	}

	/**
	 * Grants the given operation on the given type to the given role, or revokes it.
	 *
	 * <p>
	 * The stored entry of the type is left with a single rule for the role and the operation: a
	 * grant, or a revocation that takes away the role whatever the underlying configuration layers
	 * and the generalizations of the type grant. The rule applies to the type alone, not to its
	 * specializations. An operation implied by another one stays held by the roles holding the
	 * implying operation, a revocation does not take it away.
	 * </p>
	 *
	 * @param type
	 *        The type the operation is performed on.
	 * @param operation
	 *        The operation, applying to the type.
	 * @param role
	 *        The role to grant the operation to or to revoke it from.
	 * @param granted
	 *        Whether to grant the operation.
	 * @throws IOException
	 *         When the file cannot be written.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public void setGranted(TLClass type, BoundCommandGroup operation, BoundedRole role, boolean granted)
			throws IOException, ConfigurationException {
		editStoredRules(TLModelUtil.qualifiedName(type), TLClassAccessRights.class,
			rules -> setRule(rules, operation, role, granted));
	}

	/**
	 * Grants the given operation on the given attribute to the given role, or revokes it.
	 *
	 * <p>
	 * An attribute with a grant of an operation restricts the operation to the roles granted it on
	 * the attribute. Granting it to a role therefore restricts the attribute, if it was not
	 * restricted before. A role the operation is revoked from may no longer perform it on the
	 * attribute, also if it is the last one;
	 * {@link #dropAttributeGrants(TLClass, TLStructuredTypePart, BoundCommandGroup)} lifts the
	 * restriction instead.
	 * </p>
	 *
	 * @see #setGranted(TLClass, BoundCommandGroup, BoundedRole, boolean)
	 * @see #entryName(TLClass, TLStructuredTypePart)
	 */
	public void setGranted(TLClass type, TLStructuredTypePart attribute, BoundCommandGroup operation,
			BoundedRole role, boolean granted) throws IOException, ConfigurationException {
		editStoredRules(entryName(type, attribute), TLPartAccessRights.class,
			rules -> setRule(rules, operation, role, granted));
	}

	/**
	 * Lifts the restriction of the given operation on the given attribute of the given type: the
	 * operation is decided by the rights on the object again, whatever the underlying configuration
	 * layers or the generalizations of the type grant on the attribute.
	 *
	 * <p>
	 * The stored rules of the operation are replaced by a revocation without roles, which drops
	 * the grants of the attribute for the operation.
	 * </p>
	 *
	 * @throws IOException
	 *         When the file cannot be written.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public void dropAttributeGrants(TLClass type, TLStructuredTypePart attribute, BoundCommandGroup operation)
			throws IOException, ConfigurationException {
		editStoredRules(entryName(type, attribute), TLPartAccessRights.class, rules -> {
			rules.removeIf(rule -> isFor(rule, operation));
			rules.add(newRule(AccessRevoke.class, operation, null));
		});
	}

	/**
	 * Changes the stored rules of the access rights entry with the given name, creating the entry
	 * when there is none.
	 *
	 * <p>
	 * An entry the base configuration does not define is dropped when it is left without any
	 * setting.
	 * </p>
	 */
	private void editStoredRules(String name, Class<? extends ModelAccessRights> entryType,
			Consumer<List<AccessRule>> change) throws IOException, ConfigurationException {
		GrantsDefinition definition = readGrants();
		ModelAccessRights base = definition.base().getSecurityConfig().get(name);
		Map<String, ModelAccessRights> effective = definition.effective().getSecurityConfig();
		ModelAccessRights entry = effective.get(name);
		if (entry == null) {
			entry = TypedConfiguration.newConfigItem(entryType);
			entry.setName(name);
			effective.put(name, entry);
		}
		List<AccessRule> baseRules = List.copyOf(baseGrants(base, entry));
		List<AccessRule> ownRules = new ArrayList<>(ownGrants(base, entry));
		change.accept(ownRules);
		setGrants(entry, baseRules, ownRules);
		if (base == null && isEmpty(entry, ModelAccessRights.NAME_ATTRIBUTE)) {
			// The entry adds nothing to the base configuration.
			effective.remove(name);
		}
		writeGrants(definition);
	}

	/**
	 * Whether the given configuration sets nothing but the given properties: every other property
	 * is unset, or an empty collection.
	 */
	private static boolean isEmpty(ConfigurationItem item, String... ignored) {
		Set<String> ignoredNames = Set.of(ignored);
		for (PropertyDescriptor property : item.descriptor().getProperties()) {
			if (ignoredNames.contains(property.getPropertyName()) || !item.valueSet(property)) {
				continue;
			}
			Object value = item.value(property);
			if (value instanceof Collection<?> collection && collection.isEmpty()) {
				continue;
			}
			if (value instanceof Map<?, ?> map && map.isEmpty()) {
				continue;
			}
			return false;
		}
		return true;
	}

	/**
	 * Takes the given role out of every rule of the given operation, dropping a rule left without
	 * roles.
	 */
	private static void dropRole(List<AccessRule> rules, BoundCommandGroup operation, BoundedRole role) {
		for (Iterator<AccessRule> it = rules.iterator(); it.hasNext();) {
			AccessRule rule = it.next();
			if (!isFor(rule, operation)) {
				continue;
			}
			boolean removed = rule.getRoles().removeIf(config -> role.getName().equals(config.getName()));
			if (removed && rule.getRoles().isEmpty()) {
				it.remove();
			}
		}
	}

	/**
	 * Takes the given role out of every rule of the given operation and adds a single rule
	 * granting or revoking it.
	 *
	 * <p>
	 * A rule left without roles is dropped: a revocation without roles would revoke the operation
	 * from every role, and a grant without roles would deny an attribute to everybody.
	 * </p>
	 */
	private static void setRule(List<AccessRule> rules, BoundCommandGroup operation, BoundedRole role,
			boolean granted) {
		dropRole(rules, operation, role);
		rules.add(newRule(granted ? AccessGrant.class : AccessRevoke.class, operation, role));
	}

	private static boolean isFor(AccessRule rule, BoundCommandGroup operation) {
		return rule.getOperation() != null && operation.getID().equals(rule.getOperation().id());
	}

	/**
	 * A new rule of the given kind for the given operation and role.
	 *
	 * @param role
	 *        The role of the rule, <code>null</code> for a rule without roles.
	 */
	private static AccessRule newRule(Class<? extends AccessRule> kind, BoundCommandGroup operation,
			BoundedRole role) {
		AccessRule result = TypedConfiguration.newConfigItem(kind);
		result.update(result.descriptor().getProperty(AccessRule.OPERATION),
			new CommandGroupReference(operation.getID()));
		if (role != null) {
			result.getRoles().add(roleConfig(role));
		}
		return result;
	}

	private static RoleConfig roleConfig(BoundedRole role) {
		RoleConfig result = TypedConfiguration.newConfigItem(RoleConfig.class);
		result.setName(role.getName());
		return result;
	}

	/**
	 * Marks the given type as used by the application's own code only, or drops that mark.
	 *
	 * <p>
	 * An internal type is not excluded from access control at the same time, the two marks
	 * contradicting each other, and it has no access parent, so setting the mark drops an
	 * exclusion and an access parent the stored configuration holds.
	 * </p>
	 *
	 * @param type
	 *        The type to mark.
	 * @param value
	 *        The value of {@link TypeBasedAccessRights#isInternal()} to store.
	 * @throws IOException
	 *         When the file cannot be written.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public void setInternal(TLClass type, boolean value) throws IOException, ConfigurationException {
		TLClassAccessRights entry = editableAccessRights(type);
		entry.setInternal(value);
		if (value) {
			entry.setWithoutSecurity(false);
			dropDelegation(entry);
		}
		putAccessRights(entry);
	}

	/**
	 * Excludes the given type from access control, or drops that exclusion.
	 *
	 * <p>
	 * A type without access control is not internal at the same time, the two marks contradicting
	 * each other, and it has no access parent, so excluding the type drops an internal mark and an
	 * access parent the stored configuration holds.
	 * </p>
	 *
	 * @param type
	 *        The type to exclude.
	 * @param value
	 *        The value of {@link TypeBasedAccessRights#isWithoutSecurity()} to store.
	 * @throws IOException
	 *         When the file cannot be written.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public void setWithoutSecurity(TLClass type, boolean value) throws IOException, ConfigurationException {
		TLClassAccessRights entry = editableAccessRights(type);
		entry.setWithoutSecurity(value);
		if (value) {
			entry.setInternal(false);
			dropDelegation(entry);
		}
		putAccessRights(entry);
	}

	/**
	 * Sets the access parent of the given type, or drops that setting.
	 * <p>
	 * A type with a delegating access parent has no grants and no marks of its own, so setting one
	 * drops the grants and marks the stored configuration holds for the type. An access parent
	 * {@link AccessParentConfig#isRestricted(AccessParentConfig) restricted} to some operations
	 * keeps the grants of the operations it does not delegate, an access parent
	 * {@link AccessParentConfig#includesSelf(AccessParentConfig) naming the object itself} as
	 * candidate keeps all grants.
	 * </p>
	 * 
	 * @param type
	 *        The type whose access parent is set.
	 * @param definition
	 *        The definition to store, e.g. a
	 *        {@link com.top_logic.model.security.ContainerAccessParent.Config}; <code>null</code>
	 *        to drop the setting.
	 * @throws IOException
	 *         When the file cannot be written.
	 * @throws ConfigurationException
	 *         When the stored configuration cannot be parsed.
	 */
	public void setAccessParent(TLClass type, PolymorphicConfiguration<? extends AccessParentDefinition> definition)
			throws IOException, ConfigurationException {
		TLClassAccessRights entry = editableAccessRights(type);
		if (definition == null) {
			entry.setAccessParent(null);
		} else {
			AccessParentConfig setting = TypedConfiguration.newConfigItem(AccessParentConfig.class);
			setting.setDefinition(definition);
			entry.setAccessParent(setting);
			if (AccessParentConfig.delegates(setting)) {
				if (!AccessParentConfig.includesSelf(setting)) {
					boolean restricted = AccessParentConfig.isRestricted(setting);
					entry.getGrants().removeIf(
						grant -> !restricted || grant.getOperation() == null
							|| AccessParentConfig.delegatesOperation(setting, grant.getOperation().id()));
				}
				entry.setInternal(false);
				entry.setWithoutSecurity(false);
			}
		}
		putAccessRights(entry);
	}

	/**
	 * Drops a delegating access parent of the given entry, which contradicts a definition of its
	 * own.
	 */
	private static void dropDelegation(TLClassAccessRights entry) {
		if (AccessParentConfig.delegates(entry.getAccessParent())) {
			entry.setAccessParent(null);
		}
	}

	/**
	 * Makes the stored definition effective in the running application.
	 *
	 * <p>
	 * The application configuration is read again, so that the files this editor wrote take part in
	 * it, and the two services carrying the access definition are restarted with it. Since the
	 * {@link SecurityCoverageCheck} depends on both of them, it is restarted as well and
	 * {@link SecurityCoverageCheck#analyze()} reports the definition of the files afterwards.
	 * </p>
	 *
	 * @implNote The grants are restarted before the access manager: neither service depends on the
	 *           other, and the access manager is restarted last because rebuilding the security
	 *           storage is the expensive step that must see the final state.
	 */
	public void apply() {
		TLServiceUtils.reloadConfigurations();
		TLServiceUtils.restartService(SecurityConfigurationService.Module.INSTANCE);
		TLServiceUtils.restartService(AccessManager.Module.INSTANCE);
	}

	/**
	 * The access manager configuration that is currently in effect, base configuration and stored
	 * configuration merged.
	 */
	private ElementAccessManager.Config effectiveConfig() {
		AccessManager manager = AccessManager.getInstance();
		if (!(manager instanceof ElementAccessManager)) {
			throw new IllegalStateException("The access manager does not define rules: " + manager);
		}
		return (ElementAccessManager.Config) manager.getConfig();
	}

	/**
	 * The access manager configuration of the base configuration and the one in effect once
	 * {@link #getAccessManagerFile()} is read onto it.
	 *
	 * @param base
	 *        The configuration of the base configuration, not to be modified.
	 * @param effective
	 *        The configuration of the base configuration and the stored file, modifiable.
	 */
	private record AccessManagerDefinition(ElementAccessManager.Config base, ElementAccessManager.Config effective) {
		// Pure data.
	}

	/**
	 * The grants configuration of the base configuration and the one in effect once
	 * {@link #getGrantsFile()} is read onto it.
	 *
	 * @param base
	 *        The configuration of the base configuration, not to be modified.
	 * @param effective
	 *        The configuration of the base configuration and the stored file, modifiable.
	 */
	private record GrantsDefinition(SecurityConfigurationService.Config base,
			SecurityConfigurationService.Config effective) {
		// Pure data.
	}

	/**
	 * Reads the access manager configuration of the base configuration, the configuration of the
	 * application without {@link #getAccessManagerFile()}, and the one with that file read onto it.
	 */
	private AccessManagerDefinition readAccessManager() throws ConfigurationException {
		ApplicationConfig.Config base = InAppServiceConfigStore.readBase(_accessManagerFile);
		ApplicationConfig.Config effective = InAppServiceConfigStore.readOnto(base, _accessManagerFile);
		ElementAccessManager.Config baseConfig = accessManagerConfig(base);
		if (baseConfig == null) {
			baseConfig = newAccessManagerConfig();
		}
		ElementAccessManager.Config effectiveConfig = accessManagerConfig(effective);
		if (effectiveConfig == null) {
			effectiveConfig = TypedConfiguration.copy(baseConfig);
		}
		return new AccessManagerDefinition(baseConfig, effectiveConfig);
	}

	/**
	 * Stores the changes of the effective access manager configuration of the given definition
	 * compared to its base configuration in {@link #getAccessManagerFile()}.
	 */
	private void writeAccessManager(AccessManagerDefinition definition) throws IOException, ConfigurationException {
		writeService(_accessManagerFile, AccessManager.class, definition.base(), definition.effective());
	}

	/**
	 * Reads the grants configuration of the base configuration, the configuration of the
	 * application without {@link #getGrantsFile()}, and the one with that file read onto it.
	 */
	private GrantsDefinition readGrants() throws ConfigurationException {
		ApplicationConfig.Config base = InAppServiceConfigStore.readBase(_grantsFile);
		ApplicationConfig.Config effective = InAppServiceConfigStore.readOnto(base, _grantsFile);
		SecurityConfigurationService.Config baseConfig = grantsConfig(base);
		if (baseConfig == null) {
			baseConfig = newGrantsConfig();
		}
		SecurityConfigurationService.Config effectiveConfig = grantsConfig(effective);
		if (effectiveConfig == null) {
			effectiveConfig = TypedConfiguration.copy(baseConfig);
		}
		return new GrantsDefinition(baseConfig, effectiveConfig);
	}

	/**
	 * Stores the changes of the effective grants configuration of the given definition compared
	 * to its base configuration in {@link #getGrantsFile()}.
	 */
	private void writeGrants(GrantsDefinition definition) throws IOException, ConfigurationException {
		writeService(_grantsFile, SecurityConfigurationService.class, definition.base(), definition.effective());
	}

	/**
	 * Stores the changes of the given effective configuration of the given service compared to
	 * the given base configuration in the given file, in the same format as the service editor.
	 *
	 * <p>
	 * When the effective configuration does not differ from the base configuration, nothing is
	 * left to store, and the file is deleted.
	 * </p>
	 *
	 * @see InAppServiceConfigStore#store(File, Class, ServiceConfiguration)
	 */
	private static void writeService(File file, Class<? extends ManagedClass> serviceClass,
			ServiceConfiguration<?> base, ServiceConfiguration<?> effective)
			throws IOException, ConfigurationException {
		if (!differs(base, effective)) {
			file.delete();
			return;
		}
		InAppServiceConfigStore.store(file, serviceClass, effective);
	}

	/**
	 * The access manager entry of the given application configuration, or <code>null</code> when
	 * it has none.
	 */
	private static ElementAccessManager.Config accessManagerConfig(ApplicationConfig.Config appConfig) {
		ModuleConfiguration entry = appConfig.getServices().get(AccessManager.class);
		if (entry == null) {
			return null;
		}
		ServiceConfiguration<?> instance = entry.getInstance();
		if (!(instance instanceof ElementAccessManager.Config)) {
			throw new IllegalStateException("The access manager configuration defines no rules: " + instance);
		}
		return (ElementAccessManager.Config) instance;
	}

	/**
	 * The grants entry of the given application configuration, or <code>null</code> when it has
	 * none.
	 */
	private static SecurityConfigurationService.Config grantsConfig(ApplicationConfig.Config appConfig) {
		ModuleConfiguration entry = appConfig.getServices().get(SecurityConfigurationService.class);
		if (entry == null) {
			return null;
		}
		ServiceConfiguration<?> instance = entry.getInstance();
		if (!(instance instanceof SecurityConfigurationService.Config)) {
			throw new IllegalStateException("The configuration defines no access rights: " + instance);
		}
		return (SecurityConfigurationService.Config) instance;
	}

	/**
	 * The rules of the given effective entry that come from the given base entry: the rules of the
	 * base entry, if the rules of the effective entry start with them, none otherwise.
	 *
	 * @param base
	 *        The entry of the base configuration, <code>null</code> when it has none.
	 * @param effective
	 *        The entry in effect, <code>null</code> when there is none.
	 *
	 * @see #storedRules(String)
	 */
	private static List<AccessRule> baseGrants(ModelAccessRights base, ModelAccessRights effective) {
		if (base == null || effective == null) {
			return Collections.emptyList();
		}
		List<AccessRule> baseRules = base.getGrants();
		List<AccessRule> rules = effective.getGrants();
		if (baseRules.size() > rules.size()) {
			return Collections.emptyList();
		}
		for (int n = 0, cnt = baseRules.size(); n < cnt; n++) {
			if (differs(baseRules.get(n), rules.get(n))) {
				return Collections.emptyList();
			}
		}
		return rules.subList(0, baseRules.size());
	}

	/**
	 * The rules of the given effective entry that do not come from the given base entry, see
	 * {@link #baseGrants(ModelAccessRights, ModelAccessRights)}.
	 */
	private static List<AccessRule> ownGrants(ModelAccessRights base, ModelAccessRights effective) {
		if (effective == null) {
			return Collections.emptyList();
		}
		List<AccessRule> rules = effective.getGrants();
		return rules.subList(baseGrants(base, effective).size(), rules.size());
	}

	/**
	 * Sets the rules of the given entry to the given rules of the base configuration followed by
	 * the given own rules.
	 */
	private static void setGrants(ModelAccessRights entry, List<AccessRule> baseRules, List<AccessRule> ownRules) {
		List<AccessRule> rules = new ArrayList<>(baseRules.size() + ownRules.size());
		for (AccessRule rule : baseRules) {
			rules.add(TypedConfiguration.copy(rule));
		}
		for (AccessRule rule : ownRules) {
			rules.add(TypedConfiguration.copy(rule));
		}
		entry.getGrants().clear();
		entry.getGrants().addAll(rules);
	}

	/**
	 * Creates the access manager configuration for a base configuration that defines none.
	 *
	 * @implNote Both the configuration interface and the implementation class are taken from the
	 *           running access manager: the stored entry then offers the same properties as the
	 *           configuration in effect, and it names the class that is already in effect instead
	 *           of falling back to the default implementation class of the property.
	 */
	private static ElementAccessManager.Config newAccessManagerConfig() {
		AccessManager manager = AccessManager.getInstance();
		ServiceConfiguration<AccessManager> result = TypedConfiguration.newConfigItem(configInterface(manager));
		result.setImplementationClass(manager.getClass());
		if (!(result instanceof ElementAccessManager.Config)) {
			throw new IllegalStateException("The access manager does not define rules: " + manager);
		}
		return (ElementAccessManager.Config) result;
	}

	@SuppressWarnings("unchecked")
	private static Class<ServiceConfiguration<AccessManager>> configInterface(AccessManager manager) {
		return (Class<ServiceConfiguration<AccessManager>>) (Class<?>) manager.getConfig()
			.getConfigurationInterface();
	}

	/**
	 * Creates the grants configuration for a base configuration that defines none.
	 */
	private static SecurityConfigurationService.Config newGrantsConfig() {
		SecurityConfigurationService.Config result =
			TypedConfiguration.newConfigItem(SecurityConfigurationService.Config.class);
		result.setImplementationClass(SecurityConfigurationService.class);
		return result;
	}

	/**
	 * A copy of the entry for the given model element defined by the base configuration and the
	 * stored file, with its {@link #storedRules(String) stored grants} only, or a fresh entry
	 * carrying only its name, completed by the marks and the access parent currently in effect.
	 *
	 * <p>
	 * A value the base configuration or the stored file sets takes precedence over the one in
	 * effect, even before it is {@link #apply() applied}. A value handed back to
	 * {@link #putAccessRights(ModelAccessRights)} unchanged is not stored, since it does not differ
	 * from the base configuration.
	 * </p>
	 */
	private <R extends TypeBasedAccessRights> R editableTypeBasedRights(String name, Class<R> entryType)
			throws ConfigurationException {
		GrantsDefinition definition = readGrants();
		ModelAccessRights base = definition.base().getSecurityConfig().get(name);
		ModelAccessRights defined = definition.effective().getSecurityConfig().get(name);
		R result;
		if (entryType.isInstance(defined)) {
			result = TypedConfiguration.copy(entryType.cast(defined));
			List<AccessRule> ownRules = List.copyOf(ownGrants(base, result));
			setGrants(result, Collections.emptyList(), ownRules);
		} else {
			result = TypedConfiguration.newConfigItem(entryType);
			result.setName(name);
		}
		ModelAccessRights effective = effectiveAccessRights(name);
		if (entryType.isInstance(effective)) {
			addEffectiveSettings(result, entryType.cast(effective));
		}
		return result;
	}

	/**
	 * The access rights entry for the given model element that is currently in effect, base
	 * configuration and stored configuration merged; <code>null</code> when there is none.
	 */
	private static ModelAccessRights effectiveAccessRights(String name) {
		if (!SecurityConfigurationService.Module.INSTANCE.isActive()) {
			return null;
		}
		return SecurityConfigurationService.Module.INSTANCE.getImplementationInstance().getConfig()
			.getSecurityConfig().get(name);
	}

	/**
	 * Sets the marks, the access parent and the discover attributes of the given effective entry
	 * that the given copy does not set of its own.
	 *
	 * <p>
	 * Only a value differing from the default is taken over, so that a copy handed back unchanged
	 * does not store a value that merely repeats the default.
	 * </p>
	 */
	private static void addEffectiveSettings(TypeBasedAccessRights copy, TypeBasedAccessRights effective) {
		if (!isSet(copy, TypeBasedAccessRights.INTERNAL) && effective.isInternal()) {
			copy.setInternal(true);
		}
		if (!isSet(copy, TypeBasedAccessRights.WITHOUT_SECURITY) && effective.isWithoutSecurity()) {
			copy.setWithoutSecurity(true);
		}
		if (copy instanceof TLClassAccessRights classCopy
			&& effective instanceof TLClassAccessRights classEffective
			&& !isSet(copy, TLClassAccessRights.ACCESS_PARENT)
			&& classEffective.getAccessParent() != null) {
			classCopy.setAccessParent(TypedConfiguration.copy(classEffective.getAccessParent()));
		}
		if (copy instanceof TLClassAccessRights classCopy
			&& effective instanceof TLClassAccessRights classEffective
			&& !isSet(copy, TLClassAccessRights.DISCOVER_ATTRIBUTES)
			&& isSet(classEffective, TLClassAccessRights.DISCOVER_ATTRIBUTES)) {
			classCopy.setDiscoverAttributes(new ArrayList<>(classEffective.getDiscoverAttributes()));
		}
	}

	/**
	 * Whether the given entry sets the property with the given name of its own.
	 */
	private static boolean isSet(ConfigurationItem entry, String property) {
		return entry.valueSet(entry.descriptor().getProperty(property));
	}

	/**
	 * Adds a copy of the given rule to the given definition, replacing a rule of the same id at its
	 * position.
	 *
	 * <p>
	 * A rule of the given base definition that the definition lacks is inserted at its position in
	 * the base definition, so that storing a removed rule again restores the base definition. Any
	 * other rule is appended.
	 * </p>
	 */
	private static <R extends NavigationRuleConfig> void putRule(List<R> base, List<R> rules, R rule) {
		R copy = TypedConfiguration.copy(rule);
		int index = indexOf(rules, rule.getId());
		if (index < 0) {
			rules.add(insertIndex(base, rules, rule.getId()), copy);
		} else {
			rules.remove(index);
			rules.add(index, copy);
		}
	}

	/**
	 * The position at which to insert the rule with the given id into the given definition: after
	 * the nearest rule preceding it in the given base definition, the end for a rule the base
	 * definition lacks.
	 */
	private static int insertIndex(List<? extends NavigationRuleConfig> base,
			List<? extends NavigationRuleConfig> rules, String id) {
		int baseIndex = indexOf(base, id);
		if (baseIndex < 0) {
			return rules.size();
		}
		for (int n = baseIndex - 1; n >= 0; n--) {
			int index = indexOf(rules, base.get(n).getId());
			if (index >= 0) {
				return index + 1;
			}
		}
		return 0;
	}

	/**
	 * Drops the rule with the given id from the given definition.
	 *
	 * @return Whether a rule was dropped.
	 */
	private static boolean removeRule(List<? extends NavigationRuleConfig> rules, String id) {
		int index = indexOf(rules, id);
		if (index < 0) {
			return false;
		}
		rules.remove(index);
		return true;
	}

	/**
	 * A copy of the rule with the given id, or <code>null</code> when the given definition has
	 * none.
	 */
	private static <R extends NavigationRuleConfig> R copyRule(List<R> rules, String id) {
		R rule = findRule(rules, id);
		return rule == null ? null : TypedConfiguration.copy(rule);
	}

	/**
	 * The rule with the given id of the given definition, or <code>null</code> when it has none.
	 */
	private static <R extends NavigationRuleConfig> R findRule(List<R> rules, String id) {
		int index = indexOf(rules, id);
		return index < 0 ? null : rules.get(index);
	}

	/**
	 * The position of the rule with the given id in the given definition, or <code>-1</code>.
	 *
	 * @see SecurityParentsConfig#getRules() The rules are keyed by their id.
	 */
	private static int indexOf(List<? extends NavigationRuleConfig> rules, String id) {
		for (int n = 0, size = rules.size(); n < size; n++) {
			if (rules.get(n).getId().equals(id)) {
				return n;
			}
		}
		return -1;
	}

}
