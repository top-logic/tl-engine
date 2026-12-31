/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec.manager;

import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.function.Function;
import java.util.stream.Collectors;

import javax.xml.stream.XMLStreamException;

import com.top_logic.base.cluster.ClusterManager;
import com.top_logic.base.cluster.ClusterManager.PropertyType;
import com.top_logic.base.cluster.ClusterManagerListener;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.TLID;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.boundsec.manager.coverage.SecurityCoverageCheck;
import com.top_logic.element.boundsec.manager.rule.PathNavigation;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.model.export.PreloadContext;
import com.top_logic.element.boundsec.manager.rule.RuleHistory;
import com.top_logic.element.boundsec.manager.rule.config.HistoryMode;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLType;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.security.ReferenceContext;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import java.util.function.Predicate;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.Log;
import com.top_logic.basic.Logger;
import com.top_logic.basic.Settings;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.col.CloseableIterator;
import com.top_logic.basic.col.TupleFactory;
import com.top_logic.basic.col.map.MultiMaps;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationWriter;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfiguration;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.ServiceDependency;
import com.top_logic.basic.thread.ExecutorShutdown;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.boundsec.ElementBoundHelper;
import com.top_logic.element.boundsec.manager.rule.DefaultRoleRule;
import com.top_logic.element.boundsec.manager.rule.GroupWithName;
import com.top_logic.element.boundsec.manager.rule.NavigationRule;
import com.top_logic.element.boundsec.manager.rule.PathElement;
import com.top_logic.element.boundsec.manager.rule.RoleProvider;
import com.top_logic.element.boundsec.manager.rule.RoleProvider.Type;
import com.top_logic.element.boundsec.manager.rule.RoleRule;
import com.top_logic.element.boundsec.manager.rule.SingletonPathElement;
import com.top_logic.element.boundsec.manager.rule.config.RoleRuleConfig;
import com.top_logic.element.boundsec.manager.rule.config.RoleRulesConfig;
import com.top_logic.element.boundsec.manager.rule.config.SecurityParentsConfig;
import com.top_logic.element.meta.MetaElementFactory;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.RefetchTimeout;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.knowledge.wrap.WrapperFactory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.BoundRole;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundWrapper;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * Element access manager extends the access manager in order to support roles based on
 * attribute values.
 *
 * @author <a href="mailto:tsa@top-logic.com">tsa</a>
 */
@ServiceDependencies({
	Settings.Module.class,
	/* ElementAccessHelper gets unique ME. ElementAccessHelper adds all roles from security root to
	 * available roles. */
	ModelService.Module.class,
	MetaElementFactory.Module.class,
	BoundHelper.Module.class,
	InitialRolesManager.Module.class,
	/* Announces changes of the role rules to the other cluster nodes. */
	ClusterManager.Module.class,
})
public class ElementAccessManager extends AccessManager {

	/**
	 * {@link TypedConfiguration} interface for the {@link ElementAccessManager}.
	 */
	public interface Config extends AccessManager.Config {

		/** Property name of {@link #getMetaElements()}. */
		String META_ELEMENTS = "meta-elements";

		/** Property name of {@link #getSecurityParents()}. */
		String SECURITY_PARENTS = "security-parents";

		/** Property name of {@link #getRoleRuleContributors()}. */
		String ROLE_RULE_CONTRIBUTORS = "role-rule-contributors";

		/** Tag name of an entry of {@link #getRoleRuleContributors()}. */
		String CONTRIBUTOR = "contributor";

		/**
		 * Types whose instances can be used for attribute classification, together with the module
		 * that holds the roles for them.
		 */
		@Name(META_ELEMENTS)
		@Key(MEConfig.NAME_ATTRIBUTE)
		List<MEConfig> getMetaElements();

		/**
		 * The role rule definition for the access manager.
		 */
		@Name(RoleRulesConfig.XML_TAG_ROLE_RULES)
		@ItemDefault
		RoleRulesConfig getRoleRules();

		/**
		 * Setter for {@link #getRoleRules()}.
		 */
		void setRoleRules(RoleRulesConfig roleRules);

		/**
		 * The role parent rules of the access manager: for a type, the navigation to the objects
		 * whose roles an object of the type inherits.
		 */
		@ItemDefault
		@Name(SECURITY_PARENTS)
		@Label("Role parents")
		SecurityParentsConfig getSecurityParents();

		/**
		 * Setter for {@link #getSecurityParents()}.
		 */
		void setSecurityParents(SecurityParentsConfig roleRules);

		/**
		 * Sources of role rules that are used in addition to {@link #getRoleRules()}.
		 *
		 * @see RoleRuleContributor
		 * @see ElementAccessManager#refreshRoleRules()
		 */
		@Name(ROLE_RULE_CONTRIBUTORS)
		@EntryTag(CONTRIBUTOR)
		List<PolymorphicConfiguration<? extends RoleRuleContributor>> getRoleRuleContributors();

	}

	/**
	 * {@link TypedConfiguration} interface for configuring the role root for a meta element.
	 * 
	 * @see ElementAccessManager.Config#getMetaElements()
	 */
	public interface MEConfig extends NamedConfiguration {

		/** Property name of {@link #getRoleRoot()}. */
		String ROLE_ROOT = "role-root";

		/**
		 * Name of the module that defines the roles for the type.
		 * 
		 * <p>
		 * If not given, the module of the security structure is used.
		 * </p>
		 */
		@Name(ROLE_ROOT)
		@Nullable
		String getRoleRoot();

	}

	/**
	 * Name of the cluster property through which a node requests the other nodes to load the role
	 * rules again.
	 *
	 * @see #refreshRoleRules()
	 */
	public static final String PROPERTY_ROLE_RULES_CHANGED = "sec_role_rules_changed";

	/**
	 * Name of the thread loading the role rules after a {@link #refreshRoleRules() refresh request}.
	 */
	private static final String REFRESH_THREAD_NAME = "RoleRuleRefresh";

	/**
	 * Algorithm of the hash identifying the definition of a role rule.
	 */
	private static final String DEFINITION_HASH_ALGORITHM = "SHA-256";

	/**
	 * Called by the {@link TypedConfiguration} for creating a {@link ElementAccessManager}.
	 * <p>
	 * <b>Don't call directly.</b> Use
	 * {@link InstantiationContext#getInstance(PolymorphicConfiguration)} instead.
	 * </p>
	 * 
	 * @param context
	 *        For error reporting and instantiation of dependent configured objects.
	 * @param config
	 *        The configuration for the new instance.
	 */
	@CalledByReflection
	public ElementAccessManager(InstantiationContext context, Config config) {
		super(context, config);
		_boundHelper = (ElementBoundHelper) BoundHelper.getInstance();
		_contributors = TypedConfiguration.getInstanceList(context, config.getRoleRuleContributors());
	}

	@Override
	protected void startUp() {
		super.startUp();
		boolean started = false;
		try {
			// Before the rules are loaded, so that no change of the rules during the load is missed.
			ClusterManager clusterManager = ClusterManager.getInstance();
			if (!clusterManager.isDeclared(PROPERTY_ROLE_RULES_CHANGED)) {
				clusterManager.declareValue(PROPERTY_ROLE_RULES_CHANGED, PropertyType.STRING);
			}
			clusterManager.addClusterMessageListener(_clusterListener);
			AccessManager.Module.INSTANCE.addServiceDependency(_lifecycleListener);

			_securityModuleByClass = loadRoleRootForMetaElements();
			synchronized (_loadLock) {
				LoadedRules initial = collectInitialRules();
				if (initial != null) {
					setLoadedRules(initial);
				}
			}
			startStorage();
			started = true;
		} finally {
			if (!started) {
				// A service whose startup failed is not shut down.
				stopRefresh();
			}
		}
		if (!isActiveService()) {
			// No module announces the end of the startup.
			acceptRefresh();
		}
	}

	/**
	 * Starts the storage of data derived from the rules, if there is one.
	 *
	 * <p>
	 * Called during the startup after the rules were loaded.
	 * </p>
	 */
	void startStorage() {
		// No storage.
	}

	/**
	 * Whether this is the access manager {@link AccessManager#getInstance()} answers, which is
	 * already the case during its startup.
	 */
	private boolean isActiveService() {
		AccessManager.Module module = AccessManager.Module.INSTANCE;
		return module.isActive() && module.getImplementationInstance() == this;
	}

	private Map<TLClass, TLModule> loadRoleRootForMetaElements() {
		// Build Meta element map used to identify the configured meta elements
		Map<String, TLClass> theUniqueMEs = ElementAccessHelper.getUniqueMetaElements();
		// clean map from entries marked as duplicates
		for (Iterator<Map.Entry<String, TLClass>> theIt = theUniqueMEs.entrySet().iterator(); theIt.hasNext();) {
			Object theValue = theIt.next().getValue();
			if (theValue == null) {
				theIt.remove();
			}
		}
		HashMap<TLClass, TLModule> securityModuleForClass = new HashMap<>();
		Log log = ApplicationConfig.getInstance().getServiceStartupContext();
		for (MEConfig meConfig : getConfig().getMetaElements()) {
			TLModule securityModule = getSecurityModule(meConfig, log);
			if (securityModule == null) {
				continue;
			}
			String meName = meConfig.getName();
			TLClass metaElement = theUniqueMEs.get(meName);
			if (metaElement == null) {
				log.error("Configured meta element is not available or not unique,"
					+ " will not be available for attribute classification: " + meName);
			} else {
				securityModuleForClass.put(metaElement, securityModule);
			}
		}
		return securityModuleForClass;
	}

	@Override
	public Config getConfig() {
		return (Config) super.getConfig();
	}

	/**
	 * The loaded role rules and role parent rules.
	 *
	 * <p>
	 * A load of the rules prepares a complete new instance and replaces this one, so that a request
	 * running concurrently sees either the rules before or the rules after the load.
	 * </p>
	 *
	 * @see #setLoadedRules(LoadedRules)
	 */
	private volatile LoadedRules _loaded = LoadedRules.EMPTY;

	/**
	 * Lock held while the {@link #getLoadedRules() loaded rules} are replaced.
	 *
	 * <p>
	 * Code that must see the same rules during an operation, e.g. while the entries of a security
	 * storage are updated, holds this lock.
	 * </p>
	 */
	protected final Object _ruleLock = new Object();

	/**
	 * Lock held during a load of the rules, so that loads run one after the other.
	 *
	 * <p>
	 * A load acquires {@link #_ruleLock} only to replace the loaded rules, never while it evaluates
	 * the definitions of the rules.
	 * </p>
	 */
	protected final Object _loadLock = new Object();

	private final List<RoleRuleContributor> _contributors;

	private final ClusterManagerListener _clusterListener = new RefreshListener();

	private final ServiceDependency<AccessManager> _lifecycleListener = new LifecycleListener();

	/**
	 * Whether loads in the background are run.
	 *
	 * <p>
	 * Must be accessed while synchronized on {@link #_refreshLock}.
	 * </p>
	 */
	private RefreshState _refreshState = RefreshState.STARTING;

	/**
	 * The loads requested in state {@link RefreshState#STARTING}.
	 *
	 * <p>
	 * Must be accessed while synchronized on {@link #_refreshLock}.
	 * </p>
	 */
	private final List<RefreshTask> _deferredRefreshes = new ArrayList<>();

	/**
	 * The executor of the loads in the background, <code>null</code> except in state
	 * {@link RefreshState#ACCEPTING}.
	 *
	 * <p>
	 * Must be accessed while synchronized on {@link #_refreshLock}.
	 * </p>
	 */
	private ExecutorService _refreshExecutor;

	/**
	 * The refresh that is requested but not yet started, <code>null</code> if there is none.
	 *
	 * <p>
	 * Must be accessed while synchronized on {@link #_refreshLock}.
	 * </p>
	 */
	private Future<Boolean> _pendingRefresh;

	private final Object _refreshLock = new Object();

	private Map<TLClass, TLModule> _securityModuleByClass;

	/**
	 * The results kept by the current thread while it is in cache mode, see
	 * {@link #beginCacheMode()}.
	 *
	 * <p>
	 * The results belong to the thread: Another thread evaluating rules at the same time sees the
	 * data without the changes of the running transaction.
	 * </p>
	 */
	private final ThreadLocal<RuleResults> _ruleResults = new ThreadLocal<>();

	private final ElementBoundHelper _boundHelper;


	/**
	 * Sets the {@link ElementAccessManager} into cache mode for the current thread, which will cache
	 * results of the {@link RoleRule#getGroupsFor(Wrapper)} method until cache mode gets leaved. When
	 * calling this method, ensure to call a {@link #endCacheMode()} in a finally block!
	 *
	 * <p>
	 * Results cached before are dropped.
	 * </p>
	 */
	public void beginCacheMode() {
		RuleResults outer = _ruleResults.get();
		_ruleResults.set(new RuleResults(outer == null ? 1 : outer._depth + 1));
	}

	/**
	 * Leaves the cache mode, and frees all cached results. Call this method in a finally block after
	 * a call of {@link #beginCacheMode()} only!
	 */
	public void endCacheMode() {
		RuleResults current = _ruleResults.get();
		if (current._depth > 1) {
			_ruleResults.set(new RuleResults(current._depth - 1));
		} else {
			_ruleResults.remove();
		}
	}

	/**
	 * Checks whether the current thread is in cache mode.
	 *
	 * @return <code>true</code>, if the current thread is between {@link #beginCacheMode()} and
	 *         {@link #endCacheMode()}, <code>false</code> otherwise.
	 */
	public boolean isInCacheMode() {
		return _ruleResults.get() != null;
	}

	/**
	 * Stores a value in the cache. The value is stored until cache mode gets leaved or reentered.
	 *
	 * <p>
	 * Must only be called, if {@link #isInCacheMode()}.
	 * </p>
	 *
	 * @param aKey
	 *        the key for the value to store
	 * @param aValue
	 *        the value to store
	 */
	public void putResult(Object aKey, Object aValue) {
		_ruleResults.get()._results.put(aKey, aValue);
	}

	/**
	 * Gets a stored value from the cache. Values are only stored until cache mode gets leaved or
	 * reentered.
	 *
	 * @param aKey
	 *        the key for the value to get
	 * @return the stored value or <code>null</code>, if no value was stored before or the current
	 *         thread is not in cache mode
	 */
	public Object getResult(Object aKey) {
		RuleResults current = _ruleResults.get();
		return current == null ? null : current._results.get(aKey);
	}

	/**
	 * Results of rule evaluations in cache mode.
	 */
	private static final class RuleResults {

		/** Number of {@link ElementAccessManager#beginCacheMode()} calls not yet ended. */
		final int _depth;

		/** The groups a single rule delivers, see {@link ElementAccessManager#putResult}. */
		final Map<Object, Object> _results = new HashMap<>();

		/** The groups having a role on an object. */
		final Map<Object, Collection<Group>> _groups = new HashMap<>();

		RuleResults(int depth) {
			_depth = depth;
		}

	}

	private TLModule getSecurityModule(MEConfig meConfig, Log log) {
		String structureName = meConfig.getRoleRoot();
		if (StringServices.isEmpty(structureName)) {
			return _boundHelper.securityModule();
		}
		return TLModelUtil.findModule(structureName);
	}

	/**
	 * Loads the role parent rules and the role rules again.
	 *
	 * <p>
	 * Subclasses keeping data derived from the rules (e.g. a security storage) refresh it, too.
	 * </p>
	 *
	 * @see com.top_logic.tool.boundsec.manager.AccessManager#reload()
	 */
	@Override
	public boolean reload() {
		synchronized (_loadLock) {
			Map<TLClass, Collection<NavigationRule>> securityParents = loadSecurityParentRules();
			LoadedRules loaded = collectRoleRules(
				securityParents != null ? securityParents : _loaded.getSecurityParents());
			if (loaded == null) {
				// Derived data is rebuilt nevertheless, with the rules loaded before.
				installRules(_loaded, true);
				return false;
			}
			boolean installed = installRules(loaded, true);
			return installed && loaded.isComplete() && securityParents != null;
		}
	}

	/**
	 * Loads the role rules again: the configured rules and the rules delivered by the
	 * {@link Config#getRoleRuleContributors() contributors}.
	 *
	 * <p>
	 * The role parent rules are kept. Subclasses keeping data derived from the role rules (e.g. a
	 * security storage) update it for the rules that changed.
	 * </p>
	 *
	 * @return Whether all rules were loaded without problems. If a configured rule has a problem,
	 *         the rules are not changed. A contributed rule with a problem is left out, the other
	 *         rules are used.
	 *
	 * @see #refreshRoleRules()
	 */
	public boolean reloadRoleRules() {
		synchronized (_loadLock) {
			LoadedRules loaded = collectRoleRules(_loaded.getSecurityParents());
			if (loaded == null) {
				return false;
			}
			boolean installed = installRules(loaded, false);
			return installed && loaded.isComplete();
		}
	}

	/**
	 * Replaces the loaded rules with the given ones.
	 *
	 * <p>
	 * Subclasses keeping data derived from the rules (e.g. a security storage) bring it in line with
	 * the given rules.
	 * </p>
	 *
	 * @param rules
	 *        The rules of a load.
	 * @param rebuild
	 *        Whether derived data is computed again completely. Otherwise, only the data of rules
	 *        whose definition changed is computed again.
	 * @return Whether the derived data is consistent with the given rules.
	 */
	boolean installRules(LoadedRules rules, boolean rebuild) {
		setLoadedRules(rules);
		return true;
	}

	/**
	 * Replaces the loaded rules.
	 */
	final void setLoadedRules(LoadedRules rules) {
		synchronized (_ruleLock) {
			_loaded = rules;
		}
	}

	/**
	 * Replaces the loaded rules, if they are still the expected ones.
	 *
	 * @return Whether the rules were replaced.
	 */
	final boolean replaceLoadedRules(LoadedRules expected, LoadedRules replacement) {
		synchronized (_ruleLock) {
			if (_loaded != expected) {
				return false;
			}
			_loaded = replacement;
			return true;
		}
	}

	/**
	 * Loads the rules at the end of the startup, writes the findings of the
	 * {@link SecurityCoverageCheck} to the log, if configured.
	 *
	 * <p>
	 * At this point, the startup hooks have run, so that the rules of a {@link RoleRuleContributor}
	 * deriving them from data created by a startup hook are known.
	 * </p>
	 */
	@Override
	public void initSecurityAfterStartup() {
		initRulesAfterStartup();
		if (SecurityCoverageCheck.Module.INSTANCE.isActive()) {
			SecurityCoverageCheck.getInstance().logFindings();
		}
	}

	/**
	 * Loads the rules with the data committed during the startup.
	 *
	 * <p>
	 * Subclasses keeping data derived from the rules (e.g. a security storage) bring it in line with
	 * the loaded rules.
	 * </p>
	 */
	void initRulesAfterStartup() {
		synchronized (_loadLock) {
			LoadedRules current = collectRoleRules(_loaded.getSecurityParents());
			if (current != null) {
				setLoadedRules(current);
			}
		}
	}

	/**
	 * Requests to load the role rules again on all cluster nodes, e.g. because the rules of a
	 * {@link RoleRuleContributor} changed.
	 *
	 * <p>
	 * A background thread of this node loads the rules with {@link #reloadRoleRules()} and then
	 * announces the load to the other cluster nodes. A node receiving the announcement loads the
	 * rules, too, unless its rules are already {@link #hasCurrentRules() current}. Requests that
	 * arrive before a pending load started are served by that load. The change of the contributed
	 * rules must be committed before the request.
	 * </p>
	 *
	 * <p>
	 * A request that arrives before the access manager has started completely is remembered, the
	 * load runs after the startup. The startup of the active service is complete, when its module
	 * has started it, the startup of any other instance with the return of {@link #startUp()}. An
	 * access manager that is being stopped finishes the loads requested before, but accepts no
	 * further requests: A restarted access manager loads the rules itself.
	 * </p>
	 *
	 * @return The load on this node. Its result is the result of {@link #reloadRoleRules()}. The
	 *         result is <code>false</code> without loading the rules, if this access manager is
	 *         being stopped or is stopped when the request arrives, or if its startup fails.
	 */
	public Future<Boolean> refreshRoleRules() {
		synchronized (_refreshLock) {
			if (_pendingRefresh == null) {
				RefreshTask refresh = new RefreshTask(this::runRefresh);
				if (!schedule(refresh)) {
					return refresh;
				}
				_pendingRefresh = refresh;
			}
			return _pendingRefresh;
		}
	}

	/**
	 * Runs the given load in the background, after the startup if it is not yet complete.
	 *
	 * <p>
	 * Must be called while synchronized on {@link #_refreshLock}.
	 * </p>
	 *
	 * @return Whether the load is run. Otherwise, the task is {@link RefreshTask#skip() skipped}.
	 */
	private boolean schedule(RefreshTask refresh) {
		switch (_refreshState) {
			case STARTING:
				_deferredRefreshes.add(refresh);
				return true;
			case ACCEPTING:
				_refreshExecutor.execute(refresh);
				return true;
			case STOPPED:
				refresh.skip();
				return false;
		}
		throw new UnreachableAssertion("No such state: " + _refreshState);
	}

	/**
	 * Runs the loads requested during the startup, and from now on each requested load.
	 */
	private void acceptRefresh() {
		synchronized (_refreshLock) {
			if (_refreshState != RefreshState.STARTING) {
				return;
			}
			_refreshExecutor = Executors.newSingleThreadExecutor(job -> {
				Thread thread = new Thread(job, REFRESH_THREAD_NAME);
				thread.setDaemon(true);
				return thread;
			});
			_refreshState = RefreshState.ACCEPTING;
			_deferredRefreshes.forEach(_refreshExecutor::execute);
			_deferredRefreshes.clear();
		}
	}

	private Boolean runRefresh() throws RefetchTimeout {
		synchronized (_refreshLock) {
			_pendingRefresh = null;
		}
		return ThreadContext.inSystemContext(ElementAccessManager.class, () -> {
			PersistencyLayer.getKnowledgeBase().refetch();
			Boolean result = Boolean.valueOf(reloadRoleRules());
			ClusterManager.getInstance().setValue(PROPERTY_ROLE_RULES_CHANGED, UUID.randomUUID().toString());
			return result;
		});
	}

	/**
	 * Loads the rules in the background, if another cluster node has announced a load of rules that
	 * are not the rules of this node.
	 *
	 * @return The load, see {@link #refreshRoleRules()}.
	 */
	final Future<Boolean> scheduleFollowUp() {
		RefreshTask followUp = new RefreshTask(this::runFollowUp);
		synchronized (_refreshLock) {
			schedule(followUp);
		}
		return followUp;
	}

	private Boolean runFollowUp() throws RefetchTimeout {
		return ThreadContext.inSystemContext(ElementAccessManager.class, () -> {
			// The announced load was committed on another node.
			PersistencyLayer.getKnowledgeBase().refetch();
			if (hasCurrentRules()) {
				return Boolean.TRUE;
			}
			return Boolean.valueOf(reloadRoleRules());
		});
	}

	/**
	 * Whether the loaded rules are the rules another cluster node has loaded last.
	 *
	 * <p>
	 * This implementation cannot decide this and answers <code>false</code>. A subclass keeping a
	 * security storage compares the generation of the storage with the generation of the loaded
	 * rules.
	 * </p>
	 */
	boolean hasCurrentRules() {
		return false;
	}

	private LoadedRules collectInitialRules() {
		Map<TLClass, Collection<NavigationRule>> securityParents = loadSecurityParentRules();
		return collectRoleRules(securityParents != null ? securityParents : Collections.emptyMap());
	}

	/**
	 * Loads the role parent rules.
	 *
	 * @return The rules applying to the objects of each concrete type, <code>null</code> if the
	 *         rules have problems.
	 */
	private Map<TLClass, Collection<NavigationRule>> loadSecurityParentRules() {
		try {
			SecurityParentsConfig securityParents = getConfig().getSecurityParents();
			NavigationRulesImporter rulesImporter = NavigationRulesImporter.loadRules(securityParents.getRules());
			if (!rulesImporter.getProblems().isEmpty()) {
				/* Use english resources, because messages are written to log. */
				Resources resource = Resources.getLogInstance();
				for (ResKey theProblem : rulesImporter.getProblems()) {
					Logger.error("Problem while reloading role parents: " + resource.getString(theProblem), this);
				}
				return null;
			}

			HashMap<TLClass, Collection<NavigationRule>> resolved = new HashMap<>();
			for (Entry<TLClass, Collection<NavigationRule>> entry : rulesImporter.getRules().entrySet()) {
				TLClass theME = entry.getKey();
				Collection<NavigationRule> theRules = entry.getValue();
				for (NavigationRule rule : theRules) {
					boolean inherit = rule.isInherit();
					addRuleToSubElements(theME, rule, inherit, resolved);
				}
			}

			return resolved;
		} catch (Exception e) {
			Logger.error("Unable to reload security.", e, this);
			return null;
		}
	}

	/**
	 * Loads the configured and contributed role rules.
	 *
	 * @param securityParents
	 *        The role parent rules to combine the role rules with.
	 * @return The rules, <code>null</code> if a configured rule has a problem or the rules cannot
	 *         be loaded.
	 */
	final LoadedRules collectRoleRules(Map<TLClass, Collection<NavigationRule>> securityParents) {
		return collectRoleRules(securityParents, this::assignRuleNumbers);
	}

	/**
	 * Loads the configured and contributed role rules with the given numbering.
	 *
	 * @param securityParents
	 *        The role parent rules to combine the role rules with.
	 * @param numbering
	 *        Assigns the numbers to the identifiers of the loaded rules.
	 * @return The rules, <code>null</code> if a configured rule has a problem or the rules cannot
	 *         be loaded.
	 */
	final LoadedRules collectRoleRules(Map<TLClass, Collection<NavigationRule>> securityParents,
			Function<Set<String>, Map<String, Integer>> numbering) {
		try {
			RuleCollector collector = new RuleCollector();
			List<ResKey> problems = new ArrayList<>();
			for (RoleRuleConfig rule : getConfig().getRoleRules().getRules()) {
				collector.add(rule, problems);
			}
			if (!problems.isEmpty()) {
				logProblems("Problem while reloading security rules: ", problems);
				return null;
			}
			for (RoleRuleContributor contributor : _contributors) {
				Collection<? extends RoleRuleConfig> contributed;
				try {
					contributed = contributor.getRoleRules();
				} catch (RuntimeException ex) {
					Logger.error("Unable to get role rules from contributor " + contributor + ".", ex, this);
					collector.markIncomplete();
					continue;
				}
				for (RoleRuleConfig rule : contributed) {
					collector.add(rule, problems);
				}
			}
			if (!problems.isEmpty()) {
				logProblems("Problem with a contributed role rule, the rule is not used: ", problems);
				collector.markIncomplete();
			}
			return collector.complete(securityParents, numbering);
		} catch (Exception e) {
			Logger.error("Unable to reload security.", e, this);
			return null;
		}
	}

	private void logProblems(String prefix, List<ResKey> problems) {
		/* Use english resources, because messages are written to log. */
		Resources resource = Resources.getLogInstance();
		for (ResKey problem : problems) {
			Logger.error(prefix + resource.getString(problem), this);
		}
	}

	/**
	 * Assigns the numbers under which the entries of the role rules with the given identifiers
	 * stand in a security storage.
	 *
	 * <p>
	 * The numbers of this implementation are the positions of the identifiers in their sorted
	 * order. A subclass keeping a security storage takes the numbers from the state of the storage.
	 * </p>
	 *
	 * @param ruleIds
	 *        The identifiers of all loaded role rules.
	 * @return The number by rule identifier, an entry for each of the given identifiers, each with
	 *         a different number.
	 */
	Map<String, Integer> assignRuleNumbers(Set<String> ruleIds) {
		List<String> sorted = new ArrayList<>(ruleIds);
		Collections.sort(sorted);
		Map<String, Integer> result = new HashMap<>();
		for (int n = 0, size = sorted.size(); n < size; n++) {
			result.put(sorted.get(n), Integer.valueOf(n));
		}
		return result;
	}

	/**
	 * The currently loaded role rules.
	 */
	final LoadedRules getLoadedRules() {
		return _loaded;
	}

	/**
	 * Hash identifying the definition of the given rule.
	 */
	private static String definitionHash(RoleRuleConfig rule) {
		StringWriter out = new StringWriter();
		try (ConfigurationWriter w = new ConfigurationWriter(out)) {
			w.write(RoleRulesConfig.XML_TAG_RULE, RoleRuleConfig.class, rule);
		} catch (XMLStreamException ex) {
			throw new IllegalArgumentException("Unable to serialize role rule '" + rule.getId() + "'.", ex);
		}
		try {
			byte[] digest = MessageDigest.getInstance(DEFINITION_HASH_ALGORITHM)
				.digest(out.toString().getBytes(StandardCharsets.UTF_8));
			return Base64.getEncoder().withoutPadding().encodeToString(digest);
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("No digest algorithm " + DEFINITION_HASH_ALGORITHM + ".", ex);
		}
	}

	@Override
	protected void shutDown() {
		stopRefresh();
		super.shutDown();
	}

	/**
	 * Ends loading the role rules in the background: No further load is accepted, the loads
	 * requested before are finished.
	 *
	 * <p>
	 * Nothing happens, if the background loads are already stopped.
	 * </p>
	 *
	 * @see #finishRefresh()
	 */
	final void stopRefresh() {
		ClusterManager.getInstance().removeClusterMessageListener(_clusterListener);
		AccessManager.Module.INSTANCE.removeServiceDependency(_lifecycleListener);
		finishRefresh();
	}

	/**
	 * Accepts no further refresh requests and waits a bounded time for the loads requested before.
	 * Loads waiting for the end of the startup are {@link RefreshTask#skip() skipped}.
	 *
	 * <p>
	 * Only the first call waits. A load acquires {@link #_refreshLock} and {@link #_loadLock}, the
	 * caller must hold neither of them.
	 * </p>
	 */
	private void finishRefresh() {
		ExecutorService executor;
		synchronized (_refreshLock) {
			_refreshState = RefreshState.STOPPED;
			executor = _refreshExecutor;
			_refreshExecutor = null;
			if (!_deferredRefreshes.isEmpty()) {
				_deferredRefreshes.forEach(RefreshTask::skip);
				_deferredRefreshes.clear();
				_pendingRefresh = null;
			}
		}
		if (executor != null) {
			ExecutorShutdown.stop(executor, REFRESH_THREAD_NAME);
		}
	}

	/**
	 * The rules declared for the access manager, indexed by the type they are declared for.
	 * 
	 * @see #getResolvedMERules()
	 */
	public Map<TLClass, Collection<RoleProvider>> getRules() {
		return _loaded.getRules();
	}

	/**
	 * The rules that apply to instances of the given type, including inherited rules.
	 */
	public Collection<RoleProvider> getRules(TLClass aME) {
		return getResolvedMERules().getOrDefault(aME, Collections.emptyList());
	}

	/**
	 * Properties derived from the loaded rules: which rules are not stored, and which roles may be
	 * held beyond the entries of a security storage.
	 */
	public RuleAnalysis getRuleAnalysis() {
		return _loaded.getAnalysis();
	}

	/**
	 * The number under which the given rule is stored in the security storage.
	 *
	 * <p>
	 * A rule keeps its number as long as a rule with its identifier is loaded, also across
	 * changes of its definition and restarts of the application.
	 * </p>
	 * 
	 * @see #getRulefromPersitancyId(Integer)
	 */
	public Integer getPersitancyId(RoleProvider aRule) {
		return _loaded.getNumber(aRule.getId());
	}

	/**
	 * Resolves the rule that is stored under the given number in the security storage.
	 * 
	 * @return The rule, <code>null</code> if no loaded rule has the given number.
	 * 
	 * @see #getPersitancyId(RoleProvider)
	 */
	public RoleProvider getRulefromPersitancyId(Integer aPersitancyID) {
		return _loaded.getRuleByNumber(aPersitancyID);
	}

	/**
	 * Determines the rules which uses the given part.
	 */
	public Set<RoleProvider> getRules(TLStructuredTypePart aMA) {
		return _loaded.getPathAttributes().getOrDefault(aMA, Collections.emptySet());
	}

	private Map<TLClass, Set<BoundedRole>> resolvePotentialRoles(
			Map<TLClass, Collection<RoleProvider>> resolvedMERules) {
		Map<TLClass, Set<BoundedRole>> result = new HashMap<>();
		for (Entry<TLClass, Collection<RoleProvider>> e : resolvedMERules.entrySet()) {
			Set<BoundedRole> roles = e.getValue()
				.stream()
				.filter(RoleRule.class::isInstance)
				.map(RoleRule.class::cast)
				.map(RoleRule::getRole)
				.map(BoundedRole.class::cast)
				.collect(Collectors.toSet());
			addRolesRecursive(result, e.getKey(), roles, new HashSet<>());
		}
		return result;
	}

	private void addRolesRecursive(Map<TLClass, Set<BoundedRole>> result, TLClass key, Set<BoundedRole> roles,
			Set<TLClass> seen) {
		if (!seen.add(key)) {
			// Already visited along this propagation; guard against diamond hierarchies and cycles.
			return;
		}
		result.computeIfAbsent(key, unused -> new HashSet<>()).addAll(roles);
		for (TLClass generalization : key.getGeneralizations()) {
			addRolesRecursive(result, generalization, roles, seen);
		}
	}

	private Map<TLClass, Collection<RoleProvider>> resolveRules(Map<TLClass, Collection<RoleProvider>> someRules) {
		HashMap<TLClass, Collection<RoleProvider>> resolved = new HashMap<>();
		for (Entry<TLClass, Collection<RoleProvider>> entry : someRules.entrySet()) {
			TLClass theME = entry.getKey();
			Collection<RoleProvider> theRules = entry.getValue();
			for (RoleProvider theRule : theRules) {
				if (theRule instanceof RoleRule rule) {
					boolean inherit = rule.isInherit();
					addRuleToSubElements(theME, theRule, inherit, resolved);
				}
			}
		}
		return resolved;
    }

	/**
	 * All rules that use the given role as source role (or provide the given role, if they have no
	 * source role).
	 * 
	 * @param aRole
	 *        The role to search rules for.
	 * @param aType
	 *        The rule type to restrict the result to, {@code null} for all rules.
	 */
	public Set<RoleProvider> getRulesWithSourceRole(BoundRole aRole, Type aType) {
        Set<RoleProvider> theResult = new HashSet<>();

		addMatchingProvides(aRole, aType, theResult, _loaded.getRulesById().values());

        return theResult;
    }
    private void addMatchingProvides(BoundRole aRole, Type aType, Set<RoleProvider> theResult, Collection<? extends RoleProvider> theRoleProviders) {
		for (RoleProvider theRule : theRoleProviders) {
    		BoundRole theRole = theRule.getSourceRole();
    		if (theRole == null) {
    			theRole = theRule.getRole();
    		}
    		if ( ! theRole.equals(aRole)) {
    			continue;
    		}
    		if (aType != null && ! theRule.getType().equals(aType)) {
    			continue;
    		}
    		theResult.add(theRule);
    	}
    }


	private Map<TLStructuredTypePart, Set<RoleProvider>> resolveMetaAttributes(
			Map<TLClass, Collection<RoleProvider>> someRules) {
        Map<TLStructuredTypePart, Set<RoleProvider>> theResult = new HashMap<>();
		for (Map.Entry<TLClass, Collection<RoleProvider>> theEntry : someRules.entrySet()) {
			Collection<RoleProvider> theRules = theEntry.getValue();
			for (Iterator<RoleProvider> theRIt = theRules.iterator(); theRIt.hasNext();) {
                RoleRule theRule = (RoleRule) theRIt.next();

				for (PathElement thePathElement : theRule.getPath()) {
					Collection<TLStructuredTypePart> parts = thePathElement.getRelevantParts();
					parts.forEach(part -> MultiMaps.add(theResult, part, theRule));
                }
            }
        }
        return theResult;
    }

	private <T> void addRuleToSubElements(TLClass aME, T aRule, boolean isInherit,
			Map<TLClass, Collection<T>> aResult) {
		if (!aME.isAbstract()) {
			MultiMaps.add(aResult, aME, aRule, ArrayList::new);
		}
        if (isInherit) {
			for (TLClass theSubME : aME.getSpecializations()) {
                this.addRuleToSubElements(theSubME, aRule, isInherit, aResult);
            }
        }
    }

	/**
	 * The resolved security-parent rules that apply to objects of the given type.
	 *
	 * <p>
	 * The result already respects the {@link NavigationRule#isInherit() inheritance} of the
	 * configured rules: a rule declared on a generalization with inheritance enabled is contained
	 * in the result of each of its specializations. An abstract type never carries a rule, since no
	 * object has an abstract type.
	 * </p>
	 *
	 * @param type
	 *        The type to look up the rules for.
	 * @return The rules applying to objects of the given type, an empty collection if the type has
	 *         no role parent. The result must not be modified.
	 *
	 * @see Config#getSecurityParents()
	 */
	public Collection<NavigationRule> getRoleParentRules(TLClass type) {
		return _loaded.getSecurityParents().getOrDefault(type, Collections.emptyList());
	}

	@Override
	public Collection<? extends BoundObject> getSecurityParents(BoundObject object) {
		if (!object.tValid()) {
			// A deleted object has no security parents.
			return Collections.emptyList();
		}
		Set<TLObject> out = new HashSet<>();
		if (object.tType() instanceof TLClass type) {
			for (NavigationRule rule : getRoleParentRules(type)) {
				if (rule.getHistory().getMode() == HistoryMode.ANCHORED) {
					// The parents of such a rule give their roles only to the groups the object is
					// anchored for, see getEffectiveGroups(BoundObject, BoundRole).
					continue;
				}
				rule.getRoleParents(object, out);
			}
		}
		return out.stream()
			.filter(BoundObject.class::isInstance)
			.map(BoundObject.class::cast)
			.toList();
	}

	/**
	 * Loads the values the rules navigate first when the given objects are checked, with one
	 * request per reference instead of one request per object.
	 *
	 * <p>
	 * For a historic version, these are the first steps of the role parent rules and role rules
	 * navigated in the version. For a current object, these are the first steps of the role parent
	 * rules.
	 * </p>
	 *
	 * @param context
	 *        Keeps the loaded values. It must stay open until the objects are checked.
	 * @param objects
	 *        The objects that are checked next.
	 * @param currentObjects
	 *        Whether to load the values for the current objects among the given objects, too.
	 */
	protected final void preloadRuleNavigation(PreloadContext context, Collection<? extends BoundObject> objects,
			boolean currentObjects) {
		Map<TLClass, List<TLObject>> versions = new HashMap<>();
		Map<TLClass, List<TLObject>> current = new HashMap<>();
		for (BoundObject object : objects) {
			if (!object.tValid() || !(object.tType() instanceof TLClass type)) {
				continue;
			}
			if (RuleHistory.isHistoric(object)) {
				versions.computeIfAbsent(type, x -> new ArrayList<>()).add(object);
			} else if (currentObjects) {
				current.computeIfAbsent(type, x -> new ArrayList<>()).add(object);
			}
		}
		for (Map.Entry<TLClass, List<TLObject>> entry : versions.entrySet()) {
			preloadFirstSteps(context, entry.getKey(), entry.getValue(), true);
		}
		for (Map.Entry<TLClass, List<TLObject>> entry : current.entrySet()) {
			preloadFirstSteps(context, entry.getKey(), entry.getValue(), false);
		}
	}

	private void preloadFirstSteps(PreloadContext context, TLClass type, List<TLObject> objects, boolean historic) {
		if (objects.size() < 2) {
			return;
		}
		Set<Object> loaded = new HashSet<>();
		for (NavigationRule rule : getRoleParentRules(type)) {
			HistoryMode mode = rule.getHistory().getMode();
			if (mode == HistoryMode.ANCHORED || (historic && mode == HistoryMode.CURRENT)) {
				// Navigated only for an open gate, or in the current data.
				continue;
			}
			preloadFirstStep(context, objects, rule.getPath(), loaded);
		}
		if (historic) {
			for (RoleProvider provider : getRules(type)) {
				if (provider instanceof RoleRule rule && rule.getHistory().getMode() == HistoryMode.HISTORIC) {
					preloadFirstStep(context, objects, rule.getPath(), loaded);
				}
			}
		}
	}

	private static void preloadFirstStep(PreloadContext context, List<TLObject> objects, List<PathElement> path,
			Set<Object> loaded) {
		if (path.isEmpty() || !(path.get(0) instanceof PathNavigation step)) {
			return;
		}
		TLReference reference = step.getReference();
		if (!loaded.add(Arrays.asList(reference, Boolean.valueOf(step.isInverse())))) {
			return;
		}
		if (step.isInverse()) {
			if (step.isBackwardsNavigable()) {
				MetaElementUtil.reversePreloadAttribute(context, objects, reference);
			}
		} else {
			MetaElementUtil.preloadAttribute(context, objects, reference);
		}
	}

    /**
     * Get all meta elements to be presented in the classification administration
     */
    public Collection<TLClass> getSupportedMetaElements() {
		return _securityModuleByClass.keySet();
    }

    @Override
	public Set<? extends BoundRole> getRoles(Person aPerson, BoundObject context) {
		Set<BoundRole> result = new HashSet<>(super.getRoles(aPerson, context));
		if (context != null) {
			Collection<Group> theGroups = getGroups(aPerson);
			for (BoundRole role : _loaded.getRuleRoles()) {
				if (!result.contains(role) && CollectionUtil.containsAny(theGroups, getEffectiveGroups(context, role))) {
					result.add(role);
				}
			}
		}
		return result;
    }

	/**
	 * The groups that have the given role on the given object, either through role rules or through
	 * direct role assignments.
	 *
	 * <p>
	 * The object may be a historic version. Roles inherited from role parents are not included, see
	 * {@link #getEffectiveGroups(BoundObject, BoundRole)}.
	 * </p>
	 *
	 * @return The groups. Must not be modified.
	 */
	public Collection<Group> getGroups(BoundObject aBO, BoundRole aRole) {
		if (!(aBO instanceof Wrapper wrapper) || aRole == null) {
			return Collections.emptySet();
		}
		return RoleQuestions.ask(wrapper.tKnowledgeBase(), useRoleMemo(),
			new RoleQuestion(false, wrapper.tId(), aRole.getID()), Collections.<Group> emptySet(),
			() -> computeGroups(wrapper, aRole));
	}

	/**
	 * The groups that have the given role on the given object: through role rules, through direct
	 * role assignments, or by inheriting the role from a role parent of the object.
	 *
	 * <p>
	 * The object may be a historic version. For each rule, its history mode selects the data it is
	 * evaluated on. A role parent passes on the roles it holds and the roles it inherits itself.
	 * </p>
	 *
	 * @return The groups. Must not be modified.
	 */
	public Set<Group> getEffectiveGroups(BoundObject object, BoundRole role) {
		if (!(object instanceof Wrapper wrapper) || role == null) {
			return Collections.emptySet();
		}
		return RoleQuestions.ask(wrapper.tKnowledgeBase(), useRoleMemo(),
			new RoleQuestion(true, wrapper.tId(), role.getID()), Collections.<Group> emptySet(),
			() -> computeEffectiveGroups(wrapper, (BoundObject) wrapper, role));
	}

	private Set<Group> computeEffectiveGroups(Wrapper wrapper, BoundObject object, BoundRole role) {
		Set<Group> result = new HashSet<>(getGroups(object, role));
		for (BoundObject parent : object.getSecurityParents()) {
			result.addAll(getEffectiveGroups(parent, role));
		}
		if (wrapper.tValid() && RuleHistory.isHistoric(wrapper) && wrapper.tType() instanceof TLClass type
			&& _loaded.getAnalysis().hasAnchoredRoleParents(type)) {
			for (NavigationRule rule : getRoleParentRules(type)) {
				if (rule.getHistory().getMode() != HistoryMode.ANCHORED) {
					continue;
				}
				Set<TLObject> parents = new HashSet<>();
				rule.getRoleParents(wrapper, parents);
				Set<Group> pathGroups = new HashSet<>();
				for (TLObject parent : parents) {
					if (parent instanceof BoundObject roleParent) {
						pathGroups.addAll(getEffectiveGroups(roleParent, role));
					}
				}
				result.addAll(anchoredGroups(wrapper, pathGroups, rule.getHistory().getAnchors()));
			}
		}
		return result;
	}

	/**
	 * Decides from the role rules and role parent rules that lead every object of the type to the same
	 * target.
	 *
	 * <p>
	 * These are the rules whose path consists of a single step not depending on the object: a
	 * {@link GroupWithName group}, a {@link SingletonPathElement singleton}, or a reference with a
	 * target known in the given context. Any other source of a role (a role assigned to a single
	 * object, a {@link com.top_logic.element.boundsec.manager.rule.SingletonRule rule for a singleton},
	 * a longer path) may differ from object to object.
	 * </p>
	 */
	@Override
	protected boolean internalHasRoleOnAllObjects(Person person, TLClass type, Collection<? extends BoundRole> roles,
			ReferenceContext context) {
		Class<? extends TLObject> implementationClass =
			type.tKnowledgeBase() instanceof DBKnowledgeBase kb ? kb.getImplementationClass(type) : null;
		if (implementationClass == null || !BoundWrapper.class.isAssignableFrom(implementationClass)
			|| !Wrapper.class.isAssignableFrom(implementationClass)) {
			// Rules are not evaluated for the objects.
			return false;
		}
		return holdsRoleByCommonRule(person, type, roles, context)
			|| (usesConfiguredRoleParents(implementationClass)
				&& holdsRoleOnCommonParent(person, type, roles, context));
	}

	private boolean holdsRoleByCommonRule(Person person, TLClass type, Collection<? extends BoundRole> roles,
			ReferenceContext context) {
		Collection<Group> groups = getGroups(person);
		for (RoleProvider provider : getRules(type)) {
			if (!(provider instanceof DefaultRoleRule rule) || !roles.contains(rule.getRole())
				|| rule.getHistory().getMode() == HistoryMode.ANCHORED) {
				continue;
			}
			Collection<? extends TLObject> targets =
				commonTargets(type, rule.getPath(), rule.getType() == Type.reference, context);
			if (CollectionUtil.containsAny(groups, rule.groupsAt(targets))) {
				return true;
			}
		}
		return false;
	}

	private boolean holdsRoleOnCommonParent(Person person, TLClass type, Collection<? extends BoundRole> roles,
			ReferenceContext context) {
		for (NavigationRule rule : getRoleParentRules(type)) {
			if (rule.getHistory().getMode() == HistoryMode.ANCHORED) {
				continue;
			}
			for (TLObject parent : commonTargets(type, rule.getPath(), false, context)) {
				if (parent instanceof BoundObject holder && hasRole(person, holder, roles)) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Whether the role parents of the objects with the given implementation class are those of the
	 * {@link #getRoleParentRules(TLClass) role parent rules}, and not computed by the class itself.
	 */
	private static boolean usesConfiguredRoleParents(Class<? extends TLObject> implementationClass) {
		try {
			return implementationClass.getMethod("getSecurityParents").getDeclaringClass() == BoundWrapper.class;
		} catch (NoSuchMethodException ex) {
			throw new UnreachableAssertion("Defined in " + BoundObject.class.getName() + ".", ex);
		}
	}

	/**
	 * The objects the given path leads to from every object of the given type.
	 *
	 * @param toGroups
	 *        Whether the path leads to the groups receiving a role, and not to the objects a role is
	 *        inherited from.
	 * @return Empty, if the path leads nowhere, or if its end depends on the single object.
	 */
	private static Collection<? extends TLObject> commonTargets(TLClass type, List<PathElement> path,
			boolean toGroups, ReferenceContext context) {
		if (path.size() != 1) {
			return Collections.emptySet();
		}
		PathElement step = path.get(0);
		if (step instanceof PathNavigation navigation) {
			return navigation.isInverse() ? Collections.emptySet()
				: CollectionUtil.singletonOrEmptySet(context.getTarget(type, navigation.getReference()));
		}
		if (toGroups ? step instanceof GroupWithName : step instanceof SingletonPathElement) {
			// The step ignores the object it starts at.
			return step.getValues(null);
		}
		return Collections.emptySet();
	}

	/**
	 * Whether answers about roles may be kept for the current interaction.
	 */
	protected boolean useRoleMemo() {
		return !isInCacheMode();
	}

	/**
	 * Computes {@link #getGroups(BoundObject, BoundRole)} by evaluating the rules.
	 */
	protected Set<Group> computeGroups(Wrapper wrapper, BoundRole role) {
		boolean useCache = isInCacheMode() && !RuleHistory.isHistoric(wrapper);
		Object cacheKey = null;
		if (useCache) {
			cacheKey = new TupleFactory.Pair<>(((BoundObject) wrapper).getID(), role.getID());
			Collection<Group> cached = _ruleResults.get()._groups.get(cacheKey);
			if (cached != null) {
				return cached instanceof Set ? (Set<Group>) cached : new HashSet<>(cached);
			}
		}
		Set<Group> result = new HashSet<>();
		addRuleGroups(result, wrapper, role, rule -> true);
		addDirectGroups(result, wrapper, role);
		if (useCache && !RoleQuestions.isProvisional()) {
			_ruleResults.get()._groups.put(cacheKey, ElementAccessHelper.shrink(result));
		}
		return result;
	}

	/**
	 * Adds the groups the role rules accepted by the given filter grant the given role to on the
	 * given object.
	 */
	protected final void addRuleGroups(Set<Group> result, Wrapper wrapper, BoundRole role,
			Predicate<? super RoleRule> filter) {
		for (Collection<RoleProvider> theRules : _loaded.getRules().values()) {
			for (RoleProvider provider : theRules) {
				RoleRule rule = (RoleRule) provider;
				if (!rule.getRole().equals(role) || !filter.test(rule)) {
					continue;
				}
				result.addAll(rule.getGroupsFor(wrapper));
			}
		}
	}

	/**
	 * Adds the groups the given role is directly assigned to on the given object.
	 */
	protected final void addDirectGroups(Set<Group> result, Wrapper wrapper, BoundRole role) {
		try {
			handleDirectHasRole(role, result, wrapper);
		} catch (Exception e) {
			Logger.error("Failed to get direct hasRole associations.", e, this);
		}
	}

	/**
	 * The groups that receive a role from a rule with mode {@link HistoryMode#ANCHORED} on the given
	 * historic version.
	 *
	 * @param version
	 *        The historic version the rule is evaluated for.
	 * @param pathGroups
	 *        The groups the path of the rule leads to.
	 * @param anchors
	 *        The anchor references of the rule.
	 * @return The path groups and gate groups for which path and gate agree, see
	 *         {@link GateGroups#restrict(Collection)}.
	 */
	public Set<Group> anchoredGroups(TLObject version, Collection<Group> pathGroups, List<TLReference> anchors) {
		if (pathGroups.isEmpty() || !RuleHistory.isHistoric(version)) {
			return Collections.emptySet();
		}
		return getGate(version, anchors).restrict(pathGroups);
	}

	/**
	 * The groups the given historic version is anchored for through the given anchor references.
	 *
	 * <p>
	 * A version is covered by a current object referring to exactly this version, or to the version
	 * of one of its containers in the same revision. The search therefore walks up the containers
	 * of the version.
	 * </p>
	 */
	public GateGroups getGate(TLObject version, List<TLReference> anchors) {
		GateGroups gate = GateGroups.NONE;
		Set<TLObject> seen = new HashSet<>();
		TLObject element = version;
		while (element != null && seen.add(element)) {
			for (TLReference anchor : anchors) {
				if (canReferTo(anchor, element)) {
					gate = gate.union(getGate(element, anchor));
				}
			}
			element = element.tContainer();
		}
		return gate;
	}

	private static boolean canReferTo(TLReference anchor, TLObject target) {
		TLType targetType = anchor.getType();
		return !(targetType instanceof TLClass) || TLModelUtil.isCompatibleInstance(targetType, target);
	}

	private GateGroups getGate(TLObject element, TLReference anchor) {
		return RoleQuestions.ask(element.tKnowledgeBase(), useRoleMemo(),
			new GateQuestion(element.tId(), anchor.tId()), GateGroups.NONE, () -> computeGate(element, anchor));
	}

	private GateGroups computeGate(TLObject element, TLReference anchor) {
		if (!PathNavigation.isBackwardsNavigable(anchor)) {
			return GateGroups.NONE;
		}
		GateGroups gate = GateGroups.NONE;
		for (TLObject owner : element.tReferers(anchor)) {
			if (RuleHistory.isHistoric(owner) || !owner.tValid()) {
				continue;
			}
			gate = gate.union(readersOf(owner, anchor));
		}
		return gate;
	}

	/**
	 * The groups that may read the value of the given reference on the given current object.
	 */
	private GateGroups readersOf(TLObject owner, TLReference reference) {
		if (!(owner.tType() instanceof TLClass type)) {
			return GateGroups.NONE;
		}
		ModelAccessRights rights = ModelAccessRights.getInstance();
		if (rights.isWithoutSecurity(type)) {
			return GateGroups.EVERYBODY;
		}
		Set<BoundedRole> roles;
		if (rights.hasGrant(type, reference, SimpleBoundCommandGroup.READ)) {
			// The grants of the attribute replace the grants of the type for this attribute.
			roles = rights.getAllowedRoles(type, reference, SimpleBoundCommandGroup.READ);
		} else {
			roles = rights.getAdmittingRoles(owner, SimpleBoundCommandGroup.READ);
		}
		if (roles.isEmpty()) {
			return GateGroups.NONE;
		}
		// An access parent may lead to several objects: a role on any of them admits the reader.
		Set<Group> groups = new HashSet<>();
		for (TLObject roleHolder : rights.getRoleHolders(owner, SimpleBoundCommandGroup.READ)) {
			if (!(roleHolder instanceof BoundObject holder)) {
				continue;
			}
			for (BoundedRole role : roles) {
				groups.addAll(getEffectiveGroups(holder, role));
			}
		}
		return GateGroups.of(groups);
	}

	/**
	 * Decides like {@link #hasRole(Person, BoundObject, Collection)} was decided before roles could
	 * depend on the version of an object: The role parents are those of the given version, but each
	 * object is asked for the roles of its identity, i.e. of its current object.
	 */
	@Override
	protected boolean internalHasRoleOfIdentity(Person person, BoundObject object,
			Collection<? extends BoundRole> roles) {
		List<BoundObject> holders = new ArrayList<>();
		holders.add(object);
		BoundHelper.collectAllSecurityParents(object, holders::add);
		Collection<Group> personGroups = getGroups(person);
		for (BoundObject holder : holders) {
			BoundObject current =
				holder instanceof Wrapper version ? (BoundObject) WrapperHistoryUtils.getCurrent(version) : holder;
			if (current == null) {
				continue;
			}
			for (BoundRole role : roles) {
				if (CollectionUtil.containsAny(personGroups, getGroups(current, role))) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Key of the question which groups hold a role on an object.
	 *
	 * @param inherited
	 *        Whether the roles inherited from role parents are included.
	 * @param object
	 *        The object, including its revision.
	 * @param role
	 *        The identifier of the role.
	 */
	private record RoleQuestion(boolean inherited, ObjectKey object, TLID role) {
		// Pure value.
	}

	/**
	 * Key of the question for which groups a current object referring to exactly the given version
	 * through the given reference opens the gate.
	 *
	 * @param element
	 *        The historic version, including its revision.
	 * @param anchor
	 *        The anchor reference.
	 */
	private record GateQuestion(ObjectKey element, ObjectKey anchor) {
		// Pure value.
	}

	/**
	 * Checks the direct has role associations.
	 */
	protected void handleDirectHasRole(BoundRole role, Set<Group> result, Wrapper wrapper) throws Exception {
		// A role assignment holds for each version of the object, it is found at the current object.
		Wrapper holder = RuleHistory.isHistoric(wrapper) ? WrapperHistoryUtils.getCurrent(wrapper) : wrapper;
		if (holder == null) {
			return;
		}
		try (CloseableIterator<KnowledgeObject> theIt = BoundedRole.roleAssignmentsForContext(holder.tHandle())) {
			while (theIt.hasNext()) {
				KnowledgeObject theKA = theIt.next();
				Wrapper theDestination =
					WrapperFactory.getWrapper((KnowledgeItem) theKA.getAttributeValue(BoundedRole.ATTRIBUTE_ROLE));
				if (!theDestination.equals(role)) {
					continue;
				}
				KnowledgeObject owner = (KnowledgeObject) theKA.getAttributeValue(BoundedRole.ATTRIBUTE_OWNER);
				Group theGroup = (Group) WrapperFactory.getWrapper(owner);
				result.add(theGroup);
			}
		}
	}


    /**
	 * Gets the groups the given person is member of.
	 *
	 * <p>
	 * These are the groups the roles of the person are looked up for: the representative group of
	 * the person and every group the person is a member of, directly or through a nested group.
	 * </p>
	 *
	 * @param aPerson
	 *        the person to get the groups from
	 * @return {@link List} with the {@link Group}s the given person is member of.
	 */
    public List<Group> getGroups(Person aPerson) {
        if (aPerson == null || !aPerson.tValid()) return Collections.emptyList();
        Group theGroup = aPerson.getRepresentativeGroup();
        List<Group> theGroupList = (theGroup == null ? new ArrayList<>() : CollectionUtil.intoList(theGroup));
        try {
            theGroupList.addAll(Group.getGroups(aPerson, true, true));
        }
        catch (Exception e) {
            Logger.warn("Failed to get groups for person " + aPerson, e, this);
        }
        return theGroupList;
    }


    /**
     * Adds the roles of all given role providers that grant their role to one of the given groups
     * on the given object.
     * 
     * @param someRoleProviders
     *        The role providers to check.
     * @param aGroupList
     *        The groups to check.
     * @param aBO
     *        The object to check roles on.
     * @param someResult
     *        The collection to add the found roles to.
     */
    protected void addRoleProviderRoles(Iterable<RoleProvider> someRoleProviders, Collection<Group> aGroupList, BoundObject aBO, Collection<BoundRole> someResult) {
        for (RoleProvider theRoleProvider : someRoleProviders) {
            Collection<Group> theRuleGroups = theRoleProvider.getGroups(aBO);
            if (CollectionUtil.containsAny(aGroupList, theRuleGroups)) {
                someResult.add(theRoleProvider.getRole());
            }
        }
    }

	/**
	 * The resolved rules declared for the access manager (respecting the inherit flag)
	 */
	public Map<TLClass, Collection<RoleProvider>> getResolvedMERules() {
		return _loaded.getResolvedRules();
	}

	@Override
	public boolean canHaveRole(TLClass type, BoundedRole role) {
		return _loaded.getPotentialRoles().getOrDefault(type, Collections.emptySet()).contains(role);
	}

	final BoundObject getSecurityRoot() {
		return _boundHelper.securityRoot();
	}

	/**
	 * Collects the role rules of a load, see {@link ElementAccessManager#reloadRoleRules()}.
	 */
	private final class RuleCollector {

		private final Map<String, BoundedRole> _roles = BoundedRole.getAll()
			.stream()
			.collect(Collectors.toMap(BoundRole::getName, Function.identity()));

		private final Map<TLClass, Collection<RoleProvider>> _rules = new HashMap<>();

		private final Map<String, RoleProvider> _rulesById = new HashMap<>();

		private final Map<String, String> _hashes = new HashMap<>();

		private boolean _complete = true;

		/**
		 * Adds the rules of the given definition, unless the definition has a problem.
		 *
		 * @param problems
		 *        The problems of the definition are added to this list.
		 */
		void add(RoleRuleConfig definition, List<ResKey> problems) {
			RoleRulesImporter importer = new RoleRulesImporter(_roles::get);
			importer.loadRule(definition);
			if (!importer.getProblems().isEmpty()) {
				problems.addAll(importer.getProblems());
				return;
			}
			Map<TLClass, Collection<RoleProvider>> rules = importer.getRules();
			Set<String> ids = new HashSet<>();
			for (Collection<RoleProvider> rulesOfType : rules.values()) {
				for (RoleProvider rule : rulesOfType) {
					String id = rule.getId();
					if (_rulesById.containsKey(id) || !ids.add(id)) {
						problems.add(I18NConstants.ERROR_DUPLICATE_RULE_ID__ID.fill(id));
						return;
					}
				}
			}
			String hash = definitionHash(definition);
			for (Entry<TLClass, Collection<RoleProvider>> entry : rules.entrySet()) {
				for (RoleProvider rule : entry.getValue()) {
					MultiMaps.add(_rules, entry.getKey(), rule, ArrayList::new);
					_rulesById.put(rule.getId(), rule);
					_hashes.put(rule.getId(), hash);
				}
			}
		}

		/**
		 * Records that a rule that should be loaded is left out.
		 */
		void markIncomplete() {
			_complete = false;
		}

		/**
		 * Creates the {@link LoadedRules} of the collected rules.
		 *
		 * @param securityParents
		 *        The role parent rules applying to the objects of each concrete type.
		 */
		LoadedRules complete(Map<TLClass, Collection<NavigationRule>> securityParents,
				Function<Set<String>, Map<String, Integer>> numbering) {
			Map<String, Integer> numbers = numbering.apply(_rulesById.keySet());
			Map<TLClass, Collection<RoleProvider>> resolved = resolveRules(_rules);
			Set<BoundRole> ruleRoles = new HashSet<>();
			for (RoleProvider rule : _rulesById.values()) {
				ruleRoles.add(rule.getRole());
			}
			return new LoadedRules(_rules, _rulesById, numbers, _hashes, resolved,
				resolvePotentialRoles(resolved), resolveMetaAttributes(_rules), ruleRoles, securityParents,
				_complete, LoadedRules.NO_GENERATION);
		}

	}

	/**
	 * The role rules and role parent rules of a load together with the indexes derived from them.
	 *
	 * <p>
	 * An instance is not modified after its creation.
	 * </p>
	 */
	static final class LoadedRules {

		/**
		 * {@link #getGeneration() Generation} of rules that do not belong to a state of the
		 * security storage.
		 */
		static final long NO_GENERATION = -1;

		/**
		 * {@link LoadedRules} without rules.
		 */
		static final LoadedRules EMPTY = new LoadedRules(Collections.emptyMap(), Collections.emptyMap(),
			Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap(),
			Collections.emptyMap(), Collections.emptySet(), Collections.emptyMap(), true, NO_GENERATION);


		private final Map<TLClass, Collection<RoleProvider>> _rules;

		private final Map<String, RoleProvider> _rulesById;

		private final Map<String, Integer> _numbers;

		private final Map<Integer, RoleProvider> _rulesByNumber;

		private final Map<String, String> _hashes;

		private final Map<TLClass, Collection<RoleProvider>> _resolvedRules;

		private final Map<TLClass, Set<BoundedRole>> _potentialRoles;

		private final Map<TLStructuredTypePart, Set<RoleProvider>> _pathAttributes;

		private final Set<BoundRole> _ruleRoles;

		private final Map<TLClass, Collection<NavigationRule>> _securityParents;

		private final RuleAnalysis _analysis;

		private final boolean _complete;

		private final long _generation;

		LoadedRules(Map<TLClass, Collection<RoleProvider>> rules, Map<String, RoleProvider> rulesById,
				Map<String, Integer> numbers, Map<String, String> hashes,
				Map<TLClass, Collection<RoleProvider>> resolvedRules, Map<TLClass, Set<BoundedRole>> potentialRoles,
				Map<TLStructuredTypePart, Set<RoleProvider>> pathAttributes, Set<BoundRole> ruleRoles,
				Map<TLClass, Collection<NavigationRule>> securityParents, boolean complete, long generation) {
			_rules = rules;
			_rulesById = rulesById;
			_numbers = numbers;
			_hashes = hashes;
			_resolvedRules = resolvedRules;
			_potentialRoles = potentialRoles;
			_pathAttributes = pathAttributes;
			_ruleRoles = ruleRoles;
			_securityParents = securityParents;
			_analysis = new RuleAnalysis(resolvedRules, securityParents);
			_complete = complete;
			_generation = generation;
			_rulesByNumber = indexByNumber(numbers, rulesById);
		}

		private LoadedRules(LoadedRules other, Map<String, Integer> numbers, long generation) {
			_rules = other._rules;
			_rulesById = other._rulesById;
			_numbers = numbers;
			_hashes = other._hashes;
			_resolvedRules = other._resolvedRules;
			_potentialRoles = other._potentialRoles;
			_pathAttributes = other._pathAttributes;
			_ruleRoles = other._ruleRoles;
			_securityParents = other._securityParents;
			_analysis = other._analysis;
			_complete = other._complete;
			_generation = generation;
			_rulesByNumber = indexByNumber(numbers, _rulesById);
		}

		private static Map<Integer, RoleProvider> indexByNumber(Map<String, Integer> numbers,
				Map<String, RoleProvider> rulesById) {
			Map<Integer, RoleProvider> result = new HashMap<>();
			for (Entry<String, Integer> entry : numbers.entrySet()) {
				result.put(entry.getValue(), rulesById.get(entry.getKey()));
			}
			return result;
		}

		/**
		 * These rules with the given numbers and generation.
		 */
		LoadedRules withNumbers(Map<String, Integer> numbers, long generation) {
			return new LoadedRules(this, numbers, generation);
		}

		/**
		 * These rules with the given generation.
		 */
		LoadedRules withGeneration(long generation) {
			return generation == _generation ? this : new LoadedRules(this, _numbers, generation);
		}

		/**
		 * The generation of the security storage these rules belong to.
		 *
		 * <p>
		 * A security storage keeping the entries of the rules counts its changes. The rules of a
		 * load belong to a generation, if the entries of this generation are computed with rules of
		 * the same definitions and numbers. {@link #NO_GENERATION}, if the rules belong to no
		 * generation.
		 * </p>
		 */
		long getGeneration() {
			return _generation;
		}

		/**
		 * The rules by the type they are declared for.
		 */
		Map<TLClass, Collection<RoleProvider>> getRules() {
			return _rules;
		}

		/**
		 * The rules by their identifier.
		 */
		Map<String, RoleProvider> getRulesById() {
			return _rulesById;
		}

		/**
		 * The number of the rule with the given identifier.
		 */
		Integer getNumber(String ruleId) {
			return _numbers.get(ruleId);
		}

		/**
		 * The rule with the given number.
		 */
		RoleProvider getRuleByNumber(Integer number) {
			return _rulesByNumber.get(number);
		}

		/**
		 * Hash of the definition the rule with the given identifier was created from.
		 */
		String getDefinitionHash(String ruleId) {
			return _hashes.get(ruleId);
		}

		/**
		 * The rules applying to the objects of each concrete type.
		 */
		Map<TLClass, Collection<RoleProvider>> getResolvedRules() {
			return _resolvedRules;
		}

		/**
		 * The roles some rule may grant on the objects of a type.
		 */
		Map<TLClass, Set<BoundedRole>> getPotentialRoles() {
			return _potentialRoles;
		}

		/**
		 * The rules by the attributes their paths navigate.
		 */
		Map<TLStructuredTypePart, Set<RoleProvider>> getPathAttributes() {
			return _pathAttributes;
		}

		/**
		 * The roles granted by some rule.
		 */
		Set<BoundRole> getRuleRoles() {
			return _ruleRoles;
		}

		/**
		 * The role parent rules applying to the objects of each concrete type.
		 */
		Map<TLClass, Collection<NavigationRule>> getSecurityParents() {
			return _securityParents;
		}

		/**
		 * Properties derived from the role rules and role parent rules.
		 */
		RuleAnalysis getAnalysis() {
			return _analysis;
		}

		/**
		 * Whether all rules that should be loaded were loaded.
		 */
		boolean isComplete() {
			return _complete;
		}

	}

	/**
	 * Loads the role rules when another cluster node requests it.
	 *
	 * @see ElementAccessManager#refreshRoleRules()
	 */
	private final class RefreshListener implements ClusterManagerListener {

		@Override
		public void clusterPropertyChanged(String propertyName, Object oldValue, Object newValue, boolean thisNode) {
			if (!thisNode && PROPERTY_ROLE_RULES_CHANGED.equals(propertyName)) {
				scheduleFollowUp();
			}
		}

		@Override
		public void clusterPropertyChangeConfirmed(String propertyName, Object currentValue) {
			// Loading starts as soon as the change is announced.
		}

	}

	/**
	 * Whether an {@link ElementAccessManager} loads the role rules in the background.
	 */
	private enum RefreshState {

		/** The startup is not complete: Requested loads are remembered. */
		STARTING,

		/** Requested loads are run. */
		ACCEPTING,

		/** The access manager is being stopped or is stopped: Requested loads are skipped. */
		STOPPED;

	}

	/**
	 * A load of the role rules in the background.
	 */
	private static final class RefreshTask extends FutureTask<Boolean> {

		RefreshTask(Callable<Boolean> load) {
			super(load);
		}

		/**
		 * Completes this task without loading the rules.
		 */
		void skip() {
			set(Boolean.FALSE);
		}

	}

	/**
	 * Starts the loads in the background after the startup of the active service, and finishes them
	 * before it is stopped.
	 *
	 * <p>
	 * The evaluation of a role rule uses {@link AccessManager#getInstance()}, which is no longer
	 * available when {@link ElementAccessManager#shutDown()} is called. Therefore, the running load
	 * is awaited while the service is still active.
	 * </p>
	 */
	private final class LifecycleListener implements ServiceDependency<AccessManager> {

		@Override
		public void onConnect(AccessManager impl) {
			// Also called when the listener is added during the startup.
			if (impl == ElementAccessManager.this && isStarted()) {
				acceptRefresh();
			}
		}

		@Override
		public void onDisconnect(AccessManager oldInstance) {
			if (oldInstance == ElementAccessManager.this) {
				finishRefresh();
			}
		}

	}

}
