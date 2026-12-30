/*
 * SPDX-FileCopyrightText: 2011 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.model;

import static com.top_logic.model.util.TLModelUtil.*;

import java.io.IOError;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Settings;
import com.top_logic.basic.col.MapUtil;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfiguration;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.exception.ErrorSeverity;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.ModelCategory;
import com.top_logic.basic.thread.InContext;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.objects.KnowledgeAssociation;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeItem.State;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.CommitActions;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.event.CommitChecker;
import com.top_logic.knowledge.service.event.CommitVetoException;
import com.top_logic.knowledge.service.event.Modification;
import com.top_logic.knowledge.service.event.ModificationListener;
import com.top_logic.knowledge.service.event.PendingChanges;
import com.top_logic.knowledge.wrap.WrapperFactory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.values.edit.AllQualifiedTLTypeNames;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLQuery;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLChangeHandler;
import com.top_logic.model.annotate.TLChangeHandlers;
import com.top_logic.model.annotate.TLConstraints;
import com.top_logic.model.annotate.TLLifecycleHandler;
import com.top_logic.model.annotate.TLRange;
import com.top_logic.model.annotate.TLSize;
import com.top_logic.model.annotate.TLValueCount;
import com.top_logic.model.annotate.TLUpdateMode;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.annotate.util.ConstraintCheck.ConstraintType;
import com.top_logic.model.annotate.util.ValueCountConstraintCheck;
import com.top_logic.model.cache.TLModelCacheService;
import com.top_logic.model.cache.TLModelOperations;
import com.top_logic.model.config.EnumConfig;
import com.top_logic.model.config.ScopeConfig;
import com.top_logic.model.config.TypeConfig;
import com.top_logic.model.factory.TLFactory;
import com.top_logic.model.filter.ModelFilterConfig;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.initializer.TLObjectInitializer;
import com.top_logic.model.internal.PersistentQuery;
import com.top_logic.model.internal.PersistentType;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.list.ListInitializationUtil;
import com.top_logic.util.model.check.AttributeChecker;
import com.top_logic.util.model.check.CombinedChecker;
import com.top_logic.util.model.check.InstanceCheck;
import com.top_logic.util.model.check.NumberRangeCheck;
import com.top_logic.util.model.check.StringSizeCheck;

/**
 * Provides the business model, this application is working on.
 * 
 * @author <a href="mailto:mga@top-logic.com">Michael Gänsler</a>
 */
@ServiceDependencies({
	PersistencyLayer.Module.class,
	ResourcesModule.Module.class,
	Settings.Module.class,
	AttributeSettings.Module.class,
	FormatterService.Module.class,
})
@Label("Application model")
@ServiceCategory.Of(ModelCategory.class)
public class ModelService extends ConfiguredManagedClass<ModelService.Config<?>>
		implements CommitChecker, ModificationListener {

	/**
	 * Configuration options for {@link ModelService}.
	 */
	public interface Config<I extends ModelService> extends ConfiguredManagedClass.Config<I>, ModelFilterConfig {

		/**
		 * @see #getClassifications()
		 */
		String CLASSIFICATIONS = "classifications";

		/**
		 * Configuration of operational aspects of the model.
		 */
		PersistentModelConfig getModel();

		/**
		 * Registered classifications.
		 */
		@Name(CLASSIFICATIONS)
		@Key(ClassificationConfig.NAME_ATTRIBUTE)
		Map<String, ClassificationConfig> getClassifications();
	}

	/**
	 * Configuration options for {@link TLModel}s.
	 */
	public interface PersistentModelConfig extends ConfigurationItem {

		/** @see #getQueries() */
		String QUERIES = "queries";

		/**
		 * Installed query resolvers.
		 */
		@Name(QUERIES)
		@EntryTag("query")
		@Key(QueryConfig.INTERFACE)
		List<QueryConfig> getQueries();

		/**
		 * Configuration of a query resolver implementation.
		 */
		public interface QueryConfig extends ConfigurationItem {
			/** @see #getQueryInterface() */
			String INTERFACE = "interface";

			/** @see #getQueryImplementation() */
			String IMPL = "impl";

			/**
			 * The query interface.
			 * 
			 * @see #getQueryImplementation()
			 * @see TLModel#getQuery(Class)
			 */
			@Name(INTERFACE)
			Class<? extends TLQuery> getQueryInterface();

			/**
			 * The query resolver that implements the {@link #getQueryInterface()}.
			 */
			@Name(IMPL)
			PolymorphicConfiguration<? extends PersistentQuery> getQueryImplementation();
		}
	}

	/**
	 * Configuration of the usage of a single classification.
	 */
	public interface ClassificationConfig extends NamedConfiguration {
	
		/**
		 * @see #getMode()
		 */
		String MODE = "mode";
	
		/**
		 * How the classification is used and updated.
		 */
		@Name(MODE)
		TLUpdateMode.Mode getMode();

	}

	/** The represented model of the application. */
	private TLModel _model;

	private Map<Class<? extends TLQuery>, TLQuery> _queries;

	private final KnowledgeBase _kb;

	private ConcurrentMap<TLStructuredType, InstanceCheck> _checkForType = new ConcurrentHashMap<>();

	/**
	 * Creates a {@link ModelService} from module configuration.
	 */
	public ModelService(InstantiationContext context, Config<?> config) {
		super(context, config);
		_kb = PersistencyLayer.getKnowledgeBase();
	}

	@Override
	protected final void startUp() {
		super.startUp();
		ThreadContext.inSystemContext(ModelService.class, new InContext() {
			@Override
			public void inContext() {
				try {
					startUpInContext();
				} catch (KnowledgeBaseException ex) {
					throw new KnowledgeBaseRuntimeException(ex);
				} catch (ConfigurationException ex) {
					throw new ConfigurationError("Configuration problem during startup.", ex);
				}
			}
		});
	}

	/**
	 * Startup code in {@link ThreadContext#inSystemContext(Class, InContext) system context}.
	 */
	protected void startUpInContext() throws ConfigurationException, KnowledgeBaseException {
		KnowledgeBase kb = kb();
		kb.addCommitChecker(this);
		kb.addModificationListener(this);

		_model = fetchModel(kb);
		_queries = initQueries();

		initEnums();
	}

	private HashMap<Class<? extends TLQuery>, TLQuery> initQueries() {
		InstantiationContext context = ApplicationConfig.getInstance().getServiceStartupContext();
		PersistentModelConfig modelConfig = getConfig().getModel();
		HashMap<Class<? extends TLQuery>, TLQuery> queries = new HashMap<>();
		if (modelConfig != null) {
			for (PersistentModelConfig.QueryConfig queryConfig : modelConfig.getQueries()) {
				PersistentQuery impl = context.getInstance(queryConfig.getQueryImplementation());
				if (impl != null) {
					{
						impl.init(kb());

						queries.put(queryConfig.getQueryInterface(), impl);
					}
				}
			}
		}
		return queries;
	}

	/**
	 * Build enum types from legacy configurations directly (without creating them within a
	 * {@link TLModule}.
	 */
	protected void initEnums() throws ConfigurationException, IOError, KnowledgeBaseException {
		ScopeConfig enumScope = TypedConfiguration.newConfigItem(ScopeConfig.class);
		try {
			loadLegacyEnums(enumScope);
		} catch (IOException ex) {
			throw new IOError(ex);
		}

		Transaction tx = kb().beginTransaction(I18NConstants.CREATING_CLASSIFICATIONS);
		initEnums(enumScope);
		tx.commit();
	}

	/**
	 * Returns the {@link KnowledgeBase}, this {@link ModelService} uses.
	 */
	protected final KnowledgeBase kb() {
		return _kb;
	}

	@Override
	protected void shutDown() {
		kb().removeModificationListener(this);
		kb().removeCommitChecker(this);

		_model = null;
		_queries = null;

		super.shutDown();
	}

	/**
	 * Runs the {@link TLObjectInitializer}s of the created objects, informs the
	 * {@link TLLifecycleHandler}s about the created objects and calls the {@link TLChangeHandler}s.
	 * 
	 * <p>
	 * The {@link TLObjectInitializer}s do not run for an object that is
	 * {@link PendingChanges#isReplayed(ObjectKey) re-created from recorded changes}: Its state is
	 * restored from the recorded changes. The handlers are informed about all created objects.
	 * </p>
	 * 
	 * <p>
	 * An object whose creation was {@link PendingChanges#isReported(ObjectKey) reported before} in
	 * the same transaction is neither initialized nor reported as created again. It is treated like
	 * an object that existed before the transaction: the change of its values calls the
	 * {@link TLChangeHandler}s, and its deletion the {@link TLLifecycleHandler}s.
	 * </p>
	 */
	@Override
	public Modification createModification(KnowledgeBase kb, CommitActions commitActions, PendingChanges changes) {
		return applyInitializers(changes)
			.andThen(notifyCreated(commitActions, changes))
			.andThen(createChangeHandling(kb, commitActions, changes));
	}

	/**
	 * Creates the {@link Modification} that calls the {@link TLChangeHandler}s of the attributes
	 * changed in the current transaction since the handlers were called last.
	 * 
	 * <p>
	 * The resulting {@link Modification} runs after the {@link TLObjectInitializer}s of the created
	 * objects. The old and new values passed to the handlers must be determined in this method,
	 * since the given {@link PendingChanges} are only valid during the call and the modifications
	 * created by all {@link ModificationListener}s change the transaction afterwards.
	 * </p>
	 * 
	 * @param kb
	 *        The {@link KnowledgeBase} being committed.
	 * @param commitActions
	 *        Registration of actions to execute after the commit, passed to the handlers.
	 * @param changes
	 *        The changes of the transaction being committed.
	 * @return The {@link Modification} calling the handlers, {@link Modification#NONE} if none
	 *         must be called.
	 * 
	 * @see TLChangeHandlers
	 */
	protected Modification createChangeHandling(KnowledgeBase kb, CommitActions commitActions,
			PendingChanges changes) {
		return Modification.NONE;
	}

	private Modification applyInitializers(PendingChanges changes) {
		TLModelOperations operations = TLModelCacheService.getOperations();
		List<TLObject> objects = new ArrayList<>();
		List<List<TLObjectInitializer>> initializersByObject = new ArrayList<>();
		for (Entry<ObjectKey, ? extends KnowledgeItem> created : changes.getCreated().entrySet()) {
			if (changes.isReplayed(created.getKey()) || changes.isReported(created.getKey())) {
				continue;
			}
			TLObject object = created.getValue().getWrapper();
			TLStructuredType type = object.tType();
			if (type == null) {
				continue;
			}
			List<TLObjectInitializer> initializers = operations.getInitializers(type);
			if (initializers.isEmpty()) {
				continue;
			}
			objects.add(object);
			initializersByObject.add(initializers);
		}
		if (objects.isEmpty()) {
			return Modification.NONE;
		}
		// A flat loop instead of a chain of Modification.andThen(), whose nesting depth would grow
		// with the number of created objects.
		//
		// The initializers run without security checks, like the constraints and the change and
		// lifecycle handlers of the same commit: they are part of the model semantics of the
		// created type, the right to create the object has been checked before. Run secured, an
		// initializer would silently see only the objects the committing user may read and would
		// fail to create or modify technical companion objects the user has no rights on.
		return () -> ThreadContext.withoutSecurityChecks(() -> {
			for (int n = 0, cnt = objects.size(); n < cnt; n++) {
				TLObject object = objects.get(n);
				for (TLObjectInitializer initializer : initializersByObject.get(n)) {
					initializer.initializeObject(object);
				}
			}
		});
	}

	/**
	 * Creates the {@link Modification} that informs the {@link TLLifecycleHandler}s of the types of
	 * the created objects.
	 * 
	 * <p>
	 * The resulting {@link Modification} runs after the {@link TLObjectInitializer}s of all created
	 * objects, so that a handler sees initialized objects, and before the
	 * {@link #createChangeHandling(KnowledgeBase, CommitActions, PendingChanges) change handlers}.
	 * </p>
	 * 
	 * @see TLLifecycleHandler#created(TLObject, CommitActions)
	 */
	private Modification notifyCreated(CommitActions commitActions, PendingChanges changes) {
		Map<ObjectKey, ? extends KnowledgeItem> createdObjects = changes.getCreated();
		if (getModel() == null || createdObjects.isEmpty()) {
			// The model itself is being created, no handlers are annotated yet.
			return Modification.NONE;
		}
		TLModelOperations operations = TLModelCacheService.getOperations();
		List<TLObject> objects = new ArrayList<>();
		List<List<TLLifecycleHandler>> handlersByObject = new ArrayList<>();
		for (Entry<ObjectKey, ? extends KnowledgeItem> created : createdObjects.entrySet()) {
			if (changes.isReported(created.getKey())) {
				continue;
			}
			TLObject object = created.getValue().getWrapper();
			TLStructuredType type = object.tType();
			if (type == null) {
				continue;
			}
			List<TLLifecycleHandler> handlers = operations.getLifecycleHandlers(type);
			if (handlers.isEmpty()) {
				continue;
			}
			objects.add(object);
			handlersByObject.add(handlers);
		}
		if (objects.isEmpty()) {
			return Modification.NONE;
		}
		return () -> {
			for (int n = 0, cnt = objects.size(); n < cnt; n++) {
				TLObject object = objects.get(n);
				for (TLLifecycleHandler handler : handlersByObject.get(n)) {
					handler.created(object, commitActions);
				}
			}
		};
	}

	/**
	 * Asks the {@link TLLifecycleHandler}s of the type of the deleted object for the changes to
	 * make after the deletion.
	 *
	 * <p>
	 * The handlers are looked up in the committed model: The deletion is reported in the middle of
	 * a cascading delete, where the transaction may already have deleted model elements that are
	 * still referenced, e.g. the singleton of a module that is deleted next, or a type that is still
	 * the type of an attribute whose reference vetoes the deletion.
	 * </p>
	 *
	 * <p>
	 * The deletion of an object created in the same transaction is only reported, if its creation
	 * was, see {@link KnowledgeBase#isCreationReported(KnowledgeItem)}. The handlers of such an object
	 * are those that were informed about its creation: the ones of the model in the transaction.
	 * </p>
	 *
	 * @see TLLifecycleHandler#deleting(TLObject, CommitActions)
	 */
	@Override
	public Modification notifyUpcomingDeletion(KnowledgeBase kb, CommitActions commitActions, KnowledgeItem item) {
		if (getModel() == null) {
			// No handlers without model.
			return Modification.NONE;
		}
		boolean isNew = item.getState() == State.NEW;
		if (isNew && !kb.isCreationReported(item)) {
			return Modification.NONE;
		}
		TLObject object = item.getWrapper();
		List<TLLifecycleHandler> handlers =
			isNew ? lifecycleHandlers(object) : kb.withoutModifications(() -> lifecycleHandlers(object));
		if (handlers.isEmpty()) {
			return Modification.NONE;
		}
		List<Modification> modifications = new ArrayList<>();
		for (TLLifecycleHandler handler : handlers) {
			Modification modification = handler.deleting(object, commitActions);
			if (modification != null && modification != Modification.NONE) {
				modifications.add(modification);
			}
		}
		if (modifications.isEmpty()) {
			return Modification.NONE;
		}
		return () -> {
			for (Modification modification : modifications) {
				modification.execute();
			}
		};
	}

	private static List<TLLifecycleHandler> lifecycleHandlers(TLObject object) {
		TLStructuredType type = object.tType();
		if (type == null) {
			return Collections.emptyList();
		}
		return TLModelCacheService.getOperations().getLifecycleHandlers(type);
	}

	@Override
	public void checkCommit(UpdateEvent event) throws CommitVetoException {
		dropInvalidCachedChecks(event);

		Set<KnowledgeItem> objectsToCheck = findObjectsToCheck(event);

		List<ResKey> allProblems = new ArrayList<>();
		Sink<ResKey> problems = problem -> {
			if (allProblems.size() < 10) {
				allProblems.add(problem);
			}
		};

		// Model integrity must not depend on the read rights of the committing user: e.g. a
		// constraint reading a derived reference would otherwise see a value filtered for that
		// user.
		ThreadContext.withoutSecurityChecks(() -> checkConstraints(problems, objectsToCheck));

		// The first problem found is the outermost cause, so a reader walking the chain of causes
		// lists the problems in the order they were found.
		I18NRuntimeException ex = null;
		for (int n = allProblems.size() - 1; n >= 0; n--) {
			ex = new TopLogicException(allProblems.get(n), ex);
		}
		if (ex != null) {
			throw new TopLogicException(I18NConstants.CONSTRAINTS_VIOLATED, ex).initSeverity(ErrorSeverity.ERROR);
		}
	}

	private void dropInvalidCachedChecks(UpdateEvent event) {
		for (KnowledgeItem item : event.getCreatedObjects().values()) {
			if (isAttribute(item)) {
				/* Example: A mandatory attribute might have been added. */
				TLStructuredType type = ((TLStructuredTypePart) item.getWrapper()).getOwner();
				removeChecksForType(type);
			}
		}
		for (KnowledgeItem item : event.getUpdatedObjects().values()) {
			if (isAttribute(item)) {
				/* Example: An attribute might have become (non-)mandatory. */
				TLStructuredType type = ((TLStructuredTypePart) item.getWrapper()).getOwner();
				removeChecksForType(type);
			}
			if (isType(item)) {
				/* Example: The super types might have changed, causing mandatory attributes to be added or removed. */
				TLStructuredType type = ((TLStructuredType) item.getWrapper());
				removeChecksForType(type);
			}
		}
		KnowledgeBase knowledgeBase = event.getKnowledgeBase();
		for (KnowledgeItem item : event.getCachedDeletedObjects()) {
			if (isAttribute(item)) {
				/* Example: A mandatory attribute might have been removed. */
				TLStructuredTypePart deletedAttribute = (TLStructuredTypePart) item.getWrapper();
				knowledgeBase.withoutModifications(() -> {
					removeChecksForType(deletedAttribute.getOwner());
					return null;
				});
			}
			if (isType(item)) {
				knowledgeBase.withoutModifications(() -> {
					removeChecksForType((TLStructuredType) item.getWrapper());
					return null;
				});
			}
		}
	}

	private boolean isAttribute(KnowledgeItem item) {
		return item.tTable().getName().equals(ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE);
	}

	private boolean isType(KnowledgeItem item) {
		return item.tTable().getName().equals(ApplicationObjectUtil.META_ELEMENT_OBJECT_TYPE);
	}

	private void removeChecksForType(TLStructuredType type) {
		for (TLStructuredType subType : getSubtypes(type)) {
			_checkForType.remove(subType);
		}
	}

	private Set<? extends TLStructuredType> getSubtypes(TLStructuredType type) {
		if (type instanceof TLClass) {
			return getReflexiveTransitiveSpecializations((TLClass) type);
		} else {
			return Set.of(type);
		}
	}

	private Set<KnowledgeItem> findObjectsToCheck(UpdateEvent event) {
		Set<KnowledgeItem> result = new LinkedHashSet<>();
		result.addAll(event.getCreatedObjects().values());
		result.addAll(event.getUpdatedObjects().values());
		result.addAll(findChangedValueOwners(event));
		return result;
	}

	/**
	 * The objects whose attribute values are changed in the given event by creating, updating, or
	 * deleting rows other than the objects' own rows.
	 *
	 * <p>
	 * The constraints of these objects are checked in addition to the constraints of the created
	 * and updated objects in {@link #checkCommit(UpdateEvent)}.
	 * </p>
	 *
	 * <p>
	 * This implementation reports the source of each created, updated, or deleted
	 * {@link KnowledgeAssociation}.
	 * </p>
	 *
	 * @param event
	 *        The changes about to be committed.
	 * @return The affected objects that are alive after the commit.
	 */
	protected Collection<? extends KnowledgeItem> findChangedValueOwners(UpdateEvent event) {
		Set<KnowledgeItem> result = new LinkedHashSet<>();
		KnowledgeBase kb = event.getKnowledgeBase();
		addAssociationSources(kb, result, event.getCreatedObjects().values());
		addAssociationSources(kb, result, event.getUpdatedObjects().values());

		if (!event.getDeletedObjectKeys().isEmpty()) {
			Set<ObjectKey> affectedByDeletion = new HashSet<>();
			kb.withoutModifications(() -> {
				for (KnowledgeItem item : event.getCachedDeletedObjects()) {
					if (item instanceof KnowledgeAssociation) {
						KnowledgeAssociation link = (KnowledgeAssociation) item;
						affectedByDeletion.add(link.getSourceIdentity());
					}
				}
				return null;
			});

			// Note: IDs must resolve in current context to check only those objects not deleted in
			// the upcoming revision.
			affectedByDeletion.stream().map(kb::resolveObjectKey).filter(Objects::nonNull)
				.filter(KnowledgeItem::isAlive).forEach(result::add);
		}
		return result;
	}

	private void addAssociationSources(KnowledgeBase kb, Set<KnowledgeItem> result, Iterable<KnowledgeItem> potentialLins) {
		for (KnowledgeItem item : potentialLins) {
			if (item instanceof KnowledgeAssociation) {
				KnowledgeAssociation link = (KnowledgeAssociation) item;
				addIfNonNull(result, lookup(kb, link.getSourceIdentity()));
			}
		}
	}

	private static void addIfNonNull(Set<KnowledgeItem> result, KnowledgeItem item) {
		if (item != null) {
			result.add(item);
		}
	}

	private static KnowledgeItem lookup(KnowledgeBase kb, ObjectKey id) {
		return kb.resolveObjectKey(id);
	}

	private void checkConstraints(Sink<ResKey> problems, Collection<? extends KnowledgeItem> items) {
		for (KnowledgeItem item : items) {
			TLObject object = item.getWrapper();
			checkConstraint(problems, object);
		}
	}

	private void checkConstraint(Sink<ResKey> problems, TLObject object) {
		TLStructuredType type = object.tType();
		if (type != null) {
			InstanceCheck check = checkForType(type);
			check.check(problems, object);
		}
	}

	private InstanceCheck checkForType(TLStructuredType type) {
		InstanceCheck result = _checkForType.get(type);
		if (result != null) {
			return result;
		}
		if (!(type instanceof PersistentType)) {
			return createCheck(type);
		}
		if (!TLModelUtil.isGlobal(type)) {
			return createCheck(type);
		}
		return MapUtil.putIfAbsent(_checkForType, type, createCheck(type));
	}

	private static InstanceCheck createCheck(TLStructuredType type) {
		List<InstanceCheck> checks = new ArrayList<>();
		for (TLStructuredTypePart attribute : type.getAllParts()) {
			if (attribute.isDerived()) {
				// Never create checks for derived attributes. If such a constraint was violated,
				// nobody can do anything about it.
				continue;
			}
			addChecks(checks, attribute);
		}
		return CombinedChecker.combine(checks);
	}

	/**
	 * Adds the checks a commit performs for the given attribute of every object: the constraints
	 * of its storage, the constraint annotations ({@link TLSize}, {@link TLRange},
	 * {@link TLValueCount}) and the error-level {@link TLConstraints} checks.
	 *
	 * @param checks
	 *        The list to add the checks to.
	 * @param attribute
	 *        The attribute to check.
	 */
	public static void addChecks(List<InstanceCheck> checks, TLStructuredTypePart attribute) {
		attribute.getStorageImplementation().addConstraints(attribute, checks);

		TLSize sizeAnnotation = attribute.getAnnotation(TLSize.class);
		if (sizeAnnotation != null) {
			checks.add(
				new StringSizeCheck(attribute, sizeAnnotation.getLowerBound(), sizeAnnotation.getUpperBound()));
		}

		TLRange rangeAnnotation = attribute.getAnnotation(TLRange.class);
		if (rangeAnnotation != null) {
			checks.add(
				new NumberRangeCheck(attribute, rangeAnnotation.getMinimum(), rangeAnnotation.getMaximum()));
		}

		ValueCountConstraintCheck valueCountCheck = ValueCountConstraintCheck.forAttribute(attribute);
		if (valueCountCheck != null) {
			checks.add(new AttributeChecker(valueCountCheck, attribute));
		}

		TLConstraints constraintAnnotation = attribute.getAnnotation(TLConstraints.class);
		if (constraintAnnotation != null) {
			for (PolymorphicConfiguration<? extends ConstraintCheck> checkConfig : constraintAnnotation
				.getConstraints()) {
				ConstraintCheck check =
					SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(checkConfig);
				if (check.type() == ConstraintType.ERROR) {
					checks.add(new AttributeChecker(check, attribute));
				}
			}
		}
	}

	/**
	 * Finds or creates the {@link TLModel} for the model service.
	 * 
	 * @param kb
	 *        The {@link KnowledgeBase} of the application.
	 */
	protected TLModel fetchModel(KnowledgeBase kb) {
		return new TLModelImpl();
	}

	/**
	 * Loads classifications from legacy configuration files that do not specify a module.
	 */
	private void loadLegacyEnums(ScopeConfig enumScope) throws IOException, ConfigurationException {
		Collection<ClassificationConfig> enumReferences = getConfig().getClassifications().values();
		ListInitializationUtil.loadLegacyEnums(enumScope, enumReferences);
	}

	/**
	 * Instantiates classifications.
	 */
	private void initEnums(ScopeConfig enumScope) {
		for (TypeConfig typeConfig : enumScope.getTypes()) {
			if (typeConfig instanceof EnumConfig) {
				EnumConfig enumConfig = (EnumConfig) typeConfig;
				ListInitializationUtil.checkEnum(kb(), enumConfig);
			}
		}
	}

	/**
	 * Return the application model handled by this service.
	 * 
	 * @return The application model, never <code>null</code>.
	 */
	public TLModel getModel() {
		return _model;
	}

	/**
	 * The generic instance factory for creating instances in this {@link #getModel()}.
	 */
	public TLFactory getFactory() {
		throw new UnsupportedOperationException("No generic object creation without a dynamic model.");
	}

	/**
	 * Implementation of the given query interface type.
	 * 
	 * @param queryInterface
	 *        The query interface.
	 * @return The query resolver implementation.
	 * @throws UnsupportedOperationException
	 *         If this model does not support the requested query resolver.
	 * 
	 * @see TLModel#getQuery(Class)
	 */
	public <T extends TLQuery> T getQuery(Class<T> queryInterface) {
		@SuppressWarnings("unchecked")
		T result = (T) _queries.get(queryInterface);
		if (result == null) {
			throw new UnsupportedOperationException("Query interface '" + queryInterface.getName() + "' not supported.");
		}
		return result;
	}

	/**
	 * Return the application model handled by the {@link ModelService}.
	 * 
	 * @return The requested application model, never <code>null</code>.
	 */
	public static TLModel getApplicationModel() {
		return getInstance().getModel();
	}

	/**
	 * The {@link ModelService} intance.
	 */
	public static ModelService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Module definition for the {@link ModelService}.
	 * 
	 * @author <a href="mailto:mga@top-logic.com">Michael Gänsler</a>
	 */
	public static class Module extends TypedRuntimeModule<ModelService> {

		// Constants

		/** Singleton for this module. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<ModelService> getImplementation() {
			return ModelService.class;
		}

	}

	/**
	 * Filters which {@link TLModelPart}s are available in the current application.
	 * 
	 * Is used for instance by the dynamic layout creation.
	 * 
	 * @see AllQualifiedTLTypeNames
	 * 
	 * @param modelParts
	 *        Is allowed to be null. Is not allowed to contain null.
	 * @return A modifiable and resizable {@link List} containing the all available model parts.
	 */
	public <T extends TLModelPart> List<T> filterModel(Collection<? extends T> modelParts) {
		return getConfig().getModelFilter().filterModel(modelParts);
	}

	/**
	 * Creates a group instance.
	 * 
	 * <p>
	 * This method is a workaround for creating object in <code>tl-core</code> code that require a
	 * model type in <code>tl-element</code>.
	 * </p>
	 */
	public Group createGroup() {
		KnowledgeObject item = PersistencyLayer.getKnowledgeBase().createKnowledgeObject(Group.OBJECT_NAME);
		return (Group) WrapperFactory.getWrapper(item);
	}

	/**
	 * Creates a group for storing representatives for an account.
	 * 
	 * <p>
	 * This method is a workaround for creating object in <code>tl-core</code> code that require a
	 * model type in <code>tl-element</code>.
	 * </p>
	 * 
	 * @see Person#getRepresentativeGroup()
	 */
	public Group createRepresentativeGroup() {
		return createGroup();
	}

}
